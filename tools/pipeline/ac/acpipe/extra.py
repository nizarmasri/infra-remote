"""Reader for hand-off tables in extra/<source>/ (see INTERMEDIATE.md)."""
import glob
import gzip
import json
import os

from .util import EXTRA, log

SCHEMA = "infra.ac.table/1"


def _frame(v, what):
    if isinstance(v, str):
        try:
            return [abs(int(float(x))) for x in v.replace(",", " ").split()]
        except ValueError:
            raise ValueError("%s: not a list of numbers" % what)
    if isinstance(v, list):
        try:
            return [abs(int(x)) for x in v]
        except (TypeError, ValueError):
            raise ValueError("%s: not a list of numbers" % what)
    raise ValueError("%s: missing" % what)


def validate(t, meta):
    """Checks one table against INTERMEDIATE.md and converts frame strings to lists (in place)."""
    if not isinstance(t, dict):
        raise ValueError("table is not an object")
    if t.get("schema") != SCHEMA:
        raise ValueError("schema must be %r" % SCHEMA)
    for k in ("source", "sourceRef", "manufacturer"):
        if not isinstance(t.get(k), str) or not t[k].strip():
            raise ValueError("missing %s" % k)
    t.setdefault("license", meta.get("license", ""))
    t.setdefault("evidence", meta.get("evidence", "captured"))
    if t.get("quality") is None and meta.get("quality") is not None:
        t["quality"] = meta["quality"]
    kind = t.get("kind", "table")
    if kind == "buttons":
        bs = t.get("buttons")
        if not isinstance(bs, list) or not bs:
            raise ValueError("buttons table without buttons")
        for i, b in enumerate(bs):
            b["frame"] = _frame(b.get("frame"), "buttons[%d].frame" % i)
        return t
    if kind != "table":
        raise ValueError("kind must be table or buttons")
    t["off"] = _frame(t.get("off"), "off")
    st = t.get("states")
    if not isinstance(st, list) or not st:
        raise ValueError("no states")
    for i, s in enumerate(st):
        if not isinstance(s, dict) or not isinstance(s.get("mode"), str):
            raise ValueError("states[%d]: mode missing" % i)
        s.setdefault("fan", "")
        s.setdefault("swing", "")
        s["fan"] = "" if s["fan"] is None else str(s["fan"])
        s["swing"] = "" if s["swing"] is None else str(s["swing"])
        tv = s.get("temp")
        if tv is not None and not isinstance(tv, (int, float)):
            try:
                s["temp"] = float(tv)
            except (TypeError, ValueError):
                raise ValueError("states[%d]: temp not a number" % i)
        s["frame"] = _frame(s.get("frame"), "states[%d].frame" % i)
    return t


def sources():
    """-> {source_id: meta} for every extra/<source>/ with a SOURCE.json."""
    out = {}
    for d in sorted(glob.glob(os.path.join(EXTRA, "*"))):
        if not os.path.isdir(d):
            continue
        sid = os.path.basename(d)
        meta_path = os.path.join(d, "SOURCE.json")
        meta = {}
        if os.path.exists(meta_path):
            try:
                with open(meta_path, encoding="utf-8") as f:
                    meta = json.load(f)
            except Exception as e:
                log("extra %s: bad SOURCE.json (%s)" % (sid, e))
        meta.setdefault("title", sid)
        meta.setdefault("licenseClass", "unclear" if not meta.get("license") else "permissive")
        out[sid] = meta
    return out


def iter_tables(sid, stats):
    d = os.path.join(EXTRA, sid)
    meta = sources().get(sid, {})
    files = sorted(glob.glob(os.path.join(d, "*.json")) + glob.glob(os.path.join(d, "*.json.gz")))
    for path in files:
        name = os.path.basename(path)
        if name == "SOURCE.json":
            continue
        try:
            if path.endswith(".gz"):
                with gzip.open(path, "rt", encoding="utf-8") as f:
                    data = json.load(f)
            else:
                with open(path, encoding="utf-8") as f:
                    data = json.load(f)
        except Exception as e:
            stats.drop(sid, name, "unreadable: %s" % e)
            continue
        for i, t in enumerate(data if isinstance(data, list) else [data]):
            ref = name if not isinstance(data, list) else "%s#%d" % (name, i)
            try:
                validate(t, meta)
            except ValueError as e:
                stats.drop(sid, ref, "invalid: %s" % e)
                continue
            t["source"] = sid  # folder name wins
            yield t
