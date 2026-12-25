#!/usr/bin/env python3
"""Infra AC library pipeline.

Usage (from anywhere; always run with -I because downloaded data is untrusted):
    python3 -I tools/pipeline/ac/build.py fetch [--forever] [source ...]
    python3 -I tools/pipeline/ac/build.py parse | normalize | clean | merge | audit | augment | pack | report
    python3 -I tools/pipeline/ac/build.py all          # fetch (non-blocking) + every stage
    python3 -I tools/pipeline/ac/build.py build        # every stage except fetch
    python3 -I tools/pipeline/ac/build.py check-extra  # validate hand-off files in extra/
    python3 -I tools/pipeline/ac/build.py corrections  # rebuild corrections.json from the frozen audit
    python3 -I tools/pipeline/ac/build.py corrections-round LABEL  # add fixes from the in-build audit

Stages read/write tools/pipeline/ac/work/; the pack goes to app/src/main/assets/irdb/ac.pack
(atomically), the reports to tools/pipeline/ac/out/.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # -I drops the script dir

from acpipe import stages  # noqa: E402


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return 0
    cmd, rest = argv[0], argv[1:]
    if cmd == "fetch":
        forever = "--forever" in rest
        only = [a for a in rest if not a.startswith("--")]
        stages.fetch(only=only or None, forever=forever)
    elif cmd in stages.ORDER:
        getattr(stages, cmd)()
    elif cmd == "build":
        for s in stages.ORDER:
            getattr(stages, s)()
    elif cmd == "all":
        stages.fetch()
        for s in stages.ORDER:
            getattr(stages, s)()
    elif cmd == "check-extra":
        return stages.check_extra()
    elif cmd == "corrections":
        # regenerate corrections.json from the frozen audit (docs/review/ac-data-audit)
        # follow-up rounds (phase 2) are kept unless "--reset" is given
        from acpipe import corrections
        out = corrections.write(keep_rounds="--reset" not in rest)
        print("corrections.json: %d source tables, rounds %s" % (len(out["tables"]), out.get("rounds", [])))
    elif cmd == "corrections-round":
        # append phase-2 ops from the last in-build audit (work/audit/sandbox)
        from acpipe import audit, corrections
        added = corrections.add_round(audit.tsv_dir(), rest[0] if rest else "round")
        print("corrections.json: added %s" % dict(added))
    else:
        print("unknown stage %r\n%s" % (cmd, __doc__))
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
