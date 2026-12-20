"""Stage 2: one adapter per source into a common intermediate form.

Output: work/parsed/<source>.json.gz, a list of records:
    {"src": source id, "file": path inside the source, "brand": raw brand, "type": raw device type,
     "models": [model / remote names], "fns": [function, ...]}
A function is {"n": source name, "cmd": command} where command is source-native:
    ["irdb", protocol, D, S, F]                         (irdb CSV row)
    ["flp", protocol, address(int), command(int)]       (Flipper parsed signal)
    ["raw", frequency, [durations...]]                  (raw capture)
"""
from __future__ import annotations

import csv
import io
import os
import re

from .common import CACHE, WORK, load_sources, log, write_json_atomic


def _src_root(sid):
    d = os.path.join(CACHE, sid, "src")
    if not os.path.isdir(d):
        return None
    subs = [x for x in os.listdir(d) if os.path.isdir(os.path.join(d, x))]
    return os.path.join(d, subs[0]) if len(subs) == 1 else d


# ---------------------------------------------------------------- irdb (CSV)

def parse_irdb(sid):
    root = _src_root(sid)
    if not root:
        return None
    codes = os.path.join(root, "codes")
    records = []
    bad = 0
    for brand in sorted(os.listdir(codes)):
        bdir = os.path.join(codes, brand)
        if not os.path.isdir(bdir):
            continue
        for dtype in sorted(os.listdir(bdir)):
            tdir = os.path.join(bdir, dtype)
            if not os.path.isdir(tdir):
                continue
            for fn in sorted(os.listdir(tdir)):
                if not fn.endswith(".csv"):
                    continue
                path = os.path.join(tdir, fn)
                with open(path, encoding="utf-8", errors="replace", newline="") as f:
                    text = f.read()
                fns = []
                for row in csv.reader(io.StringIO(text)):
                    if not row or row[0] == "functionname":
                        continue
                    if len(row) < 5:
                        bad += 1
                        continue
                    # function names may contain commas: the last four columns are fixed.
                    name = ",".join(row[:-4]).strip()
                    proto, d, s, fnum = (x.strip() for x in row[-4:])
                    try:
                        d, s, fnum = int(d), int(s), int(fnum)
                    except ValueError:
                        bad += 1
                        continue
                    if not name or not proto:
                        bad += 1
                        continue
                    fns.append({"n": name, "cmd": ["irdb", proto, d, s, fnum]})
                if not fns:
                    continue
                models = []
                if dtype.startswith("Unknown_") and len(dtype) > 8:
                    models.append(dtype[8:])
                records.append({"src": sid, "file": f"{brand}/{dtype}/{fn}", "brand": brand,
                                "type": dtype, "models": models, "fns": fns})
    log(f"parse irdb: {len(records)} files, {sum(len(r['fns']) for r in records)} rows, {bad} malformed rows")
    return records


# ---------------------------------------------------------------- Flipper .ir

def _hex_le(s):
    """'EE 87 00 00' -> 0x87EE (little-endian 32-bit)."""
    parts = s.split()
    if not parts or len(parts) > 8:
        raise ValueError(s)
    v = 0
    for i, p in enumerate(parts):
        b = int(p, 16)
        if not 0 <= b <= 255:
            raise ValueError(s)
        v |= b << (8 * i)
    return v


def parse_ir_text(text):
    """Parses a Flipper .ir file. Returns (header comments, [signal dict])."""
    comments = []
    signals = []
    cur = {}
    pending_comments = []

    def flush():
        nonlocal cur
        if cur.get("name"):
            cur["_comments"] = list(pending_comments)
            signals.append(cur)
            pending_comments.clear()
        cur = {}

    for line in text.splitlines():
        line = line.strip()
        if not line:
            continue
        if line.startswith("#"):
            c = line[1:].strip()
            if cur:
                flush()
            if c:
                pending_comments.append(c)
                if not signals:
                    comments.append(c)
            continue
        if ":" not in line:
            continue
        k, v = line.split(":", 1)
        k = k.strip().lower()
        v = v.strip()
        if k == "name" and cur.get("name"):
            flush()
        if k in ("filetype", "version"):
            continue
        cur[k] = v
    flush()
    return comments, signals


def signal_to_cmd(sig):
    t = sig.get("type", "").lower()
    if t == "parsed":
        proto = sig.get("protocol", "")
        a = _hex_le(sig.get("address", ""))
        c = _hex_le(sig.get("command", ""))
        return ["flp", proto, a, c]
    if t == "raw":
        freq = int(float(sig.get("frequency", "38000")))
        data = [int(x) for x in sig.get("data", "").split()]
        if not data:
            raise ValueError("empty raw")
        return ["raw", freq, data]
    raise ValueError(f"unknown signal type {t!r}")


_MODEL_RE = re.compile(r"^(?:model|models|remote|remote model|device|tv model|model no\.?)\s*[:=]\s*(.+)$", re.I)


def _flipper_cutoff():
    from .common import DATA
    paths, blobs = set(), set()
    path = os.path.join(DATA, "flipper_irdb_2319685.txt")
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            for line in f:
                if line.startswith("#") or not line.strip():
                    continue
                sha, _, pth = line.rstrip("\n").partition(" ")
                paths.add(pth)
                blobs.add(sha)
    return paths, blobs


def parse_flipper_irdb(sid):
    import hashlib
    root = _src_root(sid)
    if not root:
        return None
    cut_paths, cut_blobs = _flipper_cutoff()
    records = []
    bad = 0
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = sorted(d for d in dirnames if not d.startswith((".", "_")))
        rel = os.path.relpath(dirpath, root)
        parts = [] if rel == "." else rel.split(os.sep)
        for fn in sorted(filenames):
            if not fn.lower().endswith(".ir") or len(parts) < 1:
                continue
            dtype = parts[0]
            brand = parts[1] if len(parts) >= 2 else os.path.splitext(fn)[0].split("_")[0]
            path = os.path.join(dirpath, fn)
            with open(path, "rb") as f:
                raw = f.read()
            text = raw.decode("utf-8", errors="replace")
            blob = hashlib.sha1(b"blob %d\0" % len(raw) + raw).hexdigest()
            relpath = os.path.join(rel, fn).replace(os.sep, "/")
            legacy = relpath in cut_paths or blob in cut_blobs or not cut_paths
            comments, sigs = parse_ir_text(text)
            fns = []
            for s in sigs:
                try:
                    fns.append({"n": s["name"], "cmd": signal_to_cmd(s)})
                except (ValueError, KeyError):
                    bad += 1
            if not fns:
                continue
            models = []
            stem = os.path.splitext(fn)[0]
            # "Samsung_AA59-00786A" -> "AA59-00786A"; sub-folders below the brand are series names.
            m = stem
            bnorm = re.sub(r"[^a-z0-9]", "", brand.lower())
            for sep in ("_", " ", "-"):
                head, _, tail = stem.partition(sep)
                if tail and re.sub(r"[^a-z0-9]", "", head.lower()) == bnorm:
                    m = tail
                    break
            if m and re.sub(r"[^a-z0-9]", "", m.lower()) != bnorm:
                models.append(m.replace("_", " ").strip())
            for c in comments[:12]:
                mm = _MODEL_RE.match(c)
                if mm:
                    for x in re.split(r"[,;/]| and ", mm.group(1)):
                        x = x.strip()
                        if 2 <= len(x) <= 40:
                            models.append(x)
            records.append({"src": sid, "file": relpath, "brand": brand, "type": dtype,
                            "subdirs": parts[2:], "models": models, "fns": fns,
                            "comments": comments[:6], "legacy": legacy})
    log(f"parse flipper_irdb: {len(records)} files ({sum(1 for r in records if not r['legacy'])} CC0, "
        f"{sum(1 for r in records if r['legacy'])} pre-cut-off), {sum(len(r['fns']) for r in records)} signals, "
        f"{bad} bad signals")
    return records


def parse_flipper_universal(sid):
    d = os.path.join(CACHE, sid, "files")
    if not os.path.isdir(d):
        return None
    records = []
    for fn in sorted(os.listdir(d)):
        if not fn.endswith(".ir"):
            continue
        with open(os.path.join(d, fn), encoding="utf-8", errors="replace") as f:
            _, sigs = parse_ir_text(f.read())
        fns = []
        for i, s in enumerate(sigs):
            try:
                fns.append({"n": s["name"], "cmd": signal_to_cmd(s), "i": i})
            except (ValueError, KeyError):
                pass
        kind = fn.split("_", 1)[1].rsplit(".", 1)[0]  # tv, audio, projector(s), fans, bluray_dvd
        records.append({"src": sid, "file": fn, "brand": "", "type": kind, "models": [], "fns": fns})
    log(f"parse flipper_universal: {len(records)} lists, {sum(len(r['fns']) for r in records)} signals")
    return records


ADAPTERS = {
    "irdb": parse_irdb,
    "flipper_irdb": parse_flipper_irdb,
    "flipper_universal": parse_flipper_universal,
}


def run():
    from . import extra_sources  # optional adapters for additional sources
    ADAPTERS.update(extra_sources.ADAPTERS)
    sources = load_sources()
    enabled_subsets = {s.get("subset_of") for s in sources if s.get("enabled", True) and s.get("subset_of")}
    for src in sources:
        sid = src["id"]
        if src.get("subset_of"):
            continue                   # parsed together with its parent source
        out = os.path.join(WORK, "parsed", f"{sid}.json.gz")
        if not src.get("enabled", True) and sid not in enabled_subsets:
            if os.path.exists(out):
                os.remove(out)
            continue
        fn = ADAPTERS.get(sid)
        if not fn and src.get("role") == "crosscheck":
            continue
        if not fn:
            log(f"parse: no adapter for {sid}")
            continue
        recs = fn(sid)
        if recs is None:
            log(f"parse: {sid} not fetched yet; skipped")
            continue
        write_json_atomic(out, recs, compress=True)
