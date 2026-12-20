#!/usr/bin/env python3
"""Button-device library pipeline (TVs, set-top boxes/players, projectors, audio, fans).

Usage (always from anywhere, always isolated):
    python3 -I tools/pipeline/buttons/build.py fetch [--refresh] [source ...]
    python3 -I tools/pipeline/buttons/build.py parse|normalize|recognize|merge|pack|report|check
    python3 -I tools/pipeline/buttons/build.py all          # every stage in order (network + ./gw)
    python3 -I tools/pipeline/buttons/build.py repack       # pack + report + check, offline from work/

Stages read the previous stage's output from work/ so each can be re-run on its own.
"""
import os
import sys

# -I (isolated mode) does not put the script directory on sys.path: add our own (trusted) folder.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from lib.common import log  # noqa: E402


def main(argv):
    if not argv:
        print(__doc__)
        return 2
    stage, rest = argv[0], argv[1:]
    if stage == "fetch":
        from lib import fetch
        refresh = "--refresh" in rest
        from_file = None
        if "--from-file" in rest:
            i = rest.index("--from-file")
            from_file = rest[i + 1]
            rest = rest[:i] + rest[i + 2:]
        only = [a for a in rest if not a.startswith("--")]
        return 0 if fetch.run(only=only or None, refresh=refresh, from_file=from_file) else 1
    if stage == "parse":
        from lib import parse
        parse.run()
        return 0
    if stage == "normalize":
        from lib import normalize
        normalize.run()
        return 0
    if stage == "recognize":
        from lib import recognize
        return 0 if recognize.run() else 1
    if stage == "merge":
        from lib import merge
        merge.run()
        return 0
    if stage == "pack":
        from lib import pack
        pack.run(rest[rest.index("--out") + 1] if "--out" in rest else None)
        return 0
    if stage == "report":
        from lib import report
        report.run()
        return 0
    if stage == "check":
        from lib import check
        return 0 if check.run() else 1
    if stage == "repack":
        for s in ("pack", "report", "check"):
            r = main([s])
            if r:
                return r
        return 0
    if stage == "all":
        from lib import fetch
        fetch.run(max_wait_s=float(os.environ.get("FETCH_MAX_WAIT", 4 * 3600)))
        missing = fetch.missing_sources()
        if missing:
            # never rebuild from a partial input: the installed pack stays as it is
            log(f"all: stopped, sources not downloaded: {', '.join(missing)} (re-run later; caches resume)")
            return 1
        for s in ("parse", "normalize", "recognize", "merge", "pack", "report", "check"):
            r = main([s])
            if r:
                return r
        return 0
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
