#!/usr/bin/env python3
"""Check decoded IRext code bytes against published AC protocol rules (independent evidence).

Usage: python3 -I tools/pipeline/ac-gen/speccheck.py   (after gen_irext.py expand + validate.py)

The rules are the public checksum / integrity rules of well-documented AC protocols (as
described in protocol write-ups and the IRremoteESP8266 documentation); they are independent of
the checksum descriptions inside the IRext binaries, which the port applies. A table "passes" a
rule when every one of its state frames and its off frame satisfy it.
"""
import collections
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import gen_irext as g  # noqa: E402
from protorules import RULES, family_name  # noqa: E402

OUT = os.path.join(g.WORK, "speccheck.json")


def main():
    recs = g.load_expanded()
    with open(os.path.join(g.WORK, "irext_emit_summary.json"), encoding="utf-8") as f:
        summary = json.load(f)
    fam = collections.defaultdict(lambda: {"tables": 0, "rules": collections.Counter(),
                                           "none": []})
    per_table = {}
    for ref in summary["emitted"]:
        st = summary["stats"][ref]
        if st.get("kind") != "table":
            continue
        rec = recs[ref]
        d = rec["proto"]["default"]
        name = family_name(d)
        if name is None:
            continue
        table, _, _ = g.build_table(rec, st["key"])
        codes = [list(r[4]) for r in table["rows"]] + [rec["off"]]
        passed = [k for k, fn in RULES.items() if all(fn(c) for c in codes)]
        per_table[ref] = {"family": name, "passed": passed}
        f_ = fam[name]
        f_["tables"] += 1
        for k in passed:
            f_["rules"][k] += 1
        if not passed:
            f_["none"].append(ref)
    out = {"families": {k: {"tables": v["tables"], "rules": dict(v["rules"]), "none": v["none"]}
                        for k, v in sorted(fam.items())},
           "tables": per_table}
    g.write_atomic_json(OUT, out)
    for k, v in sorted(fam.items()):
        print("%-45s tables %3d  rules %s  failing-all %s" % (k, v["tables"], dict(v["rules"]),
                                                             v["none"][:6]))


if __name__ == "__main__":
    main()
