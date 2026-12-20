#!/usr/bin/env python3
"""Expand every IRext air-conditioner binary into a complete state table.

Usage:
  python3 -I tools/pipeline/ac-gen/gen_irext.py expand    # decode all binaries -> out/work/irext_expanded.json.gz
  python3 -I tools/pipeline/ac-gen/gen_irext.py emit      # write tools/pipeline/ac/extra/irext/*.json.gz
                                                          # (uses out/work/validation.json if present)

Inputs: .cache/irext_data/bins/... (AC binaries), .cache/irext_meta.json.gz (irext_meta.py).
"""
import collections
import glob
import gzip
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import irext_ac as ia  # noqa: E402
import irext_brands  # noqa: E402
import protorules  # noqa: E402

BIN_DIR = os.path.join(HERE, ".cache", "irext_data", "bins", "irext-binaries_20260929")
META = os.path.join(HERE, ".cache", "irext_meta.json.gz")
WORK = os.path.join(HERE, "out", "work")
EXPANDED = os.path.join(WORK, "irext_expanded.json.gz")
VALIDATION = os.path.join(WORK, "validation.json")
EXTRA_DIR = os.path.normpath(os.path.join(HERE, "..", "ac", "extra", "irext"))

MODE_ID = {ia.MODE_COOL: "cool", ia.MODE_HEAT: "heat", ia.MODE_AUTO: "auto",
           ia.MODE_FAN: "fan", ia.MODE_DRY: "dry"}
MODE_ORDER = ["cool", "heat", "dry", "fan", "auto"]  # AcMode display order
FAN_ID = {ia.WS_AUTO: "auto", ia.WS_LOW: "low", ia.WS_MEDIUM: "mid", ia.WS_HIGH: "high"}
FAN_ORDER = ["auto", "low", "mid", "high"]
SWING_ID = {0: "on", 1: "off"}  # internal swing index 0 = swinging, 1 = first fixed position
SWING_ORDER = ["off", "on"]
STATE_KEYS = (ia.FN_TEMP_UP, ia.FN_MODE, ia.FN_TEMP_DOWN, ia.FN_WIND_SPEED, ia.FN_POWER)

# Accepted index statuses (remote_index.status): only 1 (normal). Status 4 marks mostly broken
# entries (18 of the 25 binaries referenced only by status-4 rows have no default code, plus
# IRext's "sample" row and a binary with a garbled speed tag), 0 and 2 look withdrawn: brands
# from such rows are not used, and a binary without any status-1 row is excluded.
OK_STATUS = {1}

MAX_TOTAL_US = 1_900_000
MAX_ENTRIES = 1600
BURST_FLAG_US = 450_000
BURST_GAP_US = 5_000  # OFF gaps at least this long count as section gaps the sender may split at


def log(*a):
    print(*a, flush=True)


def write_atomic_gz(path, obj):
    tmp = path + ".tmp"
    with gzip.open(tmp, "wt", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))
    os.replace(tmp, path)


def write_atomic_json(path, obj):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=1)
        f.write("\n")
    os.replace(tmp, path)


# ----------------------------------------------------------------------------------- metadata
def load_meta():
    with gzip.open(META, "rt", encoding="utf-8") as f:
        m = json.load(f)
    brands = {int(k): v for k, v in m["brands"].items()}
    by_bin = collections.OrderedDict()
    for r in m["rows"]:
        by_bin.setdefault(r["remote_map"], []).append(r)
    return brands, by_bin


def table_brands(rows, brands):
    """Brands for one binary: [(display, aliases, priority, status)], best priority first."""
    accepted = [r for r in rows if r["status"] in OK_STATUS]
    use = accepted
    out = collections.OrderedDict()
    for r in sorted(use, key=lambda r: (r["priority"] if r["priority"] is not None else 999,
                                        r["id"])):
        b = brands.get(r["brand_id"], {"name": r["brand_name"], "name_en": "", "name_tw": ""})
        if b["name"] in irext_brands.SKIP or r["brand_name"] in irext_brands.SKIP:
            continue
        disp, aliases = irext_brands.english(b["name"], b.get("name_en"), b.get("name_tw"))
        if disp not in out:
            out[disp] = {"name": disp, "aliases": aliases, "priority": r["priority"],
                         "status": r["status"], "rows": [r["id"]]}
        else:
            out[disp]["rows"].append(r["id"])
    return list(out.values())


# ----------------------------------------------------------------------------------- expansion
def strict_temps(p, mode):
    """supported_temps() plus a stricter reading of the ban lists.

    The decoder subtracts 16 from every value of a "T&..." list. A few binaries list values
    below 16 (e.g. "T&0,1"), which the decoder turns into nothing banned; they are probably
    indexes (0 = 16 C). Treat them as such: excluding a temperature only narrows the range,
    allowing a wrong one would send a frame the remote never sends.
    """
    temps = p.supported_temps(mode)
    if temps is None:
        return None
    raw = p.n_mode[mode].get("temp_raw", [])
    extra = {v for v in raw if 0 <= v < 16}
    return [t for t in temps if t not in extra]


def frame_stats(t):
    total = sum(t)
    longest = cur = 0
    for i, v in enumerate(t):
        if i % 2 == 1 and v >= BURST_GAP_US:  # an OFF gap this long ends a burst
            longest = max(longest, cur)
            cur = 0
        else:
            cur += v
    longest = max(longest, cur)
    return total, longest


def frame_problems(t, frame_len, repeat):
    probs = []
    if not t:
        return ["empty frame"]
    if any(v == 0 for v in t):
        probs.append("zero duration")
    if any(0 < v < 80 for v in t):
        probs.append("pulse shorter than 80 us")
    if any(v > 20_000 for v in t[0::2]):
        probs.append("mark longer than 20 ms")
    if repeat > 1 and frame_len % 2 == 1:
        probs.append("odd-length frame repeated (second copy inverted)")
    total, _ = frame_stats(t)
    if total > MAX_TOTAL_US:
        probs.append("frame longer than 1.9 s")
    if len(t) > MAX_ENTRIES:
        probs.append("more than 1600 entries")
    return probs


def decoder_features(p):
    """Decoder code paths a binary exercises (for the report's coverage table)."""
    f = set()
    comps = []
    for name in ("power1", "temp1", "mode1", "speed1", "swing1"):
        v = getattr(p, name)
        if v:
            comps += [("1", c) for c in v if c is not None]
    for name in ("temp2", "mode2", "speed2", "swing2"):
        v = getattr(p, name)
        if v:
            comps += [("2", c) for c in v if c is not None]
    for name, ty in (("function1", "1"), ("function2", "2")):
        v = getattr(p, name)
        if v:
            comps += [(ty, c) for c in (v.values() if isinstance(v, dict) else v) if c is not None]
    for ty, c in comps:
        if ty == "2":
            f.add("type-2 bit segments")
            seg = getattr(c, "seg", [])
            for i in range(0, len(seg) - 2, 3):
                if seg[i] >> 3 != ((seg[i + 1] - 1) & 0xFF) >> 3:
                    f.add("type-2 segment across a byte boundary")
        else:
            f.add("type-1 byte segments")
    if ia.TEMP_DYNAMIC in (p.temp1_type, p.temp2_type):
        f.add("dynamic (additive) temperature")
    for cs in p.checksum:
        f.add("checksum type %d" % cs["type"])
    if p.bit_num:
        f.add("bits per byte (tag 48)")
    f.add("MSB first" if p.endian == 0 else "LSB first")
    if p.solo_codes:
        f.add("solo functions")
    if len(p.dc) > 1 or any(pos != -1 for pos, _ in p.dc):
        f.add("inter-section delay codes")
    if p.repeat_times > 1:
        f.add("frame repeats")
    if p.last_bit == 0:
        f.add("trailing stop mark")
    return sorted(f)


def expand_binary(p):
    """-> dict with axes and, per state, the code bytes under every candidate key."""
    modes = p.supported_modes()
    swing_pos = p.swing_positions()
    swings = [1, 0] if (0 in swing_pos and 1 in swing_pos) else [None]
    states = []
    for m in modes:
        temps = strict_temps(p, m)
        speeds = p.supported_speeds(m)
        for sp in (speeds if speeds is not None else [None]):
            for sw in swings:
                for t in (temps if temps is not None else [None]):
                    codes = {}
                    for k in STATE_KEYS:
                        c = p.code_for(ia.POWER_ON, m, t if t is not None else 0,
                                       sp if sp is not None else 0,
                                       sw if sw is not None else 0, k)
                        if c is not None:
                            codes[k] = c
                    states.append({"m": m, "t": t, "s": sp, "w": sw, "codes": codes})
    off = p.code_for(ia.POWER_OFF, ia.MODE_COOL, 0, 0, 0, ia.FN_POWER)
    return {"modes": modes, "swings": swings, "states": states, "off": off}


def expand_all():
    brands, by_bin = load_meta()
    out = {}
    for rmap, rows in by_bin.items():
        path = os.path.join(BIN_DIR, "irda_%s.bin" % rmap)
        rec = {"ref": rmap, "brands": table_brands(rows, brands),
               "statuses": sorted({r["status"] for r in rows})}
        try:
            with open(path, "rb") as f:
                b = f.read()
            p = ia.load(b)
            ex = expand_binary(p)
        except (ia.BinaryError, IndexError) as e:
            rec["error"] = "decoder: %s" % e
            out[rmap] = rec
            continue
        except FileNotFoundError:
            rec["error"] = "binary missing"
            out[rmap] = rec
            continue
        rec["proto"] = {
            "boot": p.boot_code, "zero": list(p.zero), "one": list(p.one),
            "dc": [[pos, ts] for pos, ts in p.dc], "endian": p.endian, "last_bit": p.last_bit,
            "repeat": p.repeat_times, "bit_num": p.bit_num, "default": p.default_code,
            "si": [p.si_type, p.si_count], "solo": p.solo_codes,
            "functions": {ia.FN_NAMES[k]: p.has_function(k) for k in range(1, 8)},
            "notes": p.notes,
            "checksum_pos": sorted({(c["pos"] >> 1) if "spec" in c else c["pos"]
                                    for c in p.checksum}),
            "features": decoder_features(p),
        }
        rec["modes"] = ex["modes"]
        rec["swings"] = ex["swings"]
        rec["off"] = ex["off"]
        rec["states"] = [{"m": s["m"], "t": s["t"], "s": s["s"], "w": s["w"],
                          "codes": {str(k): v for k, v in s["codes"].items()}}
                         for s in ex["states"]]
        out[rmap] = rec
    os.makedirs(WORK, exist_ok=True)
    write_atomic_gz(EXPANDED, out)
    n_err = sum(1 for r in out.values() if "error" in r)
    log("expanded %d binaries (%d decoder errors) -> %s" % (len(out), n_err, EXPANDED))
    return out


def load_expanded():
    with gzip.open(EXPANDED, "rt", encoding="utf-8") as f:
        return json.load(f)


def protocol_of(rec):
    """A light AcProtocol stand-in that can render timings from the recorded layout."""
    class P:
        pass
    q = P()
    pr = rec["proto"]
    q.boot_code = pr["boot"]
    q.zero = tuple(pr["zero"])
    q.one = tuple(pr["one"])
    q.dc = [(pos, ts) for pos, ts in pr["dc"]]
    q.endian = pr["endian"]
    q.last_bit = pr["last_bit"]
    q.repeat_times = pr["repeat"]
    q.bit_num = pr["bit_num"]
    q.bits_per_byte = lambda i, q=q: ia.AcProtocol.bits_per_byte(q, i)
    q.timings = lambda code, q=q: ia.AcProtocol.timings(q, code)
    return q


# ----------------------------------------------------------------------------------- key policy
KEY_PREF = ["3", "2", "4", "5", "1"]  # temp up, mode, temp down, wind speed, power


def family(rec):
    """Protocol family signature used to carry key evidence to unvalidated tables."""
    pr = rec["proto"]
    f = pr["functions"]
    fp = "".join("1" if f[k] else "0" for k in ("power", "mode", "temp_up", "temp_down", "wind_speed"))
    return (len(pr["default"]), pr["endian"], tuple(pr["default"][:2]), fp)


def key_policies(recs, validation):
    """-> {ref: (key, reason)}.

    A state frame is the frame the remote sends when one key is pressed in that state, and for
    about a fifth of the IRext binaries that frame depends on the key (button-code fields, power
    flags, toggles). Choice:
      1. the table matched captures: the key whose frames the captures contain most often;
      2. else, captures of other tables of the same protocol family overwhelmingly use the power
         key (power-on frames that carry the whole state, e.g. LG, Fujitsu): power key;
      3. else the temperature-up key (mode key where temperature is not selectable): an
         "adjust" frame that carries the whole state and never toggles power.
    """
    fam_votes = collections.defaultdict(collections.Counter)
    chosen = {}
    for ref, rec in recs.items():
        v = validation.get(ref)
        if "error" in rec or rec.get("off") is None or not v:
            continue
        if v.get("verdict") not in ("match", "partial"):
            continue
        ks = v.get("keys", {})
        if not ks:
            continue
        best = max(KEY_PREF, key=lambda k: (ks.get(k, 0), -KEY_PREF.index(k)))
        chosen[ref] = (best, "captures (%s)" % v.get("best"))
        fam_votes[family(rec)][best] += 1
    out = {}
    for ref, rec in recs.items():
        if "error" in rec or rec.get("off") is None:
            continue
        if ref in chosen:
            out[ref] = chosen[ref]
            continue
        votes = fam_votes.get(family(rec))
        if votes and votes["1"] > 0 and votes["1"] >= 2 * sum(n for k, n in votes.items() if k != "1"):
            out[ref] = ("1", "family evidence (power-key frames in captures)")
        else:
            out[ref] = ("3", "default (temperature key)")
    return out


def choose_key(state, mode_has_temp, key):
    codes = state["codes"]
    order = [key] + [k for k in KEY_PREF if k != key]
    if not mode_has_temp:
        order = [k for k in order if k not in ("3", "4")] + [k for k in order if k in ("3", "4")]
    for k in order:
        if k in codes:
            return k
    return None


# ----------------------------------------------------------------------------------- checks
def axis_positions(p):
    """Byte positions each state field may change (from the binary's segments)."""
    def pos_of(comps, step):
        out = set()
        if comps is None:
            return out
        for c in comps:
            i = 0
            while i + step - 1 < c.seg_len:
                if step == 2:
                    out.add(c.seg[i])
                else:
                    a, b = c.seg[i], c.seg[i + 1]
                    out.update(range(a >> 3, ((b - 1) & 0xFF) // 8 + 1))
                i += step
        return out
    cs = set()
    for c in p.checksum:
        if "spec" in c:
            cs.add(c["pos"] >> 1)
        else:
            cs.add(c["pos"])
    fn = pos_of(p.function1, 2) | pos_of(p.function2, 3)
    common = cs | fn
    return {
        1: pos_of(p.speed1, 2) | pos_of(p.speed2, 3) | common,
        2: pos_of(p.swing1, 2) | pos_of(p.swing2, 3) | common,
        3: pos_of(p.temp1, 2) | pos_of(p.temp2, 3) | common,
    }


def locality_violations(p, rows):
    """Pairs of states differing in one field whose codes differ outside that field's bytes."""
    allowed = axis_positions(p)
    idx = {(r[0], r[1], r[2], r[3]): r[4] for r in rows}
    bad = 0
    checked = 0
    for (m, s, w, t), code in idx.items():
        for axis, key in ((1, (m, None if s is None else s + 1, w, t)),
                          (2, (m, s, None if w is None else 1 - w, t)),
                          (3, (m, s, w, None if t is None else t + 1))):
            other = idx.get(key)
            if other is None:
                continue
            checked += 1
            diff = {i for i, (a, b) in enumerate(zip(code, other)) if a != b}
            if not diff <= allowed[axis]:
                bad += 1
    return bad, checked


def complement_pairs(default):
    """Aligned byte pairs (i, i+1) that are bitwise complements in the default code. Two or more
    of them mean a protocol with inverted byte pairs (Midea/Coolix, Mitsubishi Heavy, ...), which
    receivers check: a generated code that breaks one is an invalid frame."""
    out = []
    i = 0
    while i < len(default) - 1:
        if default[i] ^ default[i + 1] == 0xFF:
            out.append(i)
            i += 2
        else:
            i += 1
    return out if len(out) >= 2 else []


def breaks_pairs(code, pairs):
    return any(code[i] ^ code[i + 1] != 0xFF for i in pairs)


# ----------------------------------------------------------------------------------- table build
def build_table(rec, key="3", p=None):
    """-> (table, problems, stats). table is None when the binary cannot give a state table."""
    problems = []
    if "error" in rec:
        return None, [rec["error"]], {}
    if not rec["brands"]:
        return None, ["no index row with status 1 (only disabled/withdrawn rows)"], {}
    if rec["off"] is None:
        return None, ["no default code (the decoder produces no frame at all)"], {}
    q = protocol_of(rec)

    mode_temp = collections.defaultdict(bool)
    for s in rec["states"]:
        if s["t"] is not None:
            mode_temp[s["m"]] = True
    rows = []  # [mode, fan, swing, temp, code, key]
    for s in rec["states"]:
        k = choose_key(s, mode_temp[s["m"]], key)
        if k is not None:
            rows.append([s["m"], s["s"], s["w"], s["t"], tuple(s["codes"][k]), k])
    if not rows:
        return None, ["no state produces a frame"], {}
    pairs = complement_pairs(rec["proto"]["default"])
    comp_dropped = 0
    if pairs:
        good = [r for r in rows if not breaks_pairs(r[4], pairs)]
        comp_dropped = len(rows) - len(good)
        if comp_dropped * 2 > len(rows):
            return None, ["%d of %d state frames break the inverted byte pairs of the protocol "
                          "(IRext data bug)" % (comp_dropped, len(rows))], {}
        rows = good
    fam_name, rule, rule_name = protorules.established_rule(rec["proto"]["default"])
    rule_dropped = 0
    if rule is not None:
        if not rule(list(rec["off"])):
            return None, ["off frame violates the public %s rule of the %s family" % (
                rule_name, fam_name)], {}
        good = [r for r in rows if rule(list(r[4]))]
        rule_dropped = len(rows) - len(good)
        if rule_dropped * 10 > len(rows):
            return None, ["%d of %d state frames violate the public %s rule of the %s family "
                          "(IRext data bug)" % (rule_dropped, len(rows), rule_name, fam_name)], {}
        rows = good
        if not rows:
            return None, ["no state frame satisfies the protocol rule"], {}

    # Collapse axes that never change the frame within a mode, then values duplicating others.
    by_mode = collections.OrderedDict()
    for r in rows:
        by_mode.setdefault(r[0], []).append(r)
    collapsed = []
    kept_modes = []
    mode_frames = {}
    for m, rs in list(by_mode.items()):
        for axis in (1, 2, 3):
            vals = sorted({r[axis] for r in rs if r[axis] is not None})
            if len(vals) <= 1:
                continue
            groups = collections.defaultdict(dict)
            for r in rs:
                other = tuple(r[i] for i in (1, 2, 3) if i != axis)
                groups[other][r[axis]] = r[4]
            if not any(len(set(gr.values())) > 1 for gr in groups.values()):
                first = vals[0]
                if axis == 2 and 1 in vals:
                    first = 1  # swing has no effect: keep the "off" variant
                if axis == 3 and 8 in vals:
                    first = 8
                rs = [r for r in rs if r[axis] == first]
                for r in rs:
                    r[axis] = None
                collapsed.append("%s: %s has no effect" % (MODE_ID[m], ("", "fan", "swing", "temp")[axis]))
                continue
            order = vals
            if axis == 1:
                order = [v for v in (0, 1, 2, 3) if v in vals]
            elif axis == 2:
                order = [v for v in (1, 0) if v in vals]
            seen = {}
            drop = set()
            for v in order:
                sig = tuple(sorted((other, gr[v]) for other, gr in groups.items() if v in gr))
                sig = tuple(c for _, c in sig)
                if sig in seen:
                    drop.add(v)
                    collapsed.append("%s: %s %s duplicates %s" % (
                        MODE_ID[m], ("", "fan", "swing", "temp")[axis],
                        _axis_label(axis, v), _axis_label(axis, seen[sig])))
                else:
                    seen[sig] = v
            if drop:
                rs = [r for r in rs if r[axis] not in drop]
        fs = frozenset(r[4] for r in rs)
        dup = [mm for mm, f in mode_frames.items() if f == fs]
        if dup:
            collapsed.append("mode %s duplicates %s" % (MODE_ID[m], MODE_ID[dup[0]]))
            continue
        mode_frames[m] = fs
        kept_modes.append(m)
        by_mode[m] = rs
    rows = [r for m in kept_modes for r in by_mode[m]]

    codes_all = {r[4] for r in rows}
    off_code = tuple(rec["off"])
    degenerate = len(codes_all) < 3
    if degenerate:
        problems.append("degenerate: only %d distinct state frame(s) (key-code remote)" % len(codes_all))
    if off_code in codes_all:
        problems.append("power is a toggle: the off frame equals a state frame")

    frames = {}
    fstats = {}
    bad = collections.Counter()
    for c in codes_all | {off_code}:
        t, flen = q.timings(list(c))
        frames[c] = t
        for x in frame_problems(t, flen, q.repeat_times):
            bad[x] += 1
        fstats[c] = frame_stats(t)
    for x in bad:
        problems.append("frame: %s (%d frames)" % (x, bad[x]))
    if len({len(f) for c, f in frames.items() if c != off_code}) > 1:
        problems.append("unstable frame length across states")

    loc_bad = loc_checked = 0
    if p is not None:
        loc_bad, loc_checked = locality_violations(p, rows)
        if loc_bad:
            problems.append("locality: %d of %d one-field changes touch other bytes" % (loc_bad, loc_checked))
    power_frames = {tuple(st["codes"]["1"]) for st in rec["states"] if "1" in st["codes"]}
    off_is_power_frame = off_code in power_frames

    key_dependent = sum(1 for s in rec["states"] if len({tuple(v) for v in s["codes"].values()}) > 1)
    stats = {
        "states": len(rows), "distinct_frames": len(codes_all), "collapsed": collapsed,
        "keys_used": dict(collections.Counter(r[5] for r in rows)),
        "key_dependent_states": key_dependent, "key": key,
        "total_us_max": max(v[0] for v in fstats.values()),
        "burst_us_max": max(v[1] for v in fstats.values()),
        "entries_max": max(len(v) for v in frames.values()),
        "locality_checked": loc_checked, "complement_pairs": len(pairs),
        "complement_dropped": comp_dropped, "off_is_power_frame": off_is_power_frame,
        "rule": rule_name, "rule_dropped": rule_dropped,
    }
    table = {"rows": rows, "frames": frames, "off": off_code, "modes": kept_modes,
             "degenerate": degenerate}
    return table, problems, stats


def _axis_label(axis, v):
    if axis == 1:
        return FAN_ID.get(v, v)
    if axis == 2:
        return SWING_ID.get(v, v)
    return "%d C" % (16 + v)


def carrier_for(rec):
    d = rec["proto"]["default"]
    # Panasonic AC frames (02 20 E0 04 ...): the original remotes use ~36.7 kHz.
    if d[:4] == [0x02, 0x20, 0xE0, 0x04]:
        return 36700, "36.7 kHz (Panasonic AC protocol family, recognised by its 02 20 E0 04 header)"
    return 38000, "38 kHz assumed (IRext stores no carrier frequency)"


def manufacturer_fields(rec):
    brands = rec["brands"]
    aliases = []
    for b in brands:
        for a in b["aliases"]:
            if a not in aliases:
                aliases.append(a)
    return " / ".join(b["name"] for b in brands), aliases


def validation_text(v):
    if not v:
        return "not validated: no captured table with the same frame layout"
    if v.get("verdict") in ("match", "partial", "prefix-only"):
        return v["text"]
    return ("not validated: captures with the same timing family (best: SmartIR %s) carry "
            "different content (another protocol variant)" % v.get("best"))


def to_intermediate(rec, table, stats, validation, key_reason):
    rows = table["rows"]
    temps = sorted({r[3] for r in rows if r[3] is not None})
    fans_used = {r[1] for r in rows if r[1] is not None}
    swings_used = {r[2] for r in rows if r[2] is not None}
    carrier, carrier_note = carrier_for(rec)
    manufacturer, aliases = manufacturer_fields(rec)
    states = []
    for m, s, w, t, code, k in sorted(rows, key=lambda r: (
            MODE_ORDER.index(MODE_ID[r[0]]), -1 if r[1] is None else r[1],
            -1 if r[2] is None else (0 if r[2] == 1 else 1), -1 if r[3] is None else r[3])):
        states.append({"mode": MODE_ID[m], "fan": FAN_ID[s] if s is not None else "",
                       "swing": SWING_ID[w] if w is not None else "",
                       "temp": 16 + t if t is not None else None,
                       "frame": table["frames"][code]})
    v = validation or {}
    quality = {"match": 80, "partial": 72, "prefix-only": 50}.get(v.get("verdict"), 68)
    key_name = ia.FN_NAMES[int(stats["key"])].replace("_", " ")
    prios = [str(b["priority"]) for b in rec["brands"]]
    notes = ["IRext binary %s (index priority %s%s)." % (
        rec["ref"], ", ".join(prios[:5]), ", ..." if len(prios) > 5 else ""),
        "Carrier: %s." % carrier_note,
        "Decoded with an own Python port of the MIT IRext decoder. Each state is the frame the "
        "remote sends when the %s key is pressed in that state (%s)." % (key_name, key_reason)]
    if stats.get("collapsed"):
        notes.append("Collapsed: " + "; ".join(stats["collapsed"][:10]) + ".")
    return {
        "schema": "infra.ac.table/1",
        "source": "irext",
        "sourceRef": rec["ref"],
        "license": "MIT",
        "manufacturer": manufacturer,
        "aliases": aliases,
        "models": [],
        "kind": "table",
        "carrierHz": carrier,
        "temperatureUnit": "C",
        "minTemperature": 16 + temps[0] if temps else None,
        "maxTemperature": 16 + temps[-1] if temps else None,
        "temperatureStep": 1,
        "fans": [f for f in FAN_ORDER if any(FAN_ID[x] == f for x in fans_used)],
        "swings": [s for s in SWING_ORDER if any(SWING_ID[x] == s for x in swings_used)],
        "off": table["frames"][table["off"]],
        "states": states,
        "evidence": "decoded",
        "quality": quality,
        "validation": validation_text(v),
        "notes": " ".join(notes),
    }


BUTTON_KEYS = [  # (function, Keys id, label)
    (ia.FN_MODE, "", "Mode"),
    (ia.FN_TEMP_UP, "TEMP_UP", "Temp +"),
    (ia.FN_TEMP_DOWN, "TEMP_DOWN", "Temp -"),
    (ia.FN_WIND_SPEED, "FAN_SPEED", "Fan speed"),
    (ia.FN_WIND_SWING, "SWING", "Swing"),
    (ia.FN_WIND_FIX, "", "Air direction"),
]


def buttons_table(rec, p):
    """Key-code remotes (every key sends a fixed code): a "buttons" table of the key frames."""
    q = protocol_of(rec)
    modes = p.supported_modes() or [ia.MODE_COOL]
    m = ia.MODE_COOL if ia.MODE_COOL in modes else modes[0]

    def frame(power, fn):
        c = p.code_for(power, m, 8, 0, 0, fn)
        return None if c is None else tuple(c)
    on = frame(ia.POWER_ON, ia.FN_POWER)
    off = frame(ia.POWER_OFF, ia.FN_POWER)
    buttons = []
    seen = set()
    if on is not None and off is not None and on != off:
        buttons += [("POWER_ON", "Power on", on), ("POWER_OFF", "Power off", off)]
    elif off is not None:
        buttons.append(("POWER", "Power", off))
    seen.update(b[2] for b in buttons)
    for fn, key, label in BUTTON_KEYS:
        c = frame(ia.POWER_ON, fn)
        if c is None or c in seen:
            continue
        seen.add(c)
        buttons.append((key, label, c))
    if len(buttons) < 3:
        return None, ["degenerate: fewer than 3 distinct key frames"]
    problems = []
    out = []
    for key, label, c in buttons:
        t, flen = q.timings(list(c))
        pr = frame_problems(t, flen, q.repeat_times)
        problems += pr
        out.append({"key": key, "label": label, "frame": t})
    if problems:
        return None, ["frame: " + x for x in sorted(set(problems))]
    carrier, carrier_note = carrier_for(rec)
    manufacturer, aliases = manufacturer_fields(rec)
    return {
        "schema": "infra.ac.table/1", "source": "irext", "sourceRef": rec["ref"], "license": "MIT",
        "manufacturer": manufacturer, "aliases": aliases, "models": [], "kind": "buttons",
        "carrierHz": carrier, "buttons": out, "evidence": "decoded", "quality": 60,
        "validation": "key-code remote: no state table possible",
        "notes": "IRext binary %s: every key sends a fixed code (the frames do not carry the "
                 "temperature/mode state), so it is delivered as fixed buttons. Carrier: %s." % (
                     rec["ref"], carrier_note),
    }, []


def layout_key(rec):
    """Frame layout: code length, bit order, bits per byte, header and delay-code structure."""
    pr = rec["proto"]
    return (len(pr["default"]), pr["endian"], tuple(tuple(x) for x in pr["bit_num"]),
            tuple(int(round(b / 500.0)) for b in pr["boot"][:2]),
            tuple((pos, len(ts)) for pos, ts in pr["dc"]), pr["repeat"])


def toggle_family(rec):
    pr = rec["proto"]
    return (len(pr["default"]), pr["endian"], tuple(pr["default"][:2]))


def power_on_frame(rec, table):
    """Power-key frame of the default state (cool 24 C if present)."""
    q = protocol_of(rec)
    best = None
    for st in rec["states"]:
        if "1" not in st["codes"]:
            continue
        score = (st["m"] == ia.MODE_COOL, st["t"] == 8, st["s"] == 0, st["w"] in (1, None))
        if best is None or score > best[0]:
            best = (score, st["codes"]["1"])
    return None if best is None else q.timings(list(best[1]))[0]


def emit(only=None):
    recs = load_expanded()
    validation = {}
    if os.path.exists(VALIDATION):
        with open(VALIDATION, encoding="utf-8") as f:
            validation = json.load(f).get("tables", {})
    timing = {}
    tpath = os.path.join(WORK, "timingcheck.json")
    if os.path.exists(tpath):
        with open(tpath, encoding="utf-8") as f:
            timing = json.load(f).get("irext", {})
    policies = key_policies(recs, validation)
    # Layout families where captures show more sections after the decoded frame (the decoded
    # frame equals only the first part of what those remotes send).
    truncated_fams = {}
    complete_fams = {}
    for ref, rec in recs.items():
        v = validation.get(ref) or {}
        if "error" in rec:
            continue
        if v.get("verdict") == "prefix-only":
            truncated_fams.setdefault(layout_key(rec), v.get("best"))
        elif v.get("verdict") in ("match", "partial"):
            complete_fams.setdefault(layout_key(rec), v.get("best"))
    # Families whose power key is a confirmed toggle: a captured off frame equals the decoded
    # off frame although that off frame is also the power key's frame for an on state.
    toggle_fams = set()
    for ref, rec in recs.items():
        v = validation.get(ref) or {}
        if "error" in rec or rec.get("off") is None or v.get("off") is not True \
                or v.get("verdict") not in ("match", "partial"):
            continue
        pf = {tuple(st["codes"]["1"]) for st in rec["states"] if "1" in st["codes"]}
        if tuple(rec["off"]) in pf:
            toggle_fams.add(toggle_family(rec))
    os.makedirs(EXTRA_DIR, exist_ok=True)
    source = {
        "title": "IRext air conditioner binaries, decoded to state tables",
        "homepage": "https://github.com/irext/database",
        "license": "MIT",
        "licenseClass": "permissive",
        "notice": "IR code data and decoder from IRext (https://irext.net, "
                  "https://github.com/irext), MIT License, Copyright (c) 2017-2019 IRext.",
        "generatedWith": "Decoded at build time by tools/pipeline/ac-gen (own Python port of the "
                         "MIT IRext decoder, irext/core 471f968)",
        "evidence": "decoded",
        "quality": 68,
        "enabled": True,
    }
    write_atomic_json(os.path.join(EXTRA_DIR, "SOURCE.json"), source)
    summary = {"emitted": [], "buttons": [], "excluded": {}, "stats": {}}
    wanted = set()
    for ref, rec in recs.items():
        if only and ref not in only:
            continue
        key, reason = policies.get(ref, ("3", "default (temperature key)"))
        p = None
        if "error" not in rec:
            with open(os.path.join(BIN_DIR, "irda_%s.bin" % ref), "rb") as f:
                p = ia.load(f.read())
        table, problems, stats = build_table(rec, key, p)
        v = validation.get(ref)
        if key == "1" and any(x.startswith("power is a toggle") for x in problems):
            # the power key toggles: its frames cannot represent states
            key, reason = "3", "the power key toggles power, so the temperature key"
            table, problems, stats = build_table(rec, key, p)
        on_frame = None
        if table is not None and stats.get("off_is_power_frame") and not table["degenerate"]:
            if ((v or {}).get("off") is True and (v or {}).get("verdict") in ("match", "partial")) \
                or toggle_family(rec) in toggle_fams:
                # Power is a toggle key on this remote (confirmed by a captured off frame): the
                # off frame toggles. Offer the power-key frame of the default state as "on".
                on_frame = power_on_frame(rec, table)
                problems = [x for x in problems if not x.startswith("power is a toggle")]
                stats["power_toggle"] = True
            else:
                problems.append("no discrete off frame: it equals the power key's frame for an "
                                "on state (power toggle or missing off code), and no capture "
                                "confirms it")
        vv = v or {}
        if vv.get("verdict") in ("match", "partial") and vv.get("off_power") == "fail":
            problems.append("off frame contradicted by captures: it lacks the power-off bits of "
                            "SmartIR %s's off frame (an on frame in disguise)" % vv.get("best"))
        out = None
        if table is not None and table["degenerate"] and not [
                x for x in problems if not x.startswith("degenerate")]:
            out, bprobs = buttons_table(rec, p)
            if out is None:
                problems += bprobs
            else:
                summary["buttons"].append(ref)
                stats["kind"] = "buttons"
        elif table is not None and not problems:
            out = to_intermediate(rec, table, stats, v, reason)
            stats["kind"] = "table"
            lk = layout_key(rec)
            if vv.get("verdict") not in ("match", "partial") and lk in truncated_fams:
                stats["truncated"] = True
                if lk in complete_fams:
                    out["quality"] = min(out["quality"], 60)
                    out["notes"] += (
                        " Doubt: some captured remotes of this frame layout send further "
                        "sections after this frame (SmartIR %s), others end after it and match "
                        "decoded tables exactly (SmartIR %s); which kind this table is for is "
                        "unknown." % (truncated_fams[lk], complete_fams[lk]))
                else:
                    out["quality"] = 50
                    out["notes"] += (
                        " Doubt: captured remotes of this frame layout (SmartIR %s) send further "
                        "sections after this frame; the decoded frame may be incomplete."
                        % truncated_fams[lk])
            if vv.get("off_power") == "conflict":
                out["quality"] = min(out["quality"], 68)
            tc = timing.get(ref, {})
            if tc.get("status", "ok") != "ok":
                stats["timing"] = tc["status"]
                out["quality"] = min(out["quality"], 68)
                out["notes"] += (" Frame structure differs from the matched capture (SmartIR %s): "
                                 "%s (entries %d vs %d, gaps %s vs %s us)." % (
                                     tc["partner"], tc["status"], tc["entries"],
                                     tc["captured_entries"], tc["gaps"], tc.get("captured_gaps")))
            matched = set(vv.get("keys", {})) if vv.get("verdict") in ("match", "partial") else set()
            if matched and stats["key"] not in matched:
                out["validation"] += (" (captures equal the decoded %s-key frames; the table "
                                      "delivers %s-key frames, see notes)" % (
                                          "/".join(ia.FN_NAMES[int(k)] for k in sorted(matched)),
                                          ia.FN_NAMES[int(stats["key"])]))
            if on_frame is not None:
                out["on"] = on_frame
                out["quality"] = min(out["quality"], 60)
                out["notes"] += (" The power key toggles power on this remote: \"off\" and "
                                 "\"on\" are both the power-key frame (toggle).")
        if out is None:
            summary["excluded"][ref] = {"problems": problems,
                                        "brands": [b["name"] for b in rec.get("brands", [])]}
            continue
        name = "%s.json.gz" % ref
        write_atomic_gz(os.path.join(EXTRA_DIR, name), out)
        wanted.add(name)
        summary["emitted"].append(ref)
        stats["brands"] = [b["name"] for b in rec["brands"]]
        stats["key_reason"] = reason
        stats["verdict"] = (v or {}).get("verdict", "none")
        if out["kind"] == "table":
            stats["fans"] = out["fans"]
            stats["swings"] = out["swings"]
            stats["modes"] = [MODE_ID[m] for m in table["modes"]]
            stats["temp_range"] = [out["minTemperature"], out["maxTemperature"]]
            stats["carrier"] = out["carrierHz"]
        else:
            fr = [b["frame"] for b in out["buttons"]]
            stats["total_us_max"] = max(frame_stats(f)[0] for f in fr)
            stats["burst_us_max"] = max(frame_stats(f)[1] for f in fr)
            stats["states"] = len(fr)
            stats["carrier"] = out["carrierHz"]
        summary["stats"][ref] = stats
    if not only:
        for path in glob.glob(os.path.join(EXTRA_DIR, "*.json.gz")):
            if os.path.basename(path) not in wanted:
                os.remove(path)
    write_atomic_json(os.path.join(WORK, "irext_emit_summary.json"), summary)
    log("emitted %d files (%d state tables, %d button sets), excluded %d -> %s" % (
        len(summary["emitted"]), len(summary["emitted"]) - len(summary["buttons"]),
        len(summary["buttons"]), len(summary["excluded"]), EXTRA_DIR))
    return summary


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "all"
    if cmd in ("expand", "all"):
        expand_all()
    if cmd in ("emit", "all"):
        emit(set(sys.argv[2:]) or None)
