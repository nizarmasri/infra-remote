#!/usr/bin/env python3
"""Fetch the raw inputs of the AC generator into .cache/ (re-runnable, resumable).

Usage: python3 -I tools/pipeline/ac-gen/fetch.py [name ...]

Every item lands in its own directory under tools/pipeline/ac-gen/.cache/<name>/. Downloads are
retried for a long time (the connection drops for many minutes at a time) and resumed with
curl -C -. Nothing downloaded is ever executed: archives are only unpacked and read as data.
"""
import hashlib
import os
import subprocess
import sys
import tarfile
import time
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
CACHE = os.path.join(HERE, ".cache")

IREXT_MEDIA = "https://media.githubusercontent.com/media/irext/database/master"

# name -> list of items. kind url: plain download (Git LFS media host for IRext);
# kind gh: GitHub tarball through the authenticated gh CLI.
ITEMS = {
    "irext_data": [
        {"kind": "url", "file": "irext-binaries_20260929.zip",
         "url": IREXT_MEDIA + "/binaries/irext-binaries_20260929.zip",
         "sha256": "2dccd7c5fdc09d68eda10e864f1dc9da16c6b0e79402b665440f3edd39e89f79",
         "unzip": "bins"},
        {"kind": "url", "file": "irext-protocol_20260215.zip",
         "url": IREXT_MEDIA + "/binaries/irext-protocol_20260215.zip", "unzip": "protocols"},
        {"kind": "url", "file": "irext_db_20260929_sqlite3.db",
         "url": IREXT_MEDIA + "/db/irext_db_20260929_sqlite3.db",
         "sha256": "fc9507bb6a0bd65fb7d407b7a65287e66ccaa00f80067ae9cc7a425cdfaca571"},
    ],
    "irext_core": [
        {"kind": "gh", "repo": "irext/core", "ref": "471f968", "file": "core.tar.gz", "untar": "x"},
    ],
    # Ground truth for validation (captured state tables). MIT.
    "smartir": [
        {"kind": "gh", "repo": "smartHomeHub/SmartIR", "ref": "3dca407", "file": "smartir.tar.gz",
         "untar": "x", "members": "codes/climate/"},
    ],
    # Reference implementations for the stretch generators (read as documentation only; LGPL/GPL:
    # no code is copied, nothing is compiled or run).
    "irremoteesp8266": [
        {"kind": "ghfiles", "repo": "crankyoldgit/IRremoteESP8266",
         "ref": "8833210f93073b8f732130cf935e18693f93641b",  # tag v2.9.0
         "paths": ["src/ir_Fujitsu.h", "src/ir_Fujitsu.cpp", "src/ir_Daikin.h",
                   "src/ir_Daikin.cpp", "src/ir_Toshiba.h", "src/ir_Toshiba.cpp",
                   "src/IRremoteESP8266.h"]},
    ],
    "flipper_irdb": [
        {"kind": "gh", "repo": "Lucaslhm/Flipper-IRDB", "ref": "main", "file": "flipper_irdb.tar.gz",
         "untar": "x", "members": "/ACs/"},
    ],
}


def log(*a):
    print(*a, flush=True)


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def run_retry(cmd, attempts=200, wait=30):
    """Run cmd until it succeeds; the network may be gone for a long time."""
    for i in range(attempts):
        r = subprocess.run(cmd)
        if r.returncode == 0:
            return True
        log("  attempt %d failed (rc=%d), retrying in %ds" % (i + 1, r.returncode, wait))
        time.sleep(wait)
    return False


def fetch_files(d, it):
    """Single files through the contents API (raw), for references read as documentation."""
    for path in it["paths"]:
        dst = os.path.join(d, "files", path.replace("/", "__"))
        if os.path.exists(dst) and os.path.getsize(dst) > 0:
            continue
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        part = dst + ".part"
        while True:
            with open(part, "wb") as out:
                r = subprocess.run(["gh", "api", "repos/%s/contents/%s?ref=%s" % (
                    it["repo"], path, it["ref"]), "-H", "Accept: application/vnd.github.raw"],
                    stdout=out)
            if r.returncode == 0 and os.path.getsize(part) > 0:
                break
            log("  gh contents failed for %s, retrying in 30s" % path)
            time.sleep(30)
        os.replace(part, dst)
        log("  got", path)


def fetch_item(d, it):
    if it["kind"] == "ghfiles":
        return fetch_files(d, it)
    dst = os.path.join(d, it["file"])
    if os.path.exists(dst) and ("sha256" not in it or sha256(dst) == it["sha256"]):
        log("  have", it["file"])
    elif it["kind"] == "url":
        part = dst + ".part"
        ok = run_retry(["curl", "-L", "--fail", "--silent", "--show-error", "--retry", "8",
                        "--retry-all-errors", "--retry-delay", "15", "-C", "-", "-o", part, it["url"]])
        if not ok:
            raise SystemExit("download failed: " + it["url"])
        if "sha256" in it and sha256(part) != it["sha256"]:
            os.remove(part)
            raise SystemExit("sha256 mismatch: " + it["file"])
        os.replace(part, dst)
    else:
        part = dst + ".part"
        while True:
            with open(part, "wb") as out:
                r = subprocess.run(["gh", "api", "repos/%s/tarball/%s" % (it["repo"], it["ref"])],
                                   stdout=out)
            if r.returncode == 0 and os.path.getsize(part) > 1000:
                break
            log("  gh tarball failed, retrying in 30s")
            time.sleep(30)
        os.replace(part, dst)
    if "unzip" in it:
        out = os.path.join(d, it["unzip"])
        if not os.path.isdir(out):
            tmp = out + ".tmp"
            os.makedirs(tmp, exist_ok=True)
            with zipfile.ZipFile(dst) as z:
                for m in z.infolist():
                    name = m.filename
                    if name.startswith("/") or ".." in name.split("/"):
                        continue
                    z.extract(m, tmp)
            os.replace(tmp, out)
    if "untar" in it:
        out = os.path.join(d, it["untar"])
        if not os.path.isdir(out):
            tmp = out + ".tmp"
            os.makedirs(tmp, exist_ok=True)
            want = it.get("members")
            with tarfile.open(dst) as t:
                members = []
                for m in t.getmembers():
                    if not (m.isfile() or m.isdir()):
                        continue  # no links or devices from untrusted archives
                    if m.name.startswith("/") or ".." in m.name.split("/"):
                        continue
                    if want and want not in ("/" + m.name.split("/", 1)[-1] if "/" in m.name else ""):
                        if not m.isdir():
                            continue
                    members.append(m)
                t.extractall(tmp, members=members, filter="data")
            os.replace(tmp, out)


def main(names):
    os.makedirs(CACHE, exist_ok=True)
    for name in names or ITEMS:
        log("fetch", name)
        d = os.path.join(CACHE, name)
        os.makedirs(d, exist_ok=True)
        for it in ITEMS[name]:
            fetch_item(d, it)
    log("done")


if __name__ == "__main__":
    main(sys.argv[1:])
