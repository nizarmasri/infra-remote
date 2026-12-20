"""Merge every audit layer into per-cell findings, TSV lists and the report numbers.

Inputs (all under work/):
  generic.json.gz, generic_rows.json.gz   generic.py (protocol-agnostic checks)
  fam_a_results.json, fam_b_results.json.gz   fam_a_check.py / fam_b_check.py (family decoders)
  crossmatch.json.gz                      crossmatch.py (identical frames across tables)
Outputs:
  docs/review/ac-data-audit/*.tsv         machine-readable lists (ref, state, problem, action)
  work/summary.json                       numbers for docs/review/ac-data-audit.md

python3 -I tools/pipeline/ac-audit/consolidate.py
"""
import gzip
import json
import os
import sys
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import load  # noqa: E402

SEV_ORDER = ["dead", "wrong", "power", "step", "heuristic", "minor", "info"]
HEAD = ["hash", "refs", "source", "evidence", "cell", "severity", "class", "problem", "action", "certainty", "origin"]

ACTIONS = {
    ("dead", "malformed"): "drop the cell (capture damage: lost/extra bits, merged pulses or another layout); pipeline: reject frames whose bit layout differs from the table majority",
    ("dead", "glitch"): "merge the spike or drop the cell; pipeline: raise the glitch threshold from 170 us to ~0.6 x the table's data mark/space",
    ("dead", "integrity"): "drop the cell (the unit rejects a frame whose own checksum / inverted bytes / copies disagree)",
    ("wrong", "sends-off"): "drop the cell (it switches the unit off)",
    ("wrong", "command"): "drop the cell (it holds a toggle/special command, not a state)",
    ("wrong", "mode"): "drop the cell (or relabel it to the decoded mode if that cell is missing)",
    ("wrong", "temp"): "drop the cell, or relabel it to the decoded temperature if that cell is missing; a whole shifted run/table: shift its labels",
    ("wrong", "fan"): "drop the cell (or relabel it to the fan option whose code it carries)",
    ("wrong", "swing"): "drop the cell (or relabel it to the swing option whose code it carries)",
    ("wrong", "same-frame-mode"): "the two cells share one frame but name different modes: drop the cell whose mode code is not its label's",
    ("step", "axis-dead"): "make this axis 'no choice' for this mode (collapse per mode, not only when single-valued)",
    ("step", "temp-ignored"): "make temperature 'no choice' for this mode/slice (the frame carries a fixed or placeholder temperature)",
    ("step", "fan-ignored"): "make fan 'no choice' for this mode (the unit's protocol forces the fan)",
    ("step", "swing-ignored"): "make swing 'no choice' for this mode",
    ("step", "temp-clamped"): "trim this edge temperature (the remote clamps it to the neighbouring value)",
    ("step", "same-option"): "drop one of the two options for this mode (they send the same frame / code)",
    ("step", "option-substituted"): "drop this option for this mode (the remote always sends another option instead)",
}


def main():
    W = load.WORK
    with gzip.open(os.path.join(W, "generic.json.gz"), "rt") as f:
        G = json.load(f)
    with gzip.open(os.path.join(W, "generic_rows.json.gz"), "rt") as f:
        GR = json.load(f)
    with open(os.path.join(W, "fam_a_results.json")) as f:
        FA = json.load(f)
    with gzip.open(os.path.join(W, "fam_b_results.json.gz"), "rt") as f:
        FB = json.load(f)
    with gzip.open(os.path.join(W, "crossmatch.json.gz"), "rt") as f:
        X = json.load(f)
    prov, brands = load.provenance()
    be = load.brand_entries()
    meta = load.irext_meta()
    T = {t["hash"]: t for t in G["tables"]}
    assert all(h in prov for h in T), "provenance join failed"

    # ---------------------------------------------------------------- family results, unified
    fam = {}   # hash -> {family, variant, gated, findings[(cell, sev, cls, detail, raw)], off, power_on, ...}
    for h, r in FA.items():
        f = {"family": r["family"], "variant": r["variant"], "gated": bool(r.get("gate_pass")), "rows": [],
             "off": r.get("off"), "power_on": r.get("power_on"), "const_offset": r.get("const_offset"),
             "states": r["states"], "origin": "fam_a"}
        for cell, cat, detail, raw in r["disagree"]:
            m = {"undecodable": ("dead", "malformed"), "integrity": ("dead", "integrity"),
                 "kind=off": ("wrong", "sends-off"), "kind=command": ("wrong", "command"),
                 "mode": ("wrong", "mode"), "temp": ("wrong", "temp"), "temp(placeholder)": ("step", "temp-ignored"),
                 "fan": ("wrong", "fan"), "swing": ("wrong", "swing")}.get(cat, ("info", cat))
            f["rows"].append((cell, m[0], m[1], detail, raw))
        # off frame
        o = r.get("off") or {}
        if o.get("kind") == "state" and o.get("power"):
            f["off_problem"] = ("power", "off-is-on-state", "the off frame decodes as an ON state (%s %s, %s)" % (o.get("mode"), o.get("temp"), o.get("raw")))
        elif o.get("kind") == "command":
            f["off_problem"] = ("power", "off-is-toggle", "the off frame is a power TOGGLE (%s)" % o.get("raw"))
        elif not o:
            f["off_problem"] = ("info", "off-not-decoded", "the off frame is not a frame of this family")
        fam[h] = f
    gateB = {g["family"]: g["gate"] == "PASS" for g in FB["gate"]}
    for r in FB["tables"]:
        h = r["hash"]
        f = {"family": r["family"], "variant": r["variant"], "gated": gateB.get(r["family"], False), "rows": [],
             "off": r.get("off"), "power_on": r.get("power_on"), "const_offset": r.get("const_offset"),
             "states": r["states"], "origin": "fam_b", "half": r.get("half_degree_frames")}
        for cell, cat, detail, raw in r["findings"]:
            m = {"malformed": ("dead", "malformed"), "checksum": ("dead", "integrity"),
                 "sends-off": ("wrong", "sends-off"), "mode-wrong": ("wrong", "mode"), "temp-wrong": ("wrong", "temp"),
                 "fan-wrong": ("wrong", "fan"), "swing-wrong": ("wrong", "swing"),
                 "temp-fanmode": ("step", "temp-ignored"), "temp-placeholder": ("step", "temp-ignored"),
                 "temp-constant-slice": ("step", "temp-ignored"), "temp-constant-mode": ("step", "temp-ignored"),
                 "fan-constant-mode": ("step", "fan-ignored"), "swing-constant-mode": ("step", "swing-ignored"),
                 "temp-edge-clamp": ("step", "temp-clamped"), "fan-clash": ("step", "same-option"),
                 "swing-clash": ("step", "same-option"), "mode-code-unknown": ("info", "mode-code-unknown")}.get(cat, ("info", cat))
            f["rows"].append((cell, m[0], m[1], detail, raw))
        oc = r.get("off_cat")
        if oc == "off-is-toggle":
            f["off_problem"] = ("power", "off-is-toggle", "the off frame is a power TOGGLE: " + r["off"][:80])
        elif oc == "off-malformed":
            f["off_problem"] = ("dead", "off-malformed", "the off frame is malformed: " + r["off"][:80])
        fam[h] = f

    # ---------------------------------------------------------------- per-cell findings
    cells = defaultdict(list)   # hash -> [(cell, sev, cls, detail, action, certainty, origin)]

    def add(h, cell, sev, cls, detail, cert, origin, action=None):
        cells[h].append((cell, sev, cls, detail, action or ACTIONS.get((sev, cls), ""), cert, origin))

    dead_axis = defaultdict(set)   # hash -> {(mode, axis)} fully dead in generic
    for h, t in T.items():
        for da in t.get("dead_axes", []):
            if da["dead_groups"] == da["groups"]:
                dead_axis[h].add((da["mode"], da["axis"]))
    # generic structure + integrity (all tables that the generic decoder can read)
    sclass = {"bits": "malformed", "corrupt": "malformed", "layout": "malformed", "glitch": "glitch"}
    for h, kind, cell, cls, d in GR:
        t = T[h]
        if kind == "structure" and t.get("decodable", True):
            if cls in sclass:
                add(h, cell, "dead", sclass[cls], "%s: %s" % (cls, d), "certain" if cls != "glitch" else "likely", "generic")
            else:
                add(h, cell, "minor", "structure-" + cls, str(d), "certain", "generic",
                    {"sections": "keep only if the protocol allows both forms (Samsung 14/21 byte); else drop",
                     "entries": "none required (pulses outside the data)", "preamble": "none (preambles are ignored)",
                     "altform": "none if a decoder accepts the form (see the family results)"}[cls])
        elif kind == "integrity" and t.get("decodable", True):
            add(h, cell, "dead", "integrity", "%s: %s" % (cls, d), "certain", "generic")
    # generic field anomalies: findings only where no gated family decoder covers the table
    gen_field = defaultdict(list)
    sysdev = Counter()
    for h, kind, cell, cls, d in GR:
        if kind == "field" and d["encodes"] is None:
            sysdev[(h, cell.split("/")[0], cls)] += 1
    for h, kind, cell, cls, d in GR:
        if kind != "field" or not T[h].get("decodable", True):
            continue
        gen_field[h].append((cell, cls, d))
        covered = h in fam and fam[h]["gated"]
        if covered:
            continue
        if d["encodes"] is not None and d["cert"] in ("certain", "likely", "integrity-failed frame"):
            add(h, cell, "wrong", cls, "%s code is that of %s %s (label %s; %d of %d field bits differ; table's own label->code map)" % (
                cls, cls, d["encodes"], d["label"], d["hd"], d["nbits"]), "heuristic-strong", "generic")
        else:
            n = sysdev[(h, cell.split("/")[0], cls)]
            if n <= 3:
                add(h, cell, "heuristic", cls + "-unmatched",
                    "%s field matches no label's code (%d of %d bits differ from label %s's code)" % (cls, d["hd"], d["nbits"], d["label"]),
                    "heuristic", "generic", "check against the protocol; drop if confirmed")
    # generic: two modes share one frame. Attribute the side: a mode all of whose cells are copies
    # of the other mode's cells (e.g. Auto = Cool 16 C) is the copy; otherwise both cells are listed
    # as "one of these two".
    _, ex_rows1 = load.codesets()
    mode_cells = {r["hash"]: Counter(s[0] for s in r["states"]) for r in ex_rows1}
    pairs_by = defaultdict(list)
    for h, kind, cell, cls, d in GR:
        if kind == "dup" and cls.startswith("mode") and T[h].get("decodable", True):
            pairs_by[h].append((cell, d))
    for h, prs in pairs_by.items():
        dupcells = defaultdict(set)   # (m1, m2) -> {cells of m1 duplicated in m2}
        for a, b in prs:
            ma, mb = a.split("/")[0], b.split("/")[0]
            dupcells[(ma, mb)].add(a)
            dupcells[(mb, ma)].add(b)
        for a, b in prs:
            ma, mb = a.split("/")[0], b.split("/")[0]
            fa = len(dupcells[(ma, mb)]) / max(1, mode_cells[h][ma])
            fb = len(dupcells[(mb, ma)]) / max(1, mode_cells[h][mb])
            if fa == 1 and fb < 1:
                add(h, a, "wrong", "same-frame-mode", "every %s cell is a copy of a %s cell; this one equals %s" % (ma, mb, b),
                    "likely (attributed: the whole mode is a copy)", "generic",
                    "drop mode %s from this table (it carries another mode's frames)" % ma)
            elif fb == 1 and fa < 1:
                add(h, b, "wrong", "same-frame-mode", "every %s cell is a copy of a %s cell; this one equals %s" % (mb, ma, a),
                    "likely (attributed: the whole mode is a copy)", "generic",
                    "drop mode %s from this table (it carries another mode's frames)" % mb)
            else:
                for x, y in ((a, b), (b, a)):
                    add(h, x, "wrong", "same-frame-mode", "one of these two cells is wrong: same frame as %s" % y,
                        "certain (one of the two)", "generic",
                        "drop the cell whose mode a decoder or a captured sibling contradicts; without one, drop both")
    # generic dead axes
    for h, t in T.items():
        for da in t.get("dead_axes", []):
            if da["dead_groups"] == da["groups"]:
                add(h, "%s/*" % da["mode"], "step", "axis-dead", "every %s value sends the same frame in %s mode (%d groups; values %s)" % (
                    da["axis"], da["mode"], da["groups"], ",".join(da["values"][:10])), "certain", "generic")
            else:
                for p in da["always_same"][:12]:
                    add(h, "%s/*" % da["mode"], "step", "same-option", "%s %s and %s always send the same frame in %s mode" % (
                        da["axis"], p[0], p[1], da["mode"]), "certain", "generic")
    # cells per (mode, fan label) / (mode, swing label), to tell a systematic substitution
    # (the option never works in that mode: the remote sends another option) from a wrong cell
    _, ex_rows0 = load.codesets()
    rows_by_hash0 = {r["hash"]: r for r in ex_rows0}
    per_opt = {}
    for r in ex_rows0:
        c = Counter()
        for m, fn, sw, tp, fid in r["states"]:
            c[("fan", m, fn)] += 1
            c[("swing", m, sw)] += 1
        per_opt[r["hash"]] = c
    # family rows (gated -> certain)
    for h, f in fam.items():
        cert = "certain (decoded)" if f["gated"] else "likely (decoder not gated)"
        wrong_opt = Counter()
        for cell, sev, cls, detail, raw in f["rows"]:
            if sev == "wrong" and cls in ("fan", "swing"):
                m, fn, sw, tp = cell.split("/")
                wrong_opt[(cls, m, fn if cls == "fan" else sw)] += 1
        for cell, sev, cls, detail, raw in f["rows"]:
            if sev == "wrong" and cls in ("fan", "swing"):
                m, fn, sw, tp = cell.split("/")
                key = (cls, m, fn if cls == "fan" else sw)
                if (m, cls) in dead_axis.get(h, set()):
                    sev, cls = "step", cls + "-ignored"
                elif wrong_opt[key] == per_opt[h].get(key, -1) and wrong_opt[key] >= 1:
                    sev, cls = "step", "option-substituted"
                    detail = "every %s/%s cell decodes another option (the remote substitutes it in this mode): %s" % (key[1], key[2], detail)
            if sev == "wrong" and not f["gated"]:
                sev = "heuristic"
                cls = cls + "-ungated"
            add(h, cell, sev, cls, "%s [%s]" % (detail, raw), cert, f["family"])
        if f.get("off_problem"):
            sev, cls, detail = f["off_problem"]
            if cls == "off-is-toggle" and rows_by_hash0[h]["powerOn"] >= 0:
                sev = "info"
                detail += " (the table carries a separate power-on frame, so power on works)"
            add(h, "off", sev, cls, detail, cert, f["family"],
                {"off-is-on-state": "drop the table or rank it last: its off command does not switch the unit off",
                 "off-is-toggle": "toggle remote: give it the toggle as power-on frame (powerOn) and mark it as a toggle remote; without that, power on cannot work",
                 "off-malformed": "replace the off frame or drop the table",
                 "off-not-decoded": "check"}.get(cls, ""))
    # generic power checks where no family covers the table
    for h, t in T.items():
        p = t.get("power") or {}
        if p.get("off_equals_state"):
            add(h, "off", "power", "off-equals-state", "states send the off frame: %s" % p["off_equals_state"], "certain", "generic",
                "drop those cells")
        if h in fam and fam[h]["gated"]:
            continue
        if p.get("off_sig_same") and t.get("decodable", True):
            for c in p.get("offlike", []):
                add(h, c, "heuristic", "off-like-state", "state carries the off frame's power bits", "heuristic", "generic",
                    "verify; drop if confirmed")
            if p.get("power_bits") == 0:
                add(h, "off", "heuristic", "off-looks-like-state",
                    "the off frame differs from the on states only inside state fields (nearest %s at %s bits)" % (
                        (p.get("off_nearest") or ["?", "?"])[1], (p.get("off_nearest") or ["?", "?"])[0]),
                    "heuristic", "generic", "verify; if confirmed rank last")
            if p.get("off_checksum_fail"):
                add(h, "off", "heuristic", "off-integrity", "the off frame fails the table's own check (%s)" % p["off_checksum_fail"],
                    "heuristic", "generic", "verify")
    # toggle remotes without a power-on frame
    rows_by_hash = {}
    _, ex_rows = load.codesets()
    for r in ex_rows:
        rows_by_hash[r["hash"]] = r
    toggle_no_on = []
    for h, f in fam.items():
        if f.get("off_problem") and f["off_problem"][1] == "off-is-toggle" and rows_by_hash[h]["powerOn"] < 0:
            toggle_no_on.append(h)
            add(h, "powerOn", "power", "toggle-without-power-on",
                "the remote's power key is a toggle and the state frames carry no power bit, but the table has no separate power-on frame: powerCommand(on) sends a state frame that cannot switch the unit on",
                "certain (decoded)" if f["gated"] else "likely", f["family"],
                "pipeline: store the toggle frame as powerOn for toggle families (Kelon/Whirlpool 83 06, Daikin64/128) and flag them as toggle remotes in the UI")

    # table-wide permutations seen by decoders with explicit protocol fan / swing values
    famj = {}
    pj = os.path.join(W, "family.json.gz")
    if os.path.exists(pj):
        with gzip.open(pj, "rt") as fh:
            famj = json.load(fh)["tables"]
    for h, r in famj.items():
        fm, sm = r.get("fan_map", {}), r.get("swing_map", {})
        if r["family"] in ("gree", "haier-yrw02", "haier-hsu") and fm.get("low") == "high" and fm.get("high") == "low":
            cert = "certain (decoded)" if r["family"] != "haier-hsu" else "likely (decoder not gated)"
            add(h, "*/low|high/*/*", "wrong" if r["family"] != "haier-hsu" else "heuristic", "fan-swapped",
                "fan labels Low and High are swapped table-wide (label low decodes protocol high, label high decodes low)",
                cert, r["family"], "swap the low and high fan labels of this table")
        if sm.get("off") in ("on", "auto", "swinging") and sm.get("on") == "off":
            add(h, "*/*/on|off/*", "heuristic", "swing-inverted", "swing labels on/off are inverted table-wide (decoded)",
                "likely", r["family"], "swap the swing labels (verify first)")
    for r in X["pairs"]:
        if r["shared"] < 8 or r["same"] >= 0.9 * r["shared"]:
            continue
        top = Counter({k: v for k, v in r["diffs"].items() if k != "same"}).most_common(1)[0][0]
        if top.split()[0] not in ("fan", "swing", "temp", "mode"):
            continue
        for a, aev, b, bev, bsrc in ((r["a"], r["a_ev"], r["b"], r["b_ev"], r["b_src"]), (r["b"], r["b_ev"], r["a"], r["a_ev"], r["a_src"])):
            agrees_elsewhere = any(x["relation"] == "agree" and x["other_ev"] == "captured" for x in X["relations"].get(a, []))
            if aev == "decoded" and bev == "captured" and not agrees_elsewhere and not any(
                    sev == "wrong" and cls.startswith(top.split()[0]) for c, sev, cls, *_ in cells.get(b, [])):
                add(a, "*", "wrong", "contradicts-capture:" + top.split()[0],
                    "identical frames carry other labels in captured %s (%d of %d shared frames differ; dominant: %s)" % (
                        bsrc, r["shared"] - r["same"], r["shared"], top),
                    "certain (identical frames, captured reference)", "crossmatch",
                    "relabel this table's %s to match the captured table, or drop it" % top.split()[0])

    # ---------------------------------------------------------------- per-cell worst severity, tiers
    worst = {}
    for h, lst in cells.items():
        w = {}
        for cell, sev, cls, detail, action, cert, origin in lst:
            if cell in w and SEV_ORDER.index(w[cell]) <= SEV_ORDER.index(sev):
                continue
            w[cell] = sev
        worst[h] = w
    summ = {"pack": G["pack"], "tables": len(T)}
    states_total = sum(t["states"] for t in T.values())
    summ["states_total"] = states_total
    tier = {}
    for h, t in T.items():
        w = worst.get(h, {})
        sevs = set(w.values())
        state_cells = {c for c in w if c not in ("off", "powerOn") and not c.endswith("/*")}
        fr = fam.get(h)
        if not t.get("decodable", True) and not fr:
            k = "not auditable"
        elif sevs & {"dead", "wrong", "power"}:
            k = "findings"
        elif sevs & {"step"}:
            k = "pass (dead steps only)"
        elif sevs & {"heuristic"}:
            k = "pass (heuristic flags only)"
        else:
            k = "pass (clean)"
        tier[h] = k
    summ["tiers"] = Counter("%s|%s" % (tier[h], prov[h]["evidence"]) for h in T)
    summ["tiers_by_cover"] = Counter("%s|%s|%s" % (tier[h], prov[h]["evidence"],
                                                   "family" if h in fam and fam[h]["gated"] else ("family-ungated" if h in fam else "generic"))
                                     for h in T)
    # class counts: tables and states (cells) per (severity, class, evidence)
    cc = defaultdict(lambda: [set(), 0])
    for h, lst in cells.items():
        seen = set()
        for cell, sev, cls, detail, action, cert, origin in lst:
            key = "%s|%s|%s" % (sev, cls, prov[h]["evidence"])
            cc[key][0].add(h)
            if (key, cell) not in seen:
                seen.add((key, cell))
                cc[key][1] += 1
    summ["classes"] = {k: [len(v[0]), v[1]] for k, v in sorted(cc.items())}
    # states affected by worst severity
    sa = Counter()
    for h, w in worst.items():
        for c, s in w.items():
            if c in ("off", "powerOn") or c.endswith("/*"):
                continue
            sa["%s|%s" % (s, prov[h]["evidence"])] += 1
    summ["states_by_worst"] = sa
    summ["toggle_without_power_on"] = [(h, load.short_src(prov[h])) for h in toggle_no_on]

    # ---------------------------------------------------------------- generic vs decoder cross-validation
    cv = Counter()
    for h, lst in gen_field.items():
        if h not in fam or not fam[h]["gated"]:
            continue
        famcells = {}
        for cell, sev, cls, detail, raw in fam[h]["rows"]:
            famcells.setdefault(cell, set()).add((sev, cls))
        for cell, cls, d in lst:
            if d["encodes"] is None:
                continue
            fc = famcells.get(cell, set())
            hit = any(s == "wrong" and c == cls for s, c in fc) or any(s in ("wrong", "dead") for s, c in fc)
            cv["generic-encodes-other: decoder also flags" if hit else "generic-encodes-other: decoder silent"] += 1
        gcells = {cell for cell, cls, d in lst if d["encodes"] is not None}
        for cell, sev, cls, detail, raw in fam[h]["rows"]:
            if sev == "wrong" and cls in ("temp", "fan", "swing", "mode"):
                cv["decoder-wrong: generic also flags" if cell in gcells else "decoder-wrong: generic silent"] += 1
    summ["crossval"] = cv

    # ---------------------------------------------------------------- cross-table (identical frames)
    xrows = []
    wrong_axes = defaultdict(Counter)
    for h, lst in cells.items():
        for cell, sev, cls, detail, action, cert, origin in lst:
            if sev == "wrong":
                wrong_axes[h][cls] += 1
    for r in X["pairs"]:
        if r["shared"] < 8 or r["same"] >= 0.9 * r["shared"]:
            continue
        top = Counter({k: v for k, v in r["diffs"].items() if k != "same"}).most_common(1)[0]
        a, b = r["a"], r["b"]
        axis = top[0].split()[0]
        wa, wb = wrong_axes[a].get(axis, 0), wrong_axes[b].get(axis, 0)
        if r["a_ev"] == "captured" and r["b_ev"] != "captured" and wa == 0:
            att = "b (%s) suspect: disagrees with captured %s" % (r["b_src"], r["a_src"])
        elif r["b_ev"] == "captured" and r["a_ev"] != "captured" and wb == 0:
            att = "a (%s) suspect: disagrees with captured %s" % (r["a_src"], r["b_src"])
        elif wa > wb:
            att = "a (%s) has decoded/generic %s findings" % (r["a_src"], axis)
        elif wb > wa:
            att = "b (%s) has decoded/generic %s findings" % (r["b_src"], axis)
        else:
            att = "unresolved (no reference)"
        xrows.append([a, r["a_src"], r["a_ev"], b, r["b_src"], r["b_ev"], r["shared"], r["same"], top[0], top[1], att,
                      "; ".join("%s ~ %s (%s)" % tuple(e) for e in r["examples"][:3])])
    summ["cross_pairs"] = len(xrows)
    summ["cross_kinds"] = Counter(x[8].split()[0] + ("" if not x[8].startswith("swing") else " inverted") for x in xrows)

    # ---------------------------------------------------------------- IRext risk (check 4)
    rel = X["relations"]
    irx = {}
    for h, p in prov.items():
        if p["kind"] != "table" or p["primarySource"] != "irext":
            continue
        ref = p["primaryRef"]
        m = meta.get(ref, {})
        caprel = [x for x in rel.get(h, []) if x["other_ev"] == "captured"]
        capk = Counter(x["relation"] for x in caprel)
        fr = fam.get(h)
        irx[h] = {
            "ref": ref, "verdict": m.get("verdict", "none"), "features": m.get("features", []),
            "tier": tier.get(h), "family": (fr["family"] if fr else None), "gated": bool(fr and fr["gated"]),
            "captured_neighbours": dict(capk),
            "verified": bool(fr and fr["gated"]) or ("agree" in capk),
        }
    vt = defaultdict(Counter)
    ft = defaultdict(Counter)
    for h, x in irx.items():
        bad = x["tier"] == "findings"
        ver = x["verified"]
        key = "findings" if bad else ("sound, verified" if ver else "sound by internal checks only (unverifiable)")
        if x["tier"] == "not auditable":
            key = "not auditable"
        vt[x["verdict"]][key] += 1
        for f in x["features"]:
            ft[f][key] += 1
    summ["irext_by_verdict"] = {k: dict(v) for k, v in vt.items()}
    summ["irext_by_feature"] = {k: dict(v) for k, v in ft.items()}
    summ["irext_tables"] = len(irx)

    # ---------------------------------------------------------------- ranking (check 6)
    ent = defaultdict(list)
    _, erows = load.entries()
    for e in erows:
        ent[e["brand"]].append(e)
    top = sorted({(e["popularity"], e["brand"], e["brandName"]) for e in erows}, reverse=True)[:40]
    rank_rows = []
    for pop, bid, bname in top:
        lst = sorted(ent[bid], key=lambda e: e["rank"])
        for e in lst[:2]:
            h = e["hash"]
            if not e["stateful"]:
                rank_rows.append([bname, e["rank"], e["ref"], "simple (buttons)", "-", "-", "", ""])
                continue
            w = worst.get(h, {})
            cnt = Counter(w.values())
            fr = fam.get(h)
            worst_cells = [c for c, s in w.items() if s in ("dead", "wrong", "power")][:6]
            bad = (cnt.get("dead", 0) + cnt.get("wrong", 0)) / max(1, T[h]["states"])
            kinds = Counter(cls for cell, sev, cls, detail, action, cert, origin in cells.get(h, []) if sev in ("dead", "wrong", "power"))
            serious = bad >= 0.05 or any(k in kinds for k in ("sends-off", "mode", "same-frame-mode", "command",
                                                                "toggle-without-power-on", "off-is-on-state"))
            rank_rows.append([bname, e["rank"], e["ref"], load.short_src(prov[h]),
                              ("SERIOUS " if serious and tier[h] == "findings" else "") + tier[h] + " (bad %.1f %%)" % (100 * bad),
                              (fr["family"] + ("" if fr["gated"] else " (ungated)")) if fr else "generic only",
                              "dead=%d wrong=%d power=%d step=%d heuristic=%d of %d states" % (
                                  cnt.get("dead", 0), cnt.get("wrong", 0), cnt.get("power", 0), cnt.get("step", 0),
                                  cnt.get("heuristic", 0), T[h]["states"]),
                              ", ".join("%s %d" % kv for kv in kinds.most_common(4))])
    summ["ranking_flagged"] = sorted({r[0] for r in rank_rows if "findings" in r[4]})
    summ["ranking_serious"] = [(r[0], r[1], r[2], r[3], r[4], r[7]) for r in rank_rows if r[4].startswith("SERIOUS")]

    # ---------------------------------------------------------------- write TSVs
    os.makedirs(load.OUT, exist_ok=True)

    def refs(h):
        return ",".join(e["ref"] for e in be.get(h, []))

    def srcref(h):
        p = prov[h]
        return "%s:%s" % (p["primarySource"], p["primaryRef"])

    files = {"dead-frames": ("dead",), "wrong-state": ("wrong",), "power": ("power",), "dead-steps": ("step",),
             "heuristic": ("heuristic",), "minor": ("minor", "info")}
    for name, sevs in files.items():
        with open(os.path.join(load.OUT, name + ".tsv"), "w") as fh:
            fh.write("\t".join(HEAD) + "\n")
            for h in sorted(cells):
                for cell, sev, cls, detail, action, cert, origin in cells[h]:
                    if sev not in sevs:
                        continue
                    fh.write("\t".join(str(x).replace("\t", " ").replace("\n", " ") for x in
                                       [h, refs(h), srcref(h), prov[h]["evidence"], cell, sev, cls, detail, action, cert, origin]) + "\n")
    with open(os.path.join(load.OUT, "tables.tsv"), "w") as fh:
        fh.write("\t".join(["hash", "refs", "source", "evidence", "all_sources", "tier", "family", "gated", "states",
                            "dead_cells", "wrong_cells", "power", "step_cells", "heuristic_cells", "decodable"]) + "\n")
        for h in sorted(T):
            w = worst.get(h, {})
            cnt = Counter(w.values())
            fr = fam.get(h)
            fh.write("\t".join(str(x) for x in [h, refs(h), srcref(h), prov[h]["evidence"], ",".join(prov[h]["sources"]),
                                                tier[h], (fr["family"] + "/" + str(fr["variant"])) if fr else "-",
                                                fr["gated"] if fr else "-", T[h]["states"], cnt.get("dead", 0), cnt.get("wrong", 0),
                                                cnt.get("power", 0), cnt.get("step", 0), cnt.get("heuristic", 0),
                                                T[h].get("decodable", True)]) + "\n")
    with open(os.path.join(load.OUT, "cross-table.tsv"), "w") as fh:
        fh.write("\t".join(["hash_a", "source_a", "evidence_a", "hash_b", "source_b", "evidence_b", "shared_frames",
                            "same_labels", "dominant_difference", "count", "attribution", "examples (a ~ b)"]) + "\n")
        for x in xrows:
            fh.write("\t".join(str(v) for v in x) + "\n")
    with open(os.path.join(load.OUT, "irext-risk.tsv"), "w") as fh:
        fh.write("\t".join(["hash", "irext_binary", "verdict", "tier", "family", "gated", "captured_neighbours", "verified",
                            "decoder_paths"]) + "\n")
        for h, x in sorted(irx.items()):
            fh.write("\t".join(str(v) for v in [h, x["ref"], x["verdict"], x["tier"], x["family"] or "-", x["gated"],
                                                json.dumps(x["captured_neighbours"]), x["verified"],
                                                ",".join(x["features"])]) + "\n")
    with open(os.path.join(load.OUT, "ranking.tsv"), "w") as fh:
        fh.write("\t".join(["brand", "rank", "ref", "source", "tier", "decoder", "counts", "dominant classes"]) + "\n")
        for r in rank_rows:
            fh.write("\t".join(str(v) for v in r) + "\n")
    with open(os.path.join(W, "summary.json"), "w") as fh:
        json.dump(summ, fh, indent=1, default=str)
    print(json.dumps({k: summ[k] for k in ("tiers", "states_by_worst", "crossval", "cross_kinds", "ranking_flagged")}, indent=1, default=str))


if __name__ == "__main__":
    main()
