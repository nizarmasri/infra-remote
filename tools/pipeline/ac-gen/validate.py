#!/usr/bin/env python3
"""Validate the decoded IRext tables against captured SmartIR tables.

Usage: python3 -I tools/pipeline/ac-gen/validate.py   (after gen_irext.py expand)

For every (SmartIR table, IRext table) pair whose frame layout is compatible, each captured frame
is decoded into code bytes *using the IRext table's own layout* (boot code, zero/one timings,
delay codes, bits per byte, bit order) and compared with the bytes the port generates for the
same state (mode, fan, swing, temperature) under each candidate key. Byte-level comparison
localises any difference to a field or checksum. Writes out/work/validation.json.
"""
import collections
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import captures  # noqa: E402
import gen_irext as g  # noqa: E402

OUT = os.path.join(g.WORK, "validation.json")
GAP = 5000  # an expected OFF duration this long is an inter-section gap: any long value is fine


def template(rec):
    """One copy of the frame as slots: ("f", us) fixed entry or ("b", byte, mask) bit pair."""
    pr = rec["proto"]
    q = g.protocol_of(rec)
    n = len(pr["default"])
    slots = [("f", v) for v in pr["boot"]]
    tail = None
    for pos, ts in pr["dc"]:
        if pos == -1:
            tail = ts
    for i in range(n):
        bn = q.bits_per_byte(i)
        for j in range(bn):
            mask = ((1 << (bn - 1)) >> j) & 0xFF if pr["endian"] == 0 else (1 << j) & 0xFF
            slots.append(("b", i, mask))
        for pos, ts in pr["dc"]:
            if pos == i:
                slots += [("f", v) for v in ts]
        if pr["last_bit"] == 0 and i == n - 1:
            slots.append(("f", pr["one"][0]))
        if tail is not None and i == n - 1:
            slots += [("f", v) for v in tail]
    return slots, n


def template_len(slots):
    return sum(2 if s[0] == "b" else 1 for s in slots)


def fixed_ok(c, e, is_space, last):
    if last:
        return True
    if is_space and e >= GAP:
        return c >= 0.5 * e or c >= 4000
    return abs(c - e) <= max(220, 0.38 * e)


def decode_copy(c, start, slots, n, zero, one):
    """-> (bytes, transmitted-bit masks, bad slot count, next index) or None if too short."""
    code = [0] * n
    sent = [0] * n
    idx = start
    bad = 0
    total = template_len(slots)
    zl, zh = max(zero[0], 1), max(zero[1], 1)
    ol, oh = max(one[0], 1), max(one[1], 1)
    k = 0
    for s in slots:
        last = (k == total - 1)
        if s[0] == "f":
            if idx >= len(c):
                if last:
                    break
                return None
            if not fixed_ok(c[idx], s[1], idx % 2 == 1, last):
                bad += 1
            idx += 1
            k += 1
        else:
            if idx + 1 >= len(c):
                if idx < len(c) and idx + 1 == len(c) and k + 2 == total:
                    m, sp = c[idx], zh  # final space missing: undecidable unless mark-coded
                else:
                    return None
            else:
                m, sp = c[idx], c[idx + 1]
            d0 = abs(m - zl) / zl + abs(sp - zh) / zh
            d1 = abs(m - ol) / ol + abs(sp - oh) / oh
            if min(d0, d1) > 0.9:
                bad += 1
            if d1 < d0:
                code[s[1]] |= s[2]
            sent[s[1]] |= s[2]
            idx += 2
            k += 2
    return code, sent, bad, idx


def decode_frame(c, slots, n, zero, one):
    """-> (code, sent, bad, tail) or None. tail: "end" when the capture holds nothing after the
    copy (or only identical repeats of it), "more" when it carries further, different content
    (the IRext frame then only reproduces a prefix of what the remote sends)."""
    r = decode_copy(c, 0, slots, n, zero, one)
    if r is None:
        return None
    code, sent, bad, idx = r
    tail = "end"
    while True:
        if idx % 2 == 1:
            idx += 1  # the copy ended with a mark: skip the gap that follows it
        if idx >= len(c) - 1:
            break
        r2 = decode_copy(c, idx, slots, n, zero, one)
        if r2 is None or r2[2] > 0 or not same(r2[0], code, sent) or r2[3] <= idx:
            tail = "more"
            break
        idx = r2[3]
    return code, sent, bad, tail


def same(a, b, sent):
    return all(((x ^ y) & m) == 0 for x, y, m in zip(a, b, sent))


def diff_bytes(a, b, sent):
    return [i for i, (x, y, m) in enumerate(zip(a, b, sent)) if (x ^ y) & m]


def layout_mask(slots, n):
    m = [0] * n
    for s in slots:
        if s[0] == "b":
            m[s[1]] |= s[2]
    return tuple(m)


def masked(c, mask):
    return tuple(x & m for x, m in zip(c, mask))


class Prepared:
    """Per IRext table: masked codes indexed by state, for fast comparison."""

    def __init__(self, rec, layout):
        slots, n, zero, one = layout
        self.mask = layout_mask(slots, n)
        self.idx = collections.defaultdict(list)
        self.all = set()
        for s in rec["states"]:
            mode = g.MODE_ID[s["m"]]
            fan = g.FAN_ID.get(s["s"]) if s["s"] is not None else None
            sw = g.SWING_ID.get(s["w"]) if s["w"] is not None else None
            t = 16 + s["t"] if s["t"] is not None else None
            codes = {k: masked(c, self.mask) for k, c in s["codes"].items()}
            self.all.update(codes.values())
            self.idx[mode].append((fan, sw, t, codes))
        self.off = masked(rec["off"], self.mask) if rec["off"] is not None else None
        self.cs_pos = set(rec["proto"].get("checksum_pos", []))

    def candidates(self, mode, fan, swing, temp):
        out = []
        for f, w, t, codes in self.idx.get(mode, []):
            if fan is not None and f is not None and f != fan:
                continue
            if swing is not None and w is not None and w != swing:
                continue
            if temp is not None and (t is None or abs(t - temp) > 0.01):
                continue
            out.append(codes)
        return out


def compare_pair(prep, layout, st):
    slots, n, zero, one = layout
    res = {"shared": 0, "exact": 0, "other_state": 0, "undecodable": 0,
           "keys": collections.Counter(), "keysets": collections.Counter(),
           "diff_bytes": collections.Counter(), "off": None,
           "examples": []}
    off_cap = None
    if st["off"] is not None and prep.off is not None:
        d = decode_frame(st["off"], slots, n, zero, one)
        if d is not None and d[2] == 0:
            off_cap = masked(d[0], prep.mask)
            res["off"] = off_cap == prep.off
    on_caps = []
    res["prefix_only"] = 0
    res["prefix_exact"] = 0
    for mode, fan, swing, temp, frame in st["states"]:
        dd = decode_frame(frame, slots, n, zero, one)
        if dd is not None and dd[2] == 0:
            on_caps.append(masked(dd[0], prep.mask))
    for mode, fan, swing, temp, frame in st["states"]:
        if fan is not None and fan.startswith("?"):
            continue
        cands = prep.candidates(mode, fan, swing, temp)
        if not cands:
            continue
        d = decode_frame(frame, slots, n, zero, one)
        if d is None or d[2] > 0:
            res["undecodable"] += 1
            continue
        code = masked(d[0], prep.mask)
        if d[3] == "more":
            res["prefix_only"] += 1
            if any(c == code for codes in cands for c in codes.values()):
                res["prefix_exact"] += 1
            continue
        res["shared"] += 1
        hits = set()
        for codes in cands:
            for k, c in codes.items():
                if c == code:
                    hits.add(k)
        if hits:
            res["exact"] += 1
            for k in hits:
                res["keys"][k] += 1
            res["keysets"]["".join(sorted(hits))] += 1
            continue
        if code in prep.all:
            res["other_state"] += 1
        best = None
        for codes in cands:
            for k, c in codes.items():
                db = [i for i in range(n) if c[i] != code[i]]
                if best is None or len(db) < len(best):
                    best = db
        for b in best or []:
            res["diff_bytes"][b] += 1
        if len(res["examples"]) < 3:
            gen = cands[0].get("3", next(iter(cands[0].values())))
            res["examples"].append({"state": [mode, fan, swing, temp],
                                    "captured": " ".join("%02X" % x for x in code),
                                    "generated": " ".join("%02X" % x for x in gen),
                                    "diff_bytes": best})
    res["off_power"] = off_power_check(prep, on_caps, off_cap)
    return res


def off_power_check(prep, on_caps, off_cap):
    """Is the decoded off frame really an off frame? Bits that are constant over every captured
    on-frame and over every IRext on-frame (with the same value), but different in the captured
    off frame, are the remote's power bits: the IRext off frame must carry the captured off
    value there. -> "ok", "fail", "unverified" (no such bits) or "no-capture"."""
    if off_cap is None or not on_caps or prep.off is None:
        return "no-capture"
    n = len(prep.mask)
    allir = list(prep.all)
    P = []
    for i in range(n):
        m = prep.mask[i]
        ones_c = zeros_c = m
        for c in on_caps:
            ones_c &= c[i]
            zeros_c &= ~c[i] & 0xFF
        ones_i = zeros_i = m
        for c in allir:
            ones_i &= c[i]
            zeros_i &= ~c[i] & 0xFF
        k = ((ones_c & ones_i) | (zeros_c & zeros_i)) & m   # constant, same value, both sides
        on_val = ones_c
        p = k & (off_cap[i] ^ on_val)
        P.append(p)
    for i in prep.cs_pos:
        if i < n:
            P[i] = 0  # checksum bytes follow the rest of the content: not power bits
    if not any(P):
        return "unverified"
    agree = [~(prep.off[i] ^ off_cap[i]) & P[i] for i in range(n)]
    if not any(agree):
        return "fail"  # the decoded off frame looks like an on frame at every power bit
    if agree == P:
        return "ok"
    if any(agree[i] and agree[i] != P[i] for i in range(n)):
        # agreement and disagreement inside one byte: a different value of a multi-bit power
        # field (another command), not a confirmation
        return "conflict"
    return "partial"


def main():
    recs = g.load_expanded()
    smart = captures.load_smartir()
    print("SmartIR tables loaded: %d" % len(smart), flush=True)
    layouts = {}
    for ref, rec in recs.items():
        if "error" in rec or rec.get("off") is None:
            continue
        slots, n = template(rec)
        layouts[ref] = (slots, n, rec["proto"]["zero"], rec["proto"]["one"])
    # quick reject: the leading fixed entries (boot code) must match before a full decode
    lay_boot = {}
    for ref, (slots, n, zero, one) in layouts.items():
        b = []
        for i, s in enumerate(slots):
            if s[0] != "f":
                break
            b.append((i, s[1]))
        lay_boot[ref] = b
    prepared = {}
    pairs = {}
    for st in smart:
        probe = [s[4] for s in st["states"][:6]] + ([st["off"]] if st["off"] else [])
        for ref, lay in layouts.items():
            slots, n, zero, one = lay
            tl = template_len(slots)
            okc = 0
            boot = lay_boot[ref]
            for fr in probe:
                if len(fr) + 1 < tl:
                    continue
                if any(not fixed_ok(fr[i], e, i % 2 == 1, False) for i, e in boot):
                    continue
                d = decode_frame(fr, slots, n, zero, one)
                if d is not None and d[2] == 0:
                    okc += 1
            if okc == 0:
                continue
            if ref not in prepared:
                prepared[ref] = Prepared(recs[ref], lay)
            r = compare_pair(prepared[ref], lay, st)
            if r["shared"] == 0 and not r["off"] and not r["prefix_only"]:
                continue
            pairs[(ref, st["ref"])] = r
    # per IRext table verdicts
    tables = {}
    by_ref = collections.defaultdict(list)
    for (ref, sref), r in pairs.items():
        by_ref[ref].append((sref, r))
    smeta = {s["ref"]: s for s in smart}
    for ref, lst in by_ref.items():
        lst.sort(key=lambda x: (x[1]["exact"], x[1].get("prefix_exact", 0),
                                x[1]["exact"] / max(1, x[1]["shared"])),
                 reverse=True)
        sref, r = lst[0]
        frac = r["exact"] / max(1, r["shared"])
        if r["exact"] == 0 and r.get("prefix_exact", 0) >= 3:
            verdict = "prefix-only"
        elif r["exact"] >= 5 and frac >= 0.9:
            verdict = "match"
        elif r["exact"] >= 3 or (r["exact"] >= 1 and frac >= 0.5):
            verdict = "partial"
        elif r["exact"] == 0 and r["other_state"] == 0 and \
                r["shared"] + r.get("prefix_only", 0) >= 10:
            verdict = "layout-only"
        else:
            verdict = "weak"
        s = smeta[sref]
        offp = r.get("off_power")
        off_txt = {"ok": "; the decoded off frame carries the captured off frame's power bits",
                   "partial": "; the decoded off frame carries some of the captured off frame's "
                              "power bits",
                   "fail": "; the decoded off frame lacks the captured power-off bits",
                   "conflict": "; the decoded off frame differs from the captured off frame in "
                               "the power field (unconfirmed)",
                   "unverified": "; off frame not verifiable against the capture",
                   "no-capture": ""}.get(offp, "")
        if r["off"]:
            off_txt = "; off frame identical to the captured one"
        if verdict not in ("match", "partial"):
            off_txt = ""
        if verdict == "prefix-only":
            text = ("SmartIR %s.json (%s %s): the captured frames carry further sections after "
                    "the decoded frame (%d of %d prefixes identical): the decoded frame is only "
                    "part of what the remote sends" % (
                        sref, s["manufacturer"], "/".join(map(str, s["models"][:2])),
                        r["prefix_exact"], r["prefix_only"]))
        else:
            text = ("SmartIR %s.json (%s %s): %d of %d shared captured states decode to exactly "
                    "the generated bytes%s%s" % (
                        sref, s["manufacturer"], "/".join(map(str, s["models"][:2])), r["exact"],
                        r["shared"], off_txt,
                        "" if verdict in ("match", "partial") else
                        " (same frame layout, different content)"))
        tables[ref] = {"verdict": verdict, "text": text, "best": sref,
                       "exact": r["exact"], "shared": r["shared"], "off": r["off"],
                       "other_state": r["other_state"], "keys": dict(r["keys"]),
                       "keysets": dict(r["keysets"]), "prefix_only": r.get("prefix_only", 0),
                       "prefix_exact": r.get("prefix_exact", 0), "off_power": r.get("off_power"),
                       "diff_bytes": dict(r["diff_bytes"]), "examples": r["examples"],
                       "partners": [[x, y["exact"], y["shared"]] for x, y in lst[:8]]}
    out = {"tables": tables,
           "pairs": {"%s|%s" % k: {"exact": v["exact"], "shared": v["shared"], "off": v["off"],
                                   "prefix_only": v.get("prefix_only", 0),
                                   "off_power": v.get("off_power"),
                                   "other_state": v["other_state"], "keys": dict(v["keys"]),
                                   "diff_bytes": dict(v["diff_bytes"])}
                     for k, v in pairs.items()}}
    g.write_atomic_json(OUT, out)
    c = collections.Counter(t["verdict"] for t in tables.values())
    print("pairs with compatible layout: %d; IRext tables with a partner: %d; verdicts: %s" % (
        len(pairs), len(tables), dict(c)))


if __name__ == "__main__":
    main()
