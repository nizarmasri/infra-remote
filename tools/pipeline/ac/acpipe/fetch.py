"""Stage `fetch`: resumable, retrying downloads into .cache/<source>/.

Each source gets its own directory. A source that cannot be fetched right now is reported and
skipped; the others continue. Archives are verified (sha256 when pinned, otherwise by opening them)
and extracted into a fresh sub-directory `x/` (tar: data filter, zip: path checks). Nothing that is
downloaded is ever executed.
"""
import hashlib
import os
import shutil
import subprocess
import tarfile
import time
import zipfile

from .util import CACHE, log


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _archive_ok(path):
    try:
        if path.endswith((".tar.gz", ".tgz")):
            with tarfile.open(path, "r:gz") as t:
                for _ in t:
                    pass
            return True
        if path.endswith(".zip"):
            with zipfile.ZipFile(path) as z:
                return z.testzip() is None
        return os.path.getsize(path) > 0
    except Exception:
        return False


def _verified(path, item):
    if not os.path.exists(path):
        return False
    if item.get("sha256"):
        return sha256_file(path) == item["sha256"]
    return _archive_ok(path)


class PermanentError(RuntimeError):
    """HTTP 4xx (wrong ref/path): retrying will not help."""


def _gh_error(stderr):
    msg = stderr.decode(errors="replace")[:300]
    if "HTTP 4" in msg and "HTTP 429" not in msg:
        return PermanentError("gh api: %s" % msg.strip())
    return RuntimeError("gh api failed: %s" % msg.strip())


def _download_once(item, dest):
    part = dest + ".part"
    if item["kind"] == "gh-tarball":
        # Not resumable (redirect to codeload); tarballs here are small.
        with open(part, "wb") as f:
            r = subprocess.run(["gh", "api", "repos/%s/tarball/%s" % (item["repo"], item["ref"])],
                               stdout=f, stderr=subprocess.PIPE, timeout=1800)
        if r.returncode != 0:
            raise _gh_error(r.stderr)
    elif item["kind"] == "gh-raw":
        with open(part, "wb") as f:
            r = subprocess.run(["gh", "api", "repos/%s/contents/%s?ref=%s" % (item["repo"], item["path"], item["ref"]),
                                "-H", "Accept: application/vnd.github.raw"],
                               stdout=f, stderr=subprocess.PIPE, timeout=600)
        if r.returncode != 0:
            raise _gh_error(r.stderr)
    elif item["kind"] == "url":
        r = subprocess.run(["curl", "-L", "--fail", "--silent", "--show-error", "--retry", "8",
                            "--retry-all-errors", "--retry-delay", "15", "-C", "-", "-o", part, item["url"]],
                           stderr=subprocess.PIPE, timeout=7200)
        if r.returncode == 22 and b"error: 4" in r.stderr and b"429" not in r.stderr:
            raise PermanentError("curl: %s" % r.stderr.decode(errors="replace")[:300])
        if r.returncode not in (0, 33):  # 33 = range not satisfiable (already complete)
            raise RuntimeError("curl failed (%d): %s" % (r.returncode, r.stderr.decode(errors="replace")[:300]))
    else:
        raise ValueError("unknown fetch kind %r" % item["kind"])
    if not _verified(part, item):
        if item.get("sha256") and os.path.exists(part):
            # A complete but wrong file: start over next attempt. A partial one is kept for -C.
            if os.path.getsize(part) >= item.get("size", 1 << 62):
                os.unlink(part)
        raise RuntimeError("verification failed for %s" % os.path.basename(dest))
    os.replace(part, dest)


def _extract(path, srcdir):
    xdir = os.path.join(srcdir, "x")
    marker = os.path.join(srcdir, ".x-" + os.path.basename(path))
    digest = sha256_file(path)
    sub = os.path.join(xdir, os.path.basename(path).split(".")[0])
    if os.path.exists(marker) and open(marker).read().strip() == digest and os.path.isdir(sub):
        return
    if os.path.exists(sub):
        shutil.rmtree(sub)
    os.makedirs(sub)
    if path.endswith((".tar.gz", ".tgz")):
        with tarfile.open(path, "r:gz") as t:
            t.extractall(sub, filter="data")
    elif path.endswith(".zip"):
        with zipfile.ZipFile(path) as z:
            for n in z.namelist():
                if n.startswith("/") or ".." in n.split("/"):
                    raise RuntimeError("unsafe zip entry %r" % n)
            z.extractall(sub)
    with open(marker, "w") as f:
        f.write(digest)


def fetch_source(sid, spec, attempts=6, forever=False):
    srcdir = os.path.join(CACHE, sid)
    os.makedirs(srcdir, exist_ok=True)
    ok = True
    for item in spec.get("fetch", []):
        dest = os.path.join(srcdir, item["file"])
        if _verified(dest, item):
            log("fetch %s: %s present" % (sid, item["file"]))
        else:
            delay, n = 15, 0
            while True:
                n += 1
                try:
                    log("fetch %s: downloading %s (attempt %d)" % (sid, item["file"], n))
                    _download_once(item, dest)
                    log("fetch %s: %s ok (%d bytes)" % (sid, item["file"], os.path.getsize(dest)))
                    break
                except PermanentError as e:
                    log("fetch %s: %s failed permanently: %s" % (sid, item["file"], e))
                    ok = False
                    break
                except Exception as e:  # network cut, rate limit, ...
                    log("fetch %s: %s failed: %s" % (sid, item["file"], e))
                    if not forever and n >= attempts:
                        ok = False
                        break
                    time.sleep(delay)
                    delay = min(delay * 2, 300)
            if not os.path.exists(dest):
                continue
        if item.get("extract", True) and dest.endswith((".tar.gz", ".tgz", ".zip")):
            _extract(dest, srcdir)
    return ok


def run(sources, only=None, forever=False):
    failed = []
    for sid, spec in sources.items():
        if only and sid not in only:
            continue
        if not fetch_source(sid, spec, forever=forever):
            failed.append(sid)
    if failed:
        log("fetch: NOT available right now: %s (cached data, if any, is still used)" % ", ".join(failed))
    return failed
