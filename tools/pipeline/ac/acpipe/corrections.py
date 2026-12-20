"""Audit corrections: per-table fixes from the independent data audit (docs/review/ac-data-audit).

`generate()` turns the audit's TSV lists (a frozen review of one pack) into tools/pipeline/ac/
corrections.json, a reviewed data file keyed by SOURCE TABLE ("smartir:codes/climate/1281.json"),
expanded to every copy of the code set (tables.tsv all_sources: the smartir_lit twin of a SmartIR
file gets the same fix, so the copies keep deduplicating). `apply()` runs those ops on a cleaned
table in the clean stage. Only findings the auditor marks certain change what a label sends;
"likely" / heuristic findings only lower the table's rank (op rank_last).

Ops (cells use the pipeline notation mode/fan/swing/temp, "-" = don't care, which matches every
value at apply time, so a temperature-less representative cell stands for all of its siblings):
  drop_table {why}                       the whole table goes
  power_toggle {why}                     the off frame is the power toggle: store it as power-on
  drop_cell {cell, why}                  the cell goes (nearestValid snaps around holes)
  relabel_temp {cell, to, why}           move the cell's frame to the decoded temperature; all
                                         relabels of a table are applied at once, a target held by
                                         an unflagged cell (or two flagged cells) means drop
  relabel_mode {cell, to, why}           same for the decoded mode (only into a mode the table has)
  swap {axis, a, b, why}                 table-wide label swap (decoded / captured evidence)
  axis_none {mode, axis, keep, why}      the protocol forces this axis in this mode: no choice
                                         (keeps the cells whose label is the forced value)
  temp_none {mode, why}                  the protocol ignores temperature in this mode
  rank_last {why}                        unproven defect: keep, but below every clean candidate
"""
import collections
import csv
import json
import os
import re

from .util import PIPE, ROOT


PATH = os.path.join(PIPE, "corrections.json")
BASELINE = os.path.join(ROOT, "docs", "review", "ac-data-audit")

# whole tables the audit says to drop
DROP_TABLES = {
    "irext:new_ac_407": "72 of 90 state cells are off frames (dynamic temperature field clears the power bit)",
    "irext:new_ac_467": "72 of 90 state cells are off frames (dynamic temperature field clears the power bit)",
    "irext:new_ac_7267": "every temperature is wrong (16 sends 24, higher labels wrap)",
    "irext:new_ac_11867": "checksum byte always 00 (164 of 168 states fail the protocol checksum)",
    "irext:new_ac_11862": "checksum nibble constant F (108 of 116 states fail the protocol checksum)",
    "irext:new_ac_2837": "the off frame decodes as an ON state (heat 26)",
    "irext:new_ac_507": "the off frame decodes as an ON state (cool 26, button 5)",
}
# unproven but likely defects: rank last instead of editing
RANK_LAST = {
    "irext:new_ac_2992": "all state frames decode Power=0 (ungated Hitachi AC1 decoder)",
    "irext:new_ac_3002": "all state frames decode Power=0 (ungated Hitachi AC1 decoder)",
    "irext:new_ac_447": "the off frame decodes as 'command on' (ungated Haier HSU decoder)",
    "irext:new_ac_25020": "+2 C on every state versus identical Kelon frames (heuristic)",
    "irext:new_ac_222": "fan Low/High likely swapped (ungated Haier HSU decoder)",
    "irext:new_ac_112": "fan Low/High likely swapped (ungated Haier HSU decoder)",
    "irext:new_ac_72": "swing likely inverted (decoder, likely)",
    "irext:new_ac_25004": "36 of 149 frames shared with captured SmartIR 1688 carry another fan label",
}


def _read(d, name):
    p = os.path.join(d, name)
    if not os.path.exists(p):
        return []
    with open(p, encoding="utf-8") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def _certain(r):
    return r["certainty"].startswith("certain")


def generate(tsv_dir=BASELINE):
    tables = {r["hash"]: r for r in _read(tsv_dir, "tables.tsv")}
    copies = {}
    for r in tables.values():
        srcs = [s for s in r["all_sources"].split(",") if s]
        for s in srcs:
            copies.setdefault(r["source"], set()).update(srcs)
    ops = collections.defaultdict(list)
    skipped = collections.Counter()

    def add(src, op):
        for s in sorted(copies.get(src, {src})):
            ops[s].append(op)

    for src, why in DROP_TABLES.items():
        add(src, {"op": "drop_table", "why": why})
    for src, why in RANK_LAST.items():
        add(src, {"op": "rank_last", "why": why})

    # power
    for r in _read(tsv_dir, "power.tsv"):
        if r["class"] == "toggle-without-power-on":
            add(r["source"], {"op": "power_toggle", "why": "power key is a toggle (%s)" % r["certainty"]})
        elif r["class"] == "off-is-on-state" and not _certain(r):
            add(r["source"], {"op": "rank_last", "why": "off frame may be an ON state (%s)" % r["certainty"]})
    # off frames that are malformed: the table cannot switch off
    for r in _read(tsv_dir, "dead-frames.tsv"):
        if r["class"] == "off-malformed" and _certain(r):
            add(r["source"], {"op": "drop_table", "why": "the off frame is malformed: " + r["problem"][:80]})

    # cells
    for r in _read(tsv_dir, "dead-frames.tsv"):
        if r["class"] in ("malformed", "integrity") and _certain(r) and r["source"] not in DROP_TABLES:
            add(r["source"], {"op": "drop_cell", "cell": r["cell"], "why": "%s: %s" % (r["class"], r["problem"][:90])})
        elif r["class"] == "glitch":
            skipped["glitch (class rule: per-table glitch merge + layout check)"] += 1
    for r in _read(tsv_dir, "wrong-state.tsv"):
        cls, src, cell = r["class"], r["source"], r["cell"]
        if src in DROP_TABLES:
            continue
        if not _certain(r):
            skipped["%s %s (not certain)" % (cls, r["certainty"].split(" (")[0])] += 1
            continue
        if cls in ("sends-off", "command", "fan", "swing"):
            add(src, {"op": "drop_cell", "cell": cell, "why": "%s: %s" % (cls, r["problem"][:90])})
        elif cls == "mode":
            m = re.match(r"decoded (?:mode )?(cool|heat|dry|fan|auto)\b", r["problem"])
            if m:
                add(src, {"op": "relabel_mode", "cell": cell, "to": m.group(1), "why": r["problem"][:90]})
            else:
                add(src, {"op": "drop_cell", "cell": cell, "why": "mode: " + r["problem"][:90]})
        elif cls == "temp":
            m = re.match(r"decoded ([0-9.]+)([CF])\b", r["problem"])
            if m:
                add(src, {"op": "relabel_temp", "cell": cell, "to": float(m.group(1)), "unit": m.group(2),
                          "why": r["problem"][:90]})
            else:
                add(src, {"op": "drop_cell", "cell": cell, "why": "temp: " + r["problem"][:90]})
        elif cls == "fan-swapped":
            add(src, {"op": "swap", "axis": "fan", "a": "low", "b": "high", "why": r["problem"][:120]})
        elif cls == "contradicts-capture:swing" and "swinging->off" in r["problem"]:
            add(src, {"op": "swap", "axis": "swing", "a": "on", "b": "off", "why": r["problem"][:120]})
        elif cls == "same-frame-mode":
            skipped["same-frame-mode (class rule: two modes never share a frame)"] += 1
        else:
            skipped["%s (no edit; ranked by findings)" % cls] += 1

    # dead steps the protocol proves (frames differ, decoded field constant)
    ignored = collections.defaultdict(list)
    for r in _read(tsv_dir, "dead-steps.tsv"):
        cls, src = r["class"], r["source"]
        if src in DROP_TABLES or not _certain(r):
            if not _certain(r):
                skipped["%s (not certain)" % cls] += 1
            continue
        if cls in ("temp-clamped", "option-substituted"):
            add(src, {"op": "drop_cell", "cell": r["cell"], "why": "%s: %s" % (cls, r["problem"][:90])})
        elif cls in ("fan-ignored", "swing-ignored", "temp-ignored"):
            ignored[(src, cls, r["cell"].split("/")[0])].append(r)
        else:
            skipped["%s (class rule on identical frames)" % cls] += 1
    for (src, cls, mode), rows in sorted(ignored.items()):
        if cls == "temp-ignored":
            add(src, {"op": "temp_none", "mode": mode, "cells": [r["cell"] for r in rows],
                      "why": "protocol ignores temperature in %s mode (%d cells)" % (mode, len(rows))})
        else:
            axis = "fan" if cls == "fan-ignored" else "swing"
            m = re.search(r"always sends ([A-Za-z0-9]+)/", rows[0]["problem"])
            add(src, {"op": "axis_none", "mode": mode, "axis": axis, "keep": m.group(1).lower() if m else None,
                      "cells": [r["cell"] for r in rows],
                      "why": "protocol forces %s in %s mode (%d cells)" % (axis, mode, len(rows))})
    out = {"_doc": __doc__.strip().split("\n\n")[0], "baseline": "docs/review/ac-data-audit (pack sha256 "
           "9a02882e9cd6f0fb44af3e367ddfe155022db6e45020be8f13bbd630bcd4aa4e)",
           "skipped": dict(sorted(skipped.items())), "tables": {k: v for k, v in sorted(ops.items())}}
    return out


def add_round(tsv_dir, label):
    """Append phase-2 ops from a fresh audit of this pipeline's own output: certain findings the
    class rules and the baseline ops left. Phase-2 cells carry the labels this pipeline emits and
    are applied after the class rules (clean.clean_table). Ops: drops, table-wide drops of option
    labels that send one decoded code, and protocol-forced / ignored axes."""
    with open(PATH, encoding="utf-8") as f:
        data = json.load(f)
    tables = {r["hash"]: r for r in _read(tsv_dir, "tables.tsv")}
    copies = {}
    for r in tables.values():
        srcs = [s for s in r["all_sources"].split(",") if s]
        for s in srcs:
            copies.setdefault(r["source"], set()).update(srcs)
    added = collections.Counter()

    def add(src, op):
        op = dict(op, phase=2, round=label)
        for s in sorted(copies.get(src, {src})):
            lst = data["tables"].setdefault(s, [])
            if not any(o.get("phase") == 2 and o.get("op") == op["op"] and o.get("cell") == op.get("cell")
                       and o.get("values") == op.get("values") and o.get("mode") == op.get("mode")
                       and o.get("axis") == op.get("axis") for o in lst):
                lst.append(op)
                added[op["op"]] += 1

    for r in _read(tsv_dir, "dead-frames.tsv"):
        if r["cell"] in ("off", "powerOn"):
            continue
        if r["class"] in ("malformed", "integrity") and _certain(r):
            add(r["source"], {"op": "drop_cell", "cell": r["cell"], "why": "%s: %s" % (r["class"], r["problem"][:90])})
        elif r["class"] == "glitch":
            # the audit's fix for this class (always "likely"): merge the spike, else drop the cell;
            # a glitch the merge left is dropped
            add(r["source"], {"op": "drop_cell", "cell": r["cell"], "why": "glitch left after the merge: %s" % r["problem"][:80]})
    for r in _read(tsv_dir, "wrong-state.tsv"):
        if _certain(r) and r["class"] in ("sends-off", "command", "mode", "temp", "fan", "swing", "same-frame-mode"):
            if "/" in r["cell"] and "*" not in r["cell"]:
                add(r["source"], {"op": "drop_cell", "cell": r["cell"], "why": "%s: %s" % (r["class"], r["problem"][:90])})
    ignored = collections.defaultdict(list)
    for r in _read(tsv_dir, "dead-steps.tsv"):
        if not _certain(r):
            continue
        if r["class"] in ("fan-ignored", "swing-ignored", "temp-ignored"):
            ignored[(r["source"], r["class"], r["cell"].split("/")[0])].append(r)
        elif r["class"] in ("temp-clamped", "option-substituted"):
            add(r["source"], {"op": "drop_cell", "cell": r["cell"], "why": "%s: %s" % (r["class"], r["problem"][:90])})
        elif r["class"] == "same-option" and r["cell"] == "-":
            m = re.match(r"labels (.+?) send the same (fan|swing) code", r["problem"])
            if m:
                labs = m.group(1).split("/")
                add(r["source"], {"op": "drop_values", "axis": m.group(2), "values": labs[1:],
                                  "why": "labels %s send one decoded %s code; %s kept" % (m.group(1), m.group(2), labs[0])})
    for (src, cls, mode), rows in sorted(ignored.items()):
        if cls == "temp-ignored":
            add(src, {"op": "temp_none", "mode": mode, "cells": [r["cell"] for r in rows],
                      "why": "protocol ignores temperature in %s mode (%d cells)" % (mode, len(rows))})
        else:
            axis = "fan" if cls == "fan-ignored" else "swing"
            m = re.search(r"always sends ([A-Za-z0-9]+)/", rows[0]["problem"])
            add(src, {"op": "axis_none", "mode": mode, "axis": axis, "keep": m.group(1).lower() if m else None,
                      "cells": [r["cell"] for r in rows],
                      "why": "protocol forces %s in %s mode (%d cells)" % (axis, mode, len(rows))})
    data["rounds"] = data.get("rounds", []) + [{"label": label, "added": dict(added)}]
    with open(PATH, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
    global _CACHE
    _CACHE = None
    return added


def write(tsv_dir=BASELINE, keep_rounds=True):
    out = generate(tsv_dir)
    if keep_rounds and os.path.exists(PATH):
        with open(PATH, encoding="utf-8") as f:
            old = json.load(f)
        if old.get("rounds"):
            out["rounds"] = old["rounds"]
            for src, lst in old["tables"].items():
                p2 = [o for o in lst if o.get("phase") == 2]
                if p2:
                    out["tables"].setdefault(src, []).extend(p2)
    with open(PATH, "w", encoding="utf-8") as f:
        json.dump(out, f, indent=1, ensure_ascii=False)
    return out


# ------------------------------------------------------------------------------------------ apply

_CACHE = None


def load():
    global _CACHE
    if _CACHE is None:
        if os.path.exists(PATH):
            with open(PATH, encoding="utf-8") as f:
                _CACHE = json.load(f)["tables"]
        else:
            _CACHE = {}
    return _CACHE


def _parse_cell(s):
    parts = s.split("/")
    if len(parts) != 4:
        return None
    m, fa, sw, t = parts
    return (m, fa, sw, t)


def _match(c, pat):
    m, fa, sw, t = pat
    if m not in ("*", c[0]):
        return False
    if fa not in ("-", "*") and fa != c[1]:
        if not ("|" in fa and c[1] in fa.split("|")):
            return False
    if sw not in ("-", "*") and sw != c[2]:
        return False
    if t not in ("-", "*"):
        if c[3] is None or abs(float(t) - c[3]) > 1e-6:
            return False
    return True


def ops_for(t):
    return load().get("%s:%s" % (t["source"], t["sourceRef"]), [])


def apply(t, stats, phase=1):
    """Apply the table's ops of one phase. Phase 1 (the frozen audit of pack 9a02) runs on the
    labels that audit saw; phase 2 (follow-up rounds of the in-build audit) runs after the class
    rules, on the labels this pipeline emits. -> False if the table is dropped."""
    ops = [o for o in ops_for(t) if o.get("phase", 1) == phase]
    if not ops:
        return True
    return _apply(t, stats, ops)


def has_phase(t, phase):
    return any(o.get("phase", 1) == phase for o in ops_for(t))


def _apply(t, stats, ops):
    """Apply ops to a cleaned stateful table (cells [m, fan, swing, temp, symbols], sigs aligned).
    -> False if the table is dropped. Ledger entries go to stats.extra['ledger']."""
    if not ops:
        return True
    led = stats.extra.setdefault("ledger", [])
    key = "%s:%s" % (t["source"], t["sourceRef"])

    def note(rule, detail, n=1):
        led.append([rule, key, detail, n])

    for op in ops:
        if op["op"] == "drop_table":
            stats.drop(t["source"], t["sourceRef"], "audit: " + op["why"])
            note("drop_table", op["why"])
            return False
    if t["kind"] != "table":
        return True
    cells = t["cells"]
    state_sigs = t["sigs"][1:1 + len(cells)]
    tail = t["sigs"][1 + len(cells):]
    alive = [True] * len(cells)

    orig = [tuple(c[:4]) for c in cells]  # every op refers to the labels as audited
    moved = set()                         # cells relabelled into another slot

    def where(pat):
        p = _parse_cell(pat)
        if p is None:
            return []
        return [i for i, c in enumerate(orig) if alive[i] and _match(c, p)]

    # power toggle
    for op in ops:
        if op["op"] == "power_toggle" and not t.get("on"):
            t["on"] = list(t["off"])
            tail = [t["sigs"][0]]
            note("power_toggle", op["why"])
        elif op["op"] == "rank_last":
            t["rankLast"] = op["why"]
            note("rank_last", op["why"])
    # drops
    for op in ops:
        if op["op"] == "drop_cell":
            hit = where(op["cell"])
            for i in hit:
                alive[i] = False
            note("drop_cell" if hit else "drop_cell(already gone)", op["why"].split(":")[0], len(hit) or 1)
    for op in ops:
        if op["op"] == "drop_values":
            ax = 1 if op["axis"] == "fan" else 2
            hit = [i for i, c in enumerate(orig) if alive[i] and c[ax] in op["values"]]
            for i in hit:
                alive[i] = False
            note("drop_values", op["why"], len(hit) or 1)
    # relabels, all at once per kind
    for kind in ("relabel_mode", "relabel_temp"):
        moves = {}
        for op in ops:
            if op["op"] != kind:
                continue
            for i in where(op["cell"]):
                if kind == "relabel_temp":
                    unit = "F" if t.get("fahrenheit") else "C"
                    if op.get("unit") and op["unit"] != unit:
                        moves[i] = None
                        continue
                    if cells[i][3] is None:
                        continue
                    moves[i] = float(op["to"])
                else:
                    moves[i] = op["to"]
        if not moves:
            continue
        modes = {c[0] for c in cells}
        pattern = {}
        for j, c in enumerate(cells):
            if alive[j]:
                pattern.setdefault(c[0], (c[1] != "", c[2] != "", c[3] is not None))
        temps = {c[3] for c in cells if c[3] is not None}
        lo, hi = (min(temps), max(temps)) if temps else (None, None)
        targets = collections.Counter()
        tgt = {}
        for i, v in moves.items():
            c = cells[i]
            if v is None:
                tgt[i] = None
                continue
            k = (v, c[1], c[2], c[3]) if kind == "relabel_mode" else (c[0], c[1], c[2], v)
            if kind == "relabel_mode" and (v not in modes or pattern.get(v) != (c[1] != "", c[2] != "", c[3] is not None)):
                k = None  # only into an existing mode with the same axes
            if kind == "relabel_temp" and not (lo - 1e-6 <= v <= hi + 1e-6):
                k = None  # outside the table's range (e.g. Kelon 16/17 wrapping to 32/33): drop
            tgt[i] = k
            if k is not None:
                targets[k] += 1
        held = {(c[0], c[1], c[2], c[3]) for j, c in enumerate(cells) if alive[j] and j not in moves}
        for i, k in tgt.items():
            if k is None or k in held or targets[k] > 1:
                alive[i] = False
                note(kind + "->drop", "target occupied or invalid")
            else:
                c = cells[i]
                cells[i] = [k[0], k[1], k[2], k[3], c[4]]
                moved.add(i)
                note(kind, "moved")
    # protocol-forced axes / ignored temperature per mode
    for op in ops:
        if op["op"] == "axis_none":
            ax = 1 if op["axis"] == "fan" else 2
            idx = [i for i, c in enumerate(orig) if alive[i] and i not in moved and c[0] == op["mode"] and c[ax] != ""]
            flagged = set()
            for pat in op.get("cells", []):
                flagged.update(where(pat))
            unflagged = {orig[i][ax] for i in set(idx) - flagged}
            # the audit lists the cells whose label differs from the forced value; the rest must
            # all carry one label (the forced one)
            if not idx or not flagged or len(unflagged) > 1 or (
                    unflagged and op.get("keep") and unflagged != {op["keep"]} and op["keep"] in {orig[i][ax] for i in idx}):
                note("axis_none(partial: not applied)", "%s %s" % (op["mode"], op["axis"]))
                continue
            vocab = t["fans"] if ax == 1 else t["swings"]
            keep = op.get("keep") if op.get("keep") in {cells[i][ax] for i in idx} else (
                next(iter(unflagged)) if unflagged else None)
            if keep is None:
                vals = [v for v in vocab if v in {cells[i][ax] for i in idx}]
                keep = "auto" if "auto" in vals else (vals[0] if vals else None)
            for i in idx:
                if cells[i][ax] != keep:
                    alive[i] = False
                else:
                    cells[i][ax] = ""
            note("axis_none", "%s %s keep %s" % (op["mode"], op["axis"], keep), len(idx))
        elif op["op"] == "temp_none":
            idx = [i for i, c in enumerate(orig) if alive[i] and i not in moved and c[0] == op["mode"] and c[3] is not None]
            flagged = set()
            for pat in op.get("cells", []):
                flagged.update(where(pat))
            # the audit lists the cells whose label differs from the temperature the protocol
            # sends; the unlisted ones must all carry that one temperature (fan mode: the decoder's
            # placeholder rule, any flagged cell suffices)
            unflagged = {orig[i][3] for i in set(idx) - flagged}
            if not idx or not flagged or (op["mode"] != "fan" and len(unflagged) > 1):
                note("temp_none(partial: not applied)", op["mode"])
                continue
            want = next(iter(unflagged)) if (unflagged and op["mode"] != "fan") else (
                75.0 if t.get("fahrenheit") else 24.0)
            best = {}
            for i in idx:
                k = (cells[i][1], cells[i][2])
                if k not in best or abs(cells[i][3] - want) < abs(cells[best[k]][3] - want):
                    best[k] = i
            keepset = set(best.values())
            for i in idx:
                if i in keepset:
                    cells[i][3] = None
                else:
                    alive[i] = False
            note("temp_none", op["mode"], len(idx))
    # table-wide swaps
    for op in ops:
        if op["op"] == "swap":
            ax = 1 if op["axis"] == "fan" else 2
            n = 0
            for i, c in enumerate(cells):
                if not alive[i]:
                    continue
                if c[ax] in (op["a"], op["b"]):
                    c[ax] = op["b"] if c[ax] == op["a"] else op["a"]
                    n += 1
            note("swap_" + op["axis"], "%s<->%s" % (op["a"], op["b"]), n)
    if all(alive):
        return True
    keep = [i for i in range(len(cells)) if alive[i]]
    t["cells"] = [cells[i] for i in keep]
    t["sigs"] = [t["sigs"][0]] + [state_sigs[i] for i in keep] + tail
    stats.count("audit_cells_removed", len(cells) - len(keep))
    if not t["cells"]:
        stats.drop(t["source"], t["sourceRef"], "audit: every state cell is wrong (dropped by the corrections)")
        led.append(["drop_table", "%s:%s" % (t["source"], t["sourceRef"]), "every state cell dropped", 1])
        return False
    return True
