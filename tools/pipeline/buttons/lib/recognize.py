"""Raw-capture recognizer hook.

The protocol engineer provides a Gradle task in `:ir` that reads JSON Lines of raw signals
    {"id": str, "carrierHz": int, "pattern": [µs, ...]}
and writes, for each signal it can identify, the canonical protocol + parameters (emitted only when
re-encoding with the production encoder reproduces the capture within tolerance).

Pipeline side:
  1. `export`  - every unique raw command of work/normalized.json.gz -> work/raw_signals.jsonl
  2. `run`     - invoke the tool if configured (sources.json "recognizer", or env RECOGNIZER_TASK) ->
                 work/raw_recognized.jsonl
  3. `apply`   - merge.run() replaces recognized raw commands by protocol commands before clustering, so
                 IRext / Flipper raw captures merge with protocol-parametric sources and pack compactly.
"""
from __future__ import annotations

import hashlib
import json
import os
import shlex
import subprocess

from .common import HERE, ROOT, WORK, log, read_json
from .signals import _canon_params

SIGNALS = os.path.join(WORK, "raw_signals.jsonl")
RESULTS = os.path.join(WORK, "raw_recognized.jsonl")


def raw_id(cmd):
    _, carrier, first, rep = cmd
    h = hashlib.sha1(json.dumps([carrier, first, rep], separators=(",", ":")).encode()).hexdigest()
    return h[:16]


def export(records=None):
    if records is None:
        records = read_json(os.path.join(WORK, "normalized.json.gz"))
    seen = {}
    for r in records:
        for k, label, cmd, _ in r["buttons"]:
            if cmd[0] == "R":
                i = raw_id(cmd)
                if i not in seen:
                    # One press as captured. When `first` already ends with the repeating frame (one frame
                    # collapsed by clean_raw, or a lead-in + frame) the repeat is not sent again: the
                    # capture alone cannot tell a full-frame repeat from a ditto, so the recognizer
                    # applies its defaults (NEC1 for NEC, as irdb does).
                    rep = list(cmd[3]) if cmd[3] else []
                    if rep and cmd[2][-len(rep):] == rep:
                        rep = []        # `first` already ends with the repeating frame
                    pattern = list(cmd[2]) + rep
                    seen[i] = {"id": i, "carrierHz": cmd[1], "pattern": pattern}
    tmp = SIGNALS + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        for i in sorted(seen):
            f.write(json.dumps(seen[i], separators=(",", ":")) + "\n")
    os.replace(tmp, SIGNALS)
    log(f"recognize: exported {len(seen)} unique raw signals -> {SIGNALS}")
    return len(seen)


def _config():
    with open(os.path.join(HERE, "sources.json"), encoding="utf-8") as f:
        cfg = json.load(f).get("recognizer") or {}
    task = os.environ.get("RECOGNIZER_TASK") or cfg.get("gradle_task")
    args = cfg.get("args", ["-Pin={in}", "-Pout={out}"])
    return task, args


def run_tool():
    task, args = _config()
    if not task:
        log("recognize: no recognizer configured yet (sources.json 'recognizer.gradle_task'); raw signals stay raw")
        return False
    argv = ["./gw", task] + [a.format(**{"in": SIGNALS, "out": RESULTS}) for a in args]
    log("recognize: running " + " ".join(shlex.quote(a) for a in argv))
    r = subprocess.run(argv, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=3600)
    tail = r.stdout.decode(errors="replace")[-1500:]
    if r.returncode != 0:
        log("recognize: tool failed; raw signals stay raw\n" + tail)
        return False
    log("recognize: tool finished")
    return True


def load_results():
    if not os.path.exists(RESULTS):
        return {}
    out = {}
    with open(RESULTS, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            try:
                o = json.loads(line)
                proto = o.get("protocol")
                if not proto:
                    continue
                split = o.get("split") or {}
                if int(split.get("unmatchedEntries", 0)) > 2:
                    continue          # part of the capture is unexplained: keep the raw original
                params = {k: int(v) for k, v in (o.get("params") or {}).items() if k != "T"}
            except (ValueError, KeyError, TypeError, AttributeError):
                continue
            proto, params = _canon_params(proto, params)
            out[o["id"]] = ["P", proto, params]
    return out


def apply(records):
    """Replaces recognized raw commands in normalized records (in place). Returns count."""
    results = load_results()
    if not results:
        return 0
    n = 0
    for r in records:
        for b in r["buttons"]:
            if b[2][0] == "R":
                p = results.get(raw_id(b[2]))
                if p:
                    b[2] = p
                    n += 1
    return n


def run():
    """Returns False when a recognizer is configured but failed (the caller then stops: packing without
    it would silently ship a bigger, less merged library)."""
    export()
    task, _ = _config()
    ok = run_tool() or not task
    log(f"recognize: {len(load_results())} signals recognized so far")
    return ok
