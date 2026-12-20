#!/usr/bin/env python3
"""Stretch: own build-time generators for AC protocol families, validated against captures.

Usage: python3 -I tools/pipeline/ac-gen/gen_protocols.py

Each generator encodes the full state space of one protocol variant from a public protocol
description. A variant is delivered to tools/pipeline/ac/extra/gen/ only if its frames reproduce
real captures of the same protocol (SmartIR climate tables) bit for bit across many states; the
others are reported and not delivered. Writes out/work/gen_summary.json for the report.

References (read as documentation only, no code copied; see NOTICE):
  - Fujitsu General: IRremoteESP8266 v2.9.0 src/ir_Fujitsu.h/.cpp (LGPL-2.1) for field
    positions, timings and model differences.
  - Daikin (ARC433 "DAIKIN", 280 bit): IRremoteESP8266 v2.9.0 src/ir_Daikin.h/.cpp (LGPL-2.1).
"""
import collections
import gzip
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import captures  # noqa: E402

WORK = os.path.join(HERE, "out", "work")
EXTRA = os.path.normpath(os.path.join(HERE, "..", "ac", "extra", "gen"))
MODE_ORDER = ["cool", "heat", "dry", "fan", "auto"]


def log(*a):
    print(*a, flush=True)


# ----------------------------------------------------------------------------- pulse distance
class PulseDistance:
    """Header + LSB-first bytes, bit = mark + (one|zero) space, trailing mark + gap per section."""

    def __init__(self, hdr_mark, hdr_space, bit_mark, one_space, zero_space, gap, lsb=True):
        self.hm, self.hs, self.bm = hdr_mark, hdr_space, bit_mark
        self.one, self.zero, self.gap, self.lsb = one_space, zero_space, gap, lsb

    def encode(self, sections, gaps=None):
        t = []
        for k, sec in enumerate(sections):
            if isinstance(sec, tuple) and sec[0] == "bits":  # leading raw bits (Daikin preamble)
                for b in sec[1]:
                    t += [self.bm, self.one if b else self.zero]
                t += [self.bm, gaps[k] if gaps else self.gap]
                continue
            t += [self.hm, self.hs]
            for byte in sec:
                for j in range(8):
                    bit = (byte >> j) & 1 if self.lsb else (byte >> (7 - j)) & 1
                    t += [self.bm, self.one if bit else self.zero]
            t += [self.bm, gaps[k] if gaps else self.gap]
        return t

    def decode(self, t):
        """Captured timings -> list of sections (byte lists); tolerant to timing noise."""
        thr = (self.one + self.zero) / 2.0
        secs = []
        cur = None
        bits = []
        i = 0

        def close():
            if cur is not None:
                n = len(bits) - len(bits) % 8
                by = []
                for k in range(0, n, 8):
                    v = 0
                    for j in range(8):
                        if bits[k + j]:
                            v |= (1 << j) if self.lsb else (1 << (7 - j))
                    by.append(v)
                secs.append({"bytes": by, "nbits": len(bits)})
        while i < len(t):
            m = t[i]
            s = t[i + 1] if i + 1 < len(t) else 100000
            if m > 0.6 * self.hm and abs(s - self.hs) < 0.4 * self.hs:
                close()
                cur = True
                bits = []
            elif cur is not None:
                if s > 2.5 * self.one:  # gap: end of section
                    close()
                    cur = None
                    bits = []
                else:
                    bits.append(1 if s > thr else 0)
            i += 2
        close()
        return secs


def frame_stats(t):
    total = sum(t)
    longest = cur = 0
    for i, v in enumerate(t):
        if i % 2 == 1 and v >= 5000:
            longest = max(longest, cur)
            cur = 0
        else:
            cur += v
    return total, max(longest, cur)


# ----------------------------------------------------------------------------- Fujitsu General
SPEED_ORDER = ["lowest", "quiet", "night", "silent", "level1", "low", "lowmedium", "level2",
               "mid", "medium", "med", "level3", "mediumhigh", "level4", "high", "level5",
               "highest", "turbo", "powerful"]


class Fujitsu:
    """Fujitsu General long state frames (16 or 15 bytes) and short command frames.

    Long frame: 14 63 [id] 10 10 FE 09 [proto] [b8] [b9] [b10] [timers x3] [b14] [checksum]
      b8: bit0 power-on command, bit1 Fahrenheit, bits2-7 temperature
          (normal models: (T-16)*4; ARREW4E: (T-8)*2)
      b9: bits0-2 mode (0 auto, 1 cool, 2 dry, 3 fan, 4 heat); b10: bits0-2 fan (0 auto, 1 high,
          2 med, 3 low, 4 quiet), bits4-5 swing (0 off, 1 vertical, 2 horizontal, 3 both)
      checksum: (0 - sum(bytes 7..14)) & 0xFF.   15-byte variant (ARDB1/ARJW2): bytes 5/6 = FC 08,
      no byte 14, checksum = (0x9B - sum(bytes 0..13)) & 0xFF.
    Off: short frame 14 63 00 10 10 02 FD (FD = ~02; 6 bytes without it on ARDB1/ARJW2).
    """
    name = "fujitsu"
    title = "Fujitsu General"
    brands = "Fujitsu / O General / General"
    pd = PulseDistance(3324, 1574, 448, 1182, 390, 8100)
    carrier = 38000
    MODES = {"auto": 0, "cool": 1, "dry": 2, "fan": 3, "heat": 4}
    FANS = {"auto": 0, "high": 1, "mid": 2, "low": 3, "quiet": 4}
    SPEED = {"quiet": 0, "low": 1, "mid": 2, "high": 3}
    SWINGS = {"off": 0, "on": 1, "vertical": 1, "horizontal": 2, "both": 3}
    fans = ["auto", "quiet", "low", "mid", "high"]
    temp_range = (16, 30)
    notes = ("every state frame carries the power-on command bit so it also switches the unit on; "
             "swing on = vertical swing; dry forces the fan to auto (as the captured remotes do)")

    VARIANTS = {
        "arrah2e": {"len": 16, "b5": 0xFE, "b6": 0x09, "proto": 0x30, "b14": 0x20, "temp": "q",
                    "models": ["ARRAH2E", "AR-RAH2E", "AR-REB1E", "AR-RBE1E", "AR-RY4"],
                    "swing": True, "off": [0x14, 0x63, 0x00, 0x10, 0x10, 0x02, 0xFD]},
        "arrah2e-b14-00": {"len": 16, "b5": 0xFE, "b6": 0x09, "proto": 0x30, "b14": 0x00,
                           "temp": "q", "models": [], "swing": True,
                           "off": [0x14, 0x63, 0x00, 0x10, 0x10, 0x02, 0xFD]},
        "ardb1": {"len": 15, "b5": 0xFC, "b6": 0x08, "proto": 0x30, "b14": None, "temp": "q",
                  "models": ["ARDB1", "AR-DB1", "ARJW2", "AR-JW2", "AR-JE4"], "swing": True,
                  "off": [0x14, 0x63, 0x00, 0x10, 0x10, 0x02]},
        "arrew4e": {"len": 16, "b5": 0xFE, "b6": 0x09, "proto": 0x31, "b14": 0x00, "temp": "h",
                    "models": ["ARREW4E", "AR-REW4E"], "swing": True,
                    "off": [0x14, 0x63, 0x00, 0x10, 0x10, 0x02, 0xFD]},
    }

    def encode_bytes(self, v, mode, fan, swing, temp, power_flag=True, b14=None, timers=None):
        V = self.VARIANTS[v]
        c = [0x14, 0x63, 0x00, 0x10, 0x10, V["b5"], V["b6"], V["proto"]]
        t = 24 if temp is None else temp
        tv = int(round((t - 16) * 4)) if V["temp"] == "q" else int(round((t - 8) * 2))
        c.append(((tv & 0x3F) << 2) | (1 if power_flag else 0))
        c.append(self.MODES[mode])
        sw = self.SWINGS[swing] if (swing and V["swing"]) else 0
        c.append(self.FANS[fan] | (sw << 4))
        c += list(timers) if timers else [0, 0, 0]
        if V["len"] == 16:
            c.append(V["b14"] if b14 is None else b14)
            c.append((-sum(c[7:15])) & 0xFF)
        else:
            c.append((0x9B - sum(c[0:14])) & 0xFF)
        return c

    def identify(self, frame):
        secs = self.pd.decode(frame)
        if len(secs) != 1:
            return None
        c = secs[0]["bytes"]
        if len(c) < 15 or c[:2] != [0x14, 0x63]:
            return None
        for vid, V in self.VARIANTS.items():
            if (len(c) == V["len"] and c[5] == V["b5"] and c[6] == V["b6"] and c[7] == V["proto"]
                    and (V["b14"] is None or c[14] == V["b14"])):
                return vid, bool(c[8] & 1), c
        return None

    def unpack(self, v, c):
        inv_m = {x: k for k, x in self.MODES.items()}
        inv_f = {x: k for k, x in self.FANS.items()}
        tv = c[8] >> 2
        temp = tv / 4.0 + 16 if self.VARIANTS[v]["temp"] == "q" else tv / 2.0 + 8
        sw = {0: "off", 1: "on", 2: "horizontal", 3: "both"}.get((c[10] >> 4) & 3)
        return inv_m.get(c[9] & 7), inv_f.get(c[10] & 7), sw, temp

    def roundtrip(self, v, c, flag):
        m, f, sw, t = self.unpack(v, c)
        if m is None or f is None:
            return None
        V = self.VARIANTS[v]
        return self.encode_bytes(v, m, f, sw, t, power_flag=flag,
                                 b14=c[14] if V["len"] == 16 else None, timers=c[11:14])

    free_bytes = set()

    def regen(self, v, c, flag):
        """The frame the delivered table sends for the captured state (no pass-through)."""
        m, f, sw, t = self.unpack(v, c)
        if m is None or f is None:
            return None
        return self.encode_bytes(v, m, f, sw, t, power_flag=flag)

    def off_ok(self, v, frame):
        secs = self.pd.decode(frame)
        return bool(secs) and secs[0]["bytes"] == self.VARIANTS[v]["off"]

    def has_swing(self, v):
        return self.VARIANTS[v]["swing"]

    def models(self, v):
        return self.VARIANTS[v]["models"]

    def states(self, v):
        out = []
        swings = ["off", "on"] if self.VARIANTS[v]["swing"] else [""]
        for mode in MODE_ORDER:
            # ranges the captured remotes send: cool/dry/auto 18-30, heat 16-30 (some units
            # clamp 16/17 to 18); dry forces the fan to auto; fan mode carries no temperature
            temps = [None] if mode == "fan" else (
                list(range(16, 31)) if mode == "heat" else list(range(18, 31)))
            for f in ([""] if mode == "dry" else self.fans):
                for sw in swings:
                    for t in temps:
                        out.append((mode, f, sw, t))
        return out

    def state_frame(self, v, mode, fan, swing, temp):
        return self.pd.encode([self.encode_bytes(v, mode, fan or "auto", swing or None, temp)])

    def off_frame(self, v):
        return self.pd.encode([self.VARIANTS[v]["off"]])


# ----------------------------------------------------------------------------- Daikin ARC433
class Daikin:
    """Daikin "DAIKIN" 280-bit protocol (ARC433/ARC452/ARC466... remotes): a 5-bit preamble,
    then three sections, each 11 DA 27 ... ending with the 8-bit sum of the section:
      S1 (8 bytes): 11 DA 27 00 C5 [b5: 0x10 = comfort] 00 sum
      S2 (8 bytes): 11 DA 27 00 42 [current time, 11 bits][day, 3 bits] sum
      S3 (19 bytes, abs. 16..34): 11 DA 27 00 00 [b21] [b22] 00 [b24] [b25] [on/off timers x3]
          [b29] 00 [b31] [b32] [b33] sum
          b21: bit0 power, bit1 on-timer, bit2 off-timer, bit3 = 1, bits4-6 mode
               (0 auto, 2 dry, 3 cool, 4 heat, 6 fan); b22: temperature * 2 (dry 0xC0, fan 25 C)
          b24: bits0-3 vertical swing (0 off, 0xF on), bits4-7 fan (3..7 = speeds 1..5,
               0xA auto, 0xB quiet/night); b25: horizontal swing; b29: powerful/quiet bits;
          b31: model constant (0xC0, 0xC1, 0xC5 seen); b32 bit 7: set = weekly timer disabled (as
          the c1-80 remotes send); timers unused = 00 06 60.
    Off: the same frame with the power bit cleared.
    """
    name = "daikin"
    title = "Daikin ARC433 (280-bit)"
    brands = "Daikin"
    pd = PulseDistance(3650, 1623, 428, 1280, 428, 29000)
    carrier = 38000
    MODES = {"auto": 0, "dry": 2, "cool": 3, "heat": 4, "fan": 6}
    FANS = {"auto": 0xA, "quiet": 0xB, "1": 3, "2": 4, "3": 5, "4": 6, "5": 7}
    SPEED = {"quiet": 0, "1": 1, "2": 2, "3": 3, "4": 4, "5": 5}
    fans = ["auto", "quiet", "1", "2", "3", "4", "5"]
    temp_range = (10, 32)
    TIME = (0xA0, 0x34)  # current-time bytes as captured (any valid clock works)
    notes = ("fan speeds 1-5 plus auto and quiet (night); swing on = vertical swing; dry forces "
             "the fan to auto; the clock section carries a fixed time; the off frame is the "
             "state frame with the power bit cleared")

    def variant_of(self, b31, b32, comfort):
        return "%02x-%02x%s" % (b31, b32 & 0x80, "-comfort" if comfort else "")

    def encode_bytes(self, v, mode, fan, swing, temp, power=True, keep=None):
        b31 = int(v[0:2], 16)
        b32 = int(v[3:5], 16)  # bit 7 set = weekly timer disabled
        comfort = v.endswith("-comfort")
        s1 = [0x11, 0xDA, 0x27, 0x00, 0xC5, 0x10 if comfort else 0x00, 0x00]
        s1.append(sum(s1) & 0xFF)
        t0, t1 = (keep[13], keep[14]) if keep else self.TIME
        s2 = [0x11, 0xDA, 0x27, 0x00, 0x42, t0, t1]
        s2.append(sum(s2) & 0xFF)
        if temp is None:
            tb = 0xC0 if mode == "dry" else 0x32
        else:
            tb = int(round(temp * 2))
        b21 = (1 if power else 0) | 0x08 | (self.MODES[mode] << 4)
        if keep:
            b21 |= keep[21] & 0x06  # timer flags passed through
        sv = 0xF if swing == "on" else 0
        b24 = (self.FANS[fan] << 4) | sv
        s3 = [0x11, 0xDA, 0x27, 0x00, 0x00, b21, tb]
        if keep:
            s3 += [keep[23], b24] + list(keep[25:34])
        else:
            s3 += [0x00, b24, 0x00, 0x00, 0x06, 0x60, 0x00, 0x00, b31, b32, 0x00]
        s3.append(sum(s3) & 0xFF)
        return s1 + s2 + s3

    def identify(self, frame):
        secs = self.pd.decode(frame)
        if [len(x["bytes"]) for x in secs] != [8, 8, 19]:
            return None
        c = secs[0]["bytes"] + secs[1]["bytes"] + secs[2]["bytes"]
        if c[0:3] != [0x11, 0xDA, 0x27] or c[8:11] != [0x11, 0xDA, 0x27] or c[16:19] != [0x11, 0xDA, 0x27]:
            return None
        if c[4] != 0xC5 or c[12] != 0x42:
            return None
        return self.variant_of(c[31], c[32], bool(c[5] & 0x10)), bool(c[21] & 1), c

    def unpack(self, v, c):
        inv_m = {x: k for k, x in self.MODES.items()}
        inv_f = {x: k for k, x in self.FANS.items()}
        mode = inv_m.get((c[21] >> 4) & 7)
        temp = None if mode in ("dry", "fan") else c[22] / 2.0
        sw = {0: "off", 0xF: "on"}.get(c[24] & 0xF)
        return mode, inv_f.get(c[24] >> 4), sw, temp

    def roundtrip(self, v, c, flag):
        m, f, sw, t = self.unpack(v, c)
        if m is None or f is None or sw is None:
            return None
        out = self.encode_bytes(v, m, f, sw, t, power=flag, keep=c)
        if m in ("dry", "fan"):  # temperature byte passes through in these modes
            out[22] = c[22]
            out[34] = sum(out[16:34]) & 0xFF
        return out

    free_bytes = {13, 14, 15}  # current time (any value) and the sum of its section

    def regen(self, v, c, flag):
        m, f, sw, t = self.unpack(v, c)
        if m is None or f is None or sw is None:
            return None
        return self.encode_bytes(v, m, f, sw, t, power=flag)

    def off_ok(self, v, frame):
        d = self.identify(frame)
        if not d:
            return False
        c = d[2]
        again = self.roundtrip(d[0], c, False)
        return again == c and not (c[21] & 1)

    def has_swing(self, v):
        return True

    def models(self, v):
        return []

    def states(self, v):
        out = []
        for mode in MODE_ORDER:
            temps = {"cool": range(18, 33), "heat": range(10, 31), "auto": range(18, 31)}.get(mode)
            temps = [None] if temps is None else list(temps)
            # dry forces the fan to auto and sends temperature byte 0xC0; fan mode sends 25 C
            for f in ([""] if mode == "dry" else self.fans):
                for sw in ("off", "on"):
                    for t in temps:
                        out.append((mode, f, sw, t))
        return out

    def frame_of(self, code):
        # gaps as the captured remotes send them (medians over 8 SmartIR tables, 3,663 frames:
        # 25.3 ms after the preamble, 35.0 ms between sections; the reference library uses
        # 29.4 ms for both)
        return self.pd.encode([("bits", [0, 0, 0, 0, 0]), code[0:8], code[8:16], code[16:35]],
                              gaps=[25300, 35000, 35000, 35000])

    def state_frame(self, v, mode, fan, swing, temp):
        return self.frame_of(self.encode_bytes(v, mode, fan or "auto", swing, temp))

    def off_frame(self, v):
        return self.frame_of(self.encode_bytes(v, "cool", "auto", "off", 25, power=False))


# ----------------------------------------------------------------------------- validation
def validate(gen, smart):
    """Per variant, two measures over every captured frame of that protocol:
      roundtrip: unpack the captured bytes with the generator's field map and encode them again
                 (fields the generator does not model, such as timers or a clock, pass
                 through); the result must equal the captured bytes (constants, field
                 positions, checksums);
      labels:    the unpacked fields must agree with the capture's own labels (mode, fan order,
                 swing, temperature): this checks the value tables.
    Label disagreements that are remote behaviour are counted separately: the remote clamping
    the temperature (label outside the range the remote sends), modes that force the fan.
    """
    res = collections.defaultdict(lambda: {"tables": [], "frames": 0, "roundtrip": 0, "regen": 0,
                                           "labels": 0, "label_n": 0, "clamped": 0,
                                           "field_bad": collections.Counter(), "off_ok": 0,
                                           "off_n": 0, "flag": collections.Counter(),
                                           "examples": []})
    for st in smart:
        decoded = [gen.identify(fr) for (_, _, _, _, fr) in st["states"]]
        hits = collections.Counter(d[0] for d in decoded if d)
        if not hits or sum(hits.values()) < 0.8 * len(st["states"]):
            continue
        vid = hits.most_common(1)[0][0]
        r = res[vid]
        frames = rt = lab = labn = clamp = regen = 0
        fan_pairs = collections.defaultdict(collections.Counter)
        sent = collections.defaultdict(set)
        for (mode, fan, swing, temp, fr), d in zip(st["states"], decoded):
            if d and d[0] == vid:
                t2 = gen.unpack(vid, d[2])[3]
                if t2 is not None:
                    sent[mode].add(t2)
        for (mode, fan, swing, temp, fr), d, raw in zip(st["states"], decoded, st["raw"]):
            if not d or d[0] != vid:
                continue
            _, flag, c = d
            frames += 1
            r["flag"][flag] += 1
            m2, f2, s2, t2 = gen.unpack(vid, c)
            rg = gen.regen(vid, c, flag)
            if rg is not None and len(rg) == len(c) and all(
                    a == b for i, (a, b) in enumerate(zip(rg, c)) if i not in gen.free_bytes):
                regen += 1
            again = gen.roundtrip(vid, c, flag)
            if again is not None and again == c[:len(again)]:
                rt += 1
            elif len(r["examples"]) < 4:
                r["examples"].append({"smartir": st["ref"], "roundtrip": True,
                                      "captured": " ".join("%02X" % x for x in c),
                                      "again": again and " ".join("%02X" % x for x in again)})
            labn += 1
            bad = []
            if mode != m2:
                bad.append("mode")
            if temp is not None and t2 is not None and mode != "fan" and abs(temp - t2) > 0.01:
                if sent[mode] and (temp < min(sent[mode]) or temp > max(sent[mode])):
                    clamp += 1
                    bad.append("temp-clamped")
                else:
                    bad.append("temp")
            # fan label as written in the capture (raw path element), compared by speed order
            raw_fan = None
            for k in raw["path"][1:]:
                kl = k.lower().replace("_", "").replace(" ", "")
                if kl in SPEED_ORDER:
                    raw_fan = kl
                    break
            if raw_fan and f2 in gen.SPEED:
                fan_pairs[raw_fan][f2] += 1
            if swing is not None and gen.has_swing(vid) and swing != s2 and not (
                    swing == "on" and s2 in ("on", "both")):
                bad.append("swing")
            for x in bad:
                r["field_bad"][x] += 1
            if not [x for x in bad if x != "temp-clamped"]:
                lab += 1
        # fan labels: contributors name the speeds differently (low/mid/high/highest for
        # quiet/low/mid/high, level1..5, lowMedium...): require the label order (slow to fast)
        # to give strictly increasing speeds (majority code per label).
        labels = sorted(fan_pairs, key=SPEED_ORDER.index)
        major = [fan_pairs[l].most_common(1)[0][0] for l in labels]
        fan_ok = len(set(major)) == len(major) and all(
            gen.SPEED[a] < gen.SPEED[b] for a, b in zip(major, major[1:]))
        if not fan_ok:
            r["field_bad"]["fan-order"] += 1
            lab = 0
        if st["off"]:
            r["off_n"] += 1
            if gen.off_ok(vid, st["off"]):
                r["off_ok"] += 1
        r["tables"].append([st["ref"], st["manufacturer"], st["models"][:3], rt, frames, lab, labn,
                            regen])
        r["regen"] += regen
        r["frames"] += frames
        r["roundtrip"] += rt
        r["labels"] += lab
        r["label_n"] += labn
        r["clamped"] += clamp
    return res


def write_atomic_gz(path, obj):
    tmp = path + ".tmp"
    with gzip.open(tmp, "wt", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))
    os.replace(tmp, path)


def write_atomic_json(path, obj):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=1)
        f.write("\n")
    os.replace(tmp, path)


BRANDS = {
    "fujitsu": "Fujitsu / O General / General",
}


def main():
    smart = captures.load_smartir()
    os.makedirs(EXTRA, exist_ok=True)
    delivered = []
    summary = {"generators": {}}
    for gen in (Fujitsu(), Daikin()):
        res = validate(gen, smart)
        summary["generators"][gen.name] = {}
        for vid, r in sorted(res.items()):
            good_tables = [t for t in r["tables"] if t[6] >= 20 and t[5] >= 0.95 * t[6]]
            regen_tables = [t for t in r["tables"] if t[4] >= 20 and t[7] >= 0.95 * t[4]]
            valid = (r["frames"] >= 50 and r["roundtrip"] >= 0.99 * r["frames"]
                     and len(good_tables) >= 2 and len(regen_tables) >= 2
                     and r["labels"] >= 0.85 * r["label_n"]
                     and r["off_ok"] >= 1 and r["off_ok"] >= 0.8 * r["off_n"])
            summary["generators"][gen.name][vid] = {
                "frames": r["frames"], "roundtrip": r["roundtrip"], "regen": r["regen"],
                "labels": r["labels"],
                "label_n": r["label_n"], "clamped": r["clamped"],
                "field_bad": dict(r["field_bad"]), "off": [r["off_ok"], r["off_n"]],
                "tables": r["tables"], "valid": valid, "examples": r["examples"],
                "power_flag_in_captures": dict((str(k), n) for k, n in r["flag"].items())}
            log("%s/%s: frames %d roundtrip %d regen %d labels %d/%d (clamped %d) bad %s off %d/%d -> %s" % (
                gen.name, vid, r["frames"], r["roundtrip"], r["regen"], r["labels"], r["label_n"],
                r["clamped"], dict(r["field_bad"]), r["off_ok"], r["off_n"],
                "VALID" if valid else "not delivered"))
            if not valid:
                continue
            states = []
            maxt = maxb = 0
            temps = set()
            for mode, fan, sw, t in gen.states(vid):
                fr = gen.state_frame(vid, mode, fan, sw, t)
                tt, bb = frame_stats(fr)
                maxt, maxb = max(maxt, tt), max(maxb, bb)
                if t is not None:
                    temps.add(t)
                states.append({"mode": mode, "fan": fan, "swing": sw, "temp": t, "frame": fr})
            off = gen.off_frame(vid)
            models = sorted({m for t in r["tables"] for m in t[2] if isinstance(m, str)
                             and m.lower() != "unknown"} | set(gen.models(vid)))
            table = {
                "schema": "infra.ac.table/1", "source": "gen", "sourceRef": "%s-%s" % (gen.name, vid),
                "license": "MIT", "manufacturer": gen.brands, "models": models,
                "kind": "table", "carrierHz": gen.carrier, "temperatureUnit": "C",
                "minTemperature": min(temps), "maxTemperature": max(temps), "temperatureStep": 1,
                "fans": gen.fans,
                "swings": ["off", "on"] if gen.has_swing(vid) else [],
                "off": off, "states": states, "evidence": "generated", "quality": 75,
                "validation": "%d captured frames (SmartIR %s): %d re-encoded bit for bit from "
                              "their own fields, labels agree for %d of %d; off frame matches "
                              "%d of %d captures" % (
                                  r["frames"], ", ".join(t[0] for t in r["tables"]),
                                  r["roundtrip"], r["labels"], r["label_n"], r["off_ok"],
                                  r["off_n"]),
                "notes": "Generated by tools/pipeline/ac-gen/gen_protocols.py (%s, variant %s) "
                         "with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1): %s." % (
                             gen.title, vid, gen.notes),
            }
            name = "%s-%s.json.gz" % (gen.name, vid)
            write_atomic_gz(os.path.join(EXTRA, name), table)
            delivered.append(name)
            summary["generators"][gen.name][vid].update(
                {"file": name, "states": len(states), "total_us_max": maxt, "burst_us_max": maxb})
    source = {
        "title": "Own AC protocol generators (validated against captures)",
        "homepage": "",
        "license": "MIT",
        "licenseClass": "permissive",
        "notice": "",
        "generatedWith": "Generated with reference to IRremoteESP8266 v2.9.0 (LGPL-2.1); "
                         "no code copied (tools/pipeline/ac-gen/gen_protocols.py)",
        "evidence": "generated",
        "quality": 75,
        "enabled": True,
    }
    write_atomic_json(os.path.join(EXTRA, "SOURCE.json"), source)
    for f in os.listdir(EXTRA):
        if f.endswith(".json.gz") and f not in delivered:
            os.remove(os.path.join(EXTRA, f))
    lines = ["Generators (`gen_protocols.py`), validated per variant against SmartIR captures. "
             "Each captured frame is decoded with the generator's own timing; its fields are "
             "unpacked with the generator's field map and re-encoded, which must give the "
             "captured bytes exactly (constants, field positions, checksum), and the unpacked "
             "fields must agree with the capture's labels (mode/fan/swing/temperature value "
             "tables). Then the delivered path itself: each captured state is regenerated "
             "from its unpacked fields with nothing passed through (the frame the delivered "
             "table sends for that state) and compared byte for byte (Daikin: the clock bytes "
             "13-14 and their section sum excepted). A variant ships only with >= 50 frames, "
             ">= 99% re-encoded exactly, >= 2 captured tables with >= 95% label agreement and "
             ">= 2 captured tables with >= 95% of states regenerated exactly, >= 85% labels "
             "overall (captures carry contributor labelling noise) and matching off frames:", ""]
    for gname, vs in summary["generators"].items():
        for vid, d in vs.items():
            lines.append("- %s/%s: %d captured frames, %d re-encoded bit for bit, %d regenerated "
                         "exactly by the delivered path, labels agree %d/%d (remote clamping %d), "
                         "off %d/%d, captures %s -> %s" % (
                gname, vid, d["frames"], d["roundtrip"], d["regen"], d["labels"], d["label_n"],
                d["clamped"], d["off"][0], d["off"][1],
                ", ".join("%s (%s, regenerated %d/%d, labels %d/%d)" % (
                    t[0], t[1], t[7], t[4], t[5], t[6]) for t in d["tables"]),
                ("**delivered** `extra/gen/%s`, %d states, max frame %.0f ms, max burst %.0f ms"
                 % (d["file"], d["states"], d["total_us_max"] / 1000, d["burst_us_max"] / 1000))
                if d.get("file") else "not delivered"))
    summary["report"] = lines
    write_atomic_json(os.path.join(WORK, "gen_summary.json"), summary)
    log("delivered: %s" % delivered)


if __name__ == "__main__":
    main()
