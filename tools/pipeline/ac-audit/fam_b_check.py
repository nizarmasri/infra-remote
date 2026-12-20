"""Self-check of the group-B family decoders (fam_b.py) against the pack's labels.

Run: python3 -I tools/pipeline/ac-audit/fam_b_check.py
Writes the full output to tools/pipeline/ac-audit/work/fam_b_check.txt and a machine-readable
result to work/fam_b_results.json.gz (per table: family, variant, counts, categorised findings,
the decoded fields of every cell, off and power-on frames).

Per family: tables matched by source class (captured = smartir / smartir_lit / flipper_irdb,
decoded = irext, generated = gen), checksum pass rate over well-formed state frames, per table
the mode / temperature / fan / swing / power agreement, every table below 100 % with its first
disagreeing cells, off and separate power-on frame decoding, temperature unit, half degrees and
whole-table constant temperature offsets.

Cell categories (one per finding):
  malformed           frame does not parse as the family (lost / extra bits, merged pulses,
                      another protocol's frame): the unit most likely ignores it
  checksum            well-formed frame whose checksum / inverted pairs / copies fail
  sends-off           a state cell whose frame carries power = off
  mode-wrong          decoded mode differs from the label
  mode-code-unknown   mode code not named by the public layout (not counted as wrong)
  temp-wrong          decoded temperature differs from the label (not explained below)
  temp-edge-clamp     label beyond the decoded end of its slice (the remote clamped)
  temp-constant-mode  the whole mode carries one temperature while labels vary (dead axis)
  temp-constant-slice one fan/swing slice carries one temperature while its labels vary (e.g.
                      turbo / powerful cells captured once and copied to every temperature)
  temp-fanmode        fan-mode cell (temperature not used by the unit; not compared)
  temp-placeholder    protocol placeholder (Daikin dry-mode 0xC0; not compared)
  fan-wrong / swing-wrong       the cell's code differs from its label's majority code
  fan-constant-mode / swing-constant-mode   the mode sends one code for every label
  fan-clash / swing-clash       two labels whose majority codes are equal (dead option)
Gate per family: well-formed captured state frames pass the checksum >= 97 % and >= 2 captured
tables agree on mode and on temperature for >= 95 % of their comparable states.
"""
import json
import os
import sys
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import common  # noqa: E402
import fam_b  # noqa: E402
import load  # noqa: E402

CLASS = {"smartir": "captured", "smartir_lit": "captured", "flipper_irdb": "captured",
         "irext": "decoded", "gen": "generated"}
TOGGLE_FAMILIES = {"daikin64", "daikin128"}


def f2c(f):
    return (f - 32.0) * 5.0 / 9.0


def fmt_t(v):
    return "-" if v is None else "%g" % round(v, 2)


def analyse(t, fam, var, prov, brands):
    row = t.row
    fahr = row["fahrenheit"]
    res = {"hash": t.hash, "family": fam.name, "variant": var,
           "src": load.short_src(prov[t.hash]), "srcRef": prov[t.hash].get("primaryRef"),
           "class": CLASS.get(prov[t.hash]["primarySource"], "?"),
           "brand": brands[0] if brands else "", "brands": brands, "refs": row["refs"],
           "fahrenheit": fahr, "step": row["step"], "states": len(t.states)}
    cache = {}

    def dec(fid):
        if fid not in cache:
            cache[fid] = fam.decode(t, fid)
        return cache[fid]

    findings = []          # (cell, category, detail, raw)
    wellformed = []        # (state, decoded)
    n_cs_ok = 0
    for s in t.states:
        d = dec(s[4])
        cell = t.label(s)
        if d is None or d["note"].startswith("structure") or d["note"].startswith("length"):
            findings.append((cell, "malformed", d["note"] if d else "no data section",
                             d["raw"] if d else ""))
            continue
        wellformed.append((s, d))
        if d["ok"]:
            n_cs_ok += 1
        else:
            findings.append((cell, "checksum", d["note"], d["raw"]))
        if d["power"] is False:
            findings.append((cell, "sends-off", "power bit off; " + d["note"], d["raw"]))

    # ---- mode
    mode_a = mode_n = 0
    for s, d in wellformed:
        mode_n += 1
        if d["mode"] == s[0]:
            mode_a += 1
        elif d["mode"] is None:
            findings.append((t.label(s), "mode-code-unknown", "mode code not in the public layout", d["raw"]))
        else:
            findings.append((t.label(s), "mode-wrong", "decoded mode %s" % d["mode"], d["raw"]))

    # ---- temperature
    temp_a = temp_n = 0
    by_mode = defaultdict(list)
    by_slice = defaultdict(list)
    for s, d in wellformed:
        m, fan, sw, T, fid = s
        if T is None:
            continue
        if m == "fan":
            findings.append((t.label(s), "temp-fanmode", "decoded %s" % fmt_t(d["temp"]), d["raw"]))
            continue
        if d["temp"] is None:
            findings.append((t.label(s), "temp-placeholder", d["note"], d["raw"]))
            continue
        dc = f2c(d["temp"]) if d.get("unit") == "F" else d["temp"]
        lc = f2c(T) if fahr else float(T)
        by_mode[m].append((s, d, lc, dc))
        by_slice[(m, fan, sw)].append((T, lc, dc, s, d))
    tol = 1.0 if fahr else 0.01
    offsets = Counter()
    offsets_mode = defaultdict(Counter)
    half = 0
    for m, lst in by_mode.items():
        decs = {round(x[3], 2) for x in lst}
        labs = {x[2] for x in lst}
        constant = len(decs) == 1 and len(labs) >= 3
        for s, d, lc, dc in lst:
            if d["temp"] % 1:
                half += 1
            ok = abs(dc - lc) <= tol
            if not ok and constant:
                findings.append((t.label(s), "temp-constant-mode", "mode %s always sends %s" % (m, fmt_t(dc)), d["raw"]))
                continue
            temp_n += 1
            if not fahr:
                offsets[round(dc - lc, 2)] += 1
                offsets_mode[m][round(dc - lc, 2)] += 1
            if ok:
                temp_a += 1
                continue
            sl = by_slice[(s[0], s[1], s[2])]
            dmin = min(x[2] for x in sl)
            dmax = max(x[2] for x in sl)
            if len({round(x[2], 2) for x in sl}) == 1 and len({x[1] for x in sl}) >= 3:
                findings.append((t.label(s), "temp-constant-slice", "slice %s/%s/%s always sends %s" % (
                    s[0], s[1] or "-", s[2] or "-", fmt_t(dc)), d["raw"]))
            elif (abs(dc - dmin) < 0.01 and lc < dc) or (abs(dc - dmax) < 0.01 and lc > dc):
                findings.append((t.label(s), "temp-edge-clamp", "decoded %s%s" % (fmt_t(d["temp"]), d.get("unit")), d["raw"]))
            else:
                findings.append((t.label(s), "temp-wrong", "decoded %s%s" % (fmt_t(d["temp"]), d.get("unit")), d["raw"]))
    # Fahrenheit tables: decoded Celsius must not decrease when the label rises
    if fahr:
        for key, sl in by_slice.items():
            sl = sorted(sl, key=lambda x: x[0])
            for a, b in zip(sl, sl[1:]):
                if b[2] < a[2] - 0.01:
                    findings.append((t.label(b[3]), "temp-wrong", "F order: %s->%s decodes %s->%s C" % (
                        a[0], b[0], fmt_t(a[2]), fmt_t(b[2])), b[4]["raw"]))

    # ---- fan / swing consistency
    def axis(idx, key_tok, key_raw, name):
        a = n = 0
        per_mode = defaultdict(list)
        for s, d in wellformed:
            if s[idx]:
                per_mode[s[0]].append((s, d))
        varying = {}
        for m, lst in per_mode.items():
            codes = {d[key_raw] for s, d in lst}
            labels = {s[idx] for s, d in lst}
            varying[m] = not (len(codes) == 1 and len(labels) >= 2)
        mp = defaultdict(Counter)
        for m, lst in per_mode.items():
            if varying[m]:
                for s, d in lst:
                    mp[s[idx]][(d[key_tok], d[key_raw])] += 1
        maj = {lab: c.most_common(1)[0][0] for lab, c in mp.items()}
        for m, lst in per_mode.items():
            for s, d in lst:
                if not varying[m]:
                    if (d[key_tok], d[key_raw]) != maj.get(s[idx]):
                        findings.append((t.label(s), name + "-constant-mode",
                                         "mode %s always sends %s/%s" % (m, d[key_tok], d[key_raw]), d["raw"]))
                    continue
                n += 1
                if (d[key_tok], d[key_raw]) == maj.get(s[idx]):
                    a += 1
                else:
                    findings.append((t.label(s), name + "-wrong", "%s/%s, label %s usually %s" % (
                        d[key_tok], d[key_raw], s[idx], maj.get(s[idx])), d["raw"]))
        inv = defaultdict(list)
        for lab, v in maj.items():
            inv[v[1]].append(lab)
        clashes = [labs for raw, labs in inv.items() if len(labs) > 1]
        for labs in clashes:
            findings.append(("-", name + "-clash", "labels %s send the same %s code" % ("/".join(labs), name), ""))
        return a, n, {k: list(v) for k, v in maj.items()}, clashes

    fa, fn, fmap, fcl = axis(1, "fan", "fan_raw", "fan")
    sa, sn, smap, scl = axis(2, "swing", "swing_raw", "swing")

    # ---- off / power-on
    offd = dec(t.off)
    if offd is None:
        off_cat = "off-undecodable"
    elif offd["note"].startswith("structure"):
        off_cat = "off-malformed"
    elif fam.name in TOGGLE_FAMILIES and offd["kind"] == "command":
        off_cat = "off-is-toggle"
    elif offd["kind"] == "off" or offd["power"] is False:
        off_cat = "ok" if offd["ok"] else "off-checksum"
    else:
        off_cat = "off-not-off"
    off_txt = "none" if offd is None else "%s power=%s ok=%s mode=%s temp=%s note=%s" % (
        offd["kind"], offd["power"], offd["ok"], offd["mode"], fmt_t(offd["temp"]), offd["note"])
    pon_txt, pon_cat = "", ""
    if t.power_on is not None and t.power_on >= 0:
        pd = dec(t.power_on)
        pon_txt = "none" if pd is None else "%s power=%s ok=%s mode=%s temp=%s note=%s raw=%s" % (
            pd["kind"], pd["power"], pd["ok"], pd["mode"], fmt_t(pd["temp"]), pd["note"], pd["raw"])
        if t.power_on == t.off:
            pon_cat = "power-on-equals-off"
        elif pd is None or pd["note"].startswith("structure"):
            pon_cat = "power-on-undecodable"
        elif pd["power"] is False:
            pon_cat = "power-on-sends-off"
        else:
            pon_cat = "ok"
    const_off = None
    if offsets and temp_n:
        o, k = offsets.most_common(1)[0]
        if o != 0 and k >= 0.8 * temp_n:
            const_off = o
    mode_offsets = {}
    for m, c in offsets_mode.items():
        o, k = c.most_common(1)[0]
        if o != 0 and k >= 0.8 * sum(c.values()) and sum(c.values()) >= 3:
            mode_offsets[m] = o
    cats = Counter(f[1] for f in findings)
    res.update({
        "wellformed": len(wellformed), "checksum_ok": n_cs_ok,
        "mode": [mode_a, mode_n], "temp": [temp_a, temp_n], "fan": [fa, fn], "swing": [sa, sn],
        "fan_map": fmap, "swing_map": smap, "fan_clash": fcl, "swing_clash": scl,
        "off": off_txt, "off_cat": off_cat, "power_on": pon_txt, "power_on_cat": pon_cat,
        "const_offset": const_off, "mode_offsets": mode_offsets, "half_degree_frames": half,
        "categories": dict(cats), "findings": findings,
        "decoded": {t.label(s): None if not dec(s[4]) else
                    {k: dec(s[4])[k] for k in ("ok", "power", "mode", "temp", "unit", "fan", "fan_raw",
                                                "swing", "swing_raw", "raw", "note")} for s in t.states},
        "off_decoded": offd,
        "power_on_decoded": dec(t.power_on) if t.power_on is not None and t.power_on >= 0 else None,
    })
    return res


REAL = ["malformed", "checksum", "sends-off", "mode-wrong", "temp-wrong", "fan-wrong", "swing-wrong"]


def pct(a, n):
    return 100.0 * a / n if n else 100.0


def main():
    head, rows = load.codesets()
    prov, _ = load.provenance()
    be = load.brand_entries()
    out = []
    w = out.append
    w("# fam_b_check: pack %s" % head["sha256"])
    results = []
    byfam = defaultdict(list)
    for r in rows:
        t = common.Table(r)
        if t.sig is None:
            continue
        fam, var = fam_b.match(t)
        if fam is None:
            continue
        brands = []
        for e in sorted(be.get(t.hash, []), key=lambda e: -e["popularity"]):
            if e["brandName"] not in brands:
                brands.append(e["brandName"])
        res = analyse(t, fam, var, prov, brands)
        results.append(res)
        byfam[fam.name].append(res)
    gate_rows = []
    for name in [f.name for f in fam_b.FAMILIES]:
        rs = byfam.get(name, [])
        if not rs:
            w("\n## %s: no tables matched" % name)
            continue
        cls = Counter(r["class"] for r in rs)
        cap = [r for r in rs if r["class"] == "captured"]
        cap_wf = sum(r["wellformed"] for r in cap)
        cap_ok = sum(r["checksum_ok"] for r in cap)
        cap_states = sum(r["states"] for r in cap)
        all_wf = sum(r["wellformed"] for r in rs)
        all_ok = sum(r["checksum_ok"] for r in rs)
        good_cap = [r for r in cap if r["mode"][1] and pct(*r["mode"]) >= 95 and pct(*r["temp"]) >= 95]
        if len(cap) < 2:
            gate = "INSUFFICIENT (%d captured table)" % len(cap)
        else:
            gate = "PASS" if (cap_wf and cap_ok >= 0.97 * cap_wf and len(good_cap) >= 2) else "FAIL"
        gate_rows.append((name, len(rs), dict(cls), cap_ok, cap_wf, cap_states, len(good_cap), len(cap), gate))
        w("\n## %s: %d tables %s" % (name, len(rs), dict(cls)))
        w("captured: %d states, %d well-formed (%.1f %%), checksum ok %d/%d (%.1f %%); all classes: checksum ok %d/%d" % (
            cap_states, cap_wf, pct(cap_wf, cap_states), cap_ok, cap_wf, pct(cap_ok, cap_wf), all_ok, all_wf))
        w("gate: captured tables with mode and temp >= 95 %%: %d of %d -> %s" % (len(good_cap), len(cap), gate))
        for r in sorted(rs, key=lambda r: (r["class"], r["src"])):
            real = sum(r["categories"].get(c, 0) for c in REAL)
            w("- %s %s [%s] %s (%s%s) variant=%s states=%d wf=%d cs_ok=%d | mode %d/%d temp %d/%d fan %d/%d swing %d/%d | real=%d %s" % (
                r["hash"], r["src"], r["class"], ", ".join(r["brands"][:3]), "F" if r["fahrenheit"] else "C",
                " step %s" % r["step"] if r["step"] != 1 else "", r["variant"], r["states"], r["wellformed"],
                r["checksum_ok"], r["mode"][0], r["mode"][1], r["temp"][0], r["temp"][1], r["fan"][0],
                r["fan"][1], r["swing"][0], r["swing"][1], real,
                {k: v for k, v in sorted(r["categories"].items())}))
            w("    off [%s]: %s" % (r["off_cat"], r["off"]))
            if r["power_on"]:
                w("    power-on frame [%s]: %s" % (r["power_on_cat"], r["power_on"]))
            if r["fan_map"]:
                w("    fan map: %s" % ", ".join("%s->%s/%s" % (k, v[0], v[1]) for k, v in r["fan_map"].items()))
            if r["swing_map"]:
                w("    swing map: %s" % ", ".join("%s->%s/%s" % (k, v[0], v[1]) for k, v in r["swing_map"].items()))
            if r["const_offset"] is not None:
                w("    WHOLE-TABLE TEMP OFFSET decoded-label = %+g" % r["const_offset"])
            if r["mode_offsets"]:
                w("    per-mode temp offsets (decoded-label): %s" % r["mode_offsets"])
            if r["step"] != 1 or r["half_degree_frames"]:
                w("    half-degree frames: %d" % r["half_degree_frames"])
            shown = Counter()
            for cell, cat, why, raw in r["findings"]:
                if cat in ("temp-fanmode", "temp-placeholder"):
                    continue
                if shown[cat] >= (6 if cat in REAL else 2):
                    continue
                shown[cat] += 1
                w("      [%s] %s: %s  [%s]" % (cat, cell, why[:90], raw))
    w("\n## Gate summary")
    w("family | tables | by class | captured cs ok / well-formed | captured states | captured tables mode+temp>=95% | gate")
    for name, n, cls, ok, wf, st, g, nc, gate in gate_rows:
        w("%s | %d | %s | %d/%d | %d | %d/%d | %s" % (name, n, cls, ok, wf, st, g, nc, gate))
    os.makedirs(load.WORK, exist_ok=True)
    with open(os.path.join(load.WORK, "fam_b_check.txt"), "w") as f:
        f.write("\n".join(out) + "\n")
    import gzip
    with gzip.open(os.path.join(load.WORK, "fam_b_results.json.gz"), "wt") as f:
        json.dump({"sha256": head["sha256"], "tables": results,
                   "gate": [{"family": g[0], "tables": g[1], "classes": g[2], "cap_ok": g[3],
                             "cap_wellformed": g[4], "cap_states": g[5], "cap_good": g[6],
                             "cap_tables": g[7], "gate": g[8]} for g in gate_rows]}, f)
    print("\n".join(out[-(len(gate_rows) + 3):]))
    print("tables matched: %d" % len(results))


if __name__ == "__main__":
    main()
