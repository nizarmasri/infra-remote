"""Command translation (irdb rows, Flipper parsed signals -> canonical ProtocolCommand per
ir/IMPORT_MAPPING.md) and raw-capture cleaning.

Canonical command forms used from here on:
    ["P", protocol, {param: int}]                 protocol command (params sorted, T never stored)
    ["R", carrierHz, [first...], [repeat...]|None]  raw command, ConsumerIrManager convention
"""
from __future__ import annotations

import os
import re

from .common import ROOT, SUPPORTED_PROTOCOLS, log

MAX_PATTERN_US = 1_900_000

# irdb spelling -> (canonical id, implied params). Everything else passes through unchanged.
_IRDB_ALIASES = {
    "NEC": ("NEC1", {}), "nec": ("NEC1", {}), "nec1": ("NEC1", {}),
    "denon": ("Denon", {}), "Denon{1}": ("Denon", {}), "Denon{2}": ("Denon", {}),
    "Sharp{1}": ("Sharp", {}), "Sharp{2}": ("Sharp", {}), "JVC{2}": ("JVC", {}),
    "NEC1-y1": ("NEC1-Yamaha", {"Y": 1}), "NEC1-y2": ("NEC1-Yamaha", {"Y": 2}), "NEC1-y3": ("NEC1-Yamaha", {"Y": 3}),
    "DirecTV": ("DirecTV_P3", {}), "GI Cable": ("G.I.Cable", {}), "RC6-6-32": ("MCE", {}),
    "RC6-6-24": ("Replay", {}), "RC6A": ("Replay", {}), "RCMM32": ("Nokia32", {}), "Pace": ("PaceMSS", {}),
    "Motorola": ("Blaupunkt", {}), "Pioneer-Mix": ("Pioneer-2Part", {}), "ruwido r-step": ("CanalSat", {}),
}
for _u in range(10):
    _IRDB_ALIASES[f"Tivo unit={_u}"] = ("Tivo", {"U": _u})

# Rows that cannot be sent: 0 kHz carrier (ir/IMPORT_MAPPING.md). Rows lacking a required parameter
# (irdb has no column for X / E: Nokia32, Panasonic2, 48-NEC1/2, Samsung36, Zaptor-56) are dropped by
# _missing_required() using the encoder's own ir/PROTOCOL_PARAMETERS.txt.
_IRDB_DROP = {"Barco", "Jerrold", "protocol"}
_RANGES = None


def _missing_required(proto, params):
    global _RANGES
    if _RANGES is None:
        _RANGES = protocol_ranges()
    spec = _RANGES.get(proto)
    if not spec:
        return False
    return any(not has_default and name not in params for name, (_, _, has_default) in spec.items())

# Protocols whose S defaults to 255-D (S is omitted when it equals the default).
_S_COMPLEMENT = {"NEC1", "NEC2", "NECx1", "NECx2", "NEC1-f16", "NEC2-f16", "NECx1-f16", "NECx2-f16",
                 "NEC1-rnc", "NEC1-Yamaha", "Pioneer", "Roku"}
# E defaults to 255-F in the -f16 variants.
_E_COMPLEMENT = {"NEC1-f16", "NEC2-f16", "NECx1-f16", "NECx2-f16"}


def _canon_params(proto, params):
    p = {k: int(v) for k, v in params.items() if v is not None and int(v) >= 0}
    if proto in _S_COMPLEMENT and "D" in p and p.get("S") == 255 - p["D"]:
        del p["S"]
    if proto in _E_COMPLEMENT and "F" in p and p.get("E") == 255 - p["F"]:
        del p["E"]
        proto = proto.replace("-f16", "")   # identical rendering, plainer id
    return proto, dict(sorted(p.items()))


def from_irdb(proto, d, s, f):
    """Returns ["P", ...] or None (dropped)."""
    proto = proto.strip()
    if proto in _IRDB_DROP:
        return None
    canon, implied = _IRDB_ALIASES.get(proto, (proto, {}))
    params = {"D": d, "S": s, "F": f}
    params.update(implied)
    canon, params = _canon_params(canon, params)
    if _missing_required(canon, params):
        return None
    return ["P", canon, params]


def _rev(v, bits):
    r = 0
    for i in range(bits):
        if v >> i & 1:
            r |= 1 << (bits - 1 - i)
    return r


def from_flipper(proto, addr, cmd):
    """Flipper parsed signal -> ["P", ...] or None (no IRP equivalent)."""
    if proto == "NEC":
        return ["P", *_canon_params("NEC1", {"D": addr & 0xFF, "F": cmd & 0xFF})]
    if proto == "NECext":
        return ["P", *_canon_params("NEC1-f16", {"D": addr & 0xFF, "S": (addr >> 8) & 0xFF,
                                                 "F": cmd & 0xFF, "E": (cmd >> 8) & 0xFF})]
    if proto == "NEC42":
        return ["P", *_canon_params("Aiwa", {"D": addr & 0xFF, "S": (addr >> 8) & 0x1F, "F": cmd & 0xFF})]
    if proto == "NEC42ext":
        if ((addr >> 13) & 0x1FFF) == (~addr & 0x1FFF) and ((cmd >> 8) & 0xFF) == (~cmd & 0xFF):
            return ["P", *_canon_params("Aiwa", {"D": addr & 0xFF, "S": (addr >> 8) & 0x1F, "F": cmd & 0xFF})]
        return None
    if proto == "Samsung32":
        return ["P", *_canon_params("NECx2", {"D": addr & 0xFF, "S": addr & 0xFF, "F": cmd & 0xFF})]
    if proto == "SIRC":
        return ["P", *_canon_params("Sony12", {"D": addr & 0x1F, "F": cmd & 0x7F})]
    if proto == "SIRC15":
        return ["P", *_canon_params("Sony15", {"D": addr & 0xFF, "F": cmd & 0x7F})]
    if proto == "SIRC20":
        return ["P", *_canon_params("Sony20", {"D": addr & 0x1F, "S": (addr >> 5) & 0xFF, "F": cmd & 0x7F})]
    if proto == "RC5":
        return ["P", *_canon_params("RC5", {"D": addr & 0x1F, "F": cmd & 0x3F})]
    if proto == "RC5X":
        return ["P", *_canon_params("RC5", {"D": addr & 0x1F, "F": (cmd & 0x3F) + 64})]
    if proto == "RC6":
        return ["P", *_canon_params("RC6", {"D": addr & 0xFF, "F": cmd & 0xFF})]
    if proto == "RCA":
        return ["P", *_canon_params("RCA-38", {"D": _rev(addr & 0xF, 4), "F": _rev(cmd & 0xFF, 8)})]
    if proto == "Pioneer":
        return ["P", *_canon_params("Pioneer", {"D": addr & 0xFF, "F": cmd & 0xFF})]
    if proto == "Kaseikyo":
        if cmd >= 1024:
            return None
        genre2 = addr & 0xF
        genre1 = (addr >> 4) & 0xF
        vendor = (addr >> 8) & 0xFFFF
        ident = (addr >> 24) & 0x3
        m, n = vendor & 0xFF, vendor >> 8
        x = ((m ^ n) ^ ((m ^ n) >> 4)) & 0xF
        b2 = x | genre1 << 4
        b3 = genre2 | (cmd & 0xF) << 4
        b4 = (ident << 6 | cmd >> 4) & 0xFF
        if vendor == 0x2002:
            return ["P", "Panasonic", {"D": b2, "F": b4, "S": b3}]
        if vendor == 0x3254:
            return ["P", "Denon-K", {"D": genre1, "F": cmd | ident << 10, "S": genre2}]
        if vendor == 0x0103:
            return ["P", "JVC-48", {"D": b2, "F": b4, "S": b3}]
        if x == 0:
            return ["P", "Kaseikyo", dict(sorted({"M": m, "N": n, "D": genre1, "S": b3, "F": b4,
                                                  "E": (b3 ^ b4) & 0xF}.items()))]
        return None
    return None


# ------------------------------------------------------------------ raw cleaning

def _similar(a, b, rel=0.25, absol=160):
    if len(a) != len(b):
        return False
    # the last entry is the gap to the next frame: not compared
    for x, y in zip(a[:-1], b[:-1]):
        if abs(x - y) > max(absol, rel * max(x, y)):
            return False
    return True


def _symbols(frame):
    """Short/long class of every mark and space (the final gap excluded), relative to the frame itself."""
    out = []
    for parity in (0, 1):
        vals = frame[parity:-1:2]
        if not vals:
            continue
        lo, hi = min(vals), max(vals)
        cut = (lo + hi) / 2 if hi > 1.6 * lo else float("inf")
        out.append("".join("L" if v > cut else "S" for v in vals))
    return out


def _same_frame(a, b):
    """True if b repeats frame a: equal timings within tolerance, or (capture drift: marks shrinking
    while spaces grow) the same short/long symbol sequence with a total length within 15 %."""
    if _similar(a, b):
        return True
    if len(a) != len(b):
        return False
    ta, tb = sum(a[:-1]), sum(b[:-1])
    return abs(ta - tb) <= 0.15 * max(ta, tb) and _symbols(a) == _symbols(b)


def _periodic(data):
    """Finds a capture made of one frame repeated (a held key), optionally after a distinct lead-in.

    Frames are found by repetition, not by a gap threshold: a candidate frame ends on an OFF that is at
    least 2.5 ms and longer than every OFF inside it, and the frames after it must match it entry for
    entry (_same_frame: within tolerance, or the same short/long symbols despite drift; the gap itself
    is not compared). A truncated or glitched tail
    (one frame's worth of entries, or up to a quarter of the capture after 3+ matching frames) is
    ignored. Returns (lead, frame, count) or None."""
    n = len(data)
    gap_idx = [i for i in range(1, n, 2) if data[i] >= 2500]
    if len(gap_idx) < 2:
        return None
    # lead-in: none, or everything up to one of the candidate gaps in the first half of the capture
    for o in [0] + [i + 1 for i in gap_idx if i + 1 <= n // 2]:
        if o >= n:
            break
        for g in gap_idx:
            end = g + 1
            if end <= o:
                continue
            p_len = end - o
            if p_len < 4 or o + 2 * p_len > n:
                break
            frame = data[o:end]
            inner = frame[1:-1:2]
            # a gap between frames is far longer than any space inside a frame (pulse-position codes
            # such as Zenith have 4-5 ms spaces inside one frame: those are not frame boundaries)
            if frame[-1] < max(2500, 2 * max(inner, default=0)):
                continue
            if (o == 0 and p_len < 8) or (p_len <= 6 and frame[-1] < 20000):
                continue      # a full frame has 4+ marks; a short ditto-style frame repeats slowly
            count, k = 1, end
            while k + p_len <= n and data[k + p_len - 1] >= 2500 and _same_frame(frame, data[k:k + p_len]):
                count += 1
                k += p_len
            tail = n - k
            # a held-key capture often ends with glitched or truncated frames: with 3+ matching
            # frames, up to a quarter of the capture may be such a tail
            if count >= 2 and (tail <= p_len or (count >= 3 and tail <= n // 4)):
                return data[:o], frame, count
    return None


def clean_raw(freq, data):
    """Cleans a capture. Returns (["R", freq, first, repeat], reason) or (None, reason)."""
    if not data:
        return None, "empty"
    if freq <= 0:
        freq = 38000
    if not 15000 <= freq <= 500000:
        return None, "carrier"
    if any(v <= 0 for v in data):
        data = [abs(v) for v in data if v != 0]   # some exports keep signs or zero entries
        if not data:
            return None, "empty"
    if any(v > 2_000_000 for v in data[:-1]):
        return None, "broken"
    data = list(data)
    gaps = [v for i, v in enumerate(data) if i % 2 == 1 and v > 7000]
    if len(data) % 2:
        data.append(max(20000, max(gaps) if gaps else 0))
    elif data[-1] < 7000:
        # ends on a short space (a Manchester half-bit, e.g. IRext RC5 frames): the capture has no
        # trailing gap, so repeats would run together. The half-bit space merges into the gap.
        data[-1] = max(20000, max(gaps) if gaps else 0)
    per = _periodic(data)
    if per:
        lead, frame, count = per
        need = 2 if frame[-1] >= 7000 else 3     # short gaps: only clear held-key captures (3+ frames)
        if lead and count < need:
            per = None
        elif not lead and count < need:
            per = None
    if per:
        lead, frame, count = per
        if not lead:
            # Sony-style frames (2.4 ms leader, short frame) need about three per press
            sony_like = 1900 <= frame[0] <= 2900 and sum(frame[:-1]) < 30000
            first = frame * (min(count, 3) if sony_like else 1)
        elif len(frame) <= 6:
            first = list(lead)                  # frame + ditto repeats (NEC style)
        else:
            first = list(lead) + frame          # a distinct lead-in, then the repeating frame
        repeat = list(frame)
        if sum(first) > MAX_PATTERN_US or sum(repeat) > MAX_PATTERN_US:
            return None, "too long"
        if len(first) < 4:
            return None, "too short"
        return ["R", int(freq), first, repeat], "ok"
    # split into frames at long gaps (>= 7 ms) between bursts
    frames, cur = [], []
    for i in range(0, len(data), 2):
        cur += [data[i], data[i + 1]]
        if data[i + 1] >= 7000:
            frames.append(cur)
            cur = []
    if cur:
        frames.append(cur)
    # trim trailing garbage: a short stray burst after a full frame
    while len(frames) > 1 and len(frames[-1]) <= 2 and len(frames[0]) > 8:
        frames.pop()
    if len(frames[0]) < 4 and len(frames) == 1:
        return None, "too short"
    first, repeat = None, None
    if len(frames) >= 2 and all(_similar(frames[0], f) for f in frames[1:]):
        # Same frame captured several times. One frame is a press for most protocols, but Sony-style
        # frames (2.4 ms leader, short frame) need about three per press: keep up to three of those.
        sony_like = 1900 <= frames[0][0] <= 2900 and sum(frames[0][:-1]) < 30000
        n = min(len(frames), 3) if sony_like else 1
        first, repeat = [v for f in frames[:n] for v in f], frames[0]
    elif len(frames) >= 3 and all(_similar(frames[1], f) for f in frames[2:]):
        first, repeat = frames[0], frames[1]            # frame + ditto repeats (NEC style)
    elif len(frames) == 2 and len(frames[1]) <= 6 and len(frames[0]) > 8:
        first, repeat = frames[0], frames[1]            # frame + one ditto
    elif len(frames) == 1:
        first, repeat = frames[0], frames[0]
    else:
        first, repeat = [v for f in frames for v in f], None   # structured sequence: keep whole
    if sum(first) > MAX_PATTERN_US or (repeat and sum(repeat) > MAX_PATTERN_US):
        return None, "too long"
    if len(first) < 4:
        return None, "too short"
    return ["R", int(freq), first, repeat], "ok"


# ------------------------------------------------------------------ supported protocols / ranges

# Used only when ir/SUPPORTED_PROTOCOLS.txt does not exist yet (logged loudly).
FALLBACK_SUPPORTED = {"NEC1", "NEC2", "NECx1", "NECx2", "RC5", "RC6", "Sony12", "Sony15", "Sony20",
                      "Panasonic", "JVC"}


def supported_protocols():
    if os.path.exists(SUPPORTED_PROTOCOLS):
        with open(SUPPORTED_PROTOCOLS, encoding="utf-8") as f:
            names = {ln.rstrip("\n") for ln in f if ln.strip()}
        return names, True
    log("WARNING: ir/SUPPORTED_PROTOCOLS.txt missing; using a small built-in fallback list")
    return set(FALLBACK_SUPPORTED), False


_PARAM_SPEC = re.compile(r"(\w+)(@)?:(-?\d+)\.\.(-?\d+)(?:=([^,\]]+))?")


def protocol_ranges():
    """{protocol: {param: (lo, hi, has_default)}} from ir/PROTOCOL_PARAMETERS.txt (the encoder's own
    table, authoritative) or, before it exists, from IrpProtocols.xml."""
    out = {}
    pp = os.path.join(ROOT, "ir", "PROTOCOL_PARAMETERS.txt")
    xml = os.path.join(ROOT, "docs", "research", "IrpProtocols.xml")
    if os.path.exists(pp):
        with open(pp, encoding="utf-8") as f:
            for line in f:
                if line.startswith("#") or not line.strip():
                    continue
                parts = line.rstrip("\n").split("\t")
                if len(parts) < 4:
                    continue
                d = {}
                for tok in parts[3].split(" "):
                    m = re.match(r"^(\w+):(-?\d+)\.\.(-?\d+)(?:=(\S+))?$", tok)
                    if not m:
                        continue
                    if m.group(4) == "toggle":
                        continue
                    d[m.group(1)] = (int(m.group(2)), int(m.group(3)), m.group(4) is not None)
                out[parts[0]] = d
        out["__source__"] = {}
        return out
    if os.path.exists(xml):
        with open(xml, encoding="utf-8") as f:
            text = f.read()
        for m in re.finditer(r'<irp:protocol name="([^"]+)">(.*?)</irp:protocol>', text, re.S):
            name, body = m.group(1), m.group(2)
            irp = re.search(r"<!\[CDATA\[(.*?)\]\]>", body, re.S)
            if not irp:
                continue
            spec = irp.group(1).strip()
            br = spec.rfind("[")
            if br < 0:
                continue
            d = {}
            for pm in _PARAM_SPEC.finditer(spec[br:]):
                d[pm.group(1)] = (int(pm.group(3)), int(pm.group(4)), pm.group(5) is not None or pm.group(2) is not None)
            out[name] = d
    if os.path.exists(pp):
        out["__source__"] = pp
    return out
