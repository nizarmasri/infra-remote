"""Protocol-agnostic audit of every stateful AC table (check 1, 3 heuristics, 5).

python3 -I tools/pipeline/ac-audit/generic.py      -> work/generic.json.gz + work/generic_rows.json.gz

Per table:
  A. structure: state frames whose raw pattern differs from the table's majority (entry count,
     glitch spikes/dropouts, lost/extra bits, corrupt mid-frame pulses, missing/extra sections);
  B. integrity: repeated copies inside a frame must agree, inverted byte pairs must hold, and the
     checksum rule learnt from the table's own majority must hold;
  C. fields: per mode, every non-constant bit is assigned to the one axis (fan, swing, temperature)
     whose label it is a function of; per label the majority bit pattern is that label's code;
     cells whose code is another label's code are mislabelled, codes matching no label are
     corrupt; mode bits likewise;
  D. duplicates: states sharing one frame (by which labels differ);
  E. temperature: per mode the code sequence over temperatures (linear / lookup / non-injective /
     isolated deviations), cross-mode map agreement;
  F. power: off frame vs on states (power bits, off-like states, off equal to a state),
     separate power-on frames.
"""
import gzip
import json
import os
import sys
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bits  # noqa: E402
import common  # noqa: E402
import load  # noqa: E402

AXES = ("fan", "swing", "temp")
AX_I = {"fan": 1, "swing": 2, "temp": 3}


# ----------------------------------------------------------------------------- A. structure

def structure(t):
    """-> {fid: (class, detail)} for state frames that are not clean majority frames."""
    out = {}
    p = t.p
    if t.sig is None:
        return out
    sig = t.sig
    # a second (or third) layout shared by several states whose repeated copies agree is a
    # protocol variant (Toshiba long form, Samsung 21-byte form), not capture damage
    sc = Counter(t.dec[s[4]]["sig"] for s in t.states)
    alt = set()
    for sg, n in sc.items():
        if sg == sig or sg is None or n < max(4, 0.02 * len(t.states)):
            continue
        fr = [s[4] for s in t.states if t.dec[s[4]]["sig"] == sg]
        ok = 0
        for f in fr:
            secs = [b for _, b in t.sections(f)]
            same_len = defaultdict(list)
            for b in secs:
                same_len[len(b)].append(b)
            if all(len(set(v)) == 1 for k, v in same_len.items() if len(v) > 1 and k >= 16):
                ok += 1
        if ok >= 0.9 * len(fr):
            alt.add(sg)
    for fid in {s[4] for s in t.states}:
        d = t.dec[fid]
        cls = []
        if d["glitch"]:
            cls.append(("glitch", "%d spike/dropout pulse(s) shorter than 0.6 x the data unit" % d["glitch"]))
        if d["sig"] in alt:
            cls.append(("altform", "second frame form %s used by %d states (protocol long/short form)" % (
                "+".join(str(n) for _, n in d["sig"]), sc[d["sig"]])))
        elif d["sig"] != sig:
            s2 = d["sig"]
            if len(s2) == len(sig) and all(a[0] == b[0] for a, b in zip(s2, sig)):
                diffs = [(i, b[1] - a[1]) for i, (a, b) in enumerate(zip(sig, s2)) if a[1] != b[1]]
                if len(diffs) == 1 and diffs[0][0] == 0 and sig[0][0] in ("S", "G") and sig[0][1] <= 8:
                    cls.append(("preamble", "leading %d-bit preamble has %+d bit(s)" % (sig[0][1], diffs[0][1])))
                else:
                    cls.append(("bits", "section bit counts differ: " + ", ".join(
                        "section %d %+d bit(s)" % (i + 1, dlt) for i, dlt in diffs)))
            else:
                # mid-frame structural token that is not one of the table's own headers / gaps
                own = {ld for ld, _ in sig}
                odd = [tok for tok in (d["tokens"] or []) if tok.startswith("H") and
                       not any(tok == o for o in own)]
                ns_own, ns = len(sig), len(s2)
                core = [x for x in s2 if x[1] > 8]
                core_own = [x for x in sig if x[1] > 8]
                if odd and any(int(tok[1:].split("/")[0]) < 2.6 * p["m0"] for tok in odd):
                    cls.append(("corrupt", "a merged or stretched pulse inside the data (%s)" % ",".join(odd[:3])))
                elif core and core_own and set(core) <= set(core_own) and len(core) != len(core_own):
                    cls.append(("sections", "%d of %d data sections (repeat count differs)" % (len(core), len(core_own))))
                elif core and core_own and set(core_own) <= set(core) and len(core) != len(core_own):
                    cls.append(("sections", "%d data sections instead of %d (extra section)" % (len(core), len(core_own))))
                else:
                    cls.append(("layout", "structure %s vs table %s" % (
                        "+".join(str(n) for _, n in s2), "+".join(str(n) for _, n in sig))))
        if d["raw"] != t.rawlen and not cls:
            cls.append(("entries", "%d pattern entries vs %d in the table" % (d["raw"], t.rawlen)))
        if cls:
            out[fid] = cls
    return out


# ----------------------------------------------------------------------------- B. integrity

def _sections_bits(t, fid):
    return [b for _, b in t.sections(fid)]


def copies(t, fids):
    """Pairs of same-shape sections that are identical in >= 90 % of frames -> (pairs, bad fids)."""
    if not t.sig or not fids:
        return [], {}
    shape = [(ld if ld.startswith("H") else ld[:1], n) for ld, n in t.sig]
    pairs = []
    for i in range(len(shape)):
        for j in range(i + 1, len(shape)):
            if shape[i][1] != shape[j][1] or shape[i][1] < 16:
                continue
            same = sum(1 for f in fids if _sections_bits(t, f)[i] == _sections_bits(t, f)[j])
            if same >= 0.9 * len(fids):
                pairs.append((i, j))
    # keep i < j where j is not already a copy of an earlier section
    used = set()
    keep = []
    for i, j in pairs:
        if j in used:
            continue
        keep.append((i, j))
        used.add(j)
    bad = {}
    for f in fids:
        sb = _sections_bits(t, f)
        for i, j in keep:
            if sb[i] != sb[j]:
                nd = sum(1 for a, b in zip(sb[i], sb[j]) if a != b)
                bad.setdefault(f, []).append("copy %d differs from copy %d in %d bit(s)" % (j + 1, i + 1, nd))
    return keep, bad


def complements(t, fids):
    """Byte pairs (section, a, b) whose bits are complements in >= 90 % of frames."""
    if not t.sig or not fids:
        return [], {}
    pairs = []
    for si, (ld, n) in enumerate(t.sig):
        nb = n // 8
        if nb < 2:
            continue
        cands = [(k, k + 1) for k in range(0, nb - 1, 2)] + \
                ([(k, k + nb // 2) for k in range(nb // 2)] if nb % 2 == 0 and nb >= 4 else [])
        for a, b in cands:
            ok = 0
            for f in fids:
                s = _sections_bits(t, f)[si]
                x, y = s[8 * a:8 * a + 8], s[8 * b:8 * b + 8]
                if all(u != v for u, v in zip(x, y)):
                    ok += 1
            if ok >= 0.9 * len(fids):
                pairs.append((si, a, b))
    bad = {}
    for f in fids:
        sb = _sections_bits(t, f)
        for si, a, b in pairs:
            s = sb[si]
            x, y = s[8 * a:8 * a + 8], s[8 * b:8 * b + 8]
            if not all(u != v for u, v in zip(x, y)):
                bad.setdefault(f, []).append("section %d bytes %d/%d not complements" % (si + 1, a, b))
    return pairs, bad


def _nib(v):
    return (v >> 4) + (v & 15)


def checksum_rules(t, fids, comps=()):
    """Learn checksum bytes per section from the table's own majority.

    For every byte j of a section (both bit orders) and every contiguous data range
    k..j-1 before it (or j+1..e after it for a leading checksum), candidates are: sum + c,
    xor ^ c, c - sum, nibble sum + c in the low or high nibble. A rule is kept when >= 95 % of
    the frames satisfy it and the checksum byte takes >= 3 values. Up to two checksum bytes per
    section. Returns [(section, description, positions, params)], bad {fid: [...]}.
    """
    import random
    rules = []
    if not t.sig or len(fids) < 8:
        return rules, {}
    sample = fids if len(fids) <= 400 else random.Random(1).sample(fids, 400)
    for si, (ld, n) in enumerate(t.sig):
        nb = n // 8
        if nb < 3:
            continue
        taken = {a for s2, a, b in comps if s2 == si} | {b for s2, a, b in comps if s2 == si}
        if len(taken) >= nb - 1:
            continue
        for _round in range(2):
            best = None
            for lsb in (True, False):
                data = [bits.to_bytes(_sections_bits(t, f)[si], lsb) for f in sample]
                ps, px, pn = [], [], []
                for d in data:
                    a, b, c = [0], [0], [0]
                    for x in d:
                        a.append(a[-1] + x)
                        b.append(b[-1] ^ x)
                        c.append(c[-1] + _nib(x))
                    ps.append(a)
                    px.append(b)
                    pn.append(c)
                for j in range(1, nb):
                    if j in taken:
                        continue
                    last = [d[j] for d in data]
                    if len(set(last)) < 3:
                        continue
                    ranges = [(k, j) for k in range(0, j)] + [(j + 1, e) for e in range(j + 2, nb + 1)]
                    for k, e in ranges:
                        if any(q in taken for q in range(k, e)):
                            continue
                        sums = [(ps[i][e] - ps[i][k]) & 0xFF for i in range(len(data))]
                        xors = [px[i][e] ^ px[i][k] for i in range(len(data))]
                        nib8 = [(pn[i][e] - pn[i][k]) & 0xFF for i in range(len(data))]
                        nibs = [v & 0xF for v in nib8]
                        cands = {
                            "n8": [(l - v) & 0xFF for l, v in zip(last, nib8)],
                            "nneg": [(l + v) & 0xFF for l, v in zip(last, nib8)],
                            "sum": [(l - v) & 0xFF for l, v in zip(last, sums)],
                            "neg": [(l + v) & 0xFF for l, v in zip(last, sums)],
                            "xor": [l ^ v for l, v in zip(last, xors)],
                            "nlo": [((l & 15) - v) & 15 for l, v in zip(last, nibs)],
                            "nhi": [((l >> 4) - v) & 15 for l, v in zip(last, nibs)],
                        }
                        for kind, cs in cands.items():
                            if kind in ("nlo", "nhi"):
                                tgt = [(l & 15) if kind == "nlo" else (l >> 4) for l in last]
                                fvals = nibs
                            elif kind in ("n8", "nneg"):
                                tgt, fvals = last, nib8
                            elif kind == "xor":
                                tgt, fvals = last, xors
                            else:
                                tgt, fvals = last, sums
                            if len(set(tgt)) < 3 or len(set(fvals)) < 3:
                                continue
                            c, hits = Counter(cs).most_common(1)[0]
                            rate = hits / len(cs)
                            if rate < (0.95 if _round == 0 else 0.995):
                                continue
                            if _round > 0 and (kind not in ("sum", "xor", "neg") or len(set(tgt)) < 6):
                                continue
                            # prefer high rate, then whole-byte rules, then wider ranges
                            score = (round(rate, 3), kind in ("sum", "xor", "neg", "n8", "nneg"), len(set(last)), j, e - k)
                            if best is None or score > best[0]:
                                best = (score, rate, lsb, j, k, e, kind, c)
            if not best:
                break
            score, rate, lsb, j, k, e, kind, c = best
            taken.add(j)
            desc = "section %d byte %d = %s of bytes %d..%d (%s-first) %+d; holds for %.1f %% of learning frames" % (
                si + 1, j, {"sum": "sum", "xor": "xor", "neg": "const - sum", "nlo": "nibble sum (low nibble)",
                            "nhi": "nibble sum (high nibble)", "n8": "sum of nibbles", "nneg": "const - sum of nibbles"}[kind], k, e - 1, "LSB" if lsb else "MSB", c, 100 * rate)
            if kind == "nlo":
                pos = [8 * j + (q if lsb else 7 - q) for q in range(4)]
            elif kind == "nhi":
                pos = [8 * j + (q if lsb else 7 - q) for q in range(4, 8)]
            else:
                pos = list(range(8 * j, 8 * j + 8))
            rules.append((si, desc + ("" if _round == 0 else " [secondary]"), pos, (lsb, j, k, e, kind, c)))
    # trailing 4-bit checksum of sections whose length is 8k + 4 (LG 28-bit, 44-bit IRext layouts)
    for si, (ld, n) in enumerate(t.sig):
        if n % 8 != 4 or n < 12 or any(r[0] == si for r in rules):
            continue
        best = None
        nn = n // 4
        for lsb in (True, False):
            nibs = []
            for f in sample:
                b = _sections_bits(t, f)[si]
                row = [int(b[4 * q:4 * q + 4][::-1] if lsb else b[4 * q:4 * q + 4], 2) for q in range(nn)]
                nibs.append(row)
            last = [r[-1] for r in nibs]
            if len(set(last)) < 3:
                continue
            for k in range(0, nn - 1):
                sums = [sum(r[k:nn - 1]) & 15 for r in nibs]
                if len(set(sums)) < 3:
                    continue
                for kind, cs in (("tsum", [(l - v) & 15 for l, v in zip(last, sums)]),
                                 ("tneg", [(l + v) & 15 for l, v in zip(last, sums)])):
                    c, hits = Counter(cs).most_common(1)[0]
                    rate = hits / len(cs)
                    if rate >= 0.95 and (best is None or (rate, nn - k) > (best[0], nn - best[2])):
                        best = (rate, lsb, k, kind, c)
        if best:
            rate, lsb, k, kind, c = best
            desc = "section %d last nibble = %s of nibbles %d..%d (%s-first) %+d; holds for %.1f %% of learning frames" % (
                si + 1, "sum" if kind == "tsum" else "const - sum", k, nn - 2, "LSB" if lsb else "MSB", c, 100 * rate)
            rules.append((si, desc, list(range(n - 4, n)), (lsb, nn - 1, k, nn - 1, kind, c)))
    bad = {}
    for f in fids:
        for si, desc, pos, prm in rules:
            if not check_rule(_sections_bits(t, f)[si], *prm):
                bad.setdefault(f, []).append("section %d checksum byte %d fails the table's rule" % (si + 1, prm[1]))
    return rules, bad


def check_rule(sbits, lsb, j, k, e, kind, c):
    if kind in ("tsum", "tneg"):
        nn = len(sbits) // 4
        row = [int(sbits[4 * q:4 * q + 4][::-1] if lsb else sbits[4 * q:4 * q + 4], 2) for q in range(nn)]
        if len(row) <= j:
            return False
        v = sum(row[k:e]) & 15
        return ((v + c) & 15 if kind == "tsum" else (c - v) & 15) == row[j]
    d = bits.to_bytes(sbits, lsb)
    if len(d) < max(j + 1, e):
        return False
    seg = d[k:e]
    l = d[j]
    if kind == "sum":
        return (sum(seg) + c) & 0xFF == l
    if kind == "neg":
        return (c - sum(seg)) & 0xFF == l
    if kind == "xor":
        v = c
        for x in seg:
            v ^= x
        return v == l
    v8 = sum(_nib(x) for x in seg) & 0xFF
    if kind == "n8":
        return (v8 + c) & 0xFF == l
    if kind == "nneg":
        return (c - v8) & 0xFF == l
    v = v8 & 0xF
    if kind == "nlo":
        return (v + c) & 15 == (l & 15)
    return (v + c) & 15 == (l >> 4)


# ----------------------------------------------------------------------------- C. fields

def section_offsets(t):
    off = []
    o = 0
    for _, n in t.sig:
        off.append(o)
        o += n
    return off, o


def excluded_positions(t, cps, comps, rules):
    offs, total = section_offsets(t)
    x = set()
    for i, j in cps:
        x.update(range(offs[j], offs[j] + t.sig[j][1]))
    for si, a, b in comps:
        x.update(range(offs[si] + 8 * b, offs[si] + 8 * b + 8))
    for si, desc, pos, _ in rules:
        x.update(offs[si] + q for q in pos)
    return x, total


def majority(patterns):
    c = Counter(patterns)
    (top, n), = c.most_common(1)
    second = c.most_common(2)[1][1] if len(c) > 1 else 0
    return top, n, second


def fields(t, flats, excl, total):
    """Assign bits to axes per mode, learn label codes, find deviating cells.

    Returns (info, anomalies) where anomalies = [(state, axis, own label, encoded label or None,
    hamming distance to own code, certainty)].
    """
    by_mode = defaultdict(list)
    for s in t.good:
        by_mode[s[0]].append(s)
    info = {"modes": {}}
    anomalies = []
    positions = [q for q in range(total) if q not in excl]
    allv = {q: {flats[s[4]][q] for s in t.good} for q in positions}
    varying = [q for q in positions if len(allv[q]) > 1]
    mode_code = {}
    def purity(S, q, a):
        groups = defaultdict(Counter)
        for s in S:
            groups[s[AX_I[a]]][flats[s[4]][q]] += 1
        return sum(max(c.values()) for c in groups.values()) / len(S)

    def assign_bits(S, sel, thr):
        assign = {}
        for q in varying:
            vals = {flats[s[4]][q] for s in S}
            if len(vals) == 1:
                assign[q] = "const"
                continue
            best = (0.0, None)
            for a in sel:
                p = purity(S, q, a)
                if p > best[0]:
                    best = (p, a)
            assign[q] = best[1] if best[0] >= thr else "mixed"
        return assign

    def label_codes(S, a, F):
        groups = defaultdict(list)
        for s in S:
            groups[s[AX_I[a]]].append("".join(flats[s[4]][q] for q in F))
        codes, ambiguous = {}, set()
        for lab, pats in groups.items():
            top, n, second = majority(pats)
            codes[lab] = top
            if n == second:
                ambiguous.add(lab)
        return codes, ambiguous, groups

    for m, S in by_mode.items():
        axes = t.row["axes"][m]
        sel = [a for a, on in zip(AXES, axes) if on]
        # pass 1: candidate field bits (purity >= 0.85) and the cells that deviate on them
        a1 = assign_bits(S, sel, 0.85)
        dev = set()
        for a in sel:
            F = [q for q in varying if a1.get(q) == a]
            if not F:
                continue
            codes, amb, _ = label_codes(S, a, F)
            for s in S:
                if "".join(flats[s[4]][q] for q in F) != codes[s[AX_I[a]]]:
                    dev.add(s)
        # pass 2: re-score each candidate bit without the deviating cells; keep bits that are
        # (nearly) pure there. Noise fields (clock, timers, sequence counters) stay impure.
        clean = [s for s in S if s not in dev] or S
        fld = {}
        for a in sel:
            F = [q for q in varying if a1.get(q) == a and len({flats[s[4]][q] for s in clean}) > 1
                 and purity(clean, q, a) >= 0.98]
            fld[a] = F
        noise = [q for q in varying if a1.get(q) == "mixed"] + \
            [q for a in sel for q in varying if a1.get(q) == a and q not in fld[a]]
        mi = {"fields": {a: len(v) for a, v in fld.items()}, "mixed": len(noise), "codes": {}}
        for a in sel:
            F = fld[a]
            if not F:
                mi["codes"][a] = "no field bits"
                continue
            codes, ambiguous, groups = label_codes(clean, a, F)
            # labels whose every cell deviates keep the majority of all their cells
            for lab, pats in label_codes(S, a, F)[2].items():
                if lab not in codes:
                    codes[lab] = majority(pats)[0]
            mi["codes"][a] = {str(k): v for k, v in codes.items()}
            inv = defaultdict(list)
            for lab, c in codes.items():
                inv[c].append(lab)
            n_lab = Counter(s[AX_I[a]] for s in S)
            for s in S:
                lab = s[AX_I[a]]
                pat = "".join(flats[s[4]][q] for q in F)
                if pat == codes[lab]:
                    continue
                enc = [l for l in inv.get(pat, []) if l != lab]
                hd = sum(1 for u, v in zip(pat, codes[lab]) if u != v)
                cert = "ambiguous" if lab in ambiguous else ("certain" if n_lab[lab] >= 3 else "likely")
                anomalies.append((s, a, lab, enc[0] if enc else None, hd, cert, F))
        info["modes"][m] = mi
    # mode field: bits nearly constant within every mode and varying across modes
    if len(by_mode) >= 2:
        M = []
        for q in varying:
            ok = True
            vals = set()
            for m, S in by_mode.items():
                c = Counter(flats[s[4]][q] for s in S)
                top, n = c.most_common(1)[0]
                if n < 0.97 * len(S) or len(S) < 2:
                    ok = False
                    break
                vals.add(top)
            if ok and len(vals) > 1:
                M.append(q)
        if M:
            for m, S in by_mode.items():
                mode_code[m] = majority(["".join(flats[s[4]][q] for q in M) for s in S])[0]
            inv = defaultdict(list)
            for m, c in mode_code.items():
                inv[c].append(m)
            info["mode_bits"] = len(M)
            info["mode_codes"] = mode_code
            for m, S in by_mode.items():
                for s in S:
                    pat = "".join(flats[s[4]][q] for q in M)
                    if pat != mode_code[m]:
                        enc = [x for x in inv.get(pat, []) if x != m]
                        hd = sum(1 for u, v in zip(pat, mode_code[m]) if u != v)
                        anomalies.append((s, "mode", m, enc[0] if enc else None, hd, "certain", M))
            dup_modes = [v for v in inv.values() if len(v) > 1]
            if dup_modes:
                info["same_mode_code"] = dup_modes
    return info, anomalies


# ----------------------------------------------------------------------------- E. temperature

def temp_sequences(t, info, flats):
    """Per mode: the temperature code sequence and its shape."""
    out = {}
    for m, mi in info["modes"].items():
        codes = mi["codes"].get("temp")
        if not isinstance(codes, dict) or len(codes) < 3:
            continue
        temps = sorted(codes, key=float)
        pats = [codes[x] for x in temps]
        nb = len(pats[0])
        res = {"n": len(temps), "bits": nb}
        if len(set(pats)) < len(pats):
            groups = defaultdict(list)
            for x, pt in zip(temps, pats):
                groups[pt].append(x)
            res["shape"] = "non-injective"
            res["same"] = [g for g in groups.values() if len(g) > 1]
            out[m] = res
            continue
        best = None
        for order in ("asc", "desc"):
            vals = [int(pt[::-1], 2) if order == "asc" else int(pt, 2) for pt in pats]
            tv = [float(x) for x in temps]
            diffs = [(vals[i + 1] - vals[i]) / ((tv[i + 1] - tv[i]) / t.row["step"]) for i in range(len(vals) - 1)]
            dc = Counter(diffs)
            d, n = dc.most_common(1)[0]
            if best is None or n > best[2]:
                best = (order, vals, n, d, diffs)
        order, vals, n, d, diffs = best
        if n == len(diffs):
            res["shape"] = "linear"
            res["inc"] = d
        elif d != 0 and n >= 0.6 * len(diffs):
            # isolated deviations from the dominant line
            tv = [float(x) for x in temps]
            base = None
            # anchor: value at the first temperature that is consistent with its successor
            for i in range(len(diffs)):
                if diffs[i] == d:
                    base = vals[i] - d * (tv[i] - tv[0]) / t.row["step"]
                    break
            dev = []
            for x, v in zip(tv, vals):
                expect = base + d * (x - tv[0]) / t.row["step"]
                if v != expect:
                    enc = tv[0] + (v - base) / d * t.row["step"]
                    dev.append((x, enc))
            res["shape"] = "linear-with-deviations"
            res["inc"] = d
            res["deviations"] = dev
        else:
            res["shape"] = "lookup"
        res["order"] = order
        res["values"] = vals
        out[m] = res
    return out


def cross_mode_temp(t, info):
    """Modes whose temperature code map differs from the majority map of the other modes
    (same field bits). Heuristic: some protocols encode auto/dry temperatures differently."""
    maps = {}
    for m, mi in info["modes"].items():
        codes = mi["codes"].get("temp")
        if isinstance(codes, dict) and len(codes) >= 3:
            maps[m] = codes
    if len(maps) < 3:
        return []
    out = []
    temps = set()
    for c in maps.values():
        temps |= set(c)
    for m, c in maps.items():
        others = [o for o in maps if o != m]
        for x in c:
            ov = [maps[o][x] for o in others if x in maps[o] and len(maps[o][x]) == len(c[x])]
            if len(ov) < 2:
                continue
            top, n = Counter(ov).most_common(1)[0]
            if n == len(ov) and c[x] != top:
                enc = [y for y in temps if all(maps[o].get(y) == c[x] for o in others if y in maps[o])
                       and any(y in maps[o] for o in others)]
                out.append((m, x, enc[0] if enc else None))
    return out


# ----------------------------------------------------------------------------- D. duplicates

def duplicates(t):
    by = defaultdict(list)
    for s in t.states:
        by[s[4]].append(s)
    out = []
    for fid, ss in by.items():
        if len(ss) < 2:
            continue
        for i in range(len(ss)):
            for j in range(i + 1, len(ss)):
                a, b = ss[i], ss[j]
                diff = [n for n, k in (("mode", 0), ("fan", 1), ("swing", 2), ("temp", 3)) if a[k] != b[k]]
                out.append((a, b, diff))
    return out


def dead_axes(t):
    """Per mode and selectable axis: groups (other labels fixed) where every value of the axis
    sends one frame. -> [(mode, axis, dead groups, groups, values)]"""
    out = []
    by_mode = defaultdict(list)
    for s in t.states:
        by_mode[s[0]].append(s)
    for m, S in by_mode.items():
        for a, on in zip(AXES, t.row["axes"][m]):
            if not on:
                continue
            k = AX_I[a]
            groups = defaultdict(dict)
            for s in S:
                key = tuple(s[i] for i in (1, 2, 3) if i != k)
                groups[key][s[k]] = s[4]
            multi = [g for g in groups.values() if len(g) >= 2]
            if not multi:
                continue
            dead = sum(1 for g in multi if len(set(g.values())) == 1)
            # values that always share their frame with another value
            vals = sorted({v for g in multi for v in g}, key=str)
            same_pairs = Counter()
            for g in multi:
                inv = defaultdict(list)
                for v, f in g.items():
                    inv[f].append(v)
                for vs in inv.values():
                    for i in range(len(vs)):
                        for j in range(i + 1, len(vs)):
                            same_pairs[tuple(sorted((str(vs[i]), str(vs[j]))))] += 1
            always = [p for p, c in same_pairs.items() if c == sum(1 for g in multi if p[0] in map(str, g) and p[1] in map(str, g))]
            if dead or always:
                out.append({"mode": m, "axis": a, "dead_groups": dead, "groups": len(multi),
                            "values": [str(v) for v in vals], "always_same": always})
    return out


# ----------------------------------------------------------------------------- F. power

def power(t, flats, excl, total, rules, r_comps=()):
    res = {}
    off = t.off
    states_fids = {s[4] for s in t.states}
    res["off_equals_state"] = [t.label(s) for s in t.states if s[4] == off]
    od = t.dec[off]
    res["off_sig_same"] = od["sig"] == t.sig
    res["off_glitch"] = od["glitch"]
    if od["sig"] == t.sig and t.good:
        fo = t.flat(off)
        positions = [q for q in range(total) if q not in excl]
        n = len(t.good)
        maj = {}
        for q in positions:
            c = Counter(flats[s[4]][q] for s in t.good)
            v, k = c.most_common(1)[0]
            if k >= 0.98 * n:
                maj[q] = v
        pbits = [q for q, v in maj.items() if fo[q] != v]
        res["power_bits"] = len(pbits)
        res["power_pos"] = pbits[:16]
        if pbits:
            offlike = [s for s in t.good if all(flats[s[4]][q] == fo[q] for q in pbits)]
            res["offlike"] = [t.label(s) for s in offlike]
        # off vs states: hamming over non-excluded positions
        dists = []
        for s in t.good:
            fs = flats[s[4]]
            dists.append((sum(1 for q in positions if fs[q] != fo[q]), s))
        dists.sort(key=lambda x: x[0])
        res["off_nearest"] = (dists[0][0], t.label(dists[0][1])) if dists else None
        # differs only inside field bits?
        res["off_only_fields"] = not pbits
        # integrity of off frame under learned rules
        bad = []
        for si, desc, pos, prm in rules:
            if "[secondary]" in desc:
                continue
            if not check_rule(t.sections(off)[si][1], *prm):
                bad.append(si + 1)
        # complement pairs must hold in the off frame too
        for si, a, b in r_comps:
            s = t.sections(off)[si][1]
            if not all(u != v for u, v in zip(s[8 * a:8 * a + 8], s[8 * b:8 * b + 8])):
                bad.append("complement %d/%d" % (a, b))
        res["off_checksum_fail"] = bad
    if t.power_on >= 0:
        pon = t.power_on
        pd = t.dec[pon]
        res["power_on"] = {
            "equals_off": pon == off,
            "equals_state": [t.label(s) for s in t.states if s[4] == pon][:5],
            "sig_same": pd["sig"] == t.sig,
            "raw": pd["raw"],
        }
        if pd["sig"] == t.sig and od["sig"] == t.sig:
            fp, fo = t.flat(pon), t.flat(off)
            res["power_on"]["bits_from_off"] = sum(1 for a, b in zip(fp, fo) if a != b)
            near = min((sum(1 for a, b in zip(fp, flats[s[4]]) if a != b), t.label(s)) for s in t.good) if t.good else None
            res["power_on"]["nearest_state"] = near
    return res


# ----------------------------------------------------------------------------- driver

def analyse(t):
    r = {"hash": t.hash, "kind": t.p["kind"], "states": len(t.states), "good": len(t.good),
         "sig": [list(x) for x in (t.sig or [])], "rawlen": t.rawlen}
    rows = []
    if t.sig is None:
        r["undecodable"] = True
        return r, rows
    small = sum(1 for _, n in t.sig if n < 8)
    r["decodable"] = (len(t.good) >= 0.5 * len(t.states)) and small <= max(1, len(t.sig) // 3)
    if not r["decodable"]:
        r["undecodable_reason"] = "majority layout covers %d of %d states; %d of %d sections shorter than 8 bits" % (
            len(t.good), len(t.states), small, len(t.sig))
    st = structure(t)
    r["structure"] = {}
    for fid, cls in st.items():
        for c, d in cls:
            r["structure"][c] = r["structure"].get(c, 0) + sum(1 for s in t.states if s[4] == fid)
    for s in t.states:
        if s[4] in st:
            for c, d in st[s[4]]:
                rows.append(("structure", s, c, d))
    gf = sorted({s[4] for s in t.good})
    cps, badc = copies(t, gf)
    comps, badp = complements(t, gf)
    rules, badr = checksum_rules(t, gf, comps)
    r["copies"] = cps
    r["complements"] = comps
    r["rules"] = [x[1] for x in rules]
    for s in t.good:
        for d in badc.get(s[4], []):
            rows.append(("integrity", s, "copies", d))
        for d in badp.get(s[4], []):
            rows.append(("integrity", s, "complement", d))
        for d in badr.get(s[4], []):
            rows.append(("integrity", s, "checksum", d))
    r["integrity"] = {"copies": sum(1 for s in t.good if s[4] in badc),
                      "complement": sum(1 for s in t.good if s[4] in badp),
                      "checksum": sum(1 for s in t.good if s[4] in badr)}
    flats = {f: t.flat(f) for f in gf}
    excl, total = excluded_positions(t, cps, comps, rules)
    info, anomalies = fields(t, flats, excl, total)
    r["fields"] = info
    bad_integrity = set(badc) | set(badp) | set(badr)
    for (s, a, lab, enc, hd, cert, F) in anomalies:
        if s[4] in bad_integrity:
            cert = "integrity-failed frame"
        rows.append(("field", s, a, {"label": lab, "encodes": enc, "hd": hd, "cert": cert, "nbits": len(F)}))
    r["anomalies"] = len(anomalies)
    ts = temp_sequences(t, info, flats)
    r["temp"] = ts
    r["cross_mode"] = cross_mode_temp(t, info)
    dups = duplicates(t)
    r["dups"] = Counter(tuple(d[2]) for d in dups)
    r["dups"] = {"+".join(k): v for k, v in r["dups"].items()}
    for a, b, diff in dups:
        rows.append(("dup", a, "+".join(diff), t.label(b)))
    r["power"] = power(t, flats, excl, total, rules, comps)
    r["dead_axes"] = dead_axes(t)
    return r, rows


def main():
    head, rows = load.codesets()
    prov, _ = load.provenance()
    results = []
    allrows = []
    for i, row in enumerate(rows):
        t = common.Table(row)
        r, fr = analyse(t)
        r["src"] = load.short_src(prov[t.hash])
        r["evidence"] = prov[t.hash]["evidence"]
        results.append(r)
        for kind, s, cls, d in fr:
            allrows.append((t.hash, kind, t.label(s), cls, d))
    os.makedirs(load.WORK, exist_ok=True)
    with gzip.open(os.path.join(load.WORK, "generic.json.gz"), "wt") as f:
        json.dump({"pack": head, "tables": results}, f, default=str)
    with gzip.open(os.path.join(load.WORK, "generic_rows.json.gz"), "wt") as f:
        json.dump(allrows, f, default=str)
    print("tables", len(results), "rows", len(allrows))


if __name__ == "__main__":
    main()
