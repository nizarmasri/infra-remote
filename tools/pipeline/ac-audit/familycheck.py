"""Protocol-specific audit (check 2): decode every state of every table that a family decoder
claims and compare the decoded mode / temperature / fan / swing / power with the label.

python3 -I tools/pipeline/ac-audit/familycheck.py   -> work/family.json.gz

Family decoders live in fam_a.py and fam_b.py (interface documented there): FAMILIES, each with
.name, match(t) -> variant | None, decode(t, fid) -> dict | None.
"""
import gzip
import json
import os
import sys
import traceback
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import common  # noqa: E402
import load  # noqa: E402

FAN_RANK = {"quiet": 0.5, "low": 1, "mid": 2, "high": 3, "turbo": 4}


def families():
    out = []
    for modname in ("fam_a", "fam_b"):
        try:
            mod = __import__(modname)
        except Exception as e:  # a missing module only reduces coverage
            print("cannot import", modname, e)
            continue
        for f in getattr(mod, "FAMILIES", []):
            if getattr(f, "gated", True) is False:
                continue
            out.append((modname, f))
    return out


def f_to_c(f):
    return (f - 32) * 5.0 / 9.0


def temp_equal(label, fahrenheit_table, dec, unit):
    """Label (table unit) vs decoded temperature (protocol unit)."""
    if label is None or dec is None:
        return True
    if fahrenheit_table and unit == "C":
        return abs(f_to_c(label) - dec) <= 0.6
    if not fahrenheit_table and unit == "F":
        return abs(label - f_to_c(dec)) <= 0.6
    return abs(label - dec) < 0.01


def compare(t, fam, variant):
    row = t.row
    res = {"family": fam.name, "variant": variant, "states": len(t.states), "decoded": 0,
           "notfamily": 0, "badcheck": 0, "kind": Counter(), "agree": Counter(), "disagree": Counter(),
           "rows": [], "offsets": Counter(), "units": Counter()}
    decs = {}
    for s in t.states:
        try:
            d = fam.decode(t, s[4])
        except Exception as e:
            d = {"error": repr(e)}
        decs[s] = d
    # learn label -> decoded fan / swing majorities (fan and swing tokens differ by table)
    fan_votes = defaultdict(Counter)
    swing_votes = defaultdict(Counter)
    for s, d in decs.items():
        if not d or "error" in d or not d.get("ok") or d.get("kind") != "state":
            continue
        if s[1] and d.get("fan") is not None:
            fan_votes[s[1]][d["fan"]] += 1
        if s[2] and d.get("swing") is not None:
            swing_votes[s[2]][d["swing"]] += 1
    fan_map = {lab: v.most_common(1)[0][0] for lab, v in fan_votes.items()}
    swing_map = {lab: v.most_common(1)[0][0] for lab, v in swing_votes.items()}
    res["fan_map"] = fan_map
    res["swing_map"] = swing_map
    for s, d in decs.items():
        cell = t.label(s)
        if d is None:
            res["notfamily"] += 1
            res["rows"].append((cell, "not-a-family-frame", "", ""))
            continue
        if "error" in d:
            res["notfamily"] += 1
            res["rows"].append((cell, "decoder-error", d["error"][:80], ""))
            continue
        res["decoded"] += 1
        res["kind"][d.get("kind")] += 1
        raw = d.get("raw", "")
        if not d.get("ok"):
            res["badcheck"] += 1
            res["rows"].append((cell, "integrity", "checksum/inverse/copy check fails", raw))
        if d.get("kind") != "state":
            res["rows"].append((cell, "kind", "state cell holds a %s frame" % d.get("kind"), raw))
            res["disagree"]["kind"] += 1
            continue
        if d.get("power") is False:
            res["rows"].append((cell, "power", "state frame carries power OFF", raw))
            res["disagree"]["power"] += 1
        else:
            res["agree"]["power"] += 1
        if d.get("mode") is not None:
            if d["mode"] != s[0]:
                res["rows"].append((cell, "mode", "decodes mode %s" % d["mode"], raw))
                res["disagree"]["mode"] += 1
            else:
                res["agree"]["mode"] += 1
        if s[3] is not None and d.get("temp") is not None:
            res["units"][d.get("unit", "C")] += 1
            if temp_equal(s[3], row["fahrenheit"], d["temp"], d.get("unit", "C")):
                res["agree"]["temp"] += 1
            else:
                res["rows"].append((cell, "temp", "decodes %s %s" % (d["temp"], d.get("unit", "C")), raw))
                res["disagree"]["temp"] += 1
                if (row["fahrenheit"]) == (d.get("unit", "C") == "F"):
                    res["offsets"][round(d["temp"] - s[3], 1)] += 1
        if s[1] and d.get("fan") is not None:
            if d["fan"] == fan_map.get(s[1]):
                res["agree"]["fan"] += 1
            else:
                other = [lab for lab, v in fan_map.items() if v == d["fan"] and lab != s[1]]
                res["rows"].append((cell, "fan", "decodes fan %s%s (label %s usually decodes %s)" % (
                    d["fan"], (" = label '%s'" % other[0]) if other else "", s[1], fan_map.get(s[1])), raw))
                res["disagree"]["fan"] += 1
        if s[2] and d.get("swing") is not None:
            if d["swing"] == swing_map.get(s[2]):
                res["agree"]["swing"] += 1
            else:
                other = [lab for lab, v in swing_map.items() if v == d["swing"] and lab != s[2]]
                res["rows"].append((cell, "swing", "decodes swing %s%s (label %s usually decodes %s)" % (
                    d["swing"], (" = label '%s'" % other[0]) if other else "", s[2], swing_map.get(s[2])), raw))
                res["disagree"]["swing"] += 1
    # table-level label plausibility for fan: distinct codes, sensible order
    dup = defaultdict(list)
    for lab, v in fan_map.items():
        dup[v].append(lab)
    res["fan_same_code"] = [v for v in dup.values() if len(v) > 1]
    order = [f for f in row["fans"] if f in fan_map and f != "auto"]
    ranks = []
    for f in order:
        v = fan_map[f]
        r = FAN_RANK.get(v)
        if r is None and str(v).isdigit():
            r = int(v)
        ranks.append(r)
    res["fan_order_ok"] = all(a is None or b is None or a <= b for a, b in zip(ranks, ranks[1:]))
    if "auto" in fan_map and fan_map["auto"] not in ("auto", None):
        res["fan_auto_label"] = fan_map["auto"]
    # off frame and separate power-on frame
    try:
        d = fam.decode(t, t.off)
    except Exception as e:
        d = {"error": repr(e)}
    res["off"] = None if d is None else {k: d.get(k) for k in ("ok", "kind", "power", "mode", "temp", "fan", "raw", "note", "error")}
    if t.power_on >= 0:
        try:
            d = fam.decode(t, t.power_on)
        except Exception as e:
            d = {"error": repr(e)}
        res["power_on"] = None if d is None else {k: d.get(k) for k in ("ok", "kind", "power", "mode", "temp", "fan", "raw", "note", "error")}
    res["kind"] = dict(res["kind"])
    res["agree"] = dict(res["agree"])
    res["disagree"] = dict(res["disagree"])
    res["offsets"] = dict(res["offsets"])
    res["units"] = dict(res["units"])
    return res


def main():
    head, rows = load.codesets()
    prov, _ = load.provenance()
    fams = families()
    print("families:", ", ".join("%s.%s" % (m, f.name) for m, f in fams))
    out = {}
    claims = Counter()
    for row in rows:
        t = common.Table(row)
        hit = None
        for modname, f in fams:
            try:
                v = f.match(t)
            except Exception:
                v = None
                traceback.print_exc(limit=1)
            if v:
                if hit is None:
                    hit = (f, v)
                claims[t.hash] += 1
        if hit is None:
            continue
        f, v = hit
        r = compare(t, f, v)
        r["src"] = load.short_src(prov[t.hash])
        r["evidence"] = prov[t.hash]["evidence"]
        r["double_claim"] = claims[t.hash] > 1
        out[t.hash] = r
    with gzip.open(os.path.join(load.WORK, "family.json.gz"), "wt") as fh:
        json.dump({"pack": head, "tables": out}, fh, default=str)
    by = defaultdict(list)
    for h, r in out.items():
        by[(r["family"], r["variant"])].append(r)
    for (fam, var), rs in sorted(by.items()):
        ev = Counter(r["evidence"] for r in rs)
        clean = sum(1 for r in rs if not r["disagree"] and not r["badcheck"] and not r["notfamily"])
        print("%-22s %-14s tables %3d %s  all-agree %d" % (fam, var, len(rs), dict(ev), clean))
    print("tables decoded by a family:", len(out), "double claims:", sum(1 for r in out.values() if r["double_claim"]))


if __name__ == "__main__":
    main()
