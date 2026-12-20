"""Stage 4: merge records that describe the same remote into rich code sets, add verified app keys,
order code sets most-likely-first and brands by popularity.

Output: work/merged.json.gz = {"categories": {cat: [brand, ...]}} with
    brand = {"id", "name", "popularity", "codesets": [codeset, ...]}
    codeset = {"title", "models", "sources", "members", "score", "buttons": [[key, label, cmd], ...]}
"""
from __future__ import annotations

import collections
import csv
import json
import math
import os

from . import brands, keys, signals
from .common import APP_KEYS_MD, CACHE, ROOT, WORK, load_sources, log, read_json, write_json_atomic
from .normalize import family_of, same_command

# Round 1 (app-keys.md) and round 2 (app-keys-round2.md, "YouTube first"), same column layout.
APP_KEYS_TSVS = ((os.path.join(ROOT, "docs", "research", "app-keys.tsv"), 1),
                 (os.path.join(ROOT, "docs", "research", "app-keys-round2.tsv"), 2))
SRC_PRIORITY = {"irdb": 0, "flipper_irdb": 1, "flipper_irdb_legacy": 1, "irext": 2, "smartir": 3}

TSV_KEYS = {
    "NETFLIX": "APP_NETFLIX", "POWER_OFF": "POWER_OFF", "POWER_ON": "POWER_ON", "HOME": "HOME",
    "HDMI_1": "INPUT_HDMI1", "HDMI_2": "INPUT_HDMI2", "HDMI_3": "INPUT_HDMI3", "HDMI_4": "INPUT_HDMI4",
    "YOUTUBE": "APP_YOUTUBE", "PRIME_VIDEO": "APP_PRIME_VIDEO", "APPS": "APPS", "VUDU": "APP_VUDU",
    "DISNEY_PLUS": "APP_DISNEY", "GOOGLE_PLAY": "APP_GOOGLE_PLAY", "ASSISTANT": "VOICE", "SMART_HUB": "HOME",
    "LIVE_TV": "", "HULU": "APP_HULU", "SLING": "APP_SLING", "RAKUTEN_TV": "APP_RAKUTEN",
    "FREEVIEW": "APP_FREEVIEW", "MAX": "APP_MAX", "APPLE_TV": "APP_APPLE_TV", "ESPN": "APP_ESPN",
    "TUBI": "APP_TUBI", "PARAMOUNT_PLUS": "APP_PARAMOUNT", "SPOTIFY": "APP_SPOTIFY", "PEACOCK": "APP_PEACOCK",
    "FANDANGO": "APP_VUDU", "SHOWTIME": "APP_SHOWTIME", "SAMSUNG_TV_PLUS": "APP_SAMSUNG_TV_PLUS",
    "PLUTO_TV": "APP_PLUTO",
    # round 2 key names (ids listed in Keys.kt; grade-C-only names KIDS, NBA, HAYSTACK are left out)
    "ABC_IVIEW": "APP_ABC_IVIEW", "AMAZON_MUSIC": "APP_AMAZON_MUSIC", "BINGE": "APP_BINGE",
    "COUPANG_PLAY": "APP_COUPANG_PLAY", "CRACKLE": "APP_CRACKLE", "DEEZER": "APP_DEEZER",
    "DISCOVERY_PLUS": "APP_DISCOVERY_PLUS", "FPT_PLAY": "APP_FPT_PLAY", "GLOBOPLAY": "APP_GLOBOPLAY",
    "HOTSTAR": "APP_HOTSTAR", "IHEARTRADIO": "APP_IHEARTRADIO", "IQIYI": "APP_IQIYI", "IVI": "APP_IVI",
    "KAYO": "APP_KAYO", "KINOPOISK": "APP_KINOPOISK", "LG_CHANNELS": "APP_LG_CHANNELS", "LG_SHOP": "APP_LG_SHOP",
    "M_GO": "APP_M_GO", "MEGOGO": "APP_MEGOGO", "NHK_PLUS": "APP_NHK_PLUS", "OKKO": "APP_OKKO",
    "PANDORA": "APP_PANDORA", "PREMIER": "APP_PREMIER", "REDBOX": "APP_REDBOX", "ROKU_CHANNEL": "APP_ROKU_CHANNEL",
    "SHAHID": "APP_SHAHID", "SONYLIV": "APP_SONYLIV", "STAN": "APP_STAN", "STARZ": "APP_STARZ", "START": "APP_START",
    "TCL_CHANNEL": "APP_TCL_CHANNEL", "TOD": "APP_TOD", "TV360": "APP_TV360", "TVER": "APP_TVER",
    "UNEXT": "APP_UNEXT", "VIDAA": "APP_VIDAA", "VK_VIDEO": "APP_VK_VIDEO", "VTVGO": "APP_VTVGO",
    "WATCHA": "APP_WATCHA", "WATCHFREE": "APP_WATCHFREE", "WAVVE": "APP_WAVVE", "WETV": "APP_WETV",
    "WINK": "APP_WINK", "XUMO": "APP_XUMO", "ZEE5": "APP_ZEE5",
    "MOVIES": "",                         # LG's "Movies" portal key (IR_KEY_USP), not an app: a labelled key
    "HDMI_5": "INPUT_HDMI5",
    "SETTINGS": "SETTINGS",               # only through TABLE_FIXES (LG 67)
}
TSV_LABELS = {"LIVE_TV": "Live TV", "MOVIES": "Movies"}
_CONF = {"high": 3, "medium": 2, "low": 1}
_GRADE = {3: "A", 2: "B", 1: "C"}         # round 2: the grade is the confidence column

# Corrections to round-1 rows that a round-2 row cannot express (app-keys-round2.md section 9).
# (brand id, TSV key, device, subdevice, function) -> None to drop the row, or the TSV key to file it under.
TABLE_FIXES = {
    ("lg", "LIVE_TV", 4, 251, 177): None,      # LG firmware IR_KEY_STOP; Flipper "Stop" in 11 LG files
    ("lg", "HOME", 4, 251, 67): "SETTINGS",    # IR_KEY_MENU -> Settings on webOS (Home only on 2011-13 NetCast)
    ("tcl", "APPS", 15, -1, 236): None,        # Menu/Options (Harmony 552 models, TCL firmware KEY_MENU)
    ("tcl", "ASSISTANT", 15, -1, 92): None,    # KEY_RC_RF_UNCONNECT: opens the remote-pairing prompt
    ("hisense", "YOUTUBE", 0, 191, 90): None,  # Stop (Harmony 339 models, a Tasmota capture, Flipper EN3Y39H)
    ("amazon", "HULU", 2, 125, 165): None,     # Fire TV Edition Hulu is 163 (Harmony and two JP1 files)
    ("philips", "TUBI", 0, -1, 180): None,     # US 5766 remotes only (Search on EU TP Vision); sets carry no region
    ("sharp", "YOUTUBE", 0, 127, 5): None,     # 2014-15 CHE/CFF only (Subtitle on newer UMC remotes)
    # held by the research itself: the label is an interpretation / the code is labelled differently elsewhere
    ("lg", "LIVE_TV", 4, 251, 15): None,       # IR_KEY_TV, the TV-input key
    ("tcl", "APPS", 15, -1, 127): None,        # Flipper calls it "Tv services"
}

# Codes that mean something else on older remotes of the same brand (app-keys-round2.md sections 6.5, 6.6):
# added only to a code set whose own records carry another of the brand's table-confirmed app keys in that
# family (a smart-era remote; the core layout cannot tell the era). Samsung 250 (InputS-Video2 before 2012)
# follows the research's own rule instead: only beside Netflix 243 / Prime 244, which the fallback gate does.
ERA_SCOPED = {
    ("lg", "NEC|D=4"): {62, 74, 85, 93, 106, 107, 108, 110},              # pre-webOS Keylock, Auto, Freeze ...
    ("vizio", "NEC|D=4"): {81, 90, 96, 97, 237, 247, 248, 249},           # pre-SmartCast AV, Component, PIP ...
}
# Families shared by several brands' TVs: the platform owner's table rows also confirm an anchor key.
PLATFORM_OWNER = {"NEC|D=234,S=199": "roku"}

TITLE_WORD = {"tv": {"TV": "TV", "Monitor": "Monitor"},
              "box": {"Player": "Player", "Box": "Box", "Streamer": "Streamer", "VCR": "VCR", "Console": "Console"},
              "projector": {"Projector": "Projector"},
              "audio": {"Soundbar": "Soundbar", "Receiver": "Receiver", "Speaker": "Speaker", "CD": "CD player",
                        "Audio": "Audio"},
              "fan": {"Fan": "Fan", "Purifier": "Purifier", "Heater": "Heater"}}
DEFAULT_WORD = {"tv": "TV", "box": "Box", "projector": "Projector", "audio": "Audio", "fan": "Fan"}


def cmd_sig(cmd):
    """Hashable identity of a command (NEC1/NEC2 variants collapse)."""
    if cmd[0] == "P":
        return ("P", family_of(cmd), cmd[2].get("F"), cmd[2].get("E"))
    return ("R", cmd[1], tuple(cmd[2]), tuple(cmd[3]) if cmd[3] else None)


# ------------------------------------------------------------------ app keys

def load_app_keys(stats=None):
    """{(brand slug, family): {TSV key: (cmd, label, confidence, grade)}} with conflicts resolved.

    Inclusion rule (project decision): a row is used when a source we bundle corroborates it
    (flipper_files > 0 or irdb = True) or when it has the table's highest confidence (two independent
    sources agree). Single-source rows are a separate input, `app_keys_single_source`, off by default.
    Round-2 grade-C rows (`low`) never ship; round-1 corrections are applied through TABLE_FIXES. Both
    tables are pooled per brand, family and key: the higher confidence wins, equal ratings that disagree
    cancel. `grade` is A/B for a round-2 row and "round-1 <confidence>" otherwise (stats only).
    """
    stats = collections.Counter() if stats is None else stats
    srcs = {s["id"]: s for s in load_sources()}
    if not srcs.get("app_keys", {}).get("enabled", False):
        return {}
    allow_single = srcs.get("app_keys_single_source", {}).get("enabled", False)
    rows = collections.defaultdict(list)
    for path, rnd in APP_KEYS_TSVS:
        if not os.path.exists(path):
            continue
        with open(path, encoding="utf-8") as f:
            for r in csv.DictReader(f, delimiter="\t"):
                tkey = r.get("key")
                if tkey not in TSV_KEYS:
                    stats[f"app-key rows skipped (round {rnd}: key name unknown)"] += 1
                    continue
                conf = _CONF.get(r["confidence"], 0)
                if rnd == 2 and conf < 2:
                    stats["app-key rows skipped (round 2: grade C)"] += 1
                    continue
                b = brands.canonical(r["brand"])
                if not b:
                    continue
                try:
                    d = int(r["device"])
                    s = int(r["subdevice"]) if r["subdevice"] not in ("-", "") else -1
                    fn = int(r["function"])
                except ValueError:
                    continue
                fix = (b[1], tkey, d, s, fn)
                if fix in TABLE_FIXES:
                    stats[f"app-key rows corrected (round {rnd}: {tkey} -> {TABLE_FIXES[fix] or 'dropped'})"] += 1
                    tkey = TABLE_FIXES[fix]
                    if tkey is None:
                        continue
                cmd = signals.from_irdb(r["protocol"], d, s, fn)
                if not cmd:
                    continue
                ff = int(r.get("flipper_files") or 0)
                hm = int(r.get("harmony_models") or 0)
                in_irdb = str(r.get("irdb", "")).strip().lower() == "true"
                corroborated = ff > 0 or in_irdb or conf == 3
                if not corroborated and not allow_single:
                    stats[f"app-key rows held (round {rnd}: single source)"] += 1
                    continue
                grade = _GRADE[conf] if rnd == 2 else f"round-1 {r['confidence']}"
                rows[(b[1], family_of(cmd), tkey)].append((conf, rnd, ff + (5 if in_irdb else 0), hm, cmd, grade))
    out = collections.defaultdict(dict)
    for (bid, fam, tkey), cands in rows.items():
        # a round-2 row only wins a tie with the same code (its grade is the one reported)
        cands.sort(key=lambda c: (-c[0], -c[1], -c[2], -c[3], c[4][2].get("F", 0)))
        best = cands[0]
        if any(c[0] == best[0] and c[4][2].get("F") != best[4][2].get("F") for c in cands[1:]):
            stats["app-key entries cancelled (equal ratings disagree)"] += 1
            continue                      # equally rated rows disagree: trust neither
        out[(bid, fam)][tkey] = (best[4], TSV_LABELS.get(tkey), best[0], best[5])
    return out


# ------------------------------------------------------------------ universal lists (ranking only)

def load_universal():
    """{cat: {cmd_sig: best index}} from the firmware universal lists (ranking only, never shipped).
    Reads the parsed copy in work/, so it keeps working after the downloads are deleted."""
    path = os.path.join(WORK, "parsed", "flipper_universal.json.gz")
    res = collections.defaultdict(dict)
    if not os.path.exists(path):
        return res
    kind_cat = {"tv": "tv", "audio": "audio", "projector": "projector", "projectors": "projector",
                "fans": "fan", "bluray_dvd": "box"}
    from .normalize import translate
    for rec in read_json(path):
        cat = kind_cat.get(rec["type"])
        if not cat:
            continue
        pidx = 0
        for f in rec["fns"]:
            if keys.norm(f["n"]) not in ("power", "off", "on"):
                continue
            pidx += 1
            cmd, _ = translate(f["cmd"])
            if cmd:
                sig = cmd_sig(cmd)
                res[cat][sig] = min(res[cat].get(sig, 10 ** 6), pidx)
    return res


# ------------------------------------------------------------------ clustering

# Core keys: a command for one of them on another address than the code set's is rejected when the set's own
# address has a command for that key or for its pair (combo remotes: a VCR's DOWN must not land on a TV set).
CORE_PAIR = {"UP": "DOWN", "DOWN": "UP", "LEFT": "RIGHT", "RIGHT": "LEFT", "VOL_UP": "VOL_DOWN",
             "VOL_DOWN": "VOL_UP", "CH_UP": "CH_DOWN", "CH_DOWN": "CH_UP", "NEXT": "PREVIOUS", "PREVIOUS": "NEXT"}
CORE_KEYS = set(CORE_PAIR) | {"POWER", "MUTE", "OK"} | {f"DIGIT_{d}" for d in range(10)}


class Cluster:
    """Records merged into one code set. Votes: 1.0 per record (Flipper 1.2); every IRext record together
    counts at most one vote per (key, code) (IRext repeats one table across many near-identical remotes); a
    code a record uses for two keys counts half; ties go to the non-IRext code."""

    def __init__(self, rec):
        self.fam = rec["fam"]
        self.members = []
        self.slots = collections.OrderedDict()   # slot -> list of (cmd, weight, key, label, is_irext)
        self.add(rec)

    def _groups(self, slot):
        groups = []
        for cmd, w, k, lab, irx in self.slots[slot]:
            for g in groups:
                if same_command(g["cmd"], cmd):
                    break
            else:
                g = {"cmd": cmd, "own": 0.0, "irext": 0.0, "raw": 0.0, "k": k, "labels": collections.Counter()}
                groups.append(g)
            g["irext" if irx else "own"] += w
            g["raw"] += w
            g["labels"][lab] += w
        for g in groups:
            g["w"] = g["own"] + min(1.0, g["irext"])
        # protocol codes beat raw captures of the same slot (raw vs protocol cannot be compared), then votes
        groups.sort(key=lambda g: (0 if g["cmd"][0] == "P" else 1, -g["w"], 0 if g["own"] > 0 else 1, -g["raw"]))
        return groups

    def winner(self, slot, fam=None):
        groups = self._groups(slot)
        g = groups[0]
        if fam is not None:
            same = [x for x in groups if x["cmd"][0] == "P" and family_of(x["cmd"]) == fam]
            if same:
                g = same[0]
        label = sorted(g["labels"].items(), key=lambda x: (-x[1], len(x[0]), x[0]))[0][0]
        return g["cmd"], g["w"], g["k"], label

    def compatible(self, rec):
        if self.fam != rec["fam"]:
            return None
        shared = conflicts = 0
        power_conflict = False
        for b in rec["buttons"]:
            if not b[0] or b[0] not in self.slots:
                continue
            w = self.winner(b[0])[0]
            if w[0] != b[2][0]:
                continue                  # raw vs protocol: cannot tell, neither agreement nor conflict
            shared += 1
            if not same_command(w, b[2]):
                conflicts += 1
                if b[0] in ("POWER", "VOL_UP", "VOL_DOWN"):
                    power_conflict = True
        if self.fam is None:          # raw-only remotes: need clear evidence
            if power_conflict or shared < 4 or conflicts > max(1, int(0.1 * shared)):
                return None
            return shared - 2 * conflicts
        if power_conflict or conflicts > max(1, int(0.2 * shared)):
            return None
        return shared - 2 * conflicts

    def add(self, rec):
        self.members.append(rec)
        irx = rec["src"] == "irext"
        w = 1.0 + (0.2 if rec["src"].startswith("flipper_irdb") else 0.0)
        multi = collections.Counter(cmd_sig(b[2]) for b in rec["buttons"] if b[0])
        for k, label, cmd, _ in rec["buttons"]:
            slot = k if k else "c:" + label.lower()
            ww = w * (0.5 if k and multi[cmd_sig(cmd)] > 1 else 1.0)
            self.slots.setdefault(slot, []).append((cmd, ww, k, label, irx))


# Canonical key pairs that legitimately share one code on real remotes.
ALLOWED_SHARED = {frozenset(p) for p in [
    ("MENU", "SETTINGS"), ("HOME", "MENU"), ("PLAY", "PLAY_PAUSE"), ("PAUSE", "PLAY_PAUSE"), ("OK", "ENTER"),
    ("REWIND", "PREVIOUS"), ("FAST_FORWARD", "NEXT"), ("BACK", "EXIT"), ("HOME", "APPS"), ("CH_PREV", "BACK"),
    ("INFO", "GUIDE"), ("MENU", "OPTIONS"), ("SUBTITLE", "AUDIO"), ("ASPECT", "PICTURE_MODE"),
    ("FREEZE", "PAUSE"), ("SLEEP", "TIMER"), ("INPUT", "INPUT_TV"), ("CH_LIST", "OK"), ("HOME", "SETTINGS"),
    ("OSCILLATE", "FAN_MODE"), ("BLANK", "MUTE"), ("LEFT", "VOL_DOWN"), ("RIGHT", "VOL_UP"), ("UP", "CH_UP"),
    ("DOWN", "CH_DOWN"), ("PLAY", "PAUSE"), ("MENU", "OK")]}


def _resolve_shared(buttons, weights):
    """Two canonical keys with one code: keep the better-supported one unless the pair is plausible."""
    by_cmd = collections.defaultdict(list)
    for i, b in enumerate(buttons):
        if b[0]:
            by_cmd[cmd_sig(b[2])].append(i)
    drop = set()
    for idxs in by_cmd.values():
        if len(idxs) < 2:
            continue
        idxs.sort(key=lambda i: (-weights[i], keys.sort_key(buttons[i][0], "")))
        ks = {buttons[i][0] for i in idxs}
        if "FAN_SPEED" in ks and ks & {"FAN_SPEED_UP", "FAN_SPEED_DOWN"}:
            # one code under speed, speed + and speed -: a single cycling speed key
            idxs.sort(key=lambda i: buttons[i][0] != "FAN_SPEED")
        keep = [idxs[0]]
        for i in idxs[1:]:
            k = buttons[i][0]
            if k in ("POWER_ON", "POWER_OFF") and any(buttons[j][0] == "POWER" for j in keep):
                drop.add(i)            # a discrete key cannot have the toggle's code
            elif all(frozenset((k, buttons[j][0])) in ALLOWED_SHARED for j in keep):
                keep.append(i)
            else:
                drop.add(i)
    return [b for i, b in enumerate(buttons) if i not in drop], [w for i, w in enumerate(weights) if i not in drop]


def finalize(cluster, stats=None):
    buttons, weights = [], []
    many = len(cluster.members) >= 4
    fam = cluster.fam
    chosen = {}
    for slot in cluster.slots:
        k = slot if not slot.startswith("c:") else ""
        chosen[slot] = cluster.winner(slot, fam if (fam and k in CORE_KEYS) else None)
    for slot, (cmd, w, k, label) in chosen.items():
        if not k and many and w < 1.9:
            continue                   # a custom key seen on one remote out of many: noise
        if fam and k in CORE_KEYS and cmd[0] == "P" and family_of(cmd) != fam:
            pair = chosen.get(CORE_PAIR.get(k, ""))
            if pair and pair[0][0] == "P" and family_of(pair[0]) == fam:
                if stats is not None:
                    stats["core key on another address dropped"] += 1
                continue               # its pair is on the set's own address: this one belongs to another device
        buttons.append([k, label, cmd])
        weights.append(w)
    buttons, weights = _resolve_shared(buttons, weights)
    present = {b[0] for b in buttons if b[0]}
    # custom keys: drop those naming a key that is already there, then one label per code (best supported)
    best_custom = {}
    for i, b in enumerate(buttons):
        if b[0]:
            continue
        if keys.map_name(b[1], "", "") in present:
            continue
        sig = cmd_sig(b[2])
        cur = best_custom.get(sig)
        if cur is None or (weights[i], -len(b[1]), b[1]) > (weights[cur], -len(buttons[cur][1]), buttons[cur][1]):
            best_custom[sig] = i
    keep_custom = sorted(best_custom.values(), key=lambda i: (-weights[i], buttons[i][1]))[:40]
    keep = set(keep_custom) | {i for i, b in enumerate(buttons) if b[0]}
    buttons = [b for i, b in enumerate(buttons) if i in keep]
    # one protocol variant per family (NEC1 vs NEC2...) inside a code set: weighted majority
    variants = collections.defaultdict(collections.Counter)
    for slot, votes in cluster.slots.items():
        for cmd, w, _, _, _ in votes:
            if cmd[0] == "P":
                variants[family_of(cmd)][cmd[1]] += w
    for b in buttons:
        if b[2][0] == "P":
            fam = family_of(b[2])
            best = sorted(variants[fam].items(), key=lambda x: (-x[1], x[0]))[0][0]
            if best != b[2][1] and not b[2][1].endswith("f16") and not best.endswith("f16"):
                b[2] = ["P", best, b[2][2]]
    # drop custom keys duplicating another key's code; unique labels
    canon = [b[2] for b in buttons if b[0]]
    seen, out = set(), []
    for b in buttons:
        if not b[0] and any(same_command(b[2], c) for c in canon):
            continue
        lk = (b[0], b[1].lower()) if not b[0] else (b[0], "")
        if lk in seen:
            continue
        seen.add(lk)
        out.append(b)
    return out


# Core layout used to decide whether two remotes of one brand are the same layout (app-key gate).
LAYOUT_KEYS = ("VOL_UP", "VOL_DOWN", "MUTE", "CH_UP", "CH_DOWN", "OK", "MENU")


def layout_of(buttons):
    return {b[0]: cmd_sig(b[2]) for b in buttons if b[0] in LAYOUT_KEYS}


def same_layout(a, b):
    """At least 2 agreeing core codes and more agreements than disagreements (None: cannot be judged)."""
    if len(b) < 2:
        return None
    agree = sum(1 for k in a if k in b and a[k] == b[k])
    disagree = sum(1 for k in a if k in b and a[k] != b[k])
    return agree >= 2 and agree > disagree


def _confirmed(app_keys, bid, b):
    """True if a protocol button carries the app-key table's code for its key (the brand's own rows, or the
    platform owner's on a shared platform family)."""
    if not b[0] or b[2][0] != "P":
        return False
    fam, sig = family_of(b[2]), cmd_sig(b[2])
    for owner in (bid, PLATFORM_OWNER.get(fam)):
        for tkey, row in (app_keys.get((owner, fam)) or {}).items():
            if TSV_KEYS[tkey] == b[0] and cmd_sig(row[0]) == sig:
                return True
    return False


def add_app_keys(cat, bid, buttons, app_keys, stats, carriers=None):
    """Adds cross-checked table keys (app keys, HDMI, discrete power...) a code set lacks.

    Families: the code set's dominant family, plus a family in which the set natively carries at least two
    of the table's codes (Sony15 D=196 app keys on a Sony12 Bravia set). A stray command of another family
    does not import its app keys.
    Gate (with `carriers` = {(brand, key, code): [core layouts of records that carry the key natively]}):
    a key is added if a record of the brand carries it and the code set has that record's core layout. A
    top-confidence key that no bundled record carries (two independent sources) is added only next to
    another of the brand's table-confirmed app keys in the same family, native or added through the carrier
    gate: Samsung YouTube 250 only beside Netflix 243 / Prime 244. A code the brand used for something else on
    older remotes (ERA_SCOPED) needs such a key in the code set's own records. Without a carrier, a box gets
    no TV input or discrete power key.
    """
    if cat not in ("tv", "box"):
        return buttons
    fams = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P")
    present = {b[0] for b in buttons if b[0] and b[2][0] == "P"}
    labels = {b[1].lower() for b in buttons if not b[0]}
    total = sum(fams.values())
    mine = layout_of(buttons)
    native_anchored = {family_of(b[2]) for b in buttons if b[0].startswith("APP_") and _confirmed(app_keys, bid, b)}
    eligible = [f for f, n in fams.items() if n * 2 > total and n >= 3]
    for f in sorted(fams):
        if f not in eligible and sum(1 for b in buttons if b[2][0] == "P" and family_of(b[2]) == f
                                     and _confirmed(app_keys, bid, b)) >= 2:
            eligible.append(f)
            stats["app-key family eligible (not dominant; two native table codes)"] += 1

    def add(k, label, cmd, tkey, grade):
        # a raw capture of the same key gives way to the cross-checked code of the set's own family
        raw = [b for b in buttons if k and b[0] == k and b[2][0] == "R"]
        for b in raw:
            buttons.remove(b)
        buttons.append([k, keys.label_for(k) if k else label, cmd])
        present.add(k)
        if not k:
            labels.add(label.lower())
        stats[f"app key {'replaced raw' if raw else 'added'} ({tkey})"] += 1
        stats[f"app keys added (grade {grade})"] += 1

    def wanted(k, label, cmd):
        if (k and k in present) or (not k and label.lower() in labels):
            return False
        if any(same_command(cmd, b[2]) for b in buttons):
            stats["app key not added (code already used in the set)"] += 1
            return False              # that code already means something else here
        return True

    pending = []
    for fam in eligible:
        rows = app_keys.get((bid, fam))
        if not rows:
            continue
        proto = next(b[2][1] for b in buttons if b[2][0] == "P" and family_of(b[2]) == fam)
        era = ERA_SCOPED.get((bid, fam), ())
        for tkey in sorted(rows):
            cmd, label, conf, grade = rows[tkey]
            k = TSV_KEYS[tkey]
            cmd = ["P", proto, dict(cmd[2])] if not proto.endswith("f16") else cmd
            if not wanted(k, label, cmd):
                continue
            if carriers is not None:
                lays = carriers.get((bid, k or "c:" + label.lower(), cmd_sig(cmd)), [])
                verdicts = [same_layout(mine, lay) for lay in lays]
                # a matching carrier, or only carriers too small to judge
                if lays and not (any(v for v in verdicts) or all(v is None for v in verdicts)):
                    stats["app key not added (different core layout)"] += 1
                    continue
                if not lays and conf < 3:
                    stats["app key not added (no record of the brand carries it)"] += 1
                    continue
                if not lays and cat == "box" and (k.startswith("INPUT_") or k in ("POWER_ON", "POWER_OFF")):
                    stats["app key not added (TV input / discrete power on a box; no carrier)"] += 1
                    continue
                if not lays or cmd[2].get("F") in era:
                    pending.append((fam, tkey, k, label, cmd, grade, cmd[2].get("F") in era))
                    continue
            add(k, label, cmd, tkey, grade)
    if pending:
        anchored = {family_of(b[2]) for b in buttons if b[0].startswith("APP_") and _confirmed(app_keys, bid, b)}
        for fam, tkey, k, label, cmd, grade, era_code in pending:
            if fam not in (native_anchored if era_code else anchored):
                stats["app key not added (" + ("older remotes use the code for another key; no native"
                                               if era_code else "no record of the brand carries it; no")
                      + " table-confirmed app key beside it)"] += 1
                continue
            if wanted(k, label, cmd):
                add(k, label, cmd, tkey, grade)
                stats["app keys added beside a table-confirmed app key"] += 1
    return buttons


# Keys that really share one code on simple remotes (arrows doubling as volume / channel, one
# play-pause key, OK doubling as menu, one speed key).
LEGIT_SHARED_GROUPS = [{"LEFT", "VOL_DOWN"}, {"RIGHT", "VOL_UP"}, {"UP", "CH_UP"}, {"DOWN", "CH_DOWN"},
                       {"PLAY", "PAUSE", "PLAY_PAUSE"}, {"FAN_SPEED", "FAN_SPEED_UP", "FAN_SPEED_DOWN"}]


# Standard RC5 TV command numbers (Philips system 0): the signature used to detect bit-reversed sets.
RC5_STD = {"DIGIT_0": 0, **{f"DIGIT_{i}": i for i in range(1, 10)}, "MUTE": 13, "VOL_UP": 16,
           "VOL_DOWN": 17, "CH_UP": 32, "CH_DOWN": 33}


def _rev(v, bits):
    return int(format(v, f"0{bits}b")[::-1], 2)


def _rc5_counts(buttons):
    rc5 = [b for b in buttons if b[2][0] == "P" and b[2][1] == "RC5" and b[2][2].get("F", 64) < 64]
    lit = sum(1 for b in rc5 if RC5_STD.get(b[0], -1) == b[2][2]["F"])
    rev = sum(1 for b in rc5 if RC5_STD.get(b[0], -1) == _rev(b[2][2]["F"], 6))
    vol_rev = any(b[0] in ("VOL_UP", "VOL_DOWN") and RC5_STD[b[0]] == _rev(b[2][2]["F"], 6) for b in rc5)
    power12 = any(b[0] == "POWER" and b[2][2]["F"] == 12 for b in rc5)
    return rc5, lit, rev, vol_rev, power12


def fix_irext_rc5(buttons):
    """IRext generates some RC5 remotes with each field sent LSB-first (all nine IRext Philips TV sets:
    volume up = 2 instead of 16). The bit-reversed reading must beat the literal one and match 5+ standard
    RC5 TV codes, or POWER (12, its own reversal) plus a volume code; then every RC5 command of the remote
    is corrected (D: 5 bits, F: 6 bits). Returns True when the remote was corrected."""
    rc5, lit, rev, vol_rev, power12 = _rc5_counts(buttons)
    if len(rc5) < 4 or rev <= lit or not (rev >= 5 or (power12 and vol_rev)):
        return False
    for b in rc5:
        p = dict(b[2][2])
        p["F"] = _rev(p["F"], 6)
        p["D"] = _rev(p.get("D", 0), 5)
        b[2] = ["P", "RC5", dict(sorted(p.items()))]
    return True


def rc5_unclassified(buttons):
    """An IRext RC5 remote that fits neither reading (fewer than 3 standard RC5 TV codes either way)."""
    rc5, lit, rev, _, _ = _rc5_counts(buttons)
    return len(rc5) >= 4 and lit < 3


# Function width (bits of F) per protocol: an all-ones F is IRext's placeholder (RC5 F=63, Sony F=127, ...).
FUNC_BITS = {"RC5": 6, "RC6": 8, "Sony12": 7, "Sony15": 7, "Sony20": 7, "JVC": 8, "Sharp": 8, "Panasonic": 8,
             "Proton": 8, "Aiwa": 8, "Mitsubishi": 8, "RECS80": 6, "Denon": 8, "RCA-38": 8, "Konka": 8,
             "Emerson": 6, "Velleman": 6, "Akai": 7, "Pioneer": 8}


def _allones(c):
    w = FUNC_BITS.get(c[1])
    return bool(w) and c[2].get("F") == (1 << w) - 1


def fix_irext_reversed(buttons, ref):
    """IRext stores some remotes of other protocols with F bit-reversed too (TCL's RCA-38 sets: POWER 84 is 42
    reversed). `ref` is the {key: F} layout of the non-IRext records on the remote's address. If the reversed
    reading matches 5+ keys and at least 3x the literal one, F of every command on that address is reversed.
    Returns True when the remote was corrected."""
    fams = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P")
    if not fams or not ref:
        return False
    fam = fams.most_common(1)[0][0]
    cmds = [b for b in buttons if b[2][0] == "P" and family_of(b[2]) == fam]
    w = FUNC_BITS.get(cmds[0][2][1])
    if not w or cmds[0][2][1] == "RC5":
        return False
    cmds = [b for b in cmds if b[2][2].get("F", 1 << w) < (1 << w)]
    lit = sum(1 for b in cmds if b[0] and ref.get(b[0]) == b[2][2]["F"])
    rev = sum(1 for b in cmds if b[0] and ref.get(b[0]) == _rev(b[2][2]["F"], w))
    if rev < 5 or rev < 3 * max(1, lit):
        return False
    for b in cmds:
        p = dict(b[2][2])
        p["F"] = _rev(p["F"], w)
        b[2] = ["P", b[2][1], dict(sorted(p.items()))]
    return True


# Roku remotes (NEC 234/194 players, 234/199 Roku TV): the repeat frame is the press with F's top bit set, so
# F >= 128 in a capture is a held key: fold it back. The `Roku` protocol id renders the same press as NEC1.
ROKU_ADDR = {(234, 194), (234, 199)}


def fold_roku(buttons):
    n = 0
    for b in buttons:
        c = b[2]
        if c[0] == "P" and c[1] in ("NEC1", "NEC2", "Roku") and (c[2].get("D"), c[2].get("S")) in ROKU_ADDR:
            p = dict(c[2])
            folded = p.get("F", 0) >= 128
            if folded:
                p["F"] -= 128
            if folded or c[1] == "Roku":
                b[2] = ["P", "NEC1" if c[1] == "Roku" else c[1], dict(sorted(p.items()))]
                n += folded
    return n


def drop_irext_fillers(buttons):
    """IRext fills keys a remote lacks with placeholder codes. Verified shape (REPORT notes): an all-zero
    payload (address 0/0, function 0) or function 255. Unrecognised raw codes shared by several keys are
    fillers too unless the keys form a known shared group."""
    def zero_addr(c):
        return c[2].get("D", 0) == 0 and c[2].get("S", 0) == 0

    fams = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P")
    real = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P" and not zero_addr(b[2]))
    # the remote's own family: placeholder codes can outnumber it (e.g. a Xiaomi remote padded with
    # thirteen address-0 codes), so a non-zero address family with 3+ codes wins
    if real and real.most_common(1)[0][1] >= 3:
        dom = real.most_common(1)[0][0]
    else:
        dom = fams.most_common(1)[0][0] if fams else None

    def filler(c):
        p = c[2]
        if p.get("F") == 255:
            return True
        if zero_addr(c) and family_of(c) != dom:
            return p.get("F", 0) == 0
        return False
    out = [b for b in buttons if not (b[2][0] == "P" and filler(b[2]))]
    # all-ones F (RC5 63, Sony 127...) off the remote's own address, or under several keys of the remote
    ones = collections.Counter(cmd_sig(b[2]) for b in out if b[2][0] == "P" and _allones(b[2]))
    out = [b for b in out if not (b[2][0] == "P" and _allones(b[2])
                                  and (family_of(b[2]) != dom or ones[cmd_sig(b[2])] > 1))]
    groups = collections.defaultdict(list)
    for b in out:
        if b[2][0] == "R":
            groups[json.dumps(b[2])].append(b)
    bad = set()
    for g in groups.values():
        if len(g) > 1:
            ks = {b[0] for b in g}
            if not ("" not in ks and any(ks <= grp for grp in LEGIT_SHARED_GROUPS)):
                bad.update(id(b) for b in g)
    out = [b for b in out if id(b) not in bad]
    # IRext fills a missing OK slot with the menu code (Funai NEC1 132/224: real OK 119, IRext OK = MENU
    # 112). MENU keeps the code, so dropping OK loses nothing and avoids a wrong OK button.
    menu = [b for b in out if b[0] == "MENU"]
    if menu:
        out = [b for b in out if not (b[0] == "OK" and same_command(b[2], menu[0][2]))]
    return out


def diversify(sets):
    """Pairing-test order: the best set first, then sets whose power code has not been tried yet
    (each by score), then sets without a power key, then alternatives repeating a tried power code."""
    def power(s):
        for k, _, c in s["buttons"]:
            if k == "POWER":
                return cmd_sig(c)
        return None
    seen, novel, nopower, repeats = set(), [], [], []
    for s in sets:                       # already sorted by score
        p = power(s)
        if p is None:
            nopower.append(s)
        elif p in seen:
            repeats.append(s)
        else:
            seen.add(p)
            novel.append(s)
    return novel + nopower + repeats


def order_buttons(buttons):
    return sorted(buttons, key=lambda b: keys.sort_key(b[0], b[1]))


def dominant_family(buttons):
    c = collections.Counter(family_of(b[2]) for b in buttons if b[2][0] == "P")
    return c.most_common(1)[0][0] if c else None


ROKU_TV = "NEC|D=234,S=199"
ROKU_PLAYER = "NEC|D=234,S=194"


def repair(recs, stats):
    """One pass of source repairs before clustering (docs/review/tv-data-audit.md), in a fixed order: Roku
    repeat frames, IRext bit order (RC5, then other protocols against the non-IRext layout of the address),
    IRext placeholders, IRext "back", discrete power on the toggle code; then category fixes."""
    for r in recs:
        stats["Roku repeat-frame codes folded"] += fold_roku(r["buttons"])
    lay = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))      # (cat, fam) -> key -> F
    names = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))    # (cat, fam) -> F -> key
    power = collections.defaultdict(collections.Counter)                                     # (cat, fam) -> POWER F
    for r in recs:
        for k, _, c, _ in r["buttons"]:
            if not k or c[0] != "P":
                continue
            f = family_of(c)
            if k == "POWER":
                power[(r["cat"], f)][c[2].get("F")] += 1 if r["src"] == "irext" else 3
            if r["src"] != "irext":
                lay[(r["cat"], f)][k][c[2].get("F")] += 1
                names[(r["cat"], f)][c[2].get("F")][k] += 1
    for r in recs:
        if r["src"] != "irext":
            continue
        stats["IRext RC5 remotes bit-order corrected"] += fix_irext_rc5(r["buttons"])
        fam = dominant_family(r["buttons"])
        ref = {k: cnt.most_common(1)[0][0] for k, cnt in lay.get((r["cat"], fam), {}).items()} if fam else {}
        stats["IRext remotes F bit-order corrected (other protocols)"] += fix_irext_reversed(r["buttons"], ref)
        before = len(r["buttons"])
        r["buttons"] = drop_irext_fillers(r["buttons"])
        stats["IRext placeholder commands dropped"] += before - len(r["buttons"])
        r["rc5_unclassified"] = rc5_unclassified(r["buttons"])
        # IRext "back" usually carries PRE-CH or EXIT: follow what the non-IRext records of the address say
        present = {b[0] for b in r["buttons"] if b[0]}
        for b in list(r["buttons"]):
            if b[0] != "BACK" or b[2][0] != "P":
                continue
            nm = names.get((r["cat"], family_of(b[2])), {}).get(b[2][2].get("F"))
            if not nm:
                continue
            top, cnt = nm.most_common(1)[0]
            if top == "BACK" or cnt <= nm.get("BACK", 0):
                continue
            if top in ("CH_PREV", "EXIT") and top not in present:
                b[0], b[1] = top, keys.label_for(top)
                stats[f"IRext back renamed {top}"] += 1
            elif top in ("CH_PREV", "EXIT") or top.startswith("DIGIT_"):
                r["buttons"].remove(b)
                stats["IRext back dropped"] += 1
    # a discrete on/off key on the address's toggle code, in a remote without POWER, is the POWER key
    for r in recs:
        if any(b[0] == "POWER" for b in r["buttons"]):
            continue
        for b in r["buttons"]:
            if b[0] in ("POWER_ON", "POWER_OFF") and b[2][0] == "P":
                fp = power.get((r["cat"], family_of(b[2])))
                if fp and fp.most_common(1)[0][0] == b[2][2].get("F"):
                    b[0], b[1] = "POWER", keys.label_for("POWER")
                    stats["discrete power on the toggle code renamed POWER"] += 1
                    break
    # categories: Roku player remotes are boxes; every Roku TV remote (NEC 234/199) is also a Roku TV set
    for r in recs:
        r["fam"] = dominant_family(r["buttons"])
    own_tv = collections.Counter()
    own_box = collections.Counter()
    tv_layout = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))
    for r in recs:
        if r["src"] != "irext" and r["cat"] == "tv" and r["fam"]:
            for b in r["buttons"]:
                if b[0] and b[2][0] == "P" and family_of(b[2]) == r["fam"]:
                    tv_layout[(r["bid"], r["fam"])][b[0]][b[2][2].get("F")] += 1
    for r in recs:
        if r["src"] != "irext" and r["fam"]:
            if r["cat"] == "tv":
                own_tv[(r["bid"], r["fam"])] += 1
            elif r["cat"] == "box":
                own_box[(r["bid"], r["fam"])] += 1
    copies = []
    for r in recs:
        if r["cat"] == "tv" and r["fam"] == ROKU_PLAYER:
            r["cat"], r["sub"] = "box", "Streamer"
            stats["Roku player remote moved to box"] += 1
        elif (r["cat"] == "box" and r["fam"] and r["src"] != "irext" and len(r["buttons"]) >= 20
              and own_tv[(r["bid"], r["fam"])] >= 2 and own_box[(r["bid"], r["fam"])] == 1):
            tvl = tv_layout.get((r["bid"], r["fam"]), {})
            shared = [b for b in r["buttons"] if b[0] in tvl and b[2][0] == "P" and family_of(b[2]) == r["fam"]]
            agree = sum(1 for b in shared if tvl[b[0]].most_common(1)[0][0] == b[2][2].get("F"))
            if len(shared) >= 10 and agree >= 0.6 * len(shared):
                r["cat"], r["sub"] = "tv", "TV"      # a "player" file that is the brand's TV remote
                stats["box record with the brand's TV layout moved to tv"] += 1
        if r["fam"] == ROKU_TV and any(b[0] == "POWER" for b in r["buttons"]) and not (r["cat"] == "tv" and r["bid"] == "roku"):
            c = dict(r, cat="tv", sub="TV", bid="roku", brand="Roku", file="roku-tv/" + r["file"],
                     buttons=[list(b) for b in r["buttons"]])
            copies.append(c)
    recs.extend(copies)
    stats["Roku TV remotes copied to tv/roku"] += len(copies)
    return recs


TIER_RANK = {"A": 0, "B": 1, "C": 2}
PRUNE_CORE = ("POWER", "VOL_UP", "VOL_DOWN", "MUTE", "CH_UP", "CH_DOWN")


def rank_category(cat, brand_sets, recs, stats):
    """Orders each brand's code sets for the pairing test and prunes copies of other brands' sets.

    Tier A: the brand has a non-IRext record on the set's address, or 3+ IRext records. Tier C: an IRext-only
    set (at most 2 members) on an address another brand owns with 3x the votes. Tier B: the rest. Within A the
    brand's major addresses (at least half the votes of its top one) come first. Sets pushed to the end of
    their tier: IRext-only sets whose POWER is another key of the brand's reference set on that address, IRext
    RC5 remotes that fit no reading (TV), raw-only sets. diversify() then runs within A+B and within C. A tier-C
    set whose POWER/VOL/MUTE/CH codes equal a set of the address's owner is pruned (it is reachable there)."""
    fb = collections.defaultdict(collections.Counter)
    own = collections.defaultdict(set)
    irx = collections.defaultdict(collections.Counter)
    for r in recs:
        if r["cat"] != cat or not r["fam"]:
            continue
        fb[r["fam"]][r["bid"]] += 1 if r["src"] == "irext" else 2
        if r["src"] == "irext":
            irx[r["bid"]][r["fam"]] += 1
        else:
            own[r["bid"]].add(r["fam"])
    owner = {f: bc.most_common(1)[0] for f, bc in fb.items()}

    def core(s):
        return tuple(cmd_sig(b[2]) for k in PRUNE_CORE for b in s["buttons"] if b[0] == k)

    cores = {bid: {core(s) for s in sets} for bid, sets in brand_sets.items()}
    out = {}
    for bid, sets in brand_sets.items():
        ref_keys = {}
        for s in sets:                                  # sets arrive best score first
            f = dominant_family(s["buttons"])
            if f and f not in ref_keys and any(x != "irext" for x in s["sources"]):
                ref_keys[f] = {cmd_sig(b[2]): b[0] for b in s["buttons"] if b[0] and b[2][0] == "P"}
        wmax = max([fb[dominant_family(s["buttons"])][bid] for s in sets if dominant_family(s["buttons"])] or [0])
        keyed = []
        for i, s in enumerate(sets):
            f = dominant_family(s["buttons"])
            ow, ov = owner.get(f, (None, 0)) if f else (None, 0)
            mine = fb[f][bid] if f else 0
            irext_only = s["sources"] == ["irext"]
            if f and (f in own[bid] or irx[bid][f] >= 3):
                tier = "A"
            elif f and irext_only and s["members"] <= 2 and ow != bid and ov >= 3 * max(1, mine):
                tier = "C"
            else:
                tier = "B"
            demote = False
            if irext_only and f in ref_keys:
                pw = [b for b in s["buttons"] if b[0] == "POWER" and b[2][0] == "P"]
                k = ref_keys[f].get(cmd_sig(pw[0][2])) if pw else None
                if k is not None and k not in ("POWER", "POWER_ON", "POWER_OFF", "SLEEP"):
                    demote = True
                    stats[f"{cat}: sets demoted (POWER is another key of the brand's layout)"] += 1
            if cat == "tv" and s.pop("rc5_unclassified", False) and irext_only:
                demote = True
                stats[f"{cat}: sets demoted (IRext RC5 fits no reading)"] += 1
            s.pop("rc5_unclassified", None)
            raw_only = f is None
            major = 0 if (tier == "A" and f and wmax and fb[f][bid] * 2 >= wmax) else (1 if tier == "A" else 0)
            if tier == "C" and len(core(s)) >= 3 and core(s) in cores.get(ow, set()):
                stats[f"{cat}: tier-C sets pruned (copy of the owner brand's set)"] += 1
                continue
            s["tier"] = tier
            keyed.append(((TIER_RANK[tier] if tier != "C" else 2, raw_only, demote, major, i), s))
        keyed.sort(key=lambda x: x[0])
        ab = [s for kk, s in keyed if s["tier"] != "C"]
        c = [s for kk, s in keyed if s["tier"] == "C"]
        out[bid] = diversify(ab) + diversify(c)
        for s in out[bid]:
            stats[f"{cat}: tier {s['tier']} sets"] += 1
    weights = {bid: {f: bc[bid] for f, bc in fb.items() if bc.get(bid)} for bid in brand_sets}
    return out, weights


def run():
    recs = read_json(os.path.join(WORK, "normalized.json.gz"))
    from . import recognize
    stats = collections.Counter()
    n_rec = recognize.apply(recs)
    stats["recognized raw commands"] = n_rec
    recs = repair(recs, stats)
    log(f"merge: {n_rec} raw commands replaced by recognized protocol commands; repairs: "
        + ", ".join(f"{k}={v}" for k, v in sorted(stats.items()) if k != "recognized raw commands"))
    app_keys = load_app_keys(stats)
    universal = load_universal()
    log(f"merge: {len(recs)} records, app-key families {len(app_keys)}, universal power codes "
        + ", ".join(f"{c}={len(v)}" for c, v in sorted(universal.items())))
    # records that carry a table key natively, with their core layout (app-key gate)
    carriers = collections.defaultdict(list)
    for r in recs:
        if r["cat"] not in ("tv", "box"):
            continue
        lay = layout_of(r["buttons"])
        for k, label, c, _ in r["buttons"]:
            carriers[(r["bid"], k or "c:" + label.lower(), cmd_sig(c))].append(lay)
    groups = collections.defaultdict(list)
    names = {}
    for r in recs:
        groups[(r["cat"], r["bid"])].append(r)
        names.setdefault(r["bid"], collections.Counter())[r["brand"]] += 1
    by_cat = collections.defaultdict(dict)
    for (cat, bid) in sorted(groups):
        rs = groups[(cat, bid)]
        rs.sort(key=lambda r: (-sum(1 for b in r["buttons"] if b[0]), SRC_PRIORITY.get(r["src"], 9), r["file"]))
        clusters = []
        for r in rs:
            best, best_score = None, None
            for c in clusters:
                sc = c.compatible(r)
                if sc is not None and (best is None or sc > best_score):
                    best, best_score = c, sc
            if best:
                best.add(r)
            else:
                clusters.append(Cluster(r))
        sets = []
        for c in clusters:
            buttons = finalize(c, stats)
            buttons = add_app_keys(cat, bid, buttons, app_keys, stats, carriers)
            canon = [b for b in buttons if b[0]]
            if len(buttons) < 2 or (not canon and len(buttons) < 4):
                stats["codesets dropped (too small)"] += 1
                continue
            srcs = sorted({m["src"] for m in c.members})
            models = collections.Counter()
            for m in c.members:
                for x in m["models"]:
                    models[x.strip()] += 1
            subs = collections.Counter(m["sub"] for m in c.members)
            sub = sorted(subs.items(), key=lambda x: (-x[1], x[0]))[0][0]
            uni = min((universal.get(cat, {}).get(cmd_sig(b[2]), 10 ** 6) for b in canon
                       if b[0] in ("POWER", "POWER_OFF", "POWER_ON")), default=10 ** 6)
            keyset = {b[0] for b in canon}
            score = (100 * len(srcs) + 30 * math.log2(1 + len(c.members)) + min(40, len(canon))
                     + (60 if "POWER" in keyset else 0) + (15 if {"VOL_UP", "VOL_DOWN"} <= keyset else 0)
                     + (40 + max(0, 30 - uni / 10) if uni < 10 ** 6 else 0)
                     + 4 * sum(1 for k in keyset if k.startswith("APP_")))
            sets.append({"sub": sub, "sources": srcs, "members": len(c.members), "score": round(score, 3),
                         "models": [m for m, _ in sorted(models.items(), key=lambda x: (-x[1], x[0]))][:12],
                         "buttons": order_buttons(buttons), "files": sorted(m["file"] for m in c.members)[:50],
                         "rc5_unclassified": all(m.get("rc5_unclassified") for m in c.members)})
        if not sets:
            continue
        sets.sort(key=lambda s: (-s["score"], -len(s["buttons"]), json.dumps(s["buttons"][:3])))
        # identical content (e.g. the same remote listed twice by a source): keep one, pool the hints
        uniq, by_content = [], {}
        for s in sets:
            ck = json.dumps(s["buttons"], sort_keys=True)
            if ck in by_content:
                keep = by_content[ck]
                keep["models"] = (keep["models"] + [m for m in s["models"] if m not in keep["models"]])[:12]
                keep["sources"] = sorted(set(keep["sources"]) | set(s["sources"]))
                keep["members"] += s["members"]
                keep["rc5_unclassified"] = keep["rc5_unclassified"] and s["rc5_unclassified"]
                stats["codesets folded (identical content)"] += 1
                continue
            by_content[ck] = s
            uniq.append(s)
        by_cat[cat][bid] = uniq
    out = collections.defaultdict(list)
    for cat in sorted(by_cat):
        ranked, fam_weights = rank_category(cat, by_cat[cat], recs, stats)
        for bid in sorted(ranked):
            sets = ranked[bid]
            if not sets:
                continue
            disp = sorted(names[bid].items(), key=lambda x: (-x[1], x[0]))[0][0]
            counters = collections.Counter()
            for s in sets:
                word = TITLE_WORD.get(cat, {}).get(s.pop("sub"), DEFAULT_WORD[cat])
                counters[word] += 1
                s["title"] = f"{disp} {word} {counters[word]}"
            out[cat].append({"id": bid, "name": disp, "popularity": brands.popularity(cat, disp), "codesets": sets,
                             "family_weights": fam_weights.get(bid, {})})
    for cat in out:
        out[cat].sort(key=lambda b: (-b["popularity"], b["name"].lower(), b["id"]))
    write_json_atomic(os.path.join(WORK, "merged.json.gz"), {"categories": out, "stats": dict(stats)}, compress=True)
    for cat in sorted(out):
        n_cs = sum(len(b["codesets"]) for b in out[cat])
        log(f"merge: {cat}: {len(out[cat])} brands, {n_cs} code sets")
    log("merge: " + ", ".join(f"{k}={v}" for k, v in sorted(stats.items()) if not k.startswith("app key added")))
