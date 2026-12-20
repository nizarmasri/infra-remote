"""Stage `clean`: replace noisy captured durations by a small per-table alphabet.

Marks and spaces of one table (every state, the off frame, buttons) are clustered separately in
1-D: single-linkage on gaps (> max(70 us, 8 %)), then each group is split at density valleys and
whenever its span exceeds 1.8x, so genuinely distinct symbols (a 1.3 ms "one" space and a 1.7 ms
header space, a 1.6 ms "one" and a 20 ms section gap) never merge. Spaces of 5 ms or more
(inter-section and repeat gaps) are clustered on their own with 3 % linkage and an 8 % span. Each
duration becomes its cluster's weighted median. Two refinements follow: rare symbols (capture
noise) snap to the nearest frequent symbol, and neighbouring clusters that play the same data role
(bit mark, "0" space, "1" space; split by Broadlink quantisation or receiver jitter) merge. Gaps and
header symbols are never touched by either.

Verification is independent of the clustering: `bit_classes()` decodes a frame with thresholds
computed from the ORIGINAL frame alone (median mark, 2-means split of its data spaces) into a
symbol string (header mark/space, 0/1 bits, separators, gaps). Every cleaned frame must decode to
the same string (a position may differ only where the original duration was itself within 12 % of
a decoder threshold), keep every gap within 5 % and every header mark/space and separator within
max(10 %, 200 us) of the capture, and move no data duration by more than max(30 %, 150 us) except a few isolated
outliers. Otherwise the table is re-clustered more finely, and as a last resort the offending
frames are dropped.
"""
import collections
import json
import math
import re

ABS_GAP = 70
REL_GAP = 0.08
VALLEY = 0.05
MAX_SPAN = 1.8
GAP_US = 5000
GAP_REL_GAP = 0.03   # linkage for spaces >= GAP_US
GAP_MAX_SPAN = 1.08  # a gap cluster spans at most 8 %
GAP_TOL = 0.05       # a cleaned gap stays within 5 % of the capture
STRUCT_TOL = 0.10    # header marks/spaces and separators stay within max(10 %, 200 us)
STRUCT_ABS = 200


def _wmedian(vals, counter):
    total = sum(counter[v] for v in vals)
    acc = 0
    for v in vals:
        acc += counter[v]
        if acc * 2 >= total:
            return v
    return vals[-1]


def _split(group, counter, valley, max_span, out):
    if len(group) < 2 or group[-1] <= group[0] * min(1.25, max_span):
        out.append(group)
        return
    total = sum(counter[v] for v in group)
    best = None
    for i in range(len(group) - 1):
        left, right = group[:i + 1], group[i + 1:]
        lm = sum(counter[v] for v in left)
        rm = total - lm
        if min(lm, rm) < max(3, 0.002 * total) and group[-1] <= group[0] * max_span:
            continue
        mid = (group[i] + group[i + 1]) / 2
        win = max(0.04 * mid, 40)  # at least one Broadlink tick (30 us) on each side
        dens = sum(counter[v] for v in group if abs(v - mid) <= win)
        peak = min(max(counter[v] for v in left), max(counter[v] for v in right))
        score = dens / max(peak, 1)
        if best is None or score < best[0]:
            best = (score, i)
    if best is None:
        out.append(group)
        return
    if best[0] < valley or group[-1] > group[0] * max_span:
        i = best[1]
        _split(group[:i + 1], counter, valley, max_span, out)
        _split(group[i + 1:], counter, valley, max_span, out)
    else:
        out.append(group)


def cluster(counter, rel_gap=REL_GAP, valley=VALLEY, max_span=MAX_SPAN):
    """counter: duration -> count. Returns {duration: representative}."""
    vals = sorted(counter)
    if not vals:
        return {}
    groups = [[vals[0]]]
    for v in vals[1:]:
        p = groups[-1][-1]
        if v - p > max(ABS_GAP, rel_gap * p):
            groups.append([v])
        else:
            groups[-1].append(v)
    refined = []
    for g in groups:
        _split(g, counter, valley, max_span, refined)
    rep = {}
    for g in refined:
        r = _wmedian(g, counter)
        for v in g:
            rep[v] = r
    return rep


# ---------------------------------------------------------------------------------------------
# Independent verification decoder

SPLIT_RATIO = 1.3   # data spaces form two classes when max/min >= this and differ by >= SPLIT_ABS
SPLIT_ABS = 200


def bit_params(frame):
    marks = sorted(frame[0::2])
    m_med = marks[len(marks) // 2]
    hdr = 2.5 * m_med
    data = sorted(s for m, s in zip(frame[0::2], frame[1::2]) if m < hdr and s < GAP_US)
    thr = None
    one_med = None
    if data and data[-1] >= data[0] * SPLIT_RATIO and data[-1] - data[0] >= SPLIT_ABS:
        # optimal 2-class split in log space (Otsu: least within-class sum of squares). A lone
        # inter-frame space just under GAP_US must not pull the threshold above the "1" spaces.
        logs = [math.log(s) for s in data]
        n = len(logs)
        ps, pq = [0.0], [0.0]
        for x in logs:
            ps.append(ps[-1] + x)
            pq.append(pq[-1] + x * x)
        best = None
        for i in range(1, n):
            if logs[i] - logs[i - 1] < 1e-12:
                continue
            sl, ql, sh, qh = ps[i], pq[i], ps[n] - ps[i], pq[n] - pq[i]
            ss = (ql - sl * sl / i) + (qh - sh * sh / (n - i))
            if best is None or ss < best[0] - 1e-12:
                best = (ss, i, sl / i, sh / (n - i))
        if best is not None:
            thr = math.exp((best[2] + best[3]) / 2)
            ones = [s for s in data if s >= thr]
            one_med = ones[len(ones) // 2] if ones else None
    return hdr, thr, one_med


def bit_classes(frame, params):
    hdr, thr, one_med = params
    out = []
    for m, s in zip(frame[0::2], frame[1::2]):
        big = m >= hdr
        out.append("M" if big else "m")
        if s >= GAP_US:
            out.append("G")
        elif big:
            out.append("H")
        elif thr is None or s < thr:
            out.append("0")
        elif one_med is None or s < 1.8 * one_med:
            out.append("1")
        else:
            out.append("S")
    return "".join(out)


BORDER = 0.12


def _near(v, thr):
    return thr is not None and abs(v - thr) <= BORDER * thr


def classes_match(orig, clean, stats=None):
    """True if `clean` decodes like `orig` under thresholds taken from `orig` alone. A position may
    differ only if the original duration was itself borderline (within 12 % of a decoder
    threshold): the decoder, not the cleaning, is ambiguous there."""
    p = bit_params(orig)
    a = bit_classes(orig, p)
    b = bit_classes(clean, p)
    if a == b:
        return True
    if len(a) != len(b):
        return False
    hdr, thr, one_med = p
    for i in range(len(a)):
        if a[i] == b[i]:
            continue
        v = orig[i]
        if i % 2 == 0:
            if not _near(v, hdr):
                return False
        else:
            if not (_near(v, thr) or _near(v, GAP_US) or (one_med and _near(v, 1.8 * one_med))
                    or _near(orig[i - 1], hdr)):
                return False
    if stats is not None:
        stats.count("bit_check_borderline_frames")
    return True


def frame_signature(frame):
    """Bit content of a frame, independent of exact timings (used for dedupe)."""
    return bit_classes(frame, bit_params(frame))


# ---------------------------------------------------------------------------------------------

def _frames_of(t):
    if t["kind"] == "buttons":
        return [b[2] for b in t["buttons"]]
    return [t["off"]] + [c[4] for c in t["cells"]] + ([t["on"]] if t.get("on") else [])


def _apply(frame, mrep, srep):
    return [mrep[v] if i % 2 == 0 else srep[v] for i, v in enumerate(frame[:-1])] + [frame[-1]]


TOL_REL = 0.3
TOL_ABS = 150


def _check(frame, clean, stats=None):
    """Bit content identical under the independent decoder, and every duration within
    max(30 %, 150 us) of the capture except a few isolated outliers (at most max(2, 2 %) per frame)
    that the decoder still reads the same way: those are capture noise that cleaning repairs."""
    if not classes_match(frame, clean, stats):
        return False
    # structural symbols (header marks / spaces, separators, gaps) keep their own length: within
    # 10 % (gaps 5 %, below), never merged into a neighbouring symbol through the outlier allowance
    cls = bit_classes(frame, bit_params(frame))
    for i, ch in enumerate(cls[:-1]):
        if ch in "MHS" and abs(frame[i] - clean[i]) > max(STRUCT_TOL * frame[i], STRUCT_ABS):
            return False
    for i in range(1, len(frame) - 1, 2):
        if frame[i] >= GAP_US and abs(frame[i] - clean[i]) > GAP_TOL * frame[i]:
            return False
        if stats is not None and frame[i] >= GAP_US:
            stats.count("gaps_checked")
            stats.extra["gap_max_rel_change"] = max(stats.extra.get("gap_max_rel_change", 0.0),
                                                    abs(frame[i] - clean[i]) / frame[i])
    out = sum(1 for a, b in zip(frame, clean) if abs(a - b) > max(TOL_REL * a, TOL_ABS))
    if out > max(2, 0.02 * len(frame)):
        return False
    if stats is not None and out:
        stats.count("outliers_repaired", out)
    return True


def _snap_rare(frames, cleaned, bad, mrep, srep, stats):
    """Rare symbols (a handful of occurrences in the whole table) are capture noise: move each to the
    nearest frequent symbol of the same kind when the frame still decodes identically and stays
    within the outlier budget. Fewer symbols -> regular frames -> better sharing and compression."""
    total = sum(len(c) for c in cleaned)
    for parity, rep in ((0, mrep), (1, srep)):
        counts = collections.Counter()
        for c in cleaned:
            counts.update(c[parity:-1:2] if parity else c[0::2])
        if len(counts) < 3:
            continue
        frequent = [v for v, n in counts.items() if n >= max(4, 0.002 * total)]
        rare = [v for v, n in counts.items() if v not in frequent]
        if not frequent or not rare:
            continue
        for v in rare:
            if parity == 1 and v >= GAP_US:
                continue  # gaps keep their own symbols
            target = min(frequent, key=lambda f: abs(math.log(f / v)))
            if abs(math.log(target / v)) > math.log(1.6):
                continue
            idx = [i for i, c in enumerate(cleaned) if i not in bad and v in c[parity::2]]
            trial = {}
            ok = True
            for i in idx:
                c = list(cleaned[i])
                for j in range(parity, len(c) - 1, 2):
                    if c[j] == v:
                        c[j] = target
                if not _check(frames[i], c):
                    ok = False
                    break
                trial[i] = c
            if ok and trial:
                for i, c in trial.items():
                    cleaned[i] = c
                stats.count("rare_symbols_snapped")
    return cleaned


def _merge_roles(frames, cleaned, bad, stats):
    """Broadlink quantisation and receiver jitter often split one data symbol into two clusters a
    tick or two apart (bit marks of 365 and 396 us alternating). Two neighbouring clusters (ratio
    <= 1.5) are merged when both play the same data role under the independent decoder (bit mark
    'm', or the same bit value '0' / '1' for spaces, each >= 90 % of its occurrences) and every
    affected frame still passes the check. Header marks/spaces, separators and gaps are never
    merged this way."""
    roles = collections.defaultdict(collections.Counter)
    for i, (f, c) in enumerate(zip(frames, cleaned)):
        if i in bad:
            continue
        cls = bit_classes(f, bit_params(f))
        for j, ch in enumerate(cls):
            roles[(j % 2, c[j])][ch] += 1
    for parity in (0, 1):
        while True:
            reps = sorted(v for (p, v) in roles if p == parity)
            merged = False
            for a, b in zip(reps, reps[1:]):
                if b > a * 1.5:
                    continue
                ra, rb = roles[(parity, a)], roles[(parity, b)]
                da, na = ra.most_common(1)[0]
                db, nb = rb.most_common(1)[0]
                allowed = ("m",) if parity == 0 else ("0", "1")
                if da != db or da not in allowed or na < 0.9 * sum(ra.values()) or nb < 0.9 * sum(rb.values()):
                    continue
                ca, cb = sum(ra.values()), sum(rb.values())
                target = int(round((a * ca + b * cb) / (ca + cb)))
                trial = {}
                ok = True
                for i, c in enumerate(cleaned):
                    if i in bad:
                        continue
                    if a not in c and b not in c:
                        continue
                    n = [target if (j % 2 == parity and x in (a, b) and j < len(c) - 1) else x for j, x in enumerate(c)]
                    if not _check(frames[i], n):
                        ok = False
                        break
                    trial[i] = n
                if not ok:
                    continue
                for i, n in trial.items():
                    cleaned[i] = n
                roles[(parity, target)] = ra + rb if target not in (a, b) else roles[(parity, target)]
                if target != a:
                    roles[(parity, target)] = roles.get((parity, target), collections.Counter())
                newc = ra + rb
                del roles[(parity, a)]
                if (parity, b) in roles:
                    del roles[(parity, b)]
                roles[(parity, target)] = newc
                stats.count("role_merges")
                merged = True
                break
            if not merged:
                break
    return cleaned


def clean_table(t, stats):
    """Cleans t in place: frames become alphabet indices. Returns False if the table is dropped."""
    frames = _frames_of(t)
    mc = collections.Counter()
    sc = collections.Counter()
    for f in frames:
        mc.update(f[0::2])
        sc.update(f[1:-1:2])  # the trailing gap is fixed by normalize
    # Coarsest clustering first. A few frames that it cannot reproduce are corrupt captures and
    # are dropped; only when many fail is the whole table re-clustered more finely (finer
    # clusterings fragment the alphabet, which costs compression and template sharing).
    attempts = [(REL_GAP, VALLEY, MAX_SPAN), (0.05, 0.15, 1.5), (0.03, 0.3, 1.3), (0.03, 0.3, 1.15)]
    tolerated = max(2, int(0.01 * len(frames)))
    best = None
    for level, (rg, va, ms) in enumerate(attempts):
        mrep = cluster(mc, rg, va, ms)
        srep = cluster(collections.Counter({v: n for v, n in sc.items() if v < GAP_US}), rg, va, ms)
        # inter-section gaps are their own, tightly clustered symbols: never merged with other
        # gaps more than ~3 % apart (the send engine paces them on POCO-class phones)
        srep.update(cluster(collections.Counter({v: n for v, n in sc.items() if v >= GAP_US}),
                            GAP_REL_GAP, VALLEY, GAP_MAX_SPAN))
        cleaned = [_apply(f, mrep, srep) for f in frames]
        bad = [i for i, (f, c) in enumerate(zip(frames, cleaned)) if not _check(f, c)]
        if best is None or len(bad) < len(best[2]):
            best = (level, cleaned, bad)
        if len(bad) <= tolerated and 0 not in bad:
            best = (level, cleaned, bad)
            break
    level, cleaned, bad = best
    cleaned = _snap_rare(frames, cleaned, set(bad), mrep, srep, stats)
    cleaned = _merge_roles(frames, cleaned, set(bad), stats)
    for f, c in zip(frames, cleaned):
        _check(f, c, stats)
    stats.count("clean_level_%d" % level)
    if bad:
        # keep the finest clustering, drop the frames it cannot reproduce
        stats.count("clean_frames_failed", len(bad))
        if 0 in bad and t["kind"] != "buttons":
            stats.drop(t["source"], t["sourceRef"], "off frame not reproducible after cleaning")
            return False
    # deviation statistics
    dev = 0.0
    n = 0
    for f, c in zip(frames, cleaned):
        for a, b in zip(f, c):
            dev += abs(a - b) / a
            n += 1
    stats.count("clean_values", n)
    stats.extra.setdefault("clean_dev_sum", 0.0)
    stats.extra["clean_dev_sum"] += dev
    alpha = sorted(set(v for c in cleaned for v in c))
    idx = {v: i for i, v in enumerate(alpha)}
    stats.count("alphabet_size_sum", len(alpha))
    badset = set(bad)
    enc = [[idx[v] for v in c] for c in cleaned]
    t["alphabet"] = alpha
    t["sigs"] = None
    if t["kind"] == "buttons":
        for i in sorted(badset):
            b = t["buttons"][i]
            stats.frame_drop(t["source"], t["sourceRef"], b[0] or b[1], "not reproducible after cleaning")
        t["buttons"] = [[b[0], b[1], enc[i]] for i, b in enumerate(t["buttons"]) if i not in badset]
        if not t["buttons"]:
            stats.drop(t["source"], t["sourceRef"], "no button frame reproducible after cleaning")
            return False
    else:
        t["off"] = enc[0]
        if t.get("on"):
            on_i = len(t["cells"]) + 1
            t["on"] = None if on_i in badset else enc[on_i]
        cells = []
        for i, c in enumerate(t["cells"]):
            if i + 1 in badset:
                stats.frame_drop(t["source"], t["sourceRef"], c[:4], "not reproducible after cleaning")
                continue
            cells.append([c[0], c[1], c[2], c[3], enc[i + 1]])
        t["cells"] = cells
        if not cells:
            return False
    # bit signatures of the ORIGINAL frames, for dedupe
    sig = [frame_signature(f) for i, f in enumerate(frames) if i not in badset]
    t["sigs"] = sig
    if t["kind"] == "buttons":
        return dedupe_buttons(t, stats) and fit_button_budget(t, stats)
    if t["kind"] != "buttons":
        rep = {tuple(k) for k in t.pop("lenRepaired", [])}
        common = set(t.pop("commonLengths", []))
        for c in t["cells"]:
            if (c[0], c[1], c[2], c[3]) in rep:
                stats.count("length_repaired_frames_kept")
                if common and len(c[4]) not in common:
                    stats.count("length_repaired_frames_kept_uncommon")
        refresh_axes(t)
        lost = 1 - len(t["cells"]) / max(1, len(frames) - 1 - (1 if t.get("on") else 0))
        if lost > 0.25:
            stats.drop(t["source"], t["sourceRef"], "%.0f%% of the states could not be cleaned reliably" % (100 * lost))
            return False
        from . import structure
        if not structure.layout_outliers(t, stats):
            return False
        if not check_off_frame(t, stats):
            return False
        # remember each cell's label as captured (the frame list object is the cell's identity
        # through relabels; the fixture compares cleaned frames with their captures)
        hold = [c[4] for c in t["cells"]]
        first = {}
        for c in t["cells"]:
            first.setdefault(id(c[4]), list(c[:4]))
        # the audited data (pack 9a02) had duplicate options and dead edge temperatures removed;
        # the corrections refer to that state (e.g. SmartIR 2060 heat 28..32, clamped copies of 27,
        # must be gone before 23..27 move up by 5)
        drop_duplicate_axis_values(t, stats)
        trim_dead_temperatures(t, stats)
        from . import corrections
        if not corrections.apply(t, stats):
            return False
        two_modes_one_frame(t, stats)
        dead_options_per_mode(t, stats)
        trim_dead_temperatures(t, stats)
        dead_options_per_mode(t, stats)   # templess conversions can make options identical
        settle_axes(t, stats)
        if corrections.has_phase(t, 2):
            if not corrections.apply(t, stats, phase=2):
                return False
            dead_options_per_mode(t, stats)
            trim_dead_temperatures(t, stats)
            dead_options_per_mode(t, stats)
            settle_axes(t, stats)
        refresh_axes(t)
        okey = {}
        for c in t["cells"]:
            o = first.get(id(c[4]))
            if o is not None and o != list(c[:4]):
                okey[json.dumps(list(c[:4]))] = o
        del hold
        if okey:
            t["origKey"] = okey
        if not t["cells"]:
            stats.drop(t["source"], t["sourceRef"], "no states left after the audit rules")
            return False
    return True


def _hamming(a, b):
    if len(a) != len(b):
        return 10 ** 6
    return sum(1 for x, y in zip(a, b) if x != y)


def settle_axes(t, stats):
    """Inside a mode every cell must use the same axes (fan / swing / temperature either chosen or
    "no choice"); cells of the minority pattern go (only rule interplay can mix them)."""
    by = collections.defaultdict(collections.Counter)
    for c in t["cells"]:
        by[c[0]][(c[1] != "", c[2] != "", c[3] is not None)] += 1
    dead = set()
    for m, pats in by.items():
        if len(pats) > 1:
            keep = pats.most_common(1)[0][0]
            for i, c in enumerate(t["cells"]):
                if c[0] == m and (c[1] != "", c[2] != "", c[3] is not None) != keep:
                    dead.add(i)
    if dead:
        stats.count("mixed_axis_cells_dropped", len(dead))
        _remove_cells(t, dead)


_SIG_CACHE = {}


def packed_sig(t, sym):
    """Bit signature of a cleaned frame (what the pack stores), under its own thresholds."""
    k = (tuple(t["alphabet"]), tuple(sym))
    s = _SIG_CACHE.get(k)
    if s is None:
        if len(_SIG_CACHE) > 200000:
            _SIG_CACHE.clear()
        s = _SIG_CACHE[k] = frame_signature([t["alphabet"][x] for x in sym])
    return s


def _remove_cells(t, dead):
    if not dead:
        return
    cells = t["cells"]
    state_sigs = t["sigs"][1:1 + len(cells)]
    tail = t["sigs"][1 + len(cells):]
    keep = [i for i in range(len(cells)) if i not in dead]
    t["cells"] = [cells[i] for i in keep]
    t["sigs"] = [t["sigs"][0]] + [state_sigs[i] for i in keep] + tail


def two_modes_one_frame(t, stats):
    """Two modes never share a frame (compared as packed, by decoded bits). A mode whose every cell
    is a copy of one other mode's cells is a fake (IRext "Auto = Cool 16"): the mode goes. Other
    shared frames: one of the two labels is wrong and nothing says which, so both cells go."""
    cells = t["cells"]
    sig = [packed_sig(t, c[4]) for c in cells]
    by = collections.defaultdict(set)
    for i, s in enumerate(sig):
        by[s].add(cells[i][0])
    shared = {s for s, ms in by.items() if len(ms) > 1}
    if not shared:
        return
    led = stats.extra.setdefault("ledger", [])
    key = "%s:%s" % (t["source"], t["sourceRef"])
    modes = sorted({c[0] for c in cells})
    sigs_of = {m: {sig[i] for i, c in enumerate(cells) if c[0] == m} for m in modes}
    dead = set()
    dropped_modes = []
    for m in modes:
        others = [o for o in modes if o != m and o not in dropped_modes]
        for o in others:
            if sigs_of[m] <= sigs_of[o] and not sigs_of[o] <= sigs_of[m]:
                dropped_modes.append(m)
                led.append(["mode_copy_dropped", key, "%s copies %s" % (m, o),
                            sum(1 for c in cells if c[0] == m)])
                break
    for i, c in enumerate(cells):
        if c[0] in dropped_modes:
            dead.add(i)
    live_modes = collections.defaultdict(set)
    for j, c in enumerate(cells):
        if j not in dead:
            live_modes[sig[j]].add(c[0])
    pair_cells = {i for i in range(len(cells)) if i not in dead and len(live_modes[sig[i]]) > 1}
    pairs = len(pair_cells)
    dead |= pair_cells
    if pairs:
        led.append(["mode_pair_dropped", key, "cells whose frame another mode also sends", pairs])
    stats.count("two_mode_cells_dropped", len(dead))
    _remove_cells(t, dead)


def dead_options_per_mode(t, stats):
    """Per mode, compared as packed (decoded bits): an axis whose every value sends the same frame
    becomes "no choice" there; an option that always sends another option's frame goes (for
    temperatures the clamped edge goes, e.g. label 17 sending 18)."""
    from .normalize import CONTRACT_FANS, CONTRACT_SWINGS
    led = stats.extra.setdefault("ledger", [])
    key = "%s:%s" % (t["source"], t["sourceRef"])
    any_change = True
    while any_change:
        any_change = False
        for ax in (1, 2, 3):
            if _dead_options_axis(t, stats, ax, led, key, CONTRACT_FANS, CONTRACT_SWINGS):
                any_change = True


def _dead_options_axis(t, stats, ax, led, key, CONTRACT_FANS, CONTRACT_SWINGS):
    """One axis of dead_options_per_mode until stable. -> True if anything changed."""
    did = False
    if True:
        changed = True
        while changed:
            changed = False
            cells = t["cells"]
            sig = [packed_sig(t, c[4]) for c in cells]
            for m in sorted({c[0] for c in cells}):
                idx = [i for i, c in enumerate(cells) if c[0] == m and c[ax] not in ("", None)]
                if not idx:
                    continue
                vals = []
                for i in idx:
                    if cells[i][ax] not in vals:
                        vals.append(cells[i][ax])
                table = collections.defaultdict(dict)
                for i in idx:
                    other = tuple(cells[i][j] for j in (1, 2, 3) if j != ax)
                    table[cells[i][ax]][other] = (sig[i], i)
                if len(vals) < 2:
                    continue
                groups = collections.defaultdict(set)
                for v in vals:
                    for o, (s, i) in table[v].items():
                        groups[o].add(s)
                multi = sum(1 for o in groups if sum(1 for v in vals if o in table[v]) >= 2)
                if all(len(g) == 1 for g in groups.values()) and multi >= max(1, 0.5 * len(groups)):
                    # axis dead in this mode: keep one value per other-key
                    if ax == 3:
                        want = 75.0 if t.get("fahrenheit") else 24.0
                        keepv = min(vals, key=lambda v: (abs(v - want), v))
                    else:
                        vocab = t["fans"] if ax == 1 else t["swings"]
                        keepv = "auto" if "auto" in vals else ([v for v in vocab if v in vals] or vals)[0]
                    if ax == 3:
                        order_v = sorted(vals, key=lambda v: (abs(v - keepv), v))
                    else:
                        order_v = [keepv] + [v for v in vals if v != keepv]
                    pos = {v: k for k, v in enumerate(order_v)}
                    best = {}
                    for i in idx:
                        o = tuple(cells[i][j] for j in (1, 2, 3) if j != ax)
                        if o not in best or pos[cells[i][ax]] < pos[cells[best[o]][ax]]:
                            best[o] = i
                    keepi = set(best.values())
                    dead = set()
                    for i in idx:
                        if i in keepi:
                            cells[i][ax] = None if ax == 3 else ""
                        else:
                            dead.add(i)
                    led.append(["axis_dead_per_mode", key, "%s %s" % (m, ("fan", "swing", "temp")[ax - 1]), len(idx)])
                    stats.count("dead_axis_cells_collapsed", len(dead))
                    _remove_cells(t, dead)
                    changed = did = True
                    break
                # same option: v2 sends v1's frame wherever both exist
                contract = CONTRACT_FANS if ax == 1 else (CONTRACT_SWINGS if ax == 2 else set())
                if ax == 3:
                    order = sorted(vals)
                    lo, hi = order[0], order[-1]
                    pref = sorted(vals, key=lambda v: (v in (lo, hi), v))
                else:
                    pref = sorted(vals, key=lambda v: (0 if v in contract else 1, vals.index(v)))
                drop = None
                rank = {v: i for i, v in enumerate(pref)}
                for a in pref:
                    for b in pref:
                        if a == b:
                            continue
                        common = set(table[a]) & set(table[b])
                        if common and all(table[a][o][0] == table[b][o][0] for o in common):
                            # wherever both exist b sends a's frame: drop b there (if both ways,
                            # the later preference; b keeps the slots a does not have)
                            if drop is None or rank[b] > rank[drop[0]]:
                                drop = (b, a, common)
                if drop:
                    b, a, common = drop
                    dead = {table[b][o][1] for o in common}
                    led.append(["same_option_per_mode", key, "%s %s %s=%s" % (
                        m, ("fan", "swing", "temp")[ax - 1], b, a), len(dead)])
                    stats.count("same_option_cells_dropped", len(dead))
                    _remove_cells(t, dead)
                    changed = did = True
                    break
    return did


def drop_duplicate_axis_values(t, stats):
    """A fan (or swing) option whose every frame equals another option's frame (same mode, temperature
    and other axis; by bit signature) is a duplicate: drop it. Contract tokens are kept over others,
    earlier options over later ones."""
    from .normalize import CONTRACT_FANS, CONTRACT_SWINGS
    for axis, idx, contract in (("fans", 1, CONTRACT_FANS), ("swings", 2, CONTRACT_SWINGS)):
        cells = t["cells"]
        sigs = t["sigs"][1:1 + len(cells)]
        table = collections.defaultdict(dict)
        for c, s in zip(cells, sigs):
            if c[idx] != "":
                table[c[idx]][tuple(c[j] for j in range(4) if j != idx)] = s
        vals = list(t.get(axis) or table)
        vals += [v for v in table if v not in vals]
        pref = sorted(vals, key=lambda v: (0 if v in contract else 1, vals.index(v)))
        drop = set()
        for i, a in enumerate(pref):
            if a in drop:
                continue
            for b in pref[i + 1:]:
                ta, tb = table.get(a, {}), table.get(b, {})
                if b not in drop and tb and all(ta.get(k) == s for k, s in tb.items()):
                    drop.add(b)
                    stats.extra.setdefault("dup_axis_values", []).append([t["source"], t["sourceRef"], axis, b, a])
        if not drop:
            continue
        keep = [i for i, c in enumerate(cells) if c[idx] not in drop]
        t["cells"] = [cells[i] for i in keep]
        t["sigs"] = [t["sigs"][0]] + [sigs[i] for i in keep] + t["sigs"][1 + len(sigs):]
        t[axis] = [v for v in t.get(axis, []) if v not in drop]
        stats.count("duplicate_axis_values_dropped", len(drop))


def check_off_frame(t, stats):
    """No state may send the off frame (bit-identical by signature). Cells holding the off frame are
    dropped; when the off frame itself looks like a state (it is as close to some state as
    neighbouring states are to each other) the off capture is wrong and the table is dropped.
    -> False when the table is dropped."""
    off = t["sigs"][0]
    cell_sigs = t["sigs"][1:1 + len(t["cells"])]
    same = [i for i, s in enumerate(cell_sigs) if s == off]
    if not same:
        return True
    rec = stats.extra.setdefault("off_equal", [])
    others = sorted({s for s in cell_sigs if s != off})
    label = lambda c: "%s/%s/%s/%s" % (c[0], c[1] or "-", c[2] or "-", "-" if c[3] is None else "%g" % c[3])
    which = [label(t["cells"][i]) for i in same]
    if not others:
        stats.drop(t["source"], t["sourceRef"], "every state frame equals the off frame")
        rec.append([t["source"], t["sourceRef"], "table dropped: every state equals the off frame", which[:6]])
        return False
    d_off = min(_hamming(off, s) for s in others)
    # typical distance between a state and its nearest other state
    steps = []
    for s in others[:200]:
        steps.append(min(_hamming(s, o) for o in others if o != s) if len(others) > 1 else 10 ** 6)
    step = sorted(steps)[len(steps) // 2]
    if d_off <= max(2, step):
        stats.drop(t["source"], t["sourceRef"], "off frame is really a state frame (equals %d state(s), %d bits from "
                   "the nearest other state; states are typically %d apart)" % (len(same), d_off, step))
        rec.append([t["source"], t["sourceRef"], "table dropped: off capture is a state frame (%d bits from a state)"
                    % d_off, which[:6]])
        return False
    keep = set(range(len(t["cells"]))) - set(same)
    t["cells"] = [c for i, c in enumerate(t["cells"]) if i in keep]
    t["sigs"] = [off] + [s for i, s in enumerate(cell_sigs) if i in keep] + t["sigs"][1 + len(cell_sigs):]
    stats.count("off_equal_cells_dropped", len(same))
    rec.append([t["source"], t["sourceRef"], "%d state(s) holding the off frame dropped (off is %d bits from the "
                "nearest state)" % (len(same), d_off), which[:6]])
    return bool(t["cells"])


# key preference for duplicate-frame buttons: power keys (a user must be able to switch on/off; on
# a full-state remote the power key and e.g. Temp- at the minimum send the same frame) > direct
# keys > generic canonical keys > custom labels
_DIRECT = {"AC_COOL", "AC_HEAT", "AC_DRY", "AC_FAN", "AC_AUTO", "TEMP_UP", "TEMP_DOWN",
           "FAN_SPEED_UP", "FAN_SPEED_DOWN"}
_CONTRA = [({"TEMP_UP", "TEMP_DOWN"}, ("", "Temp")), ({"FAN_SPEED_UP", "FAN_SPEED_DOWN"}, ("FAN_SPEED", "")),
           ({"AC_COOL", "AC_HEAT", "AC_DRY", "AC_FAN", "AC_AUTO"}, ("", "Mode"))]
_ONOFF = re.compile(r"\s+(on|off|start|stop)$", re.I)


def _pick_key(bs):
    keys = {b[0] for b in bs if b[0]}
    frame = bs[0][2]
    if {"POWER_ON", "POWER_OFF"} <= keys:
        return ["POWER", "", frame]
    for k in ("POWER_ON", "POWER_OFF", "POWER"):
        if k in keys:
            return [k, "", frame]
    for group, neutral in _CONTRA:
        if len(keys & group) >= 2:
            return [neutral[0], neutral[1], frame]
    if not keys:
        stems = {_ONOFF.sub("", b[1]) for b in bs}
        if len(stems) == 1 and len({b[1] for b in bs}) > 1:  # "Clean on" = "Clean off" -> "Clean"
            return ["", stems.pop(), frame]
    rank = lambda b: (2 if b[0] in _DIRECT else 1 if b[0] else 0)
    return list(max(bs, key=rank))  # max keeps the first of equals


CALL_BUDGET_US = 450_000
SPLIT_GAP_US = 10_000
SECTION_GAP_US = 3_000


def _transmit_ok(us):
    if sum(us) <= CALL_BUDGET_US:
        return True
    part = 0
    for i, v in enumerate(us):
        if i % 2 == 1 and v >= SPLIT_GAP_US:
            if part > CALL_BUDGET_US:
                return False
            part = 0
        else:
            part += v
    return part <= CALL_BUDGET_US


def fit_button_budget(t, stats):
    """A simple remote's key whose pattern cannot be sent within 450 ms per call (no >= 10 ms gap to
    split at) is a held-button capture: keep the longest prefix that ends at an inter-section gap
    (>= 3 ms) and fits, then the usual trailing gap. Keys that cannot be cut are dropped."""
    al = t["alphabet"]
    if 40000 not in al:
        al.append(40000)
    trail = al.index(40000)
    keep = []
    for b in t["buttons"]:
        us = [al[x] for x in b[2]]
        if _transmit_ok(us):
            keep.append(b)
            continue
        cut, acc = None, 0
        for i, v in enumerate(us):
            acc += v
            if i % 2 == 1 and v >= SECTION_GAP_US and acc - v <= CALL_BUDGET_US and i < len(us) - 1:
                cut = i
        led = stats.extra.setdefault("ledger", [])
        key = "%s:%s" % (t["source"], t["sourceRef"])
        if cut is None:
            stats.frame_drop(t["source"], t["sourceRef"], b[0] or b[1], "too long to send and no place to cut")
            led.append(["button_too_long_dropped", key, b[0] or b[1], 1])
            continue
        b[2] = list(b[2][:cut]) + [trail]
        led.append(["button_cut_to_budget", key, "%s %d -> %d us" % (b[0] or b[1], sum(us), sum(al[x] for x in b[2])), 1])
        stats.count("button_patterns_cut_to_budget")
        keep.append(b)
    t["buttons"] = keep
    return len(keep) >= 2


def dedupe_buttons(t, stats):
    """Keys of a simple remote that send the same frame (by bit signature) collapse into one: the most
    specific key, or a neutral one when the keys contradict (Temp+ = Temp-). -> False when fewer than
    two distinct keys remain."""
    groups = collections.OrderedDict()
    for b, s in zip(t["buttons"], t["sigs"]):
        groups.setdefault(s, []).append(b)
    if len(groups) == len(t["buttons"]):
        return len(groups) >= 2 or _drop_small(t, stats)
    out, sigs = [], []
    for s, bs in groups.items():
        sigs.append(s)
        if len(bs) == 1:
            out.append(bs[0])
            continue
        chosen = _pick_key(bs)
        out.append(chosen)
        stats.count("duplicate_frame_keys_merged", len(bs) - 1)
        stats.extra.setdefault("dup_keys", []).append(
            [t["source"], t["sourceRef"], [b[0] or b[1] for b in bs], chosen[0] or chosen[1]])
    t["buttons"] = out
    t["sigs"] = sigs
    stats.count("simple_sets_with_duplicate_keys")
    return len(out) >= 2 or _drop_small(t, stats)


def _drop_small(t, stats):
    stats.drop(t["source"], t["sourceRef"], "fewer than two distinct keys")
    return False


def trim_dead_temperatures(t, stats):
    """Per mode, drop edge temperatures whose frames repeat the neighbouring temperature's frame for
    every fan/swing (e.g. cool 10..18 all one frame: the unit clamps at 18). Compared by bit
    signature. A mode left with a single temperature (the frame never depends on it) becomes a
    "no temperature choice" mode."""
    sig = {}
    for c, s in zip(t["cells"], t["sigs"][1:]):
        sig[(c[0], c[1], c[2], c[3])] = s

    def same(m, combos, a, b):
        n = 0
        for fs in combos:
            sa, sb = sig.get((m,) + fs + (a,)), sig.get((m,) + fs + (b,))
            if sa is None and sb is None:
                continue
            if sa is None or sb is None or sa != sb:
                return False
            n += 1
        return n > 0

    drop = set()
    templess = set()
    for m in sorted({c[0] for c in t["cells"]}):
        temps = sorted({c[3] for c in t["cells"] if c[0] == m and c[3] is not None})
        combos = sorted({(c[1], c[2]) for c in t["cells"] if c[0] == m})
        rem = list(temps)
        while len(rem) >= 2 and same(m, combos, rem[0], rem[1]):
            drop |= {(m,) + fs + (rem[0],) for fs in combos}
            rem.pop(0)
        while len(rem) >= 2 and same(m, combos, rem[-1], rem[-2]):
            drop |= {(m,) + fs + (rem[-1],) for fs in combos}
            rem.pop()
        if len(rem) == 1 and len(temps) >= 3:
            templess.add(m)
    if not drop:
        return
    keep_cells, keep_sigs = [], [t["sigs"][0]]
    for c, s in zip(t["cells"], t["sigs"][1:]):
        if (c[0], c[1], c[2], c[3]) in drop:
            stats.count("dead_temperature_cells_trimmed")
            continue
        if c[0] in templess:
            c = [c[0], c[1], c[2], None, c[4]]
        keep_cells.append(c)
        keep_sigs.append(s)
    if templess:
        stats.count("modes_without_temperature_effect", len(templess))
    if t.get("on"):
        keep_sigs.append(t["sigs"][-1])
    t["cells"] = keep_cells
    t["sigs"] = keep_sigs


def refresh_axes(t):
    """Recompute modes / fans / swings / temps from the cells that survived."""
    from .normalize import MODE_ORDER
    cells = t["cells"]
    t["modes"] = [m for m in MODE_ORDER if any(c[0] == m for c in cells)]
    used_f = {c[1] for c in cells}
    used_s = {c[2] for c in cells}
    t["fans"] = [f for f in t["fans"] if f in used_f]
    t["swings"] = [s for s in t["swings"] if s in used_s]
    t["temps"] = sorted({c[3] for c in cells if c[3] is not None})


REPEAT_GAP_US = 4000   # an OFF gap of at least this (after a normal mark) separates sections


def _sections(frame):
    """Split a raw frame into sections at inter-frame gaps. -> list of (start, end) entry indices;
    a section ends with (and includes) its gap or the trailing gap."""
    p = bit_params(frame)
    cls = bit_classes(frame, p)
    cuts = [i for i in range(1, len(frame), 2)
            if cls[i] == "G" or (cls[i] == "S" and frame[i] >= REPEAT_GAP_US)]
    if not cuts or cuts[-1] != len(frame) - 1:
        cuts.append(len(frame) - 1)
    out, start = [], 0
    for c in cuts:
        out.append((start, c + 1))
        start = c + 1
    return out, cls


def _copies(frame):
    """-> (period_sections, copies, sections): the frame is `copies` repetitions of its first
    `period` sections (bit-identical under the decoder; a truncated final copy counts)."""
    secs, cls = _sections(frame)
    keys = [cls[a:b - 1] for a, b in secs]  # class strings without the closing gap
    n = len(keys)
    for p in range(1, n // 2 + 1):
        ok = all(keys[i] == keys[i % p] for i in range(n - 1))
        last = keys[n - 1]
        ok = ok and (last == keys[(n - 1) % p] or keys[(n - 1) % p].startswith(last))
        if ok:
            return p, -(-n // p), secs
    return n, 1, secs


def collapse_repeats(t, stats):
    """A capture that repeats one frame many times is a held button: keep what the remote needs.
    Per table, from the copy counts of its states: when most states (>= 60 %) carry exactly 2 or 3
    copies, that is the protocol (kept; states with more are trimmed to it, states with fewer are
    left alone); when most carry 1, extra copies are dropped; when states carry many copies (a held
    button) 2 are kept (1 if some state has a single copy)."""
    if t["kind"] == "buttons":
        items = [b[2] for b in t["buttons"]]
    else:
        items = [t["off"]] + [c[4] for c in t["cells"]] + ([t["on"]] if t.get("on") else [])
    info = [_copies(f) for f in items]
    ks = [k for _, k, _ in info]
    if max(ks) <= 1:
        return
    kmin = min(ks)
    kmode, n = collections.Counter(ks).most_common(1)[0]
    if kmode in (2, 3) and n >= 0.6 * len(ks):
        keep = kmode
    elif kmode == 1:
        keep = 1
    else:
        keep = 2 if kmin >= 2 else 1
    if max(ks) <= keep:
        return
    new = []
    for f, (p, k, secs) in zip(items, info):
        if k <= keep:
            new.append(f)
            continue
        end = secs[keep * p - 1][1]
        g = list(f[:end])
        g[-1] = 40000  # the gap after the kept copies becomes the trailing gap
        new.append(g)
        stats.count("repeated_copies_dropped", k - keep)
        stats.count("frames_with_repeats_collapsed")
    if t["kind"] == "buttons":
        for b, f in zip(t["buttons"], new):
            b[2] = f
    else:
        t["off"] = new[0]
        for c, f in zip(t["cells"], new[1:]):
            c[4] = f
        if t.get("on"):
            t["on"] = new[-1]
    stats.count("tables_with_repeats_collapsed")


def drop_truncated(t, stats):
    """Drops state frames that are clearly truncated captures (shorter than every common length of
    the table). Works on raw (normalised) frames."""
    if t["kind"] == "buttons" or len(t["cells"]) < 8:
        return
    lens = collections.Counter(len(c[4]) for c in t["cells"])
    n = len(t["cells"])
    common = [l for l, k in lens.items() if k >= max(2, 0.05 * n)]
    if not common:
        return
    shortest = min(common)
    t["commonLengths"] = sorted(common)
    # the most common leading header pair, to repair captures that missed the first header
    heads = collections.Counter()
    for c in t["cells"]:
        f = c[4]
        if len(f) in common and f[0] >= 2.5 * sorted(f[0::2])[len(f) // 4]:
            heads[(f[0], f[1])] += 1
    head = heads.most_common(1)[0][0] if heads and heads.most_common(1)[0][1] >= 0.5 * n else None
    keep = []
    for c in t["cells"]:
        f = c[4]
        if head and len(f) + 2 in common and f[0] < 0.5 * head[0]:
            c = [c[0], c[1], c[2], c[3], [head[0], head[1]] + f]
            stats.count("missing_header_restored")
        if len(c[4]) < shortest and len(c[4]) not in common:
            stats.count("truncated_frames_dropped")
            stats.frame_drop(t["source"], t["sourceRef"], c[:4], "truncated (%d entries, common %s)" % (len(c[4]), sorted(common)))
            continue
        keep.append(c)
    t["cells"] = keep
    refresh_axes(t)
