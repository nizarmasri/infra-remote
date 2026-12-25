"""Pipeline stages. Each stage reads the previous stage's files under work/ and can be re-run."""
import glob
import json
import os

from . import extra as extra_mod
from . import fetch as fetch_mod
from . import smartir
from .normalize import Brands, normalize_table
from .clean import clean_table, collapse_repeats, drop_truncated
from . import structure
from .stats import Stats
from .util import CACHE, WORK, enabled_sources, load_sources, log

ORDER = ["parse", "normalize", "clean", "merge", "audit", "augment", "pack", "report"]


def _dir(name):
    d = os.path.join(WORK, name)
    os.makedirs(d, exist_ok=True)
    return d


def _write_jsonl(path, items):
    tmp = path + ".tmp"
    n = 0
    with open(tmp, "w", encoding="utf-8") as f:
        for it in items:
            f.write(json.dumps(it, ensure_ascii=False, separators=(",", ":")))
            f.write("\n")
            n += 1
    os.replace(tmp, path)
    return n


def _read_jsonl(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                yield json.loads(line)


def _save_stats(stage, sid, stats):
    with open(os.path.join(_dir("stats"), "%s.%s.json" % (stage, sid)), "w", encoding="utf-8") as f:
        json.dump(stats.to_json(), f, ensure_ascii=False)


def load_all_stats():
    """Stats of the active sources only (files of disabled sources may linger in work/stats)."""
    s = Stats()
    active = set(active_sources())
    for p in sorted(glob.glob(os.path.join(WORK, "stats", "*.json"))):
        if os.path.basename(p).split(".")[1] not in active:
            continue
        with open(p, encoding="utf-8") as f:
            s.merge(Stats.from_json(json.load(f)))
    return s


def all_source_meta():
    """Config sources plus one entry per extra/<source>/ folder."""
    meta = {}
    for sid, spec in load_sources().items():
        if sid == "extra":
            continue
        meta[sid] = dict(spec)
    for sid, m in extra_mod.sources().items():
        d = dict(m)
        d.setdefault("enabled", True)
        d["extra"] = True
        meta[sid] = d
    return meta


def active_sources():
    cfg = load_sources()
    out = {}
    for sid, m in all_source_meta().items():
        if m.get("extra"):
            if not cfg.get("extra", {}).get("enabled", True) or not m.get("enabled", True):
                continue
        elif not m.get("enabled", True):
            continue
        if m.get("licenseClass") == "copyleft" and not m.get("allowCopyleft"):
            continue
        out[sid] = m
    return out


# ---------------------------------------------------------------------------------------------

def fetch(only=None, forever=False):
    srcs = {k: v for k, v in enabled_sources().items() if v.get("fetch")}
    return fetch_mod.run(srcs, only=only, forever=forever)


def _parse_source(sid, meta, stats):
    if sid == "smartir":
        bl = smartir.invalid_list(os.path.join(CACHE, "smartir_lit"))
        return smartir.parse_source(sid, os.path.join(CACHE, sid), stats, blacklist=bl)
    if sid == "smartir_lit":
        bl = smartir.invalid_list(os.path.join(CACHE, "smartir_lit"))
        same = smartir.file_hashes(os.path.join(CACHE, "smartir"))
        return smartir.parse_source(sid, os.path.join(CACHE, sid), stats, skip_same_as=same, blacklist=bl)
    if sid in ("flipper_irdb", "flipper_fw"):
        from . import flipper
        return flipper.parse_source(sid, os.path.join(CACHE, sid), stats)
    if meta.get("extra"):
        return extra_mod.iter_tables(sid, stats)
    log("parse: no parser for %s" % sid)
    return iter(())


def _ensure_cached(sid, meta):
    """A configured source whose download is missing is fetched now (waiting through network cuts),
    so that a rebuild never silently ships a pack without it."""
    if meta.get("extra") or not meta.get("fetch"):
        return
    # cheap when present (verifies the archive, re-extracts if needed); waits out network cuts
    fetch_mod.fetch_source(sid, meta, forever=True)


def parse():
    d = _dir("parsed")
    active = active_sources()
    for sid, meta in active.items():
        _ensure_cached(sid, meta)
    for p in glob.glob(os.path.join(d, "*.jsonl")):
        if os.path.basename(p)[:-6] not in active:
            os.unlink(p)
    for sid, meta in active.items():
        stats = Stats()
        q = meta.get("quality")
        ev = meta.get("evidence", "captured")

        def gen():
            for t in _parse_source(sid, meta, stats):
                if t.get("quality") is None:
                    t["quality"] = q
                t.setdefault("evidence", ev)
                yield t
        n = _write_jsonl(os.path.join(d, sid + ".jsonl"), gen())
        if n == 0 and not meta.get("extra"):
            raise SystemExit("parse: source %s produced no tables (download missing or broken?); "
                             "refusing to continue so the pack is not rebuilt without it" % sid)
        _save_stats("parse", sid, stats)
        log("parse %s: %d tables (%d dropped)" % (sid, n, len(stats.drops)))


def normalize():
    brands = Brands()
    src = _dir("parsed")
    dst = _dir("norm")
    for p in glob.glob(os.path.join(dst, "*.jsonl")):
        os.unlink(p)
    unknown = []
    for path in sorted(glob.glob(os.path.join(src, "*.jsonl"))):
        sid = os.path.basename(path)[:-6]
        stats = Stats()

        def gen():
            for t in _read_jsonl(path):
                n = normalize_table(t, brands, stats)
                if n:
                    n["evidence"] = t.get("evidence", "captured")
                    yield n
        n = _write_jsonl(os.path.join(dst, sid + ".jsonl"), gen())
        _save_stats("normalize", sid, stats)
        log("normalize %s: %d tables, %d frames dropped" % (sid, n, stats.counts["frames_dropped"]))
        unknown.extend(stats.extra.get("unknown_tokens", []))
    if unknown:
        lines = "\n".join("  %s %s: %s %r" % tuple(u) for u in unknown)
        raise SystemExit("normalize: fan/swing tokens outside the contract vocabulary and tokens.json:\n%s\n"
                         "Review them and add each to tools/pipeline/ac/tokens.json ('map' or 'allowed')." % lines)


def _clean_source(path):
    """Clean one source file (runs in a worker process). -> (sid, tables, log line)."""
    dst = _dir("clean")
    sid = os.path.basename(path)[:-6]
    stats = Stats()

    def gen():
        for t in _read_jsonl(path):
            collapse_repeats(t, stats)
            drop_truncated(t, stats)
            structure.glitch_merge(t, stats)
            if clean_table(t, stats):
                yield t
    n = _write_jsonl(os.path.join(dst, sid + ".jsonl"), gen())
    _save_stats("clean", sid, stats)
    c = stats.counts
    return sid, n, "clean %s: %d tables; levels %s; frames failed %d; mean |dev| %.2f%%; mean alphabet %.1f" % (
        sid, n, [c["clean_level_%d" % i] for i in range(4)], c["clean_frames_failed"],
        100 * stats.extra.get("clean_dev_sum", 0) / max(1, c["clean_values"]),
        c["alphabet_size_sum"] / max(1, n))


def clean():
    src = _dir("norm")
    dst = _dir("clean")
    for p in glob.glob(os.path.join(dst, "*.jsonl")):
        os.unlink(p)
    paths = sorted(glob.glob(os.path.join(src, "*.jsonl")), key=lambda p: -os.path.getsize(p))
    workers = max(1, min(len(paths), (os.cpu_count() or 2) // 2, 4))
    if workers == 1:
        for p in paths:
            log(_clean_source(p)[2])
        return
    import concurrent.futures
    with concurrent.futures.ProcessPoolExecutor(max_workers=workers) as ex:
        for sid, n, line in ex.map(_clean_source, paths):
            log(line)


def merge():
    from . import merge as merge_mod
    merge_mod.run()


def audit():
    """Run the independent audit on the merged code sets (read-only use of tools/pipeline/ac-audit),
    order each brand's candidates by trust, and fail the build on the certain checks (gate)."""
    from . import audit as audit_mod
    from .util import atomic_write_json
    path = os.path.join(WORK, "merged.json")
    with open(path, encoding="utf-8") as f:
        merged = json.load(f)
    d = audit_mod.run(merged)
    trust = audit_mod.trust_classes(merged, d)
    moved = audit_mod.reorder_brands(merged, trust)
    for h, tr in trust.items():
        merged["codesets"][h]["trust"] = tr["trust"]
    viol = audit_mod.gate(d)
    summ = {"trust": trust, "summary": audit_mod.summary(d), "gate": viol, "moved": moved}
    os.makedirs(os.path.join(WORK, "audit"), exist_ok=True)
    with open(os.path.join(WORK, "audit", "result.json"), "w", encoding="utf-8") as f:
        json.dump(summ, f)
    log("audit: trust classes %s; %d brands re-ordered; %d gate violations" % (
        dict(sorted(__import__("collections").Counter(x["trust"] for x in trust.values()).items())), moved, len(viol)))
    if viol and not os.environ.get("AC_AUDIT_NOGATE"):
        lines = "\n".join("  %s %s %s: %s" % (g, s, c, p[:100]) for g, s, c, p in viol[:60])
        raise SystemExit("audit gate: %d certain findings (first 60 below); fix the data, or waive with a "
                         "reason in tools/pipeline/ac/audit_waivers.json:\n%s" % (len(viol), lines))
    atomic_write_json(path, merged)


def augment():
    """Add the frames a protocol sends outside its state frame (LG's louvre commands) to the merged
    code sets of that protocol family (acpipe/augment.py). Runs after the audit, which reads states."""
    from . import augment as augment_mod
    augment_mod.run()


def pack():
    from . import pack as pack_mod
    pack_mod.run()


def report():
    from . import report as report_mod
    report_mod.run()


def check_extra():
    stats = Stats()
    brands = Brands()
    total = 0
    for sid in extra_mod.sources():
        n = 0
        for t in extra_mod.iter_tables(sid, stats):
            nt = normalize_table(t, brands, stats)
            if nt and clean_table(nt, stats):
                n += 1
        total += n
        print("extra/%s: %d tables accepted" % (sid, n))
    for d in stats.drops:
        print("DROPPED %s %s: %s" % d)
    for d in stats.frame_drops[:50]:
        print("frame dropped %s %s %s: %s" % d)
    return 0 if not stats.drops else 1
