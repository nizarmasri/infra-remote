"""Shared paths, logging and small helpers."""
import json
import os
import sys
import tempfile
import time

PIPE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # tools/pipeline/ac
ROOT = os.path.abspath(os.path.join(PIPE, "..", "..", ".."))  # project root
CACHE = os.path.join(PIPE, ".cache")
WORK = os.path.join(PIPE, "work")
OUT = os.path.join(PIPE, "out")
EXTRA = os.path.join(PIPE, "extra")
PACK_PATH = os.path.join(ROOT, "app", "src", "main", "assets", "irdb", "ac.pack")
FIXTURE_PATH = os.path.join(ROOT, "lib-ac", "src", "test", "resources", "ac-fixture.json")

_t0 = time.time()


def log(*args):
    print("[%6.1fs]" % (time.time() - _t0), *args, file=sys.stderr, flush=True)


def load_json(path):
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def load_json_lenient(path):
    """JSON with tolerated trailing commas (some source files have them)."""
    with open(path, "r", encoding="utf-8-sig", errors="replace") as f:
        text = f.read()
    try:
        return json.loads(text)
    except json.JSONDecodeError:
        import re
        fixed = re.sub(r",(\s*[}\]])", r"\1", text)
        return json.loads(fixed)


def atomic_write_bytes(path, data, tmpdir=None):
    """Write to a temp file (in tmpdir, default OUT) then move into place atomically."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmpdir = tmpdir or OUT
    os.makedirs(tmpdir, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".tmp-", dir=tmpdir)
    try:
        with os.fdopen(fd, "wb") as f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
        os.chmod(tmp, 0o644)
        os.replace(tmp, path)
    except BaseException:
        try:
            os.unlink(tmp)
        except OSError:
            pass
        raise


def atomic_write_json(path, obj, indent=None, tmpdir=None):
    data = json.dumps(obj, indent=indent, ensure_ascii=False, sort_keys=False, separators=None if indent else (",", ":"))
    atomic_write_bytes(path, data.encode("utf-8"), tmpdir=tmpdir or os.path.dirname(path))


def load_sources():
    return load_json(os.path.join(PIPE, "sources.json"))["sources"]


def enabled_sources():
    return {k: v for k, v in load_sources().items() if v.get("enabled", True)}
