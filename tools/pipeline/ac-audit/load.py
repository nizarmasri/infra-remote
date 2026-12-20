"""Loading the audit export (lib-ac/build/audit/*.jsonl.gz) and the provenance snapshot.

Standard library only. Run every script with `python3 -I`.

The export is written by the throwaway JVM test lib-ac/src/test/kotlin/audit/AcAuditExportTest.kt
from a frozen copy of the pack (lib-ac/build/audit/ac.pack). One line per distinct stateful code
set:
  hash, refs, carrier, fahrenheit, min, max, step, modes, fans, swings,
  axes {mode: [fan selectable, swing selectable, temp selectable]},
  default [mode, fan, swing, temp, frame], off, powerOn (-1 = none), pcOn, pcOff (frame ids of
  powerCommand(true/false, default)), states [[mode, fan|"", swing|"", temp|null, frame]],
  frames [[us...]] (unique patterns of the code set, trailing gap included).
"""
import glob
import gzip
import json
import os
import re

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
AUDIT = os.path.join(ROOT, "lib-ac", "build", "audit")
OUT = os.path.join(ROOT, "docs", "review", "ac-data-audit")
WORK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "work")


def read_jsonl(path):
    with gzip.open(path, "rt", encoding="utf-8") as f:
        head = json.loads(f.readline())
        rows = [json.loads(line) for line in f if line.strip()]
    return head, rows


def codesets():
    head, rows = read_jsonl(os.path.join(AUDIT, "codesets.jsonl.gz"))
    return head, rows


def entries():
    head, rows = read_jsonl(os.path.join(AUDIT, "entries.jsonl.gz"))
    return head, rows


def provenance():
    """hash -> {primarySource, primaryRef, sources, evidence, quality, tier, capped, ...}."""
    with gzip.open(os.path.join(AUDIT, "provenance.json.gz"), "rt") as f:
        d = json.load(f)
    return d["codesets"], d["brands"]


IRX = os.path.join(ROOT, "tools", "pipeline", "ac", "extra", "irext")
GENW = os.path.join(ROOT, "tools", "pipeline", "ac-gen", "out", "work")


def irext_meta():
    """binary -> {verdict, validation text, notes, quality, features, key_reason, best smartir}."""
    out = {}
    val = {}
    p = os.path.join(GENW, "validation.json")
    if os.path.exists(p):
        with open(p) as f:
            val = json.load(f).get("tables", {})
    feats = {}
    p = os.path.join(GENW, "irext_expanded.json.gz")
    if os.path.exists(p):
        with gzip.open(p, "rt") as f:
            x = json.load(f)
        for k, r in x.items():
            if isinstance(r, dict) and isinstance(r.get("proto"), dict):
                feats[k] = r["proto"].get("features", [])
    stats = {}
    p = os.path.join(GENW, "irext_emit_summary.json")
    if os.path.exists(p):
        with open(p) as f:
            stats = json.load(f).get("stats", {})
    for fn in glob.glob(os.path.join(IRX, "new_ac_*.json.gz")):
        with gzip.open(fn, "rt") as f:
            t = json.load(f)
        ref = t["sourceRef"]
        v = val.get(ref, {})
        out[ref] = {
            "verdict": v.get("verdict") or stats.get(ref, {}).get("verdict") or "none",
            "best": v.get("best"),
            "exact": v.get("exact"),
            "shared": v.get("shared"),
            "validation": t.get("validation", ""),
            "notes": t.get("notes", ""),
            "quality": t.get("quality"),
            "features": feats.get(ref, []),
            "key_reason": stats.get(ref, {}).get("key_reason"),
            "kind": t.get("kind", "table"),
            "manufacturer": t.get("manufacturer"),
        }
    return out


def source_class(p):
    """captured / decoded / generated for a provenance record."""
    return p.get("evidence") or "?"


def short_src(p):
    """'smartir 1068', 'irext new_ac_3022', 'gen fujitsu-arrah2e', 'flipper ACs/...'"""
    s = p.get("primarySource")
    r = p.get("primaryRef") or ""
    m = re.search(r"(\d+)\.json", r)
    if s in ("smartir", "smartir_lit") and m:
        return "%s %s" % (s, m.group(1))
    return "%s %s" % (s, r)


def brand_entries():
    """hash -> list of entry dicts (brand, rank, of, ref, models...)."""
    _, rows = entries()
    by = {}
    for e in rows:
        by.setdefault(e["hash"], []).append(e)
    return by
