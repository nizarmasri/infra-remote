"""Stage 3: brands, categories, function names -> Keys ids, commands -> canonical form.

Input: work/parsed/<source>.json.gz. Output: work/normalized.json.gz, a list of records
    {"src", "file", "cat", "sub", "brand", "bid", "models", "fam", "buttons": [[key, label, cmd, srcname]]}
plus work/normalize_stats.json (unmapped names, dropped items) for the report.
"""
from __future__ import annotations

import collections
import re
import json
import os

from . import brands, categories, keys, signals
from .common import WORK, load_sources, log, read_json, write_json_atomic

# family = merge identity of a protocol command: (family protocol, D, S, extras) without F.
_FAM = {"NEC1": "NEC", "NEC2": "NEC", "NECx1": "NECx", "NECx2": "NECx", "NEC1-f16": "NECf16",
        "NEC2-f16": "NECf16", "NECx1-f16": "NECxf16", "NECx2-f16": "NECxf16", "Sharp": "Sharp",
        "Denon": "Denon", "JVC": "JVC"}


def family_of(cmd):
    if cmd[0] != "P":
        return None
    proto, p = cmd[1], cmd[2]
    fp = _FAM.get(proto, proto)
    extras = tuple((k, v) for k, v in sorted(p.items()) if k not in ("F", "E"))
    if proto in ("Panasonic", "JVC-48", "Kaseikyo"):
        extras = tuple((k, (v & 0xF) if k == "S" else v) for k, v in extras)
    return fp + "|" + ",".join(f"{k}={v}" for k, v in extras)


def same_command(a, b):
    """Equality that treats NEC1/NEC2 (and NECx1/NECx2) as the same code."""
    if a[0] == "P" and b[0] == "P":
        return family_of(a) == family_of(b) and a[2].get("F") == b[2].get("F") and a[2].get("E") == b[2].get("E")
    if a[0] == "R" and b[0] == "R":
        return a[1] // 1000 == b[1] // 1000 and signals._similar(a[2], b[2])
    return False


def translate(cmd):
    """Source-native command -> (canonical command or None, reason)."""
    kind = cmd[0]
    if kind == "irdb":
        c = signals.from_irdb(cmd[1], cmd[2], cmd[3], cmd[4])
        return (c, "ok") if c else (None, "irdb protocol " + cmd[1])
    if kind == "flp":
        c = signals.from_flipper(cmd[1], cmd[2], cmd[3])
        return (c, "ok") if c else (None, "flipper protocol " + cmd[1])
    if kind == "raw":
        return signals.clean_raw(cmd[1], cmd[2])
    return None, "unknown kind"


def _record_family(buttons):
    fams = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P")
    if not fams:
        return None
    fam, n = fams.most_common(1)[0]
    return fam if n * 2 >= sum(fams.values()) else fam


# Source errata: button names a source got wrong, each verified against independent records or the vendor's
# standard code map (docs/review/tv-data-audit.md). (source, file) -> {name in the file: name to use, or None
# to drop the button}; ERRATA_DROP lists whole records to drop.
_SWAP_VOL = {"vol+": "vol-", "vol-": "vol+"}
_SWAP_ZOOM = {"zoom_down": "zoom_up", "zoom_up": "zoom_down"}
ERRATA = {
    # Roku players: Back is 102 and Left is 30 on every Roku remote (see the TCL / Onn Roku TV files);
    # this file labels the Back code "Left" and has no Left.
    ("flipper_irdb_legacy", "TVs/Roku/Roku_Standalone.ir"): {"Left": "Back"},
    # VOL and CH names swapped (7/11 are Samsung's VOL codes, 18/16 its CH codes); Enter is RIGHT's code 98
    ("flipper_irdb_legacy", "TVs/Samsung/Samsung_BN59-01388.ir"): {
        "Ch_next": "Vol_up", "Ch_prev": "Vol_dn", "Vol_up": "Ch_next", "Vol_dn": "Ch_prev", "Enter": None},
    # vol+ and right swapped (Samsung VOL_UP is 7, RIGHT 98)
    ("irext", "remote_index/13324"): {"vol+": "right", "right": "vol+"},
    # RCA-38 D=15 family: VOL_UP 47 / VOL_DOWN 46 in 20 sets
    ("irext", "remote_index/11433"): _SWAP_VOL,
    # JVC: volume up is 30, down 31
    ("irdb", "JVC/LCD/3,-1.csv"): {"VOLUME -": "VOLUME +", "VOLUME +": "VOLUME -"},
    # the "volume" names carry RCA's channel codes 45/44
    ("irdb", "RCA/Unknown_TV/15,-1.csv"): {"KEY_VOLUMEUP": "KEY_CHANNELUP", "KEY_VOLUMEDOWN": "KEY_CHANNELDOWN"},
    # Sony12 116/117 are UP/DOWN (named right/left here); the up/down entries are F=127 placeholders
    ("irext", "remote_index/384"): {"left": "down", "right": "up", "up": None, "down": None},
    ("irext", "remote_index/389"): {"left": "down", "right": "up", "up": None, "down": None},
    # arrows crossed: NEC 134/5 UP 66, DOWN 67, LEFT 22, RIGHT 21 (5 of 5 non-IRext records)
    ("irext", "remote_index/13205"): {"up": "right", "down": "left", "left": "up", "right": "down"},
    ("irext", "remote_index/4314"): {"up": "right", "down": "left", "left": "up", "right": "down"},
    # projector ZOOM swapped (non-IRext 3 of 3 on NEC 131/85)
    ("irext", "remote_index/9940"): _SWAP_ZOOM, ("irext", "remote_index/9972"): _SWAP_ZOOM,
    ("irext", "remote_index/9923"): _SWAP_ZOOM, ("irext", "remote_index/10036"): _SWAP_ZOOM,
    # (Not an erratum: the NEC 56 "scrambled" digits of IRext 8807 / 13603 are also the digits of the
    # independent irdb capture Sanyo/Unknown_RC700, a second real digit scheme on that address.)
    # irdb error (app-keys.md section 6): Sony's Netflix key is Sony15, not Sony12 D=26
    ("irdb", "Sony/TV/26,-1.csv"): {"NETFLIX": None},
    # Philips 14GX8510: 43 is RIGHT (irdb Philips TV: UP 28, DOWN 29, LEFT 44, RIGHT 43)
    ("flipper_irdb_legacy", "TVs/Philips/Philips_14GX8510.ir"): {"OK": "Right"},
    # docs/research/app-keys-round2.md section 9 (contradictions with round 1):
    # TCL F=92 is KEY_RC_RF_UNCONNECT, sent by an unpaired voice remote; it opens the pairing prompt
    ("flipper_irdb_legacy", "TVs/TCL/TCL_43S446.ir"): {"Assistant": None},
    # TCL F=236 is Menu/Options (Harmony 552 models, a TCL remote capture, TCL firmware KEY_MENU)
    ("flipper_irdb_legacy", "TVs/TCL/TCL_UnknownModel1.ir"): {"Apps": "Menu"},
    # Hisense 0,191 F=90 is Stop (Harmony 339 models, a Tasmota capture, Flipper EN3Y39H); YouTube is 170
    ("flipper_irdb_legacy", "TVs/Hisense/Hisense_TV_ZDB2190126.ir"): {"Youtube": "Stop"},
    # Fire TV Edition Hulu is 163 (Harmony, a JP1 learned Pioneer remote, a JP1 Fire TV file); this partly
    # compiled file's 165 has no second source
    ("flipper_irdb_legacy", "TVs/Amazon/FireTV_Omni_Series_4K.ir"): {"Hulu": None},
}
ERRATA_DROP = {
    # every key carries the code of the previous key in IRext's fixed key list (4293/4294 are the same remote)
    ("irext", "remote_index/4292"),
}

# Untyped irdb records ("Unknown_*" folders) of satellite / set-top-box makers and models are boxes, not TVs
# (docs/review/tv-data-audit.md M5). Brands that also make TVs are left to the family / key rules.
STB_BRANDS = {"astro", "atlanta-dth", "dstv", "dish-network", "echostar", "pace", "sagem", "technisat", "topfield",
              "upc", "kaon", "homecast", "nagra", "ntl", "pansat", "sharpsat", "skymaster", "starsat", "viewsat",
              "fresat", "galaxis", "fuba", "schwaiger", "metronic", "fujtech", "geniatech", "yes", "palcom",
              "mvision", "viewmaxpro", "digital-stream", "motorola", "humax", "dreambox", "vu", "amiko",
              "openbox", "strong", "edision", "golden-media", "xsarius", "gi", "scientific-atlanta"}
TV_PATH_RE = re.compile(r"lcd|led|plasma|\btv\b|ptv|\d{2}(?:pfl|pfs|pus|lc|ls|lx|lh|uh)", re.I)
STB_PATH_RE = re.compile(r"dvb|\bsat\b|\.sat\b|\bdth\b|\bstb\b|receiver|decoder|set.?top", re.I)

# Name rules that depend on the brand or the remote (docs/review/tv-data-audit.md M7).
RECALL_IS_INFO = {"panasonic", "quasar", "toshiba", "hitachi"}


def build_buttons(fns, cat, src, stats, file=None, bid=None):
    """Maps names and translates commands; resolves context and duplicates within one code set."""
    items = []
    errata = ERRATA.get((src, file), {})
    for f in fns:
        cmd, why = translate(f["cmd"])
        if cmd is None:
            stats["dropped_cmd"][why] += 1
            continue
        name = f["n"].strip()
        if name in errata:
            name = errata[name]
            stats["dropped_cmd"]["source erratum applied"] += 1
            if name is None:
                continue
        k = keys.map_name(name, cat, src)
        if not k and bid:
            # "Power seiki", "Lasko oscillate", "Power_tcl": the brand's own name around a standard key name
            toks = set(bid.split("-")) | {bid.replace("-", "")}
            bare = " ".join(t for t in re.split(r"[\s_]+", name.strip()) if t.lower() not in toks)
            if bare and bare != name.strip():
                k2 = keys.map_name(bare, cat, src)
                if k2:
                    k, name = k2, bare
                    stats["dropped_cmd"]["brand name stripped from key name"] += 1
        nn = keys.norm(name)
        if nn == "recall" and bid in RECALL_IS_INFO:
            k = "INFO"                       # Panasonic, Quasar, Toshiba, Hitachi: Recall shows the info banner
        elif cat == "audio" and k == "SUBTITLE" and nn.startswith("sub") and not nn.startswith("subt"):
            k, name = "", "Subwoofer" if nn == "sub" else name     # audio: "sub" is the subwoofer
        elif cat == "box" and k == "INPUT_TV" and nn == "tv":
            k = ""                           # an STB's "TV" key is usually the TV's power / mode key
        if not k and keys.is_service(name):
            stats["dropped_cmd"]["service/junk key"] += 1
            continue
        items.append([k, name, cmd])
    if cat in ("tv", "projector") and not any(it[0] == "INPUT" for it in items):
        for it in items:
            if it[0] == "INPUT_AV" and keys.norm(it[1]) in ("av", "a/v", "a v"):
                it[0] = "INPUT"              # "AV" is the source key when the remote has no other
                break
    if any(it[0] == "DIGIT_DASH" for it in items) and not any(
            it[0] and it[0].startswith("DIGIT_") and it[0] != "DIGIT_DASH" for it in items):
        # a bare "-" without a number pad is a minus key (volume, preset), not the digit dash
        for it in items:
            if it[0] == "DIGIT_DASH":
                it[0] = ""
    if src == "irext":
        # IRext lists some keys twice per remote ("menu", "power"): keep the first of each name.
        # (Placeholder codes for missing keys are removed after recognition, in merge.)
        seen_names, kept = set(), []
        for it in items:
            nn = keys.norm(it[1])
            if nn in seen_names:
                stats["dropped_cmd"]["irext same-name duplicate"] += 1
                continue
            seen_names.add(nn)
            kept.append(it)
        items = kept
    present = {it[0] for it in items}
    has_dpad = len(present & {"UP", "DOWN", "LEFT", "RIGHT"}) >= 2
    out, seen_keys, seen_labels = [], {}, {}
    for k, name, cmd in items:
        if k == "enter":
            k = "OK" if has_dpad and "OK" not in present else "ENTER"
            present.add(k)
        if k:
            if k in seen_keys:
                prev = out[seen_keys[k]]
                if same_command(prev[2], cmd):
                    continue                       # same code under two names
                lab = keys.clean_label(name).lower()
                if lab in (keys.label_for(k).lower(), keys.norm(prev[3])) or keys.norm(name) == keys.norm(prev[3]):
                    stats["dropped_cmd"]["duplicate key"] += 1
                    continue                       # a second "Power": nothing a user could tell apart
                k = ""                             # e.g. "Standby" next to "Power": keep as custom
            else:
                seen_keys[k] = len(out)
                out.append([k, keys.label_for(k, name), cmd, name])
                continue
        label = keys.clean_label(name)
        if not label:
            continue
        lk = label.lower()
        if lk in seen_labels:
            continue
        seen_labels[lk] = len(out)
        out.append(["", label, cmd, name])
        stats["unmapped"][(cat, keys.norm(name))] += 1
    # a custom key whose code equals a canonical key's code adds nothing
    canon_cmds = [b[2] for b in out if b[0]]
    out = [b for b in out if b[0] or not any(same_command(b[2], c) for c in canon_cmds)]
    # soundbars with a single HDMI input: "HDMI" selects it
    if cat == "audio":
        labels = {b[1].lower(): i for i, b in enumerate(out) if not b[0]}
        if "hdmi" in labels and not any(b[0].startswith("INPUT_HDMI") for b in out):
            out[labels["hdmi"]][0] = "INPUT_HDMI1"
            out[labels["hdmi"]][1] = keys.label_for("INPUT_HDMI1")
    return out


def run():
    stats = {"unmapped": collections.Counter(), "dropped_cmd": collections.Counter(),
             "dropped_records": collections.Counter(), "records": collections.Counter()}
    records = []
    deferred = []
    sources = load_sources()
    enabled = {s["id"] for s in sources if s.get("enabled", True)}
    for src in sources:
        if src.get("role") != "codes" or src.get("subset_of"):
            continue
        subsets = [s["id"] for s in sources if s.get("subset_of") == src["id"]]
        if src["id"] not in enabled and not (set(subsets) & enabled):
            continue
        path = os.path.join(WORK, "parsed", f"{src['id']}.json.gz")
        if not os.path.exists(path):
            log(f"normalize: {src['id']} has no parsed data; skipped")
            continue
        for r in read_json(path):
            if r.get("legacy"):
                r["src"] = f"{r['src']}_legacy"     # e.g. flipper_irdb_legacy: separately switchable
            sid = r["src"]
            if sid not in enabled:
                stats["dropped_records"][f"{sid}: source disabled"] += 1
                continue
            b = brands.canonical(r["brand"])
            if not b:
                stats["dropped_records"][f"{sid}: junk brand"] += 1
                continue
            if sid.startswith("flipper_irdb"):
                cs = categories.from_flipper(r["type"])
            else:
                cs = categories.from_text(r["type"])
            if cs is None:
                stats["dropped_records"][f"{sid}: category {r['type'] if sid.startswith('flipper_irdb') else 'other'}"] += 1
                continue
            if (sid, r["file"]) in ERRATA_DROP:
                stats["dropped_records"]["source erratum: record dropped"] += 1
                continue
            rec = {"src": sid, "file": r["file"], "brand": b[0], "bid": b[1], "models": r.get("models", []),
                   "fns": r["fns"]}
            if cs == "unknown":
                deferred.append(rec)
                continue
            rec["cat"], rec["sub"] = cs
            records.append(rec)

    def finish(rec):
        rec["buttons"] = build_buttons(rec.pop("fns"), rec["cat"], rec["src"], stats, rec.get("file"), rec["bid"])
        rec["fam"] = _record_family(rec["buttons"])
        return rec

    out = []
    fam_cat = collections.defaultdict(collections.Counter)
    fam_cat_own = collections.defaultdict(collections.Counter)
    for rec in records:
        finish(rec)
        if rec["buttons"]:
            out.append(rec)
            if rec["fam"]:
                fam_cat[(rec["bid"], rec["fam"])][(rec["cat"], rec["sub"])] += 1
                if rec["src"] != "irext":
                    fam_cat_own[(rec["bid"], rec["fam"])][(rec["cat"], rec["sub"])] += 1
    # unknown device types: same brand + protocol family as a typed record, else the key signature. A TV
    # needs a key set-top boxes do not have; a brand whose every typed record is a box gets box.
    brand_cats = collections.defaultdict(set)
    for rec in out:
        brand_cats[rec["bid"]].add(rec["cat"])
    moved = []
    for rec in deferred:
        probe = build_buttons(rec["fns"], "tv", rec["src"], {"unmapped": collections.Counter(),
                                                             "dropped_cmd": collections.Counter()})
        fam = _record_family(probe)
        cs = None
        if fam and fam_cat_own.get((rec["bid"], fam)):
            # the brand's own typed records on this address decide (IRext's types are not trusted alone)
            cs = fam_cat_own[(rec["bid"], fam)].most_common(1)[0][0]
            how = "family"
        else:
            cs = categories.from_keys({b[0] for b in probe if b[0]}, [f["n"] for f in rec["fns"]])
            how = "keys"
        if cs and cs[0] == "tv":
            ks = {b[0] for b in probe if b[0]}
            names = " | ".join(f["n"].lower() for f in rec["fns"])
            if brand_cats.get(rec["bid"]) == {"box"} and not TV_PATH_RE.search(rec["file"]):
                cs, how = ("box", "Box"), "brand prior (box)"
            elif rec["bid"] in STB_BRANDS or STB_PATH_RE.search(rec["file"]):
                cs, how = ("box", "Box"), "set-top box brand or model"
            elif "GUIDE" in ks and "INPUT" not in ks and re.search(r"tv\s*/\s*rad", names):
                cs, how = ("box", "Box"), "TV/RADIO + guide, no input (receiver)"
            if how not in ("family", "keys"):
                moved.append((rec["bid"], rec["file"], how))
        if not cs:
            stats["dropped_records"][f"{rec['src']}: unknown type, ambiguous"] += 1
            continue
        stats["records"][f"unknown type classified by {how}"] += 1
        rec["cat"], rec["sub"] = cs
        finish(rec)
        if rec["buttons"]:
            out.append(rec)
    for rec in out:
        stats["records"][f"{rec['src']} {rec['cat']}"] += 1
    stats["moved_untyped"] = moved
    out.sort(key=lambda r: (r["cat"], r["bid"], r["src"], r["file"]))
    write_json_atomic(os.path.join(WORK, "normalized.json.gz"), out, compress=True)
    write_json_atomic(os.path.join(WORK, "normalize_stats.json"), {
        "unmapped": [[c, n, k] for (c, n), k in stats["unmapped"].most_common(3000)],
        "dropped_cmd": stats["dropped_cmd"].most_common(),
        "dropped_records": stats["dropped_records"].most_common(),
        "records": stats["records"].most_common(),
        "moved_untyped": sorted(stats["moved_untyped"]),
    })
    log(f"normalize: {len(out)} records; " + ", ".join(f"{k}={v}" for k, v in sorted(stats['records'].items())))
    log("normalize: dropped records " + ", ".join(f"{k}={v}" for k, v in stats["dropped_records"].most_common(8)))
    log("normalize: dropped commands " + ", ".join(f"{k}={v}" for k, v in stats["dropped_cmd"].most_common(8)))
