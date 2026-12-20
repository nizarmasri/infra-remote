"""Protocol-specific decoders, family group A (data audit, docs/review/ac-data-audit.md).

Families: Coolix (24-bit state sent as 48 bits with inverted bytes), Midea 48-bit, Gree /
Kelvinator (YAW1F-type 35+32 bit blocks), LG 28-bit (LG and LG2 timings), Electra/AUX 13-byte,
Haier HSU (A5, 9 bytes) and YRW02 / HAIER_AC176 / HAIER_AC160 (A6 / 59, 14 / 22 / 20 bytes),
Samsung (7-byte sections, 14 or 21 bytes), Toshiba (F2 0D, 72/56/80 bits), Kelon 48-bit and
Whirlpool / Kelon168 (83 06, 21 bytes), Sharp (AA 5A CF 10, 13 bytes).

Field layouts, checksums and value tables are taken from the IRremoteESP8266 v2.9.0 sources in
.cache/esp/ (ir_Coolix.h/.cpp, ir_Midea.h/.cpp, ir_Gree.h/.cpp, ir_Kelvinator.h/.cpp,
ir_LG.h/.cpp, ir_Electra.h/.cpp, ir_Haier.h/.cpp, ir_Samsung.h/.cpp, ir_Toshiba.h/.cpp,
ir_Kelon.h/.cpp, ir_Whirlpool.h/.cpp, ir_Sharp.h/.cpp): read, never compiled or run.

Interface: FAMILIES = [family objects], each with .name, .gated (False = decoder not trusted for
absolute values, see its note), match(t) -> variant | None, decode(t, fid) -> dict | None. See
the parent's brief in fam_a_check.py for the dict keys.
"""
import bits

MODES = ("cool", "heat", "dry", "fan", "auto")


# ----------------------------------------------------------------------------- helpers

def _hdr(lead):
    """'H4250/4500' -> (4250, 4500); other leads -> None."""
    if not lead or not lead.startswith("H"):
        return None
    try:
        m, s = lead[1:].split("/")
        return int(m), int(s)
    except ValueError:
        return None


def _sig_headers(t):
    return [_hdr(ld) for ld, n in (t.sig or ()) if _hdr(ld)]


def _bytes(b, lsb):
    return bits.to_bytes(b, lsb)


def _rev8(v):
    return int("{:08b}".format(v)[::-1], 2)


def _popcount(v):
    return bin(v).count("1")


def _result(**kw):
    r = {"ok": False, "kind": "state", "power": None, "mode": None, "temp": None, "unit": "C",
         "fan": None, "fan_raw": None, "swing": None, "swing_raw": None, "raw": "", "note": "",
         "checked": True}
    r.update(kw)
    return r


def _frac(t, pred, sample=400):
    """Fraction of good state frames (distinct frame ids) for which pred(t, fid) is true."""
    fids = []
    seen = set()
    for s in t.good:
        if s[4] not in seen:
            seen.add(s[4])
            fids.append(s[4])
    if not fids:
        return 0.0
    if len(fids) > sample:
        step = len(fids) / float(sample)
        fids = [fids[int(i * step)] for i in range(sample)]
    ok = sum(1 for f in fids if pred(t, f))
    return ok / float(len(fids))


def _c2f_trunc(c):
    return int(c * 9.0 / 5.0 + 32.0)


class _Family(object):
    name = ""
    gated = True
    note = ""

    def match(self, t):
        raise NotImplementedError

    def decode(self, t, fid):
        raise NotImplementedError


# ----------------------------------------------------------------------------- Coolix

COOLIX_TEMP_C = [0b0000, 0b0001, 0b0011, 0b0010, 0b0110, 0b0111, 0b0101, 0b0100, 0b1100,
                 0b1101, 0b1001, 0b1000, 0b1010, 0b1011]           # 17..30 C
COOLIX_TEMP_LOWF = [0b1100, 0b0010, 0b1010, 0b0110, 0b1110, 0b0001, 0b1001, 0b0101, 0b1101,
                    0b0011, 0b1011, 0b0111, 0b1111]                # 63..75 F
COOLIX_TEMP_HIGHF = [0b0000, 0b1000, 0b0100, 0b1100, 0b0010, 0b1010, 0b0110, 0b1110, 0b0001,
                     0b1001, 0b0101]                               # 76..86 F
COOLIX_SPECIAL = {0xB27BE0: "off", 0xB26BE0: "swing", 0xB5F5A2: "swingH/turbo",
                  0xB20FE0: "swingV step", 0xB2E003: "sleep", 0xB5F5A5: "led",
                  0xB5F5AA: "clean"}
# 0xB2BFE4 (kCoolixCmdFan) decodes as an ordinary state: dry mode + fan temp code = fan mode,
# fan auto, so it is not treated as a special message.
COOLIX_FAN = {5: "auto", 0: "auto", 4: "low", 2: "mid", 1: "high", 6: "zonefollow", 7: "fixed"}
COOLIX_MODE = {0: "cool", 1: "dry", 2: "auto", 3: "heat"}


def _coolix_parse(t, fid):
    """-> (b, frange, copies_ok, n48) or None. b = MSB bytes of the first 48-bit section."""
    secs = [b for ld, b in t.sections(fid) if len(b) == 48]
    if not secs:
        return None
    b = _bytes(secs[0], False)
    if b[0] >> 4 != 0xB:
        return None
    if b[3] != b[2] ^ 0xFF or b[5] != b[4] ^ 0xFF:
        return None
    d = b[1] ^ b[0] ^ 0xFF
    if d not in (0, 0x10, 0x30):
        return None
    frange = (b[1] >> 4) & 3 if d else 0
    # copies: every further 48-bit section in Coolix form must repeat the first; sections that are
    # not in Coolix form (e.g. the D5 66 .. extension frame of newer Midea remotes) are extras
    copies_ok = True
    extras = []
    for s in secs[1:]:
        bb = _bytes(s, False)
        if bb[0] >> 4 == 0xB and bb[3] == bb[2] ^ 0xFF and bb[5] == bb[4] ^ 0xFF:
            copies_ok &= s == secs[0]
        else:
            extras.append(bb)
    return b, frange, copies_ok, len(secs), extras


class Coolix(_Family):
    name = "coolix"
    note = ("ir_Coolix: MSB first, each byte followed by its inverse; state = B2 xx yy; "
            "yy = Temp<<4 | Mode<<2 | zone; xx = Fan<<5 | SensorTemp; fan mode = dry + temp code "
            "0b1110; Fahrenheit range in bits 36-37 (the inverse of byte 0).")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        hs = _sig_headers(t)
        if not hs or not all(4000 <= m <= 4800 and 3800 <= s <= 4800 for m, s in hs):
            return None
        if not all(n == 48 for ld, n in t.sig):
            return None
        f = _frac(t, lambda tt, fid: _coolix_parse(tt, fid) is not None)
        return "coolix" if f >= 0.9 else None

    def decode(self, t, fid):
        p = _coolix_parse(t, fid)
        if p is None:
            return None
        b, frange, copies_ok, n, extras = p
        raw24 = (b[0] << 16) | (b[2] << 8) | b[4]
        out = _result(ok=copies_ok, raw=bits.hexs(b) + (" x%d" % n) +
                      "".join(" + ext " + bits.hexs(e) for e in extras))
        if extras:
            out["note"] = "extension frame(s) not in ir_Coolix (not decoded)"
        if not copies_ok:
            out["note"] = (out["note"] + " copies differ").strip()
        if raw24 in COOLIX_SPECIAL:
            kind = "off" if raw24 == 0xB27BE0 else "command"
            out.update(kind=kind, power=False if kind == "off" else None,
                       note=(out["note"] + " special " + COOLIX_SPECIAL[raw24]).strip())
            return out
        if b[0] != 0xB2:
            out.update(kind="command", note=(out["note"] + " non-B2 command").strip())
            return out
        mode_raw = (b[4] >> 2) & 3
        code = b[4] >> 4
        fan_raw = b[2] >> 5
        mode = COOLIX_MODE[mode_raw]
        temp = None
        unit = "C"
        if mode_raw == 1 and code == 0b1110:
            mode = "fan"
        elif frange == 1 and code in COOLIX_TEMP_LOWF:
            temp, unit = 63 + COOLIX_TEMP_LOWF.index(code), "F"
        elif frange == 3 and code in COOLIX_TEMP_HIGHF:
            temp, unit = 76 + COOLIX_TEMP_HIGHF.index(code), "F"
        elif code in COOLIX_TEMP_C:
            temp = 17 + COOLIX_TEMP_C.index(code)
            # newer Midea remotes add a D5 extension frame; byte3 bit4 set together with the 17 C
            # code is how they send 16 C (consistent in SmartIR 1410 and 2740; not in ir_Coolix)
            if code == 0 and any(e[0] == 0xD5 and e[3] & 0x10 for e in extras):
                temp = 16
                out["note"] = (out["note"] + " 16 C via D5 extension (assumed)").strip()
        else:
            out["note"] = (out["note"] + " temp code %d not in map" % code).strip()
        if fan_raw == 0:
            # kCoolixFanAuto0: the auto code ir_Coolix forces in dry / auto mode; same meaning as 5
            out["note"] = (out["note"] + " fan auto0").strip()
        out.update(power=True, mode=mode, temp=temp, unit=unit, fan=COOLIX_FAN.get(fan_raw),
                   fan_raw=5 if fan_raw == 0 else fan_raw)
        return out


# ----------------------------------------------------------------------------- Midea 48

MIDEA_MODE = {0: "cool", 1: "dry", 2: "auto", 3: "heat", 4: "fan"}
MIDEA_FAN = {0: "auto", 1: "low", 2: "mid", 3: "high"}


def _midea_parse(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) == 48]
    if len(secs) < 2:
        return None
    b = _bytes(secs[0], False)
    if b[0] >> 3 != 0b10100:
        return None
    inv = _bytes(secs[1], False)
    inv_ok = all(x == y ^ 0xFF for x, y in zip(b, inv))
    if not inv_ok:
        return None
    rest_ok = True
    # further copies (if any) must repeat the pair
    for k in range(2, len(secs)):
        rest_ok &= secs[k] == secs[k % 2]
    return b, rest_ok, len(secs)


def _midea_sum_ok(b):
    s = sum(_rev8(x) for x in b[:5]) & 0xFF
    return _rev8((256 - s) & 0xFF) == b[5]


class Midea(_Family):
    name = "midea48"
    note = ("ir_Midea: 48 bits MSB first, then the whole message inverted; byte0 = 0b10100<<3 | "
            "type; state (type 1): byte1 = Power<<7 | Sleep<<6 | Fan<<3 | Mode, byte2 = "
            "useF<<5 | Temp (17 C / 62 F base), checksum = reversed 256 - sum of reversed bytes.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        hs = _sig_headers(t)
        if not hs or not all(4000 <= m <= 4800 and 3800 <= s <= 4800 for m, s in hs):
            return None
        if not all(n == 48 for ld, n in t.sig):
            return None
        f = _frac(t, lambda tt, fid: _midea_parse(tt, fid) is not None)
        return "midea48" if f >= 0.9 else None

    def decode(self, t, fid):
        p = _midea_parse(t, fid)
        if p is None:
            return None
        b, rest_ok, n = p
        ok = _midea_sum_ok(b) and rest_ok
        out = _result(ok=ok, raw=bits.hexs(b) + (" x%d" % n))
        typ = b[0] & 7
        if typ != 1:
            out.update(kind="command", note="message type %d" % typ)
            return out
        power = bool(b[1] >> 7)
        mode_raw = b[1] & 7
        fan_raw = (b[1] >> 3) & 3
        usef = (b[2] >> 5) & 1
        traw = b[2] & 0x1F
        temp = traw + (62 if usef else 17)
        out.update(kind="state" if power else "off", power=power,
                   mode=MIDEA_MODE.get(mode_raw), temp=temp, unit="F" if usef else "C",
                   fan=MIDEA_FAN.get(fan_raw), fan_raw=fan_raw)
        if mode_raw not in MIDEA_MODE:
            out["note"] = "mode %d unknown" % mode_raw
        return out


# ----------------------------------------------------------------------------- Gree / Kelvinator

GREE_MODE = {0: "auto", 1: "cool", 2: "dry", 3: "fan", 4: "heat"}
GREE_FAN = {0: "auto", 1: "low", 2: "mid", 3: "high"}


def _gree_blocks(t, fid):
    """-> list of blocks (each a list of 8 bytes, or 4 bytes if block 2 is absent), connective ok."""
    secs = t.sections(fid)
    blocks = []
    conn_ok = True
    i = 0
    while i < len(secs):
        ld, b = secs[i]
        if len(b) == 35:
            conn_ok &= b[32:35] == "010"
            first = _bytes(b[:32], True)
            if i + 1 < len(secs) and len(secs[i + 1][1]) == 32 and not secs[i + 1][0].startswith("H"):
                blocks.append(first + _bytes(secs[i + 1][1], True))
                i += 2
                continue
            blocks.append(first)
            i += 1
            continue
        return None, False
    return blocks, conn_ok


def gree_block_sum(blk):
    s = 10
    for i in range(4):
        s += blk[i] & 0xF
    for i in range(4, 7):
        s += blk[i] >> 4
    return s & 0xF


def _gree_ok(t, fid):
    blocks, conn = _gree_blocks(t, fid)
    if not blocks or not conn:
        return False
    if len(blocks[0]) == 8:
        return all(len(b) == 8 and gree_block_sum(b) == b[7] >> 4 for b in blocks)
    return True


class Gree(_Family):
    name = "gree"
    note = ("ir_Gree / ir_Kelvinator: LSB first, 4 bytes + '010' + 20 ms gap + 4 bytes; byte0 = "
            "Sleep<<7 | SwingAuto<<6 | Fan<<4 | Power<<3 | Mode; byte1 low nibble = Temp - 16 C; "
            "byte3 bit3 Fahrenheit, bit2 extra degree F; byte4 low nibble SwingV; checksum = "
            "(10 + low nibbles of bytes 0-3 + high nibbles of bytes 4-6) & 15 in byte7's high "
            "nibble. Kelvinator: a second 8-byte block (bytes 8-15) with its own checksum.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        hs = _sig_headers(t)
        if not hs or not all(8250 <= m <= 9500 and 4000 <= s <= 4800 for m, s in hs):
            return None
        if not all(n in (35, 32) for ld, n in t.sig) or t.sig[0][1] != 35:
            return None
        f = _frac(t, _gree_ok)
        if f < 0.9:
            return None
        blocks, _ = _gree_blocks(t, t.good[0][4])
        if len(blocks[0]) == 4:
            return "gree-1block"
        if len(blocks) >= 2:
            same = _frac(t, lambda tt, fid: (lambda bl: len(bl) >= 2 and bl[0] == bl[1])(
                _gree_blocks(tt, fid)[0] or [[]]))
            return "gree-repeat" if same >= 0.9 else "kelvinator"
        return "gree"

    def decode(self, t, fid):
        blocks, conn = _gree_blocks(t, fid)
        if not blocks:
            return None
        b = blocks[0]
        checked = len(b) == 8
        ok = conn and (not checked or all(len(x) == 8 and gree_block_sum(x) == x[7] >> 4
                                          for x in blocks))
        out = _result(ok=ok, checked=checked,
                      raw=" | ".join(bits.hexs(x) for x in blocks))
        if not checked:
            out["note"] = "block 2 absent: checksum not verifiable"
        if len(blocks) >= 2 and blocks[0] == blocks[1]:
            out["note"] = (out["note"] + " repeated block").strip()
        power = bool((b[0] >> 3) & 1)
        mode_raw = b[0] & 7
        fan_raw = (b[0] >> 4) & 3
        temp = 16 + (b[1] & 0xF)
        unit = "C"
        if len(b) >= 4 and (b[3] >> 3) & 1:
            unit = "F"
            temp = _c2f_trunc(16 + (b[1] & 0xF)) + ((b[3] >> 2) & 1)
            temp = max(temp, 61)
        swing_auto = (b[0] >> 6) & 1
        swingv = b[4] & 0xF if len(b) >= 5 else None
        if swingv is None:
            swing = "on" if swing_auto else "off"
        elif swing_auto or swingv in (1, 7, 9, 11):
            swing = "on"
        elif swingv == 0:
            swing = "off"
        else:
            swing = "pos%d" % swingv
        turbo = len(b) >= 3 and (b[2] >> 4) & 1
        fan = GREE_FAN.get(fan_raw)
        if turbo:
            fan = "turbo"
        # Kelvinator: the full fan speed lives in byte 14 (bits 4-6)
        if len(blocks) >= 2 and blocks[0] != blocks[1] and len(blocks[1]) == 8:
            kfan = (blocks[1][6] >> 4) & 7
            if kfan:
                out["note"] = (out["note"] + " kelvinator fan %d" % kfan).strip()
        out.update(power=power, kind="state" if power else "off", mode=GREE_MODE.get(mode_raw),
                   temp=temp, unit=unit, fan=fan, fan_raw=fan_raw | (8 if turbo else 0),
                   swing=swing, swing_raw=(swing_auto << 4) | (swingv or 0))
        return out


# ----------------------------------------------------------------------------- LG 28-bit

LG_MODE = {0: "cool", 1: "dry", 2: "fan", 3: "auto", 4: "heat"}
LG_FAN = {5: "auto", 0: "quiet", 1: "low", 9: "low", 2: "mid", 10: "high", 4: "high"}


def _lg_raw(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) == 28]
    if not secs:
        return None
    raw = int(secs[0], 2)
    if (raw >> 20) != 0x88:
        return None
    return raw, all(s == secs[0] for s in secs)


def lg_sum(raw):
    s = 0
    x = raw >> 4
    for _ in range(4):
        s += x & 0xF
        x >>= 4
    return s & 0xF


class LG(_Family):
    name = "lg28"
    note = ("ir_LG: 28 bits MSB first, Sign 0x88 | Power(2) | ?(3) | Mode(3) | Temp-15(4) | Fan(4) "
            "| Sum(4) = sum of the 4 nibbles above Sum; off = 0x88C0051; 0x8810/0x8813 swing.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        if not all(n == 28 for ld, n in t.sig):
            return None
        hs = _sig_headers(t)
        if not hs or not all((7800 <= m <= 9000 and 3800 <= s <= 4600) or
                             (2900 <= m <= 3500 and 9300 <= s <= 10300) for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: _lg_raw(tt, fid) is not None)
        if f < 0.9:
            return None
        return "lg2" if hs[0][1] > 9000 else "lg"

    def decode(self, t, fid):
        p = _lg_raw(t, fid)
        if p is None:
            return None
        raw, copies = p
        ok = lg_sum(raw) == (raw & 0xF) and copies
        out = _result(ok=ok, raw="%07X" % raw)
        power_f = (raw >> 18) & 3
        if raw == 0x88C0051:
            out.update(kind="off", power=False)
            return out
        if (raw >> 12) in (0x8810, 0x8813) or (raw >> 12) == 0x88C0:
            out.update(kind="command", note="special command")
            return out
        if power_f == 3:
            out.update(kind="off", power=False, note="power field 3 (off) in a non-standard frame")
            return out
        mode_raw = (raw >> 12) & 7
        temp = ((raw >> 8) & 0xF) + 15
        fan_raw = (raw >> 4) & 0xF
        out.update(power=True, mode=LG_MODE.get(mode_raw), temp=temp, fan=LG_FAN.get(fan_raw),
                   fan_raw=fan_raw, note="power field %d, bits15-17 %d" % (power_f, (raw >> 15) & 7))
        return out


# ----------------------------------------------------------------------------- Electra / AUX

ELECTRA_MODE = {0: "auto", 1: "cool", 2: "dry", 4: "heat", 6: "fan"}
ELECTRA_FAN = {5: "auto", 3: "low", 2: "mid", 1: "high"}


def _electra_bytes(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) == 104]
    if not secs:
        return None
    b = _bytes(secs[0], True)
    if b[0] != 0xC3:
        return None
    return b, all(s == secs[0] for s in secs)


class Electra(_Family):
    name = "electra"
    note = ("ir_Electra: 13 bytes LSB first, byte0 0xC3; byte1 = (Temp-8)<<3 | SwingV (0 on, 7 off); "
            "byte4 Fan<<5; byte6 Mode<<5; byte9 bit5 Power; byte12 = sum of bytes 0-11.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        if not all(n == 104 for ld, n in t.sig):
            return None
        hs = _sig_headers(t)
        if not hs or not all(8250 <= m <= 9500 and 4000 <= s <= 4800 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: _electra_bytes(tt, fid) is not None)
        return "electra" if f >= 0.9 else None

    def decode(self, t, fid):
        p = _electra_bytes(t, fid)
        if p is None:
            return None
        b, copies = p
        ok = (sum(b[:12]) & 0xFF) == b[12] and copies
        out = _result(ok=ok, raw=bits.hexs(b))
        power = bool((b[9] >> 5) & 1)
        swing_raw = b[1] & 7
        fan_raw = b[4] >> 5
        mode_raw = b[6] >> 5
        temp = (b[1] >> 3) + 8
        if (b[3] >> 7) & 1:
            # half degree: byte3 bit7 (unnamed in ir_Electra; consistent with the 0.5 C labels of
            # the captured half-degree AUX tables SmartIR 1961, 2380, 2580)
            temp += 0.5
            out["note"] = "half degree bit (byte3 bit7)"
        swing = {0: "on", 7: "off"}.get(swing_raw, "raw%d" % swing_raw)
        fan = ELECTRA_FAN.get(fan_raw)
        if (b[5] >> 6) & 1:
            fan = "turbo"
        elif (b[5] >> 7) & 1:
            fan = "quiet"
        # turbo / quiet are flags on top of the last speed: the flag alone identifies the choice
        out.update(power=power, kind="state" if power else "off", mode=ELECTRA_MODE.get(mode_raw),
                   temp=temp, fan=fan, fan_raw=(b[5] & 0xC0) or fan_raw, swing=swing,
                   swing_raw=swing_raw)
        return out


# ----------------------------------------------------------------------------- Haier

HAIER_HSU_MODE = {0: "auto", 1: "cool", 2: "dry", 3: "heat", 4: "fan"}
HAIER_HSU_FAN = {0: "auto", 1: "high", 2: "mid", 3: "low"}
HAIER_HSU_CMD = {0: "off", 1: "on", 2: "mode", 3: "fan", 6: "temp up", 7: "temp down",
                 8: "sleep", 9: "timer set", 10: "timer cancel", 12: "health", 13: "swing"}
HAIER_Y_MODE = {0: "auto", 1: "cool", 2: "dry", 4: "heat", 6: "fan"}
HAIER_Y_FAN = {1: "high", 2: "mid", 3: "low", 5: "auto"}
HAIER_Y_SWING = {0x0: "off", 0x1: "top", 0x2: "middle", 0x3: "bottom", 0xA: "down", 0xC: "auto"}


def _haier_bytes(t, fid, nbits_ok):
    secs = [b for ld, b in t.sections(fid) if len(b) in nbits_ok]
    if not secs:
        return None
    return _bytes(secs[0], False)


def haier_y_temp(b):
    """HAIER_AC176::getTemp (also YRW02 / AC160 share bytes 1 and 10)."""
    temp = b[1] >> 4
    usef = (b[10] >> 5) & 1
    if not usef:
        return temp + 16, "C"
    deg = temp * 2 + 60 + (b[10] & 1)
    if deg >= 77:
        deg -= 1
    if deg >= 79:
        deg -= 1
    return deg, "F"


class HaierHSU(_Family):
    name = "haier-hsu"
    note = ("ir_Haier HAIER_AC: 9 bytes MSB first, byte0 0xA5; byte1 = (Temp-16)<<4 | Command; "
            "byte2 SwingV in bits 6-7; byte5 Fan in bits 6-7 (0 auto, 1 high, 2 med, 3 low); byte6 "
            "Mode in bits 5-7; byte8 = sum of bytes 0-7. Command 0 = off.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig or not all(n == 72 for ld, n in t.sig):
            return None
        hs = _sig_headers(t)
        if not hs or not all(2700 <= m <= 3300 and 4000 <= s <= 4700 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: (lambda b: b is not None and b[0] == 0xA5)(
            _haier_bytes(tt, fid, (72,))))
        return "haier-hsu" if f >= 0.9 else None

    def decode(self, t, fid):
        b = _haier_bytes(t, fid, (72,))
        if b is None or b[0] != 0xA5:
            return None
        ok = (sum(b[:8]) & 0xFF) == b[8]
        out = _result(ok=ok, raw=bits.hexs(b))
        cmd = b[1] & 0xF
        temp = (b[1] >> 4) + 16
        swing_raw = b[2] >> 6
        fan_raw = b[5] >> 6
        mode_raw = b[6] >> 5
        out.update(note="command %s" % HAIER_HSU_CMD.get(cmd, cmd))
        if cmd == 0:
            out.update(kind="off", power=False)
            return out
        out.update(power=True, mode=HAIER_HSU_MODE.get(mode_raw), temp=temp,
                   fan=HAIER_HSU_FAN.get(fan_raw), fan_raw=fan_raw,
                   swing={0: "off", 1: "up", 2: "down", 3: "on"}.get(swing_raw), swing_raw=swing_raw)
        return out


class HaierYRW02(_Family):
    name = "haier-yrw02"
    note = ("ir_Haier HAIER_AC_YRW02 / HAIER_AC176 / HAIER_AC160: MSB first; byte0 model 0xA6 or "
            "0x59; byte1 = (Temp-16)<<4 | SwingV; byte4 bit6 Power; byte5 Fan in bits 5-7 (1 high, 2 "
            "med, 3 low, 5 auto); byte7 Mode in bits 5-7 (0 auto, 1 cool, 2 dry, 4 heat, 6 fan); "
            "byte10 bit5 Fahrenheit, bit0 extra degree; byte12 Button; byte13 = sum of bytes 0-12; "
            "AC176/AC160: second block from byte14 (0xB7 / 0xB5) with its own sum.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig or len(t.sig) != 1:
            return None
        if t.sig[0][1] not in (112, 160, 176):
            return None
        hs = _sig_headers(t)
        if not hs or not all(2700 <= m <= 3300 and 4000 <= s <= 4700 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: (lambda b: b is not None and b[0] in (0xA6, 0x59))(
            _haier_bytes(tt, fid, (112, 160, 176))))
        if f < 0.9:
            return None
        return {112: "haier-yrw02", 160: "haier-160", 176: "haier-176"}[t.sig[0][1]]

    def decode(self, t, fid):
        b = _haier_bytes(t, fid, (112, 160, 176))
        if b is None or b[0] not in (0xA6, 0x59):
            return None
        ok = (sum(b[:13]) & 0xFF) == b[13]
        if len(b) > 14:
            ok = ok and (sum(b[14:-1]) & 0xFF) == b[-1] and b[14] in (0xB7, 0xB5)
        out = _result(ok=ok, raw=bits.hexs(b))
        power = bool((b[4] >> 6) & 1)
        temp, unit = haier_y_temp(b)
        swing_raw = b[1] & 0xF
        fan_raw = b[5] >> 5
        mode_raw = b[7] >> 5
        button = b[12] & 0x1F
        fan = HAIER_Y_FAN.get(fan_raw)
        if (b[6] >> 6) & 1:
            fan = "turbo"
        elif (b[6] >> 7) & 1:
            fan = "quiet"
        out.update(power=power, kind="state" if power else "off", mode=HAIER_Y_MODE.get(mode_raw),
                   temp=temp, unit=unit, fan=fan, fan_raw=fan_raw,
                   swing=HAIER_Y_SWING.get(swing_raw, "raw%d" % swing_raw), swing_raw=swing_raw,
                   note="button %d" % button)
        return out


# ----------------------------------------------------------------------------- Samsung

SAMSUNG_MODE = {0: "auto", 1: "cool", 2: "dry", 3: "fan", 4: "heat"}
SAMSUNG_FAN = {0: "auto", 2: "low", 4: "mid", 5: "high", 6: "auto", 7: "turbo"}
SAMSUNG_SWING = {2: "vertical", 3: "horizontal", 4: "both", 7: "off"}


def samsung_section_ok(s):
    got = ((s[2] & 0xF) << 4) + (s[1] >> 4)
    n = _popcount(s[0]) + _popcount(s[1] & 0xF) + _popcount(s[2] >> 4)
    n += sum(_popcount(x) for x in s[3:7])
    return got == (n ^ 0xFF) & 0xFF


def _samsung_secs(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) == 56]
    if len(secs) < 2:
        return None
    ss = [_bytes(b, True) for b in secs]
    if ss[0][0] != 0x02:
        return None
    return ss


class Samsung(_Family):
    name = "samsung"
    note = ("ir_Samsung: 7-byte sections LSB first, each with a bit-count checksum in byte1 high / "
            "byte2 low nibble; standard 14 bytes, extended 21 bytes (01 D2 0F middle section); "
            "state section: byte2 Swing bits 4-6, byte3 FanSpecial, byte4 Temp-16 in bits 4-7, "
            "byte5 Fan bits 1-3 / Mode bits 4-6, byte6 Power2 bits 4-5; Power1 = byte6 of section 0.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        if not all(n == 56 for ld, n in t.sig) or len(t.sig) < 2:
            return None
        hs = _sig_headers(t)
        if not hs or not all(2500 <= m <= 3300 and 8300 <= s <= 9500 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: _samsung_secs(tt, fid) is not None)
        return "samsung" if f >= 0.9 else None

    def decode(self, t, fid):
        ss = _samsung_secs(t, fid)
        if ss is None:
            return None
        ok = all(samsung_section_ok(s) for s in ss)
        last = ss[-1]
        ext = len(ss) >= 3
        if ext and ss[1][0] != 0x01:
            ok = False
        out = _result(ok=ok, raw=" | ".join(bits.hexs(s) for s in ss),
                      note="extended" if ext else "")
        p1 = (ss[0][6] >> 4) & 3
        p2 = (last[6] >> 4) & 3
        if p1 == 0 and p2 == 0:
            power = False
        elif p1 == 3 and p2 == 3:
            power = True
        else:
            power = None
            out["note"] = (out["note"] + " power fields %d/%d" % (p1, p2)).strip()
        temp = (last[4] >> 4) + 16
        fan_raw = (last[5] >> 1) & 7
        mode_raw = (last[5] >> 4) & 7
        swing_raw = (last[2] >> 4) & 7
        special = (last[3] >> 1) & 7
        fan = SAMSUNG_FAN.get(fan_raw)
        # 6 = kSamsungAcFanAuto2 (the auto code used in auto mode): same choice as 0
        out.update(power=power, kind="off" if power is False else "state",
                   mode=SAMSUNG_MODE.get(mode_raw), temp=temp, fan=fan,
                   fan_raw=(0 if fan_raw == 6 else fan_raw) | (special << 4),
                   swing=SAMSUNG_SWING.get(swing_raw, "raw%d" % swing_raw), swing_raw=swing_raw)
        return out


# ----------------------------------------------------------------------------- Toshiba

TOSHIBA_MODE = {0: "auto", 1: "cool", 2: "dry", 3: "heat", 4: "fan"}
TOSHIBA_FAN = {0: "auto", 1: "low", 2: "2", 3: "mid", 4: "4", 5: "high"}


def _toshiba_bytes(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) in (56, 64, 72, 80, 88, 96)]
    if not secs:
        return None
    b = _bytes(secs[0], False)
    if b[0] != 0xF2 or b[1] != 0x0D or b[3] != b[2] ^ 0xFF:
        return None
    return b, all(s == secs[0] for s in secs)


class Toshiba(_Family):
    name = "toshiba"
    note = ("ir_Toshiba: MSB first, F2 0D, byte2 = Model<<4 | Length, byte3 = ~byte2; byte5 = "
            "(Temp-17)<<4 | Swing; byte6 = Fan<<5 | Mode (7 = off); last byte = XOR of the others.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        if not all(n in (56, 64, 72, 80, 88, 96) for ld, n in t.sig):
            return None
        hs = _sig_headers(t)
        if not hs or not all(4000 <= m <= 4800 and 4000 <= s <= 4800 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: _toshiba_bytes(tt, fid) is not None)
        return "toshiba" if f >= 0.9 else None

    def decode(self, t, fid):
        p = _toshiba_bytes(t, fid)
        if p is None:
            return None
        b, copies = p
        x = 0
        for v in b[:-1]:
            x ^= v
        ok = x == b[-1] and copies and len(b) == 6 + (b[2] & 0xF)
        out = _result(ok=ok, raw=bits.hexs(b))
        if len(b) < 9:
            out.update(kind="command", note="short message")
            return out
        temp = (b[5] >> 4) + 17
        swing_raw = b[5] & 7
        mode_raw = b[6] & 7
        fan_raw = b[6] >> 5
        if mode_raw == 7:
            out.update(kind="off", power=False, temp=temp)
            return out
        out.update(power=True, mode=TOSHIBA_MODE.get(mode_raw), temp=temp,
                   fan=TOSHIBA_FAN.get(fan_raw), fan_raw=fan_raw, swing_raw=swing_raw,
                   swing={1: "on", 2: "off"}.get(swing_raw))
        return out


# ----------------------------------------------------------------------------- Kelon / Whirlpool

KELON_MODE = {0: "heat", 1: "auto", 2: "cool", 3: "dry", 4: "fan"}
KELON_FAN = {0: "auto", 1: "high", 2: "mid", 3: "low"}          # wire values (ir_Kelon note)
WHIRL_FAN = {0: "auto", 1: "high", 2: "mid", 3: "low"}


def _kelon_secs(t, fid):
    secs = t.sections(fid)
    if not secs:
        return None
    b0 = _bytes(secs[0][1], True)
    if len(b0) < 2 or b0[0] != 0x83 or b0[1] != 0x06:
        return None
    return secs


class Kelon(_Family):
    name = "kelon"
    note = ("ir_Kelon (48 bits) / ir_Whirlpool and Kelon168 (21 bytes in 6+8+7 sections), LSB "
            "first, 83 06; byte2 = Swing<<7 | Sleep<<3 | PowerToggle<<2 | Fan; byte3 = Temp<<4 | "
            "Mode (Kelon: 0 heat, 1 smart, 2 cool, 3 dry, 4 fan; temp base 18 C); 21-byte: XOR "
            "checksums in byte13 (bytes 2-12) and byte20 (bytes 14-19), Cmd byte15, temp base 18 C "
            "(Whirlpool DG11J1-3A) or 16 C (J191 bit = byte18 bit3; Kelon168 uses 16); Kelon168 "
            "'On' = byte18 bit4. Power is a toggle bit in both: power=None for states.")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig:
            return None
        hs = _sig_headers(t)
        if not hs or not all(8250 <= m <= 9500 and 4000 <= s <= 4900 for m, s in hs):
            return None
        sizes = tuple(n for ld, n in t.sig)
        if sizes not in ((48,), (48, 64, 56)):
            return None
        f = _frac(t, lambda tt, fid: _kelon_secs(tt, fid) is not None)
        if f < 0.9:
            return None
        return "kelon48" if sizes == (48,) else "whirlpool21"

    def decode(self, t, fid):
        secs = _kelon_secs(t, fid)
        if secs is None:
            return None
        sizes = tuple(len(b) for ld, b in secs)
        if sizes == (48,):
            b = _bytes(secs[0][1], True)
            out = _result(ok=True, checked=False, raw=bits.hexs(b), note="no checksum")
            toggle = (b[2] >> 2) & 1
            fan_raw = b[2] & 3
            mode_raw = b[3] & 7
            temp = (b[3] >> 4) + 18
            out.update(power=None, kind="state", mode=KELON_MODE.get(mode_raw), temp=temp,
                       fan=KELON_FAN.get(fan_raw), fan_raw=fan_raw,
                       swing_raw=b[2] >> 7, note="no checksum; power toggle bit %d" % toggle)
            if toggle:
                out["kind"] = "command"
                out["note"] += " (power TOGGLE frame)"
            return out
        if sizes != (48, 64, 56):
            return None
        b = []
        for ld, s in secs:
            b += _bytes(s, True)
        x1 = 0
        for v in b[2:13]:
            x1 ^= v
        x2 = 0
        for v in b[14:20]:
            x2 ^= v
        ok = x1 == b[13] and x2 == b[20]
        out = _result(ok=ok, raw=bits.hexs(b))
        toggle = (b[2] >> 2) & 1
        fan_raw = b[2] & 3
        mode_raw = b[3] & 7
        j191 = (b[18] >> 3) & 1
        on_bit = (b[18] >> 4) & 1
        base = 16 if j191 else 18
        temp = (b[3] >> 4) + base
        cmd = b[15]
        on_used = _kelon168_on_used(t)
        out.update(mode=KELON_MODE.get(mode_raw), temp=temp, fan=WHIRL_FAN.get(fan_raw),
                   fan_raw=fan_raw, swing_raw=(b[2] >> 7) | (((b[8] >> 6) & 1) << 1),
                   note="cmd 0x%02X, power toggle %d, byte18 0x%02X (J191 %d, On %d), temp base %d"
                        % (cmd, toggle, b[18], j191, on_bit, base))
        out["swing"] = "on" if out["swing_raw"] else "off"
        out["power"] = None
        out["kind"] = "state"
        if toggle and on_used:
            # Kelon168 (ir_Kelon setPower): Power flag + On bit = a discrete power on / off
            out["power"] = bool(on_bit)
            out["kind"] = "state" if on_bit else "off"
            out["note"] += "; Kelon168 discrete power (On bit)"
        elif toggle:
            out["kind"] = "command"
            out["note"] += "; power TOGGLE frame (no On bit in this table)"
        return out


def _kelon168_on_used(t):
    """True if any frame of the table sets byte18 bit4 (Kelon168 'On'): discrete power."""
    v = getattr(t, "_fam_a_on_used", None)
    if v is None:
        v = False
        for fid in range(len(t.row["frames"])):
            secs = t.sections(fid)
            if tuple(len(b) for ld, b in secs) == (48, 64, 56):
                b = _bytes(secs[2][1], True)
                if len(b) >= 5 and (b[4] >> 4) & 1:
                    v = True
                    break
        t._fam_a_on_used = v
    return v


# ----------------------------------------------------------------------------- Sharp

SHARP_MODE = {0: "auto", 1: "heat", 2: "cool", 3: "dry"}
SHARP_FAN = {2: "auto", 4: "low", 3: "mid", 5: "high", 7: "turbo"}


def _sharp_bytes(t, fid):
    secs = [b for ld, b in t.sections(fid) if len(b) == 104]
    if not secs:
        return None
    b = _bytes(secs[0], True)
    if b[:4] != [0xAA, 0x5A, 0xCF, 0x10]:
        return None
    return b


def sharp_sum(b):
    x = 0
    for v in b[:12]:
        x ^= v
    x ^= b[12] & 0xF
    x ^= x >> 4
    return x & 0xF


class Sharp(_Family):
    name = "sharp"
    gated = False
    note = ("ir_Sharp: 13 bytes LSB first, AA 5A CF 10; byte4 Temp in bits 0-3 (base 15 C per "
            "ir_Sharp for remotes writing 0xC0/0xD0 in the high nibble); byte5 PowerSpecial in "
            "bits 4-7 (1 on-from-off, 2 off, 3 on); byte6 Mode bits 0-1 / Fan bits 4-6; 4-bit XOR "
            "checksum in byte12 high nibble. Tables seen here have a zero high nibble in byte4 and "
            "both captured tables (SmartIR 1301, 1302) map label 18 to Temp 1: for that variant the "
            "base is taken as 17 C (sub-variant, learnt from captures, so temperature agreement here "
            "only shows consistency, not independent proof).")

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.sig or not all(n == 104 for ld, n in t.sig):
            return None
        hs = _sig_headers(t)
        if not hs or not all(3300 <= m <= 4100 and 1500 <= s <= 2200 for m, s in hs):
            return None
        f = _frac(t, lambda tt, fid: _sharp_bytes(tt, fid) is not None)
        return "sharp" if f >= 0.9 else None

    def decode(self, t, fid):
        b = _sharp_bytes(t, fid)
        if b is None:
            return None
        ok = sharp_sum(b) == b[12] >> 4
        out = _result(ok=ok, raw=bits.hexs(b))
        ps = b[5] >> 4
        base = 15 if (b[4] >> 4) in (0xC, 0xD) else 17
        temp = (b[4] & 0xF) + base
        mode_raw = b[6] & 3
        fan_raw = (b[6] >> 4) & 7
        out["note"] = "PowerSpecial %d, temp base %d" % (ps, base)
        if ps == 2:
            out.update(kind="off", power=False)
            return out
        mode = SHARP_MODE.get(mode_raw)
        if mode_raw == 0:
            mode = "auto/fan"
        out.update(power=True if ps in (1, 3) else None, mode=mode,
                   temp=temp if (b[4] & 0xF) else None, fan=SHARP_FAN.get(fan_raw), fan_raw=fan_raw,
                   swing_raw=b[8] & 7)
        if ps not in (1, 3):
            out["kind"] = "command"
        return out


FAMILIES = [Coolix(), Midea(), Gree(), LG(), Electra(), HaierHSU(), HaierYRW02(), Samsung(),
            Toshiba(), Kelon(), Sharp()]


def identify(t):
    """-> (family, variant) of the first family that claims table t, else (None, None)."""
    for fam in FAMILIES:
        try:
            v = fam.match(t)
        except Exception:  # a malformed table must not stop the audit
            v = None
        if v:
            return fam, v
    return None, None
