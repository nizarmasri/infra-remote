"""Protocol-agnostic threshold decoder: frame (us pattern) -> sections of bits.

Per code set the data mark M0 and the two data spaces S0 < S1 (pulse distance) or the two data
marks M0 < M1 with one space (pulse width) are learnt from all frames of the table. Each frame is
then read pair by pair (mark, space):
  * a data pair (mark near M0, space near S0 or S1) is a bit: 0 = short space, 1 = long space
    (pulse width: 0 = short mark, 1 = long mark);
  * anything else (a long header mark, an inter-section gap, a footer) is a structural token that
    ends the current section.
Short spikes (marks or spaces well below the data unit) are glitches; they are counted, and the
frame is read as if they were merged into their neighbours (an AC receiver may well read them as
extra bits, so a glitch count > 0 is a finding in itself).

A decoded frame is (sections, glitches) where sections = [(lead, bits)], lead = a coarse
description of the structural token in front of the section ("H9000/4500", "G20000", "S" for
start), bits = a '0'/'1' string. The signature of a frame is the tuple of (lead class, len(bits)).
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
