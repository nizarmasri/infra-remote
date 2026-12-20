"""Frame structure rules (layout outliers, glitch pulses), protocol-agnostic.

The threshold decoder below is a verbatim port of tools/pipeline/ac-audit/bits.py (the independent
data audit's generic decoder; docs/review/ac-data-audit.md section 2) so that the pipeline rejects
exactly what the audit calls malformed:
  * glitch_merge(): spikes / dropouts shorter than 0.6 x the table's data mark (0.55 x its data
    space) are merged into their neighbours, as the audit's degl() reads them;
  * layout_outliers(): a state frame whose per-section bit layout differs from the table's
    majority is capture damage (lost or extra bit, merged pulses, a foreign layout) unless that
    layout is a consistent second form (>= max(4, 2 %) states whose repeated copies agree:
    Toshiba long form, Samsung 21-byte form); a differing leading preamble (<= 8 bits) or repeat
    count is tolerated, as in the audit (structure()).
"""

import math
from collections import Counter


def _cluster_1d(values, ratio=1.35):
    """Greedy clustering in log space of a Counter {value: count} -> list of (centre, count)."""
    items = sorted(values.items())
    clusters = []
    for v, c in items:
        if clusters and v <= clusters[-1][2] * ratio:
            cl = clusters[-1]
            cl[0] += v * c
            cl[1] += c
            cl[2] = v
        else:
            clusters.append([v * c, c, v])
    return [(s / c, c) for s, c, _ in clusters]


def table_params(frames):
    """Learn the data alphabet of a table from its frames."""
    marks = Counter()
    spaces_after_short = Counter()
    for f in frames:
        for i in range(0, len(f) - 1, 2):
            marks[f[i]] += 1
    mcl = sorted(_cluster_1d(marks), key=lambda x: -x[1])
    if not mcl:
        return {"kind": "unknown"}
    m0 = mcl[0][0]
    # spaces following data-like marks
    for f in frames:
        for i in range(0, len(f) - 1, 2):
            if 0.5 * m0 <= f[i] <= 1.8 * m0:
                spaces_after_short[f[i + 1]] += 1
    scl = [c for c in _cluster_1d(spaces_after_short) if c[0] < 8000]
    scl.sort(key=lambda x: -x[1])
    # pulse distance: two well populated space clusters below 3 ms, ratio >= 1.5
    pd = None
    if len(scl) >= 2:
        a, b = sorted([scl[0], scl[1]])
        if b[0] / a[0] >= 1.3 and b[1] >= 0.02 * (a[1] + b[1]):
            pd = (a[0], b[0])
    # pulse width: marks bimodal below 3 ms with a dominant single space
    pw = None
    short_marks = [c for c in mcl if c[0] < 3000]
    if len(short_marks) >= 2:
        a, b = sorted(short_marks[:2])
        if b[0] / a[0] >= 1.5 and b[1] >= 0.05 * (a[1] + b[1]):
            pw = (a[0], b[0])
    if pd:
        s0, s1 = pd
        return {"kind": "pd", "m0": m0, "s0": s0, "s1": s1, "thr": math.sqrt(s0 * s1),
                "smax": min(1.6 * s1, s1 + 0.6 * (s1 - s0))}
    if pw:
        m_short, m_long = pw
        sp = Counter()
        for f in frames:
            for i in range(0, len(f) - 1, 2):
                if f[i] < 1.6 * m_long:
                    sp[f[i + 1]] += 1
        scl2 = sorted(_cluster_1d(sp), key=lambda x: -x[1])
        s = scl2[0][0] if scl2 else m_short
        return {"kind": "pw", "m0": m_short, "m1": m_long, "thr": math.sqrt(m_short * m_long),
                "s": s, "gap": max(2.2 * s, 2500)}
    return {"kind": "unknown", "m0": m0}


def _q(v):
    """Coarse duration label for structural tokens (250 us below 10 ms, 1 ms above)."""
    if v < 10000:
        return int(round(v / 250.0) * 250)
    return int(round(v / 1000.0) * 1000)


def degl(frame, p):
    """Merge glitch spikes / dropouts -> (cleaned pattern, glitch count)."""
    if p["kind"] == "pd":
        min_mark, min_space = 0.6 * p["m0"], 0.55 * p["s0"]
    else:
        min_mark, min_space = 0.6 * p["m0"], 0.55 * p["s"]
    out = []
    g = 0
    i = 0
    n = len(frame)
    while i < n:
        v = frame[i]
        is_mark = (len(out) % 2 == 0)
        if is_mark and v < min_mark and out and i + 1 < n:
            # spike inside a space: previous space + spike + next space
            out[-1] += v + frame[i + 1]
            g += 1
            i += 2
            continue
        if (not is_mark) and v < min_space and out and i + 1 < n - 1:
            # dropout inside a mark: previous mark + dropout + next mark
            out[-1] += v + frame[i + 1]
            g += 1
            i += 2
            continue
        out.append(v)
        i += 1
    if len(out) % 2:
        out.append(40000)
    return out, g


def decode(frame, p):
    """-> (sections [(lead, bits)], glitches, tokens) for one frame under table params p."""
    if p["kind"] == "unknown":
        return None, 0, None
    f, glitches = degl(frame, p)
    sections = []
    tokens = []
    cur = []
    lead = "S"
    n = len(f)
    kind = p["kind"]
    m0 = p["m0"]
    for i in range(0, n - 1, 2):
        m, s = f[i], f[i + 1]
        if kind == "pd":
            s0, s1, thr = p["s0"], p["s1"], p["thr"]
            if 0.5 * m0 <= m <= 1.8 * m0 and 0.5 * s0 <= s <= p["smax"]:
                cur.append("1" if s > thr else "0")
                continue
        else:
            ms, ml, thr, sp = p["m0"], p["m1"], p["thr"], p["s"]
            if 0.5 * ms <= m <= 1.6 * ml and 0.5 * sp <= s <= 1.8 * sp:
                cur.append("1" if m > thr else "0")
                continue
            if 0.5 * ms <= m <= 1.6 * ml and s > 1.8 * sp:
                cur.append("1" if m > thr else "0")
                sections.append((lead, "".join(cur)))
                cur = []
                lead = "G%d" % _q(s)
                tokens.append(lead)
                continue
        if cur:
            sections.append((lead, "".join(cur)))
            cur = []
        if 0.5 * m0 <= m <= 1.8 * m0:
            lead = "G%d" % _q(s)
        else:
            lead = "H%d/%d" % (_q(m), _q(s))
        tokens.append(lead)
    if cur:
        sections.append((lead, "".join(cur)))
    return sections, glitches, tokens


def signature(sections):
    return tuple((ld if ld.startswith("H") else ("G" if ld.startswith("G") else ld), len(b))
                 for ld, b in sections if len(b) > 0)


def to_bytes(bits, lsb=True):
    """'0101...' -> list of ints, 8 bits each (trailing partial byte dropped)."""
    out = []
    for k in range(0, len(bits) - 7, 8):
        chunk = bits[k:k + 8]
        if lsb:
            chunk = chunk[::-1]
        out.append(int(chunk, 2))
    return out


def hexs(bs):
    return " ".join("%02X" % b for b in bs)


# ----------------------------------------------------------------------------- pipeline rules

def _sections(secs):
    return [(ld, b) for ld, b in (secs or []) if b]


def _consistent_copies(secs):
    same_len = {}
    for _, b in _sections(secs):
        same_len.setdefault(len(b), []).append(b)
    return all(len(set(v)) == 1 for k, v in same_len.items() if len(v) > 1 and k >= 16)


def classify(frames_by_cell, p):
    """frames_by_cell: [(key, frame)] of a table's state cells. -> (majority signature,
    {index: class}) with class in bits / corrupt / layout (malformed, dropped) or altform /
    preamble / sections (tolerated)."""
    dec = []
    for _, f in frames_by_cell:
        secs, g, tok = decode(f, p)
        dec.append((signature(secs), secs, tok))
    sc = Counter(d[0] for d in dec)
    if not sc:
        return None, {}
    sig = sc.most_common(1)[0][0]
    n = len(dec)
    alt = set()
    for sg, k in sc.items():
        if sg == sig or k < max(4, 0.02 * n):
            continue
        idx = [i for i, d in enumerate(dec) if d[0] == sg]
        ok = sum(1 for i in idx if _consistent_copies(dec[i][1]))
        if ok >= 0.9 * len(idx):
            alt.add(sg)
    out = {}
    own = {ld for ld, _ in sig}
    core_own = [x for x in sig if x[1] > 8]
    for i, (s2, secs, tok) in enumerate(dec):
        if s2 == sig:
            continue
        if s2 in alt:
            out[i] = "altform"
            continue
        if len(s2) == len(sig) and all(a[0] == b[0] for a, b in zip(s2, sig)):
            diffs = [(j, b[1] - a[1]) for j, (a, b) in enumerate(zip(sig, s2)) if a[1] != b[1]]
            if len(diffs) == 1 and diffs[0][0] == 0 and sig[0][0] in ("S", "G") and sig[0][1] <= 8:
                out[i] = "preamble"
            else:
                out[i] = "bits"
            continue
        odd = [t for t in (tok or []) if t.startswith("H") and t not in own]
        core = [x for x in s2 if x[1] > 8]
        if odd and any(int(t[1:].split("/")[0]) < 2.6 * p["m0"] for t in odd):
            out[i] = "corrupt"
        elif core and core_own and set(core) <= set(core_own) and len(core) != len(core_own):
            out[i] = "sections"
        elif core and core_own and set(core_own) <= set(core) and len(core) != len(core_own):
            out[i] = "sections"
        else:
            out[i] = "layout"
    return sig, out


MALFORMED = ("bits", "corrupt", "layout")


def _decodable(frames, p):
    sigs = [signature(decode(f, p)[0]) for f in frames]
    top, n_top = Counter(sigs).most_common(1)[0]
    small = sum(1 for _, n in top if n < 8)
    return bool(top) and n_top >= 0.5 * len(sigs) and small <= max(1, len(top) // 3)


def glitch_merge(t, stats):
    """Before cleaning: merge spikes / dropouts below 0.6 x the table's data mark (0.55 x its data
    space) into their neighbours, only where the threshold decoder can read the table (as the
    audit's "decodable"; 3-level and Manchester-like codes have legitimate short pulses)."""
    if t["kind"] != "table" or len(t["cells"]) < 4:
        return
    frames = [t["off"]] + [c[4] for c in t["cells"]] + ([t["on"]] if t.get("on") else [])
    p = table_params(frames)
    if p["kind"] == "unknown" or not _decodable([c[4] for c in t["cells"]], p):
        stats.count("structure_rules_skipped_undecodable")
        t["_undecodable"] = True
        return
    merged = touched = 0
    for c in t["cells"]:
        f2, g = degl(c[4], p)
        if g:
            c[4] = f2
            merged += g
            touched += 1
    if t.get("on"):
        t["on"] = degl(t["on"], p)[0]
    t["off"] = degl(t["off"], p)[0]
    if merged:
        stats.count("structure_glitches_merged", merged)
        stats.count("structure_glitch_cells", touched)
        stats.extra.setdefault("ledger", []).append(
            ["glitch_merge", "%s:%s" % (t["source"], t["sourceRef"]),
             "pulses below 0.6 x data mark / 0.55 x data space", merged])


def layout_outliers(t, stats):
    """After cleaning (frames as packed): drop state cells whose bit layout differs from the table's
    majority (malformed), unless a consistent second form. -> False if more than half of the
    states are malformed (table dropped). Keeps t["sigs"] aligned."""
    if t["kind"] != "table" or len(t["cells"]) < 4 or t.pop("_undecodable", False):
        return True
    al = t["alphabet"]
    frames = [[al[x] for x in c[4]] for c in t["cells"]]
    p = table_params([[al[x] for x in t["off"]]] + frames)
    if p["kind"] == "unknown":
        return True
    sig, cls = classify([(None, f) for f in frames], p)
    bad = {i for i, k in cls.items() if k in MALFORMED}
    if not bad:
        return True
    led = stats.extra.setdefault("ledger", [])
    key = "%s:%s" % (t["source"], t["sourceRef"])
    if len(bad) > 0.5 * len(t["cells"]):
        stats.drop(t["source"], t["sourceRef"], "audit: %d of %d state frames have a broken layout" % (
            len(bad), len(t["cells"])))
        led.append(["layout_table_dropped", key, "%d of %d malformed" % (len(bad), len(t["cells"])), len(t["cells"])])
        return False
    for i in sorted(bad):
        stats.frame_drop(t["source"], t["sourceRef"], t["cells"][i][:4], "malformed layout (%s)" % cls[i])
    led.append(["layout_outlier", key, ",".join(sorted({cls[i] for i in bad})), len(bad)])
    stats.count("layout_outliers_dropped", len(bad))
    cells = t["cells"]
    state_sigs = t["sigs"][1:1 + len(cells)]
    tail = t["sigs"][1 + len(cells):]
    keep = [i for i in range(len(cells)) if i not in bad]
    t["cells"] = [cells[i] for i in keep]
    t["sigs"] = [t["sigs"][0]] + [state_sigs[i] for i in keep] + tail
    return True
