"""Stage 1: resumable, retrying downloads into .cache/<source>/.

Every source is attempted in turn; a source that fails is re-queued behind the others with a growing
back-off, so an unreachable source never blocks the rest. Downloads are untrusted: they are only
read (tarfile with the 'data' extraction filter), never executed.
"""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import subprocess
import tarfile
import time

from .common import CACHE, load_sources, log


def _sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _gh_to_file(args, dest):
    tmp = dest + ".part"
    with open(tmp, "wb") as out:
        r = subprocess.run(["gh", "api", *args], stdout=out, stderr=subprocess.PIPE, timeout=1800)
    if r.returncode != 0 or os.path.getsize(tmp) == 0:
        raise RuntimeError(f"gh api {' '.join(args)} failed: {r.stderr.decode(errors='replace')[:300]}")
    os.replace(tmp, dest)


def _curl_to_file(url, dest):
    tmp = dest + ".part"
    r = subprocess.run(
        ["curl", "-L", "--fail", "--silent", "--show-error", "--retry", "8", "--retry-all-errors",
         "--retry-delay", "15", "--speed-limit", "2000", "--speed-time", "120",   # stalled: abort, resume later
         "-C", "-", "-o", tmp, url],
        stderr=subprocess.PIPE, timeout=7200)
    if r.returncode != 0:
        raise RuntimeError(f"curl {url} failed: {r.stderr.decode(errors='replace')[:300]}")
    os.replace(tmp, dest)


def _skip_member(source_id, name):
    parts = name.split("/")
    if source_id == "flipper_irdb":
        # Only the native folders are imported; _Converted_ is a 56 MB bulk conversion.
        return len(parts) > 1 and parts[1] in ("_Converted_", ".github")
    if source_id == "smartir":
        # only the media-player and fan code files (and the licence) are used here
        return not (len(parts) <= 2 or parts[1] == "LICENSE" or
                    (parts[1] == "codes" and (len(parts) == 2 or parts[2] in ("media_player", "fan"))))
    return False


def _extract(source_id, tar_path, dest_dir):
    new_dir = dest_dir + ".new"
    shutil.rmtree(new_dir, ignore_errors=True)
    os.makedirs(new_dir)
    top = None
    with tarfile.open(tar_path, "r:*") as tar:
        members = []
        for m in tar.getmembers():
            if top is None:
                top = m.name.split("/")[0]
            if _skip_member(source_id, m.name):
                continue
            if not (m.isfile() or m.isdir()):
                continue  # no links, devices or fifos from untrusted archives
            members.append(m)
        tar.extractall(new_dir, members=members, filter="data")
    shutil.rmtree(dest_dir, ignore_errors=True)
    os.replace(new_dir, dest_dir)
    return top


def _git_blob_sha(path):
    with open(path, "rb") as f:
        data = f.read()
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def _fetch_tree(sid, repo, ref, d):
    """Per-file download through the git tree + raw.githubusercontent.com. Resumable at file level:
    files already present with the right git blob hash are kept, so a cut only costs the file in flight."""
    import concurrent.futures
    import json as _json
    import urllib.parse
    r = subprocess.run(["gh", "api", f"repos/{repo}/commits/{ref}", "--jq", ".sha"],
                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300)
    sha = r.stdout.decode().strip()
    if r.returncode != 0 or len(sha) != 40:
        raise RuntimeError(f"cannot resolve {repo}@{ref}: {r.stderr.decode(errors='replace')[:200]}")
    tree_path = os.path.join(d, f"tree-{sha[:7]}.json")
    if not os.path.exists(tree_path):
        _gh_to_file([f"repos/{repo}/git/trees/{sha}?recursive=1"], tree_path)
    with open(tree_path) as f:
        tree = _json.load(f)
    if tree.get("truncated"):
        raise RuntimeError("tree listing truncated")
    top = f"{repo.replace('/', '-')}-{sha[:7]}"
    work = os.path.join(d, "partial", top)
    todo = []
    for e in tree["tree"]:
        if e["type"] != "blob" or _skip_member(sid, f"{top}/{e['path']}"):
            continue
        dest = os.path.normpath(os.path.join(work, e["path"]))
        if not dest.startswith(os.path.normpath(work) + os.sep):
            continue                                   # never write outside the cache
        if os.path.exists(dest) and _git_blob_sha(dest) == e["sha"]:
            continue
        todo.append((e["path"], e["sha"], dest))
    log(f"fetch: {sid} per-file mode, {len(todo)} files to download")

    def get(item):
        path, blob, dest = item
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        url = f"https://raw.githubusercontent.com/{repo}/{sha}/" + urllib.parse.quote(path)
        tmp = dest + ".part"
        rr = subprocess.run(["curl", "-L", "--fail", "--silent", "--retry", "5", "--retry-all-errors",
                             "--retry-delay", "5", "-o", tmp, url], stderr=subprocess.PIPE, timeout=600)
        if rr.returncode != 0 or _git_blob_sha(tmp) != blob:
            if os.path.exists(tmp):
                os.remove(tmp)
            return False
        os.replace(tmp, dest)
        return True

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
        failed = sum(1 for ok in ex.map(get, todo) if not ok)
    if failed:
        raise RuntimeError(f"{failed} files failed; progress kept, retry resumes")
    dest_dir = os.path.join(d, "src")
    shutil.rmtree(dest_dir, ignore_errors=True)
    os.makedirs(dest_dir)
    os.replace(work, os.path.join(dest_dir, top))
    shutil.rmtree(os.path.join(d, "partial"), ignore_errors=True)
    return top, sha


def fetch_source(src, from_file=None, attempt=1):
    sid = src["id"]
    d = os.path.join(CACHE, sid)
    os.makedirs(d, exist_ok=True)
    f = src["fetch"]
    meta = {"id": sid, "fetched": time.strftime("%Y-%m-%dT%H:%M:%S")}
    if f["kind"] == "gh_tarball":
        tar_path = os.path.join(d, "download.tar.gz")
        if from_file:
            # A tarball of the same repository fetched earlier by someone else (gh api output).
            shutil.copyfile(from_file, tar_path)
            meta["seeded_from"] = os.path.abspath(from_file)
        elif attempt > 1 or os.path.isdir(os.path.join(d, "partial")):
            # Tarballs cannot resume (GitHub ignores Range): after a failure go file by file.
            top, sha = _fetch_tree(sid, f["repo"], f["ref"], d)
            meta.update(repo=f["repo"], ref=f["ref"], top=top, commit=sha, mode="per-file")
            with open(os.path.join(d, "meta.json"), "w") as fp:
                json.dump(meta, fp, indent=1)
            return meta
        else:
            _gh_to_file([f"repos/{f['repo']}/tarball/{f['ref']}"], tar_path)
        top = _extract(sid, tar_path, os.path.join(d, "src"))
        meta.update(repo=f["repo"], ref=f["ref"], top=top, sha256=_sha256(tar_path))
        os.remove(tar_path)  # extracted copy is what the parser reads
    elif f["kind"] == "gh_files":
        files_dir = os.path.join(d, "files")
        os.makedirs(files_dir, exist_ok=True)
        got = []
        for repo, ref, path, name in f["files"]:
            dest = os.path.join(files_dir, name)
            _gh_to_file([f"repos/{repo}/contents/{path}?ref={ref}", "-H", "Accept: application/vnd.github.raw"], dest)
            got.append(name)
        meta.update(files=got)
    elif f["kind"] == "url":
        dest = os.path.join(d, f["name"])
        if from_file:
            shutil.copyfile(from_file, dest + ".part")
            os.replace(dest + ".part", dest)
            meta["seeded_from"] = os.path.abspath(from_file)
        else:
            _curl_to_file(f["url"], dest)   # resumable: curl -C - continues a .part after a cut
        digest = _sha256(dest)
        if f.get("sha256") and digest != f["sha256"]:
            os.remove(dest)
            raise RuntimeError(f"sha256 mismatch for {sid}: {digest}")
        meta.update(url=f["url"], sha256=digest)
        if f.get("extract"):
            meta.update(top=_extract(sid, dest, os.path.join(d, "src")))
    else:
        raise ValueError(f"unknown fetch kind {f['kind']}")
    with open(os.path.join(d, "meta.json"), "w") as fp:
        json.dump(meta, fp, indent=1)
    return meta


def persist(src):
    """Copies what later stages need from a download (snapshot metadata, licence text) out of .cache into
    data/sources/<id>/, so that report and attribution survive deleting the downloads."""
    import glob
    from .common import DATA
    sid = src["id"]
    d = os.path.join(CACHE, sid)
    out = os.path.join(DATA, "sources", sid)
    os.makedirs(out, exist_ok=True)
    if os.path.exists(os.path.join(d, "meta.json")):
        shutil.copyfile(os.path.join(d, "meta.json"), os.path.join(out, "meta.json"))
    for lic in glob.glob(os.path.join(d, "src", "*", "LICENSE*")) + glob.glob(os.path.join(d, "LICENSE*")):
        if os.path.isfile(lic):
            shutil.copyfile(lic, os.path.join(out, os.path.basename(lic)))
    lf = src.get("fetch", {}).get("licence_file")
    if lf and not glob.glob(os.path.join(out, "LICENSE*")):
        repo, ref, path = lf
        try:
            _gh_to_file([f"repos/{repo}/contents/{path}?ref={ref}", "-H", "Accept: application/vnd.github.raw"],
                        os.path.join(out, "LICENSE"))
        except Exception as e:  # network: retried on the next fetch
            log(f"fetch: licence of {sid} not fetched yet ({e})")


def missing_sources():
    """Enabled sources that must be downloaded but have no complete copy in .cache."""
    return [s["id"] for s in load_sources()
            if s.get("enabled", True) and s.get("fetch", {}).get("kind", "none") != "none"
            and not is_fetched(s["id"])]


def is_fetched(sid):
    return os.path.exists(os.path.join(CACHE, sid, "meta.json"))


def run(only=None, max_wait_s=4 * 3600, refresh=False, from_file=None):
    sources = [s for s in load_sources() if s.get("enabled", True) and (not only or s["id"] in only)
               and s.get("fetch", {}).get("kind", "none") != "none"]
    if from_file:
        if len(sources) != 1:
            raise SystemExit("--from-file needs exactly one source id")
        meta = fetch_source(sources[0], from_file=from_file)
        persist(sources[0])
        log(f"fetch: {sources[0]['id']} seeded from {from_file}: {meta.get('top', '')}")
        return True
    queue = [s for s in sources if refresh or not is_fetched(s["id"])]
    for s in sources:
        if s not in queue:
            log(f"fetch: {s['id']} already cached (use --refresh to re-download)")
            persist(s)
    attempts = {}
    next_try = {}
    start = time.time()
    while queue:
        progressed = False
        for s in list(queue):
            sid = s["id"]
            if time.time() < next_try.get(sid, 0):
                continue
            attempts[sid] = attempts.get(sid, 0) + 1
            try:
                log(f"fetch: {sid} attempt {attempts[sid]}")
                meta = fetch_source(s, attempt=attempts[sid])
                log(f"fetch: {sid} ok {meta.get('top', '')}")
                persist(s)
                queue.remove(s)
                progressed = True
            except Exception as e:  # network cut, rate limit, broken archive...
                delay = min(600, 15 * 2 ** min(attempts[sid] - 1, 6))
                next_try[sid] = time.time() + delay
                log(f"fetch: {sid} failed ({e}); retry in {delay}s")
        if queue and not progressed:
            if time.time() - start > max_wait_s:
                log("fetch: giving up for now on " + ", ".join(s["id"] for s in queue) +
                    " (cached copies, if any, are still used; re-run fetch later)")
                return False
            time.sleep(5)
    return True
