#!/usr/bin/env python3
"""Frame structure check against captures: repeats and inter-section gaps.

validate.py compares bytes (and accepts any long OFF value as a gap); gen_protocols.py compares
bytes too. This script checks what the transmit limits depend on: for every delivered table with
a bit-exact capture partner (IRext match/partial, generated tables), a delivered state frame is
compared with captured frames of that partner:
  - entry count (a trailing gap ignored on both sides): equal, or the capture holds k whole
    copies (a protocol repeat the table does not send), or the table sends k copies;
  - every OFF entry of >= 5 ms: same index, size within 25 %.
Writes out/work/timingcheck.json. Standard library only; run as `python3 -I timingcheck.py`.
"""
import collections
import glob
import gzip
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import captures  # noqa: E402
import gen_protocols  # noqa: E402
import gen_irext  # noqa: E402

WORK = os.path.join(HERE, "out", "work")
EXTRA = os.path.normpath(os.path.join(HERE, "..", "ac", "extra"))
GAP = 5000
TOL = 0.25
SAMPLE = 12


def strip(frame):
    f = list(frame)
    while len(f) > 2 and f[0] > 20000:
        f = f[2:]  # capture noise before the first header (no real mark is this long)
    if len(f) % 2 == 0:
        f = f[:-1]  # ends with a gap: drop it (the pipeline appends its own trailing gap)
    return f


def gaps(f):
    """Inter-section gaps: long OFF entries after a data mark (not header spaces)."""
    return [(i, f[i]) for i in range(1, len(f), 2) if f[i] >= GAP and f[i - 1] < 2000]


def compare(frame, caps):
    d = strip(frame)
    cs = [strip(c) for c in caps[:SAMPLE]]
    n_cap = collections.Counter(len(c) for c in cs).most_common(1)[0][0]
    cs = [c for c in cs if len(c) == n_cap]
    res = {"entries": len(d), "captured_entries": n_cap, "gaps": [g for _, g in gaps(d)]}
    hdr = [[d[k], sorted(c[k] for c in cs)[len(cs) // 2]] for k in (0, 1)]
    res["header"] = hdr
    hdr_bad = any(abs(a - b) > TOL * b for a, b in hdr)
    if n_cap == len(d):
        cg = gaps(cs[0])
        dg = gaps(d)
        if [i for i, _ in cg] != [i for i, _ in dg]:
            res["status"] = "gap positions differ"
            res["captured_gaps"] = [g for _, g in cg]
            return res
        bad = []
        for k, (i, g) in enumerate(dg):
            cv = sorted(c[i] for c in cs)[len(cs) // 2]
            if abs(g - cv) > TOL * cv:
                bad.append([i, g, cv])
        res["captured_gaps"] = [sorted(c[i] for c in cs)[len(cs) // 2] for i, _ in dg]
        res["status"] = "ok" if not bad else "gap sizes differ"
        if hdr_bad:
            res["status"] = "header differs" if not bad else "header and gap sizes differ"
        if bad:
            res["bad_gaps"] = bad
        return res
    if n_cap > len(d) and (n_cap + 1) % (len(d) + 1) == 0:
        res["status"] = "capture has %d copies, table sends 1" % ((n_cap + 1) // (len(d) + 1))
    elif len(d) > n_cap and (len(d) + 1) % (n_cap + 1) == 0:
        res["status"] = "table sends %d copies, capture has 1" % ((len(d) + 1) // (n_cap + 1))
    else:
        res["status"] = "entry counts differ"
    return res


def main():
    smart = {s["ref"]: s for s in captures.load_smartir()}
    with open(os.path.join(WORK, "validation.json"), encoding="utf-8") as f:
        val = json.load(f)["tables"]
    out = {"irext": {}, "gen": {}}
    # IRext: the frame structure does not depend on the state or key, so any decoded state code
    # rendered with the binary's layout stands for the table (runs before emit, which reads it)
    recs = gen_irext.load_expanded()
    for ref, v in sorted(val.items()):
        rec = recs.get(ref)
        if v.get("verdict") not in ("match", "partial") or not rec or "error" in rec:
            continue
        code = next((c for st in rec["states"] for c in st["codes"].values()), None)
        if code is None:
            continue
        frame, _ = gen_irext.protocol_of(rec).timings(list(code))
        caps = [fr for (_, _, _, _, fr) in smart[v["best"]]["states"]]
        r = compare(frame, caps)
        r["partner"] = v["best"]
        out["irext"][ref] = r
    gs_path = os.path.join(WORK, "gen_summary.json")
    gsum = json.load(open(gs_path, encoding="utf-8")) if os.path.exists(gs_path) else {}
    for path in sorted(glob.glob(os.path.join(EXTRA, "gen", "*.json.gz"))):
        name = os.path.basename(path)[:-len(".json.gz")]
        gname, vid = name.split("-", 1)
        info = gsum.get("generators", {}).get(gname, {}).get(vid, {})
        with gzip.open(path, "rt", encoding="utf-8") as f:
            t = json.load(f)
        gen = {"fujitsu": gen_protocols.Fujitsu, "daikin": gen_protocols.Daikin}[gname]()
        per = {}
        for tab in info.get("tables", []):
            caps = [fr for (_, _, _, _, fr) in smart[tab[0]]["states"]
                    if (gen.identify(fr) or [None])[0] == vid]
            per[tab[0]] = compare(t["states"][0]["frame"], caps)
        out["gen"][name] = per
    st = collections.Counter(r["status"] for r in out["irext"].values())
    gst = collections.Counter(r["status"] for per in out["gen"].values() for r in per.values())
    out["summary"] = {"irext": dict(st), "gen": dict(gst)}
    tmp = os.path.join(WORK, "timingcheck.json.tmp")
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(out, f, indent=1)
    os.replace(tmp, os.path.join(WORK, "timingcheck.json"))
    print("irext:", dict(st))
    print("gen:", dict(gst))
    for ref, r in sorted(out["irext"].items()):
        if r["status"] != "ok":
            print("  %s vs %s: %s (entries %d/%d, gaps %s vs %s)" % (
                ref, r["partner"], r["status"], r["entries"], r["captured_entries"], r["gaps"],
                r.get("captured_gaps")))
    for name, per in out["gen"].items():
        for sref, r in per.items():
            if r["status"] != "ok":
                print("  %s vs %s: %s (entries %d/%d, gaps %s vs %s)" % (
                    name, sref, r["status"], r["entries"], r["captured_entries"], r["gaps"],
                    r.get("captured_gaps")))


if __name__ == "__main__":
    main()
