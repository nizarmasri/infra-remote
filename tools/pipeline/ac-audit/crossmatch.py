"""Cross-table frame matching (protocol-agnostic evidence for checks 2, 4 and whole-table shifts).

Two tables that contain the very same frame (same layout, identical bits including checksums)
must give it the same meaning. For every pair of tables sharing >= 4 identical state frames, the
label differences of the shared frames are tallied: same label, temperature +k, other fan,
other swing, other mode. Pairs whose shared frames consistently disagree point at mislabelled
cells or a whole-table label shift in one of the two tables; captured tables are the reference.

python3 -I tools/pipeline/ac-audit/crossmatch.py   -> work/crossmatch.json.gz
"""
import gzip
import json
import os
import sys
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import common  # noqa: E402
import load  # noqa: E402


SWINGING = {"on", "auto", "vertical", "both", "swing"}


def swing_class(w):
    if not w:
        return None
    if w == "off":
        return "off"
    if w in SWINGING:
        return "swinging"
    return w


class Vocab:
    """Per table: how to compare fan / swing / temperature labels with another table."""

    def __init__(self, row):
        self.f = row["fahrenheit"]
        self.fans = list(row["fans"])
        lv = [x for x in self.fans if x != "auto"]
        self.rank = {x: i + 1 for i, x in enumerate(lv)}
        if "auto" in self.fans:
            self.rank["auto"] = 0
        sc = {swing_class(w) for w in row["swings"]}
        self.swing_ok = "off" in sc and "swinging" in sc

    def temp_c(self, t):
        if t is None:
            return None
        return (t - 32) * 5.0 / 9.0 if self.f else float(t)


def diff(a, b, va, vb):
    """Label difference between state a (table A) and b (table B), comparable parts only."""
    parts = []
    if a[0] != b[0]:
        parts.append("mode %s->%s" % (a[0], b[0]))
    if a[1] and b[1] and a[1] != b[1]:
        if va.fans == vb.fans:
            parts.append("fan %s->%s" % (a[1], b[1]))
        elif len(va.rank) == len(vb.rank) and va.rank.get(a[1]) != vb.rank.get(b[1]):
            parts.append("fan rank %s->%s" % (va.rank.get(a[1]), vb.rank.get(b[1])))
    if a[2] and b[2] and va.swing_ok and vb.swing_ok:
        ca, cb = swing_class(a[2]), swing_class(b[2])
        if ca in ("off", "swinging") and cb in ("off", "swinging") and ca != cb:
            parts.append("swing %s->%s" % (ca, cb))
    ta, tb = va.temp_c(a[3]), vb.temp_c(b[3])
    if ta is not None and tb is not None:
        tol = 0.01 if va.f == vb.f else 1.01
        if abs(ta - tb) > tol:
            d = tb - ta
            parts.append("temp %+g%s" % (round(d * (1.8 if va.f and vb.f else 1), 1), "F" if va.f and vb.f else "C"))
    return "; ".join(parts) or "same"


def main():
    head, rows = load.codesets()
    prov, _ = load.provenance()
    index = defaultdict(list)       # (sig, bits) -> [(hash, state)]
    tabs = {}
    vocab = {}
    for row in rows:
        t = common.Table(row)
        if not t.sig:
            continue
        tabs[t.hash] = t
        vocab[t.hash] = Vocab(row)
        for s in t.good:
            index[(t.sig, t.flat(s[4]))].append((t.hash, s[:4]))
        # off frames too (an off frame equal to another table's state is a finding)
        if t.dec[t.off]["sig"]:
            index[(t.dec[t.off]["sig"], t.flat(t.off))].append((t.hash, ("OFF", "", "", None)))
    pairs = defaultdict(Counter)
    examples = defaultdict(list)
    for key, lst in index.items():
        hs = {h for h, _ in lst}
        if len(hs) < 2:
            continue
        by = defaultdict(list)
        for h, s in lst:
            by[h].append(s)
        hl = sorted(by)
        for i in range(len(hl)):
            for j in range(i + 1, len(hl)):
                a, b = hl[i], hl[j]
                # compare each state of a with the closest-labelled state of b sharing the frame
                va, vb = vocab[a], vocab[b]
                for sa in by[a]:
                    best = min(by[b], key=lambda sb: (diff(sa, sb, va, vb) != "same", len(diff(sa, sb, va, vb))))
                    d = diff(sa, best, va, vb)
                    pairs[(a, b)][d] += 1
                    if d != "same" and len(examples[(a, b)]) < 6:
                        examples[(a, b)].append((t_label(sa), t_label(best), d))
    out = []
    for (a, b), c in pairs.items():
        n = sum(c.values())
        if n < 4:
            continue
        same = c.get("same", 0)
        out.append({"a": a, "b": b, "a_src": load.short_src(prov[a]), "b_src": load.short_src(prov[b]),
                    "a_ev": prov[a]["evidence"], "b_ev": prov[b]["evidence"], "shared": n, "same": same,
                    "diffs": dict(c), "examples": examples[(a, b)]})
    out.sort(key=lambda r: (r["same"] / r["shared"], -r["shared"]))
    # per-table relations with neighbours (>= 8 shared frames): agree or the dominant difference
    rel = defaultdict(list)
    for r in out:
        if r["shared"] < 8:
            continue
        frac = r["same"] / r["shared"]
        top = Counter({k: v for k, v in r["diffs"].items() if k != "same"}).most_common(1)
        dom = top[0][0] if top else "same"
        kind = "agree" if frac >= 0.9 else dom
        rel[r["a"]].append({"other": r["b"], "other_ev": r["b_ev"], "other_src": r["b_src"], "shared": r["shared"],
                            "same": r["same"], "relation": kind, "a_to_b": True})
        rel[r["b"]].append({"other": r["a"], "other_ev": r["a_ev"], "other_src": r["a_src"], "shared": r["shared"],
                            "same": r["same"], "relation": kind, "a_to_b": False})
    with gzip.open(os.path.join(load.WORK, "crossmatch.json.gz"), "wt") as f:
        json.dump({"pairs": out, "relations": rel}, f)
    print("pairs with >= 4 shared frames:", len(out))
    bad = [r for r in out if r["same"] < r["shared"]]
    print("pairs with label disagreements:", len(bad))
    for r in bad[:60]:
        top = Counter({k: v for k, v in r["diffs"].items() if k != "same"}).most_common(3)
        print("%s (%s) ~ %s (%s): shared %d, same %d, %s" % (r["a"], r["a_src"], r["b"], r["b_src"], r["shared"], r["same"], top))


def t_label(s):
    m, f, w, t = s
    return "%s/%s/%s/%s" % (m, f or "-", w or "-", "-" if t is None else ("%g" % t))


if __name__ == "__main__":
    main()
