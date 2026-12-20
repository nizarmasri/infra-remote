"""Independent data audit as a build stage (read-only use of tools/pipeline/ac-audit/).

The auditor's scripts (generic structure checks, gated protocol-family decoders, cross-table
matches; docs/review/ac-data-audit.md) analyse an export of the stateful code sets. This module
writes that export from work/merged.json (the same frames the pack stores, expanded to
microseconds, the same states lib-ac's TableAcRemote exposes), copies the auditor's scripts
unchanged into a sandbox (work/audit/sandbox, laid out like the repo so their relative paths
resolve there), runs them with `python3 -I`, and reads the fresh TSVs back:

    work/audit/sandbox/docs/review/ac-data-audit/*.tsv

Nothing under tools/pipeline/ac-audit/ or docs/review/ is written. Used for
  * the trust classes that order each brand's candidates (merge.rank_by_trust),
  * the build gate (gate()): off-equals-state, two modes sharing a frame, temperature fields that
    are not monotonic, layout outliers and toggle remotes without a power-on frame fail the build,
  * the "audit corrections" section of out/REPORT.md.
"""
import csv
import gzip
import json
import os
import shutil
import subprocess
import sys
import time
from collections import Counter, defaultdict

from .util import PIPE, ROOT, WORK, log

AUDITOR = os.path.join(ROOT, "tools", "pipeline", "ac-audit")
SANDBOX = os.path.join(WORK, "audit", "sandbox")
SCRIPTS = ["generic.py", "fam_a_check.py", "fam_b_check.py", "familycheck.py", "crossmatch.py", "consolidate.py"]
MODE_ORDER = ["cool", "heat", "dry", "fan", "auto"]


def _us(cs, sym):
    al = cs["alphabet"]
    return [al[x] for x in sym]


def _default_state(cs, axes):
    modes = cs["modes"]
    mode = "cool" if "cool" in modes else modes[0]
    fans, swings = cs["fans"], cs["swings"]
    dfan = "auto" if "auto" in fans else (fans[0] if fans else "")
    dsw = "off" if "off" in swings else (swings[0] if swings else "")
    want_t = 75.0 if cs["fahrenheit"] else 24.0
    hf, hs, ht = axes[mode]
    best = None
    for m, fa, sw, t, sym in cs["cells"]:
        if m != mode:
            continue
        cost = 0
        if hs and sw != dsw:
            cost += 10 ** 9
        if ht:
            cost += int(abs(2 * t - 2 * want_t) * 10000)
        if hf:
            fi = fans.index(fa) if fa in fans else 0
            cost += abs(fi - (fans.index(dfan) if dfan in fans else 0)) * 10
        if best is None or cost < best[0]:
            best = (cost, (m, fa if hf else dfan, sw if hs else dsw, t if ht else want_t), sym)
    return best[1], best[2]


def export_row(h, cs, refs):
    frames, index = [], {}

    def fid(us):
        k = tuple(us)
        if k not in index:
            index[k] = len(frames)
            frames.append(list(us))
        return index[k]

    modes = cs["modes"]
    axes = {}
    for m in modes:
        keys = [c for c in cs["cells"] if c[0] == m]
        axes[m] = [any(c[1] != "" for c in keys), any(c[2] != "" for c in keys), any(c[3] is not None for c in keys)]
    off = fid(_us(cs, cs["off"]))
    pon = fid(_us(cs, cs["on"])) if cs.get("on") else -1
    dstate, dsym = _default_state(cs, axes)
    dfr = _us(cs, dsym)
    if cs.get("on"):
        onf = _us(cs, cs["on"])
        if onf == dfr:
            pc_on = dfr
        else:
            total = sum(onf) - onf[-1] + 500000 + sum(dfr)
            pc_on = onf if total > 1900000 else onf[:-1] + [500000] + dfr
    else:
        pc_on = dfr
    pc_on_id = fid(pc_on)
    pc_off_id = off
    def_id = fid(dfr)
    states = []
    order = {m: i for i, m in enumerate(modes)}
    fo = {f: i for i, f in enumerate(cs["fans"])}
    so = {s: i for i, s in enumerate(cs["swings"])}
    for m, fa, sw, t, sym in sorted(cs["cells"], key=lambda c: (order[c[0]], fo.get(c[1], -1), so.get(c[2], -1),
                                                                -999 if c[3] is None else c[3])):
        hf, hs, ht = axes[m]
        states.append([m, fa if hf else "", sw if hs else "", t if ht else None, fid(_us(cs, sym))])
    temps = cs["temps"] or [24.0]
    return {"hash": h, "refs": refs, "carrier": cs["carrierHz"], "fahrenheit": cs["fahrenheit"],
            "min": min(temps), "max": max(temps), "step": cs["step"], "modes": modes, "fans": cs["fans"],
            "swings": cs["swings"], "axes": axes, "default": list(dstate) + [def_id], "off": off,
            "powerOn": pon, "pcOn": pc_on_id, "pcOff": pc_off_id, "states": states, "frames": frames}


def export(merged, out_dir):
    """Write codesets / entries / provenance in the auditor's export format."""
    os.makedirs(out_dir, exist_ok=True)
    sets = merged["codesets"]
    refs = defaultdict(list)
    head = {"sha256": "merged.json", "bytes": 0}
    with gzip.open(os.path.join(out_dir, "entries.jsonl.gz"), "wt", encoding="utf-8") as f:
        f.write(json.dumps(head) + "\n")
        for b in merged["brands"]:
            for rank, h in enumerate(b["codesets"]):
                cs = sets[h]
                ref = "%s/%s" % (b["slug"], h)
                refs[h].append(ref)
                f.write(json.dumps({"brand": b["slug"], "brandName": b["name"], "popularity": b["popularity"],
                                    "rank": rank + 1, "of": len(b["codesets"]), "ref": ref, "hash": h,
                                    "title": "%s AC %d" % (b["name"], rank + 1), "stateful": cs["kind"] == "table",
                                    "keyCount": len(cs["cells"]) if cs["kind"] == "table" else len(cs["buttons"]),
                                    "models": cs.get("models", [])}) + "\n")
    n = 0
    with gzip.open(os.path.join(out_dir, "codesets.jsonl.gz"), "wt", encoding="utf-8") as f:
        f.write(json.dumps(head) + "\n")
        for h in sorted(refs):
            cs = sets[h]
            if cs["kind"] != "table":
                continue
            f.write(json.dumps(export_row(h, cs, refs[h])) + "\n")
            n += 1
    prov = {h: {k: cs.get(k) for k in ("kind", "primarySource", "primaryRef", "sources", "evidence", "quality",
                                        "tier", "capped", "models")}
            for h, cs in sets.items()}
    with gzip.open(os.path.join(out_dir, "provenance.json.gz"), "wt", encoding="utf-8") as f:
        json.dump({"codesets": prov, "brands": merged["brands"]}, f)
    return n


def _sandbox():
    """Fresh copy of the auditor's scripts laid out like the repo; data it reads is linked."""
    if os.path.isdir(SANDBOX):
        shutil.rmtree(SANDBOX)
    sb_aud = os.path.join(SANDBOX, "tools", "pipeline", "ac-audit")
    os.makedirs(sb_aud)
    for fn in sorted(os.listdir(AUDITOR)):
        if fn.endswith(".py"):
            shutil.copy2(os.path.join(AUDITOR, fn), os.path.join(sb_aud, fn))
    # read-only inputs of load.irext_meta(): the IRext hand-off and the generator's validation
    os.makedirs(os.path.join(SANDBOX, "tools", "pipeline", "ac"))
    os.symlink(os.path.join(PIPE, "extra"), os.path.join(SANDBOX, "tools", "pipeline", "ac", "extra"))
    os.symlink(os.path.join(ROOT, "tools", "pipeline", "ac-gen"), os.path.join(SANDBOX, "tools", "pipeline", "ac-gen"))
    return sb_aud


def run(merged=None):
    """Export, run the auditor in the sandbox, return the TSV directory."""
    if merged is None:
        with open(os.path.join(WORK, "merged.json"), encoding="utf-8") as f:
            merged = json.load(f)
    if not os.path.isdir(AUDITOR):
        raise SystemExit("audit: %s is missing; the build gate needs the auditor's scripts" % AUDITOR)
    sb_aud = _sandbox()
    n = export(merged, os.path.join(SANDBOX, "lib-ac", "build", "audit"))
    log("audit: exported %d stateful code sets to the sandbox" % n)
    for s in SCRIPTS:
        t0 = time.time()
        r = subprocess.run([sys.executable, "-I", os.path.join(sb_aud, s)], cwd=sb_aud, capture_output=True, text=True)
        if r.returncode != 0:
            raise SystemExit("audit: %s failed:\n%s" % (s, (r.stderr or r.stdout)[-3000:]))
        log("audit: %s (%.0f s)" % (s, time.time() - t0))
    return tsv_dir()


def tsv_dir():
    return os.path.join(SANDBOX, "docs", "review", "ac-data-audit")


def read_tsv(name, d=None):
    with open(os.path.join(d or tsv_dir(), name), encoding="utf-8") as f:
        return list(csv.DictReader(f, delimiter="\t"))


# ----------------------------------------------------------------------------------- trust, gate

TRUST_NAMES = {1: "confirmed (decoder or captures)", 2: "consistent, unverified", 3: "findings remain"}
WAIVERS = os.path.join(PIPE, "audit_waivers.json")


def trust_classes(merged, d=None):
    """hash -> {trust 1/2/3, tier, family, gated, verified, dead, wrong, power}.
    1 = passes every certain check and is confirmed: a capture, or a gated protocol decoder reads
        it, or a captured table holds identical frames with the same labels;
    2 = passes every certain check but cannot be verified (IRext without decoder or capture
        match), or the audit cannot read its layout;
    3 = certain findings remain (dead, wrong or power cells), or an unproven defect (rank_last)."""
    tables = {r["hash"]: r for r in read_tsv("tables.tsv", d)}
    irx = {r["hash"]: r for r in read_tsv("irext-risk.tsv", d)}
    out = {}
    for h, cs in merged["codesets"].items():
        if cs["kind"] != "table":
            continue
        r = tables.get(h)
        if r is None:
            out[h] = {"trust": 2, "tier": "not exported"}
            continue
        tier = r["tier"].split(" (")[0]
        gated = r["gated"] == "True"
        verified = irx.get(h, {}).get("verified") == "True"
        captured = cs.get("evidence") == "captured"
        if tier == "pass":
            trust = 1 if (captured or gated or verified) else 2
        elif tier == "not auditable":
            trust = 2
        else:
            trust = 3
        if cs.get("rankLast"):
            trust = 3
        out[h] = {"trust": trust, "tier": r["tier"], "family": r["family"], "gated": gated,
                  "verified": verified, "dead": int(r["dead_cells"]), "wrong": int(r["wrong_cells"]),
                  "power": r["power"], "states": int(r["states"]), "rankLast": cs.get("rankLast")}
    return out


def reorder_brands(merged, trust):
    """Within each brand: transmit-rule violators last (as before), then trust class 1 > 2 > 3,
    keeping the merge order (evidence tier, own before family, score) inside a class."""
    sets = merged["codesets"]
    moved = 0
    for b in merged["brands"]:
        old = list(b["codesets"])
        def key(h):
            cs = sets[h]
            risk = 1 if cs.get("transmitRisk") else 0
            if cs["kind"] != "table":
                return (risk, 4, old.index(h))
            return (risk, trust.get(h, {}).get("trust", 2), old.index(h))
        b["codesets"] = sorted(old, key=key)
        if b["codesets"] != old:
            moved += 1
    return moved


def _waived():
    if not os.path.exists(WAIVERS):
        return {}
    with open(WAIVERS, encoding="utf-8") as f:
        w = json.load(f)
    return {(x["gate"], x["source"], x.get("cell", "*")): x["why"] for x in w.get("waivers", [])}


def gate(d=None):
    """Certain audit checks that must hold for every rebuild. -> [(gate, source, cell, problem)]."""
    v = []
    for r in read_tsv("power.tsv", d):
        if r["class"] in ("off-equals-state", "toggle-without-power-on"):
            v.append((r["class"], r["source"], r["cell"], r["problem"]))
        elif r["class"] == "off-is-on-state" and r["certainty"].startswith("certain"):
            v.append(("off-is-on-state", r["source"], r["cell"], r["problem"]))
    for r in read_tsv("wrong-state.tsv", d):
        if r["class"] == "same-frame-mode":
            v.append(("two-modes-one-frame", r["source"], r["cell"], r["problem"]))
        elif r["class"] == "temp" and r["certainty"].startswith("certain"):
            v.append(("temperature-not-as-labelled", r["source"], r["cell"], r["problem"]))
        elif r["class"] in ("sends-off", "command") and r["certainty"].startswith("certain"):
            v.append(("state-switches-off-or-toggles", r["source"], r["cell"], r["problem"]))
    for r in read_tsv("dead-frames.tsv", d):
        if r["class"] in ("malformed", "off-malformed") and r["certainty"].startswith("certain"):
            v.append(("layout-outlier", r["source"], r["cell"], r["problem"]))
    w = _waived()
    keep = []
    for g, src, cell, prob in v:
        if (g, src, cell) in w or (g, src, "*") in w:
            continue
        keep.append((g, src, cell, prob))
    return keep


def summary(d=None):
    """Counts per class of the fresh audit (for REPORT.md)."""
    out = {}
    for name in ("wrong-state.tsv", "dead-frames.tsv", "power.tsv", "dead-steps.tsv", "heuristic.tsv"):
        rows = read_tsv(name, d)
        out[name] = dict(Counter("%s|%s" % (r["class"], r["certainty"].split(" (")[0]) for r in rows))
    tiers = Counter(r["tier"].split(" (")[0] for r in read_tsv("tables.tsv", d))
    out["tiers"] = dict(tiers)
    return out


def first_candidates(merged, trust, n=40):
    """[(brand name, primary ref of the first candidate, trust class or 'simple')] for the n most
    popular brands."""
    out = []
    for b in sorted(merged["brands"], key=lambda b: (-b["popularity"], b["name"]))[:n]:
        h = b["codesets"][0]
        cs = merged["codesets"][h]
        if cs["kind"] != "table":
            out.append((b["name"], cs["primaryRef"], "simple"))
        else:
            out.append((b["name"], "%s %s" % (cs["primarySource"], cs["primaryRef"]), trust.get(h, {}).get("trust", "?")))
    return out
