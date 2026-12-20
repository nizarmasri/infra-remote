"""Protocol-specific decoders, family group B (data audit, docs/review/ac-data-audit.md).

Families: Daikin (280-bit ARC 3-section, 216, 152, 160, 176, 312/Daikin2, 64, 128), Panasonic AC
216-bit, Mitsubishi Electric 144-bit, Mitsubishi 136-bit, the 14-byte 23 CB 26 family (TCL112 and
Mitsubishi112), Mitsubishi Heavy 152/88, Fujitsu General (16-byte ARRAH2E-type, 15-byte ARDB1-type
and their short commands), Hitachi (224-bit AC, AC1 104-bit, 264/296/344/424).

Field layouts, constants and checksum rules are taken from the public IRremoteESP8266 v2.9.0
headers and sources (read only, never compiled or run), downloaded to
tools/pipeline/ac-audit/.cache/esp/ (ir_Daikin.h/.cpp, ir_Panasonic.h/.cpp, ir_Mitsubishi.h/.cpp,
ir_Tcl.h/.cpp, ir_MitsubishiHeavy.h/.cpp, ir_Fujitsu.h/.cpp, ir_Hitachi.h/.cpp, IRutils.cpp).

Interface (see the parent's comparison code):
  FAMILIES: list of objects with .name, .match(t) -> variant | None, .decode(t, fid) -> dict | None
A decoded dict carries: ok, kind ("state" | "off" | "command"), power, mode, temp, unit, fan,
fan_raw, swing, swing_raw, raw (hex), note.

Byte conventions: every frame is read by the generic decoder with 1 = long space; bytes are built
LSB-first (bits.to_bytes(b, True)) unless a family states otherwise (Hitachi 224 and AC1 are sent
MSB-first; Mitsubishi Heavy uses a short space for 1, so its bits are inverted first).

Standard library only.
"""
import bits

# ----------------------------------------------------------------------------- helpers


def _rev(v, n=8):
    r = 0
    for i in range(n):
        if v >> i & 1:
            r |= 1 << (n - 1 - i)
    return r


def _sum(bs):
    return sum(bs) & 0xFF


def _hex(bs):
    return bits.hexs(bs)


def _sections(t, fid, lsb=True, invert=False, min_bits=8):
    """[(nbits, bytes)] of the frame's sections with at least min_bits bits."""
    out = []
    for ld, b in t.sections(fid):
        if len(b) < min_bits:
            continue
        if invert:
            b = "".join("1" if c == "0" else "0" for c in b)
        out.append((len(b), bits.to_bytes(b, lsb)))
    return out


def _starts(bs, prefix):
    return len(bs) >= len(prefix) and list(bs[:len(prefix)]) == list(prefix)


def _share(t, pred, key=None):
    """Share of the table's good state frames for which pred(t, fid) is true."""
    fids = sorted({s[4] for s in t.good})
    if not fids:
        return 0.0
    n = sum(1 for f in fids if pred(t, f))
    return n / len(fids)


def _result(ok, kind="state", power=None, mode=None, temp=None, unit="C", fan=None, fan_raw=None,
            swing=None, swing_raw=None, raw=b"", note=""):
    return {"ok": bool(ok), "kind": kind, "power": power, "mode": mode, "temp": temp, "unit": unit,
            "fan": fan, "fan_raw": fan_raw, "swing": swing, "swing_raw": swing_raw,
            "raw": raw if isinstance(raw, str) else _hex(raw), "note": note}


def _hdr_mark(t):
    """Typical header mark of the table's majority signature (us, coarse), or 0."""
    for ld, n in (t.sig or ()):
        if isinstance(ld, str) and ld.startswith("H"):
            try:
                return int(ld[1:].split("/")[0])
            except ValueError:
                return 0
    return 0


class Family:
    name = "?"
    gated = True

    def match(self, t):
        if t.p.get("kind") != "pd" or not t.good:
            return None
        share = _share(t, lambda tt, f: self._is(tt, f))
        return self.variant(t) if share >= 0.9 else None

    def variant(self, t):
        return self.name

    def _is(self, t, fid):
        raise NotImplementedError

    def _decode(self, t, fid):
        raise NotImplementedError

    def decode(self, t, fid):
        """Decoded dict, or None when the frame has no data section at all. A frame of a table of
        this family that does not parse (lost bits, merged pulses, a frame of another protocol)
        comes back as ok=False with note 'structure ...'."""
        d = self._decode(t, fid)
        if d is not None:
            return d
        secs = [(n, bs) for n, bs in _sections(t, fid)]
        if not secs:
            return None
        return _result(False, note="structure %s (not a %s frame)" % ([n for n, _ in secs], self.name),
                       raw=b"".join(bytes(bs) for _, bs in secs))


# ----------------------------------------------------------------------------- Daikin

DAIKIN_MODES = {0: "auto", 1: "auto", 2: "dry", 3: "cool", 4: "heat", 6: "fan"}
# mode value 1 is not named in ir_Daikin.h; the captured Daikin160 remote SmartIR 1107 and the IRext
# Daikin160 binaries both send it for their "auto" cells, so it is read as auto (noted in reports).
DAIKIN_DRY_TEMP = 0xC0  # dry-mode temperature placeholder (ir_Daikin.h: "temp 0xc0 = 96 degrees c")
DAIKIN_HDR = [0x11, 0xDA, 0x27]


def _daikin_fan(v, powerful=0, quiet=0):
    if powerful:
        return "turbo"
    if quiet and v == 0xA:
        return "quiet"
    if v == 0xA:
        return "auto"
    if v == 0xB:
        return "quiet"
    if 3 <= v <= 7:
        return str(v - 2)
    return None


def _swing_onoff(v):
    return {0xF: "on", 0x0: "off"}.get(v)


class Daikin280(Family):
    """ARC 3-section 35-byte message (8 + 8 + 19 bytes), optional 5-bit preamble.
    ir_Daikin.h DaikinESPProtocol: byte 21 power bit0, mode bits 4-6; byte 22 temp = 2 x C;
    byte 24 swingV low nibble, fan high nibble; byte 25 swingH low nibble; sums per section."""
    name = "daikin280"

    def _secs(self, t, fid):
        return [bs for n, bs in _sections(t, fid)]

    def _is(self, t, fid):
        s = self._secs(t, fid)
        return (len(s) == 3 and [len(x) for x in s] == [8, 8, 19]
                and all(_starts(x, DAIKIN_HDR) for x in s))

    def _decode(self, t, fid):
        s = self._secs(t, fid)
        if not s or not _starts(s[0], DAIKIN_HDR):
            return None
        if [len(x) for x in s] != [8, 8, 19]:
            return _result(False, note="structure %s" % [len(x) for x in s], raw=b"".join(bytes(x) for x in s))
        st = s[0] + s[1] + s[2]
        ok = (st[7] == _sum(st[0:7]) and st[15] == _sum(st[8:15]) and st[34] == _sum(st[16:34]))
        power = bool(st[21] & 1)
        mode = DAIKIN_MODES.get(st[21] >> 4 & 7)
        temp = None if st[22] == DAIKIN_DRY_TEMP else st[22] / 2.0
        fan_raw = st[24] >> 4
        pw, qu = st[29] & 1, st[29] >> 5 & 1
        sw = st[24] & 0xF
        return _result(ok, "state" if power else "off", power, mode, temp, "C",
                       _daikin_fan(fan_raw, pw, qu), fan_raw | pw << 4 | qu << 5, _swing_onoff(sw),
                       sw | (st[25] & 0xF) << 4, st,
                       "swingH=%X comfort=%d powerful=%d quiet=%d%s" % (
                           st[25] & 0xF, st[6] >> 4 & 1, pw, qu, " dry temp code C0" if temp is None else ""))


class Daikin216(Family):
    """8 + 19 bytes (11 DA 27 F0 ...); byte 13 power bit0 mode bits 4-6, byte 14 temp bits 1-6,
    byte 16 swingV/fan, byte 17 swingH; sum per section."""
    name = "daikin216"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [8, 19] and _starts(s[0], DAIKIN_HDR) \
            and _starts(s[1], DAIKIN_HDR)

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], DAIKIN_HDR):
            return None
        if [len(x) for x in s] != [8, 19]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        ok = st[7] == _sum(st[0:7]) and st[26] == _sum(st[8:26])
        power = bool(st[13] & 1)
        mode = DAIKIN_MODES.get(st[13] >> 4 & 7)
        temp = None if st[14] == DAIKIN_DRY_TEMP else float(st[14] >> 1 & 0x3F)
        fan_raw = st[16] >> 4
        pw = st[21] & 1
        sw = st[16] & 0xF
        return _result(ok, "state" if power else "off", power, mode, temp, "C", _daikin_fan(fan_raw, pw),
                       fan_raw | pw << 4, _swing_onoff(sw), sw | (st[17] & 0xF) << 4, st,
                       "powerful=%d%s" % (pw, " dry temp code C0" if temp is None else ""))


class Daikin152(Family):
    """19 bytes (11 DA 27 00 00 ...) after a 5-bit leader. Byte 5 power bit0 mode bits 4-6;
    byte 6 temperature: the header names bits 1-7 (whole degrees); captured Fahrenheit remotes also
    set bit 0, so byte 6 is read as half degrees (byte / 2). Fan mode temp 0x60 (96), dry 18.
    Byte 8 swingV low / fan high nibble; byte 18 = sum of bytes 0-17."""
    name = "daikin152"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 1 and len(s[0]) == 19 and _starts(s[0], DAIKIN_HDR + [0x00, 0x00])

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[-1], DAIKIN_HDR):
            return None
        if len(s) != 1 or len(s[0]) != 19:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = st[18] == _sum(st[0:18])
        power = bool(st[5] & 1)
        mode = DAIKIN_MODES.get(st[5] >> 4 & 7)
        temp = None if st[6] == DAIKIN_DRY_TEMP else st[6] / 2.0
        fan_raw = st[8] >> 4
        pw, qu = st[13] & 1, st[13] >> 5 & 1
        sw = st[8] & 0xF
        return _result(ok, "state" if power else "off", power, mode, temp, "C",
                       _daikin_fan(fan_raw, pw, qu), fan_raw | pw << 4 | qu << 5, _swing_onoff(sw), sw, st,
                       "powerful=%d quiet=%d%s" % (pw, qu, " dry temp code C0" if temp is None else ""))


class Daikin160(Family):
    """7 + 13 bytes (11 DA 27 F0 0D ...), header ~5000/2145. Byte 12 power bit0 mode bits 4-6,
    byte 13 swingV high nibble, byte 16 temp bits 1-6 (+10 C), byte 17 fan low nibble."""
    name = "daikin160"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [7, 13] and _starts(s[0], DAIKIN_HDR + [0xF0]) \
            and _starts(s[1], DAIKIN_HDR)

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], DAIKIN_HDR):
            return None
        if [len(x) for x in s] != [7, 13]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        ok = st[6] == _sum(st[0:6]) and st[19] == _sum(st[7:19])
        power = bool(st[12] & 1)
        mode = DAIKIN_MODES.get(st[12] >> 4 & 7)
        temp = float((st[16] >> 1 & 0x3F) + 10)
        fan_raw = st[17] & 0xF
        sw = st[13] >> 4
        swing = {0xF: "auto", 1: "bottom", 2: "low", 3: "middle", 4: "high", 5: "top"}.get(sw)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", _daikin_fan(fan_raw),
                       fan_raw, swing, sw, st)


class Daikin176(Family):
    """7 + 15 bytes (11 DA 17 18 ...), header ~5070/2140. Byte 14 power bit0, mode bits 4-6
    (fan 0, heat 1, cool 2, auto 3, dry 7); byte 17 temp bits 1-6 (+9 C; dry/fan always 17);
    byte 18 swingH low nibble (5 auto, 6 off), fan high nibble (1 min, 3 max)."""
    name = "daikin176"
    MODES = {0: "fan", 1: "heat", 2: "cool", 3: "auto", 7: "dry"}

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [7, 15] and _starts(s[0], [0x11, 0xDA, 0x17]) \
            and _starts(s[1], [0x11, 0xDA, 0x17])

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], [0x11, 0xDA, 0x17]):
            return None
        if [len(x) for x in s] != [7, 15]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        ok = st[6] == _sum(st[0:6]) and st[21] == _sum(st[7:21])
        power = bool(st[14] & 1)
        mode = self.MODES.get(st[14] >> 4 & 7)
        temp = float((st[17] >> 1 & 0x3F) + 9)
        fan_raw = st[18] >> 4
        fan = {1: "low", 3: "high"}.get(fan_raw)
        sw = st[18] & 0xF
        swing = {5: "auto", 6: "off"}.get(sw)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan, fan_raw, swing,
                       sw, st, "altmode=%d modebutton=%02X" % (st[12] >> 4 & 7, st[13]))


class Daikin312(Family):
    """Daikin2 / 312-bit: 20 + 19 bytes (11 DA 27 00 ...), each section summed. Byte 25 power
    bit0 mode bits 4-6, byte 26 temp bits 1-6, byte 28 fan high nibble, byte 18 swingV low nibble
    (0xF auto, 0xE off), byte 17 swingH; byte 6 bit 7 = Power2 (getPower = Power && !Power2)."""
    name = "daikin312"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [20, 19] and _starts(s[0], DAIKIN_HDR) \
            and _starts(s[1], DAIKIN_HDR)

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], DAIKIN_HDR):
            return None
        if [len(x) for x in s] != [20, 19]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        ok = st[19] == _sum(st[0:19]) and st[38] == _sum(st[20:38])
        power = bool(st[25] & 1) and not (st[6] >> 7 & 1)
        mode = DAIKIN_MODES.get(st[25] >> 4 & 7)
        temp = None if st[26] == DAIKIN_DRY_TEMP else float(st[26] >> 1 & 0x3F)
        fan_raw = st[28] >> 4
        pw, qu = st[33] & 1, st[33] >> 5 & 1
        sw = st[18] & 0xF
        swing = {0xF: "auto", 0xE: "off", 1: "top", 2: "high", 3: "upper middle", 4: "lower middle",
                 5: "low", 6: "bottom", 0xC: "breeze", 0xD: "circulate"}.get(sw)
        return _result(ok, "state" if power else "off", power, mode, temp, "C",
                       _daikin_fan(fan_raw, pw, qu), fan_raw | pw << 4 | qu << 5, swing, sw, st,
                       "swingH=%02X powerful=%d quiet=%d" % (st[17], pw, qu))


D64_MODES = {1: "dry", 2: "cool", 4: "fan", 8: "heat", 0xA: "auto"}
D64_FANS = {1: "auto", 8: "low", 4: "mid", 2: "high", 9: "quiet", 3: "turbo"}


def _bcd(v):
    hi, lo = v >> 4, v & 0xF
    if hi > 9 or lo > 9:
        return None
    return hi * 10 + lo


class Daikin64(Family):
    """One 64-bit section (raw uint64 LSB-first; byte 0 = 0x16), header ~4600/2500.
    Byte 1 mode low nibble / fan high nibble, byte 6 temp BCD, byte 7: swingV bit0, sleep bit1,
    bit2 = 1, power TOGGLE bit3, checksum high nibble = nibble sum of bytes 0..6 + low nibble of 7.
    The power bit toggles: a state frame never switches the unit on or off by itself."""
    name = "daikin64"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 1 and len(s[0]) == 8 and s[0][0] == 0x16 and (s[0][7] & 4)

    @staticmethod
    def _cs(st):
        tot = 0
        for b in st[:7]:
            tot += (b & 0xF) + (b >> 4)
        tot += st[7] & 0xF
        return tot & 0xF

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or s[0][:1] != [0x16]:
            return None
        if len(s) != 1 or len(s[0]) != 8:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = (st[7] >> 4) == self._cs(st)
        toggle = bool(st[7] >> 3 & 1)
        mode = D64_MODES.get(st[1] & 0xF)
        fan_raw = st[1] >> 4
        t_ = _bcd(st[6])
        return _result(ok, "command" if toggle else "state", None, mode,
                       float(t_) if t_ is not None else None, "C", D64_FANS.get(fan_raw), fan_raw,
                       "on" if st[7] & 1 else "off", st[7] & 1, st,
                       "power toggle bit=%d" % toggle)


class Daikin128(Family):
    """Two 8-byte sections (16 ... / A1 ...), header ~4600/2500 with a 9800/9800 leader.
    Byte 1 mode low / fan high nibble (as Daikin64), byte 6 temp BCD, byte 7: swingV bit0,
    power TOGGLE bit3, nibble checksum in the high nibble (nibbles of bytes 0-6 + low nibble of
    byte 7); byte 15 = sum of the nibbles of bytes 8-14 (calcSecondChecksum, sumNibbles)."""
    name = "daikin128"

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [8, 8] and s[0][0] == 0x16 and s[1][0] == 0xA1

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or s[0][:1] != [0x16]:
            return None
        if [len(x) for x in s] != [8, 8]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        tot = 0
        for b in st[:7]:
            tot += (b & 0xF) + (b >> 4)
        tot += st[7] & 0xF
        tot2 = sum((b >> 4) + (b & 0xF) for b in st[8:15])
        ok = (st[7] >> 4) == (tot & 0xF) and st[15] == tot2 & 0xFF
        toggle = bool(st[7] >> 3 & 1)
        mode = D64_MODES.get(st[1] & 0xF)
        fan_raw = st[1] >> 4
        t_ = _bcd(st[6])
        return _result(ok, "command" if toggle else "state", None, mode,
                       float(t_) if t_ is not None else None, "C", D64_FANS.get(fan_raw), fan_raw,
                       "on" if st[7] & 1 else "off", st[7] & 1, st, "power toggle bit=%d" % toggle)


# ----------------------------------------------------------------------------- Panasonic


PANA_HDR = [0x02, 0x20, 0xE0, 0x04]


class PanasonicAc(Family):
    """8 + 19 bytes (02 20 E0 04 ...). Byte 13 power bit0 (CKP models: toggle), mode bits 4-6
    (auto 0, dry 2, cool 3, heat 4, fan 6); byte 14 temp bits 1-5 (C; fan mode 27); byte 16 swingV
    low nibble, fan high nibble (value - 3: 0..4 speeds, 7 auto); byte 17 swingH; byte 26 = 0xF4 +
    sum of bytes 0-25. Carrier 36.7 kHz."""
    name = "panasonic216"
    MODES = {0: "auto", 2: "dry", 3: "cool", 4: "heat", 6: "fan"}

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 2 and [len(x) for x in s] == [8, 19] and _starts(s[0], PANA_HDR) \
            and _starts(s[1], PANA_HDR)

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], PANA_HDR):
            return None
        if [len(x) for x in s] != [8, 19]:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0] + s[1]
        ok = st[26] == (0xF4 + sum(st[0:26])) & 0xFF
        power = bool(st[13] & 1)
        mode = self.MODES.get(st[13] >> 4 & 7)
        # byte 14 bit 0 is not named in ir_Panasonic.h; the captured 0.5-degree remotes (SmartIR
        # 1022, 1033, 1035) set it for x.5 temperatures, so it is read as +0.5 C.
        temp = float(st[14] >> 1 & 0x1F) + (0.5 if st[14] & 1 else 0.0)
        fan_raw = st[16] >> 4
        f = fan_raw - 3
        fan = "auto" if f == 7 else (str(f + 1) if 0 <= f <= 4 else None)
        ckp = st[17] == 0 and st[21] & 0x10 and st[23] & 1
        qu, pw = (st[21] >> 5 & 1, st[21] & 1) if ckp else (st[21] & 1, st[21] >> 5 & 1)
        if pw:
            fan = "turbo"
        elif qu:
            fan = "quiet"
        fan_raw = fan_raw | pw << 4 | qu << 5
        sw = st[16] & 0xF
        swing = {0xF: "auto", 1: "top", 2: "high", 3: "middle", 4: "low", 5: "bottom"}.get(sw)
        model = "ckp" if (st[17] == 0 and st[21] & 0x10 and st[23] & 1) else ""
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan, fan_raw, swing,
                       sw | (st[17] & 0xF) << 4, st,
                       ("CKP model: power bit toggles; " if model else "") + "swingH=%X" % (st[17] & 0xF))


# ----------------------------------------------------------------------------- Mitsubishi Electric

MITSU_HDR = [0x23, 0xCB, 0x26]


class Mitsubishi144(Family):
    """18 bytes (23 CB 26 01 00 ...), usually sent twice. Byte 5 power bit5; byte 6 mode bits 3-5
    (heat 1, dry 2, cool 3, auto 4, fan 7); byte 7 temp low nibble + 16, half degree bit4; byte 9:
    fan bits 0-2 (1..4 speeds, 5 = silent), vane bits 3-5, fan-auto bit7; byte 17 = sum 0-16."""
    name = "mitsubishi144"
    # 0 is not named in ir_Mitsubishi.h (auto = 4); the captured remote SmartIR 1142 sends 0 in all
    # 672 of its auto cells (as do the IRext binaries matched to it), so 0 is read as auto too.
    MODES = {0: "auto", 1: "heat", 2: "dry", 3: "cool", 4: "auto", 7: "fan"}

    def _frames(self, t, fid):
        return [bs for n, bs in _sections(t, fid) if n >= 136]

    def _is(self, t, fid):
        fr = self._frames(t, fid)
        return bool(fr) and all(len(x) == 18 and _starts(x, MITSU_HDR + [0x01, 0x00]) for x in fr)

    def _decode(self, t, fid):
        fr = self._frames(t, fid)
        if not fr or not _starts(fr[0], MITSU_HDR + [0x01]):
            return None
        bad = [len(x) for x in fr if len(x) != 18]
        if bad:
            return _result(False, note="structure %s" % [len(x) for x in fr])
        st = fr[0]
        same = all(x == st for x in fr[1:])
        ok = st[17] == _sum(st[0:17]) and same
        power = bool(st[5] >> 5 & 1)
        mode = self.MODES.get(st[6] >> 3 & 7)
        temp = (st[7] & 0xF) + 16 + (0.5 if st[7] >> 4 & 1 else 0.0)
        # getFan() reads only the 3 fan bits (0 = auto, 1-4, 5 = silent); bit 7 (FanAuto) is
        # reported in the note but not used, like the header's decoder.
        fan_raw = st[9] & 7
        fanauto = st[9] >> 7 & 1
        fan = {0: "auto", 5: "quiet"}.get(fan_raw, str(fan_raw) if 1 <= fan_raw <= 4 else None)
        vane = st[9] >> 3 & 7
        swing = {0: "auto", 7: "on", 1: "top", 2: "high", 3: "middle", 4: "low", 5: "bottom"}.get(vane)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan,
                       fan_raw, swing, vane | (st[8] >> 4) << 4, st,
                       ("copies differ; " if not same else "") + "widevane=%X fanauto-bit=%d isave10C=%d" % (
                           st[8] >> 4, fanauto, st[15] >> 5 & 1))


class Mitsubishi136(Family):
    """17 bytes (23 CB 26 21 00 ...). Bytes 11-16 = ~bytes 5-10. Byte 5 power bit6; byte 6 mode
    bits 0-2 (fan 0, cool 1, heat 2, auto 3, dry 5), temp bits 4-7 + 16 (getTemp); byte 7 fan bits
    1-2 (0 min/quiet .. 3 max), swingV bits 4-7 (0..3 positions, 0xC auto)."""
    name = "mitsubishi136"
    MODES = {0: "fan", 1: "cool", 2: "heat", 3: "auto", 5: "dry"}

    def _is(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        return len(s) == 1 and len(s[0]) == 17 and _starts(s[0], MITSU_HDR + [0x21, 0x00])

    def _decode(self, t, fid):
        s = [bs for n, bs in _sections(t, fid)]
        if not s or not _starts(s[0], MITSU_HDR + [0x21]):
            return None
        if len(s) != 1 or len(s[0]) != 17:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = all(st[11 + i] == (~st[5 + i]) & 0xFF for i in range(6))
        power = bool(st[5] >> 6 & 1)
        mode = self.MODES.get(st[6] & 7)
        temp = float((st[6] >> 4) + 16)
        fan_raw = st[7] >> 1 & 3
        fan = {0: "quiet", 1: "low", 2: "mid", 3: "high"}[fan_raw]
        sw = st[7] >> 4
        swing = {0: "bottom", 1: "low", 2: "high", 3: "top", 0xC: "auto"}.get(sw)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan, fan_raw, swing,
                       sw, st)


class Tcl112(Family):
    """14-byte 23 CB 26 01 00 family. TCL112 (ir_Tcl.h) and Mitsubishi112 (ir_Mitsubishi.h) share
    the header bytes, the power bit (byte 5 bit 2), cool 3 / heat 1 / dry 2 (byte 6) and the
    temperature (byte 7 low nibble = 31 - C). They differ in mode 7 (TCL: fan, auto = 8;
    Mitsubishi112: auto) and the fan codes (byte 8 bits 0-2: TCL 0 auto, 1 quiet, 2 low, 3 mid,
    5 high; Mitsubishi112 2 quiet, 3 low, 5 mid, 0 high). IRremoteESP8266 tells them apart only by
    timing (header 3000/1650 vs 3450/1696). Every table of the pack with this layout reads as TCL112
    field values, including the 4 captured tables with Mitsubishi112-like timing (SmartIR 1132,
    1860, 2400, 2520): their "fan" cells carry mode 7 and their auto/low/mid/high fan cells 0/2/3/5,
    which under Mitsubishi112 semantics would be auto-mode and high/quiet/low/mid. So TCL112 values
    are used throughout; the variant name records the timing ('tcl112' or 'tcl112@m112-timing').
    TCL extras: byte 5 bit 5 quiet, byte 6 bit 5 turbo, byte 8 bits 3-5 swingV (0 off, 7 on, 1-5
    positions), byte 12 bit 3 swingH (not judged, see _decode), bit 5 half degree. Checksum byte 13 = sum of bytes 0-12
    (+ 0xF for a 'special' message, byte 3 = 02). Frames made of a special message followed by a
    normal one (SmartIR TCL captures) are decoded from the normal message."""
    name = "tcl112"
    MODES = {1: "heat", 2: "dry", 3: "cool", 7: "fan", 8: "auto"}
    FANS = {0: "auto", 1: "quiet", 2: "low", 3: "mid", 5: "high"}

    def _msgs(self, t, fid):
        return [bs for n, bs in _sections(t, fid) if n >= 104]

    def _normal(self, msgs):
        for m in msgs:
            if len(m) == 14 and _starts(m, MITSU_HDR) and m[3] == 0x01:
                return m
        return None

    def _is(self, t, fid):
        ms = self._msgs(t, fid)
        return bool(ms) and all(len(m) == 14 and _starts(m, MITSU_HDR) and m[3] in (1, 2) and m[4] == 0
                                for m in ms) and self._normal(ms) is not None

    def variant(self, t):
        hm = _hdr_mark(t)
        return "tcl112@m112-timing" if hm >= 3300 and t.p.get("s0", 0) >= 360 else "tcl112"

    def _decode(self, t, fid):
        ms = self._msgs(t, fid)
        if not ms or not _starts(ms[0], MITSU_HDR):
            return None
        m = self._normal(ms)
        if m is None or any(len(x) != 14 for x in ms):
            return _result(False, note="structure %s" % [len(x) for x in ms])
        ok = True
        for x in ms:
            want = (sum(x[0:13]) + (0xF if x[3] == 0x02 else 0)) & 0xFF
            ok = ok and x[13] == want
        power = bool(m[5] >> 2 & 1)
        mode = self.MODES.get(m[6] & 0xF)
        temp = 31 - (m[7] & 0xF) + (0.5 if m[12] >> 5 & 1 else 0.0)
        f = m[8] & 7
        qu, tu = m[5] >> 5 & 1, m[6] >> 5 & 1
        fan = "turbo" if tu else ("quiet" if qu and f in (0, 1) else self.FANS.get(f))
        sv = m[8] >> 3 & 7
        sh = m[12] >> 3 & 1
        # byte 12 bit 3 (SwingH in ir_Tcl.h) is set by many captured remotes in cells of every
        # swing label and varies with the mode in some IRext binaries, so swing is judged on the
        # vertical swing field only; the bit is kept in the note.
        swing = {0: "off", 7: "on", 1: "top", 2: "high", 3: "middle", 4: "low", 5: "bottom"}.get(sv)
        note = "msgs=%d quiet=%d turbo=%d swingH-bit=%d" % (len(ms), qu, tu, sh)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan, f | tu << 3 | qu << 4,
                       swing, sv, m, note)


# ----------------------------------------------------------------------------- Mitsubishi Heavy

MHI_ZMS = [0xAD, 0x51, 0x3C, 0xE5, 0x1A]
MHI_ZJS = [0xAD, 0x51, 0x3C, 0xD9, 0x26]
MHI_MODES = {0: "auto", 1: "cool", 2: "dry", 3: "fan", 4: "heat"}


def _mhi_bytes(t, fid):
    """Mitsubishi Heavy sends 1 as a SHORT space (420 us) and 0 as a long one (1220 us)."""
    return [bs for n, bs in _sections(t, fid, invert=True)]


def _inv_pairs(st, start):
    return all(st[i] == (~st[i - 1]) & 0xFF for i in range(start + 1, len(st), 2))


class MitsubishiHeavy152(Family):
    """ZM-S, 19 bytes (sig AD 51 3C E5 1A), inverted byte pairs from byte 3. Byte 5 mode bits 0-2,
    power bit3; byte 7 temp low nibble + 17; byte 9 fan low nibble (0 auto, 1 low, 2 med, 3 high,
    4 max, 6 econo, 8 turbo); byte 11 swingV bits 5-7 (0 auto, 1-5 positions, 6 off); byte 13
    swingH low nibble."""
    name = "mhi152"
    FANS = {0: "auto", 1: "low", 2: "mid", 3: "high", 4: "4", 6: "quiet", 8: "turbo"}

    def _is(self, t, fid):
        s = _mhi_bytes(t, fid)
        return len(s) == 1 and len(s[0]) == 19 and _starts(s[0], MHI_ZMS)

    def _decode(self, t, fid):
        s = _mhi_bytes(t, fid)
        if not s or not _starts(s[0], MHI_ZMS[:3]):
            return None
        if len(s) != 1 or len(s[0]) != 19 or not _starts(s[0], MHI_ZMS):
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = _inv_pairs(st, 3)
        power = bool(st[5] >> 3 & 1)
        mode = MHI_MODES.get(st[5] & 7)
        temp = float((st[7] & 0xF) + 17)
        fan_raw = st[9] & 0xF
        sv = st[11] >> 5 & 7
        swing = {0: "auto", 6: "off", 1: "top", 2: "high", 3: "middle", 4: "low", 5: "bottom"}.get(sv)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", self.FANS.get(fan_raw),
                       fan_raw, swing, sv | (st[13] & 0xF) << 4, st, "swingH=%X" % (st[13] & 0xF))


class MitsubishiHeavy88(Family):
    """ZJ-S, 11 bytes (sig AD 51 3C D9 26), inverted byte pairs from byte 3. Byte 9 mode bits 0-2,
    power bit3, temp bits 4-7 + 17; byte 7 fan bits 5-7 (0 auto, 2 low, 3 med, 4 high, 6 turbo,
    7 econo); swingV = byte 5 bit1 | byte 7 bits 3-4 << 1 (0 off, 4 auto, positions)."""
    name = "mhi88"
    FANS = {0: "auto", 2: "low", 3: "mid", 4: "high", 6: "turbo", 7: "quiet"}

    def _is(self, t, fid):
        s = _mhi_bytes(t, fid)
        return len(s) == 1 and len(s[0]) == 11 and _starts(s[0], MHI_ZJS)

    def _decode(self, t, fid):
        s = _mhi_bytes(t, fid)
        if not s or not _starts(s[0], MHI_ZJS[:3]):
            return None
        if len(s) != 1 or len(s[0]) != 11 or not _starts(s[0], MHI_ZJS):
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = _inv_pairs(st, 3)
        power = bool(st[9] >> 3 & 1)
        mode = MHI_MODES.get(st[9] & 7)
        temp = float((st[9] >> 4) + 17)
        fan_raw = st[7] >> 5 & 7
        sv = (st[5] >> 1 & 1) | (st[7] >> 3 & 3) << 1
        swing = {0: "off", 4: "auto", 6: "top", 1: "high", 3: "middle", 5: "low", 7: "bottom"}.get(sv)
        return _result(ok, "state" if power else "off", power, mode, temp, "C", self.FANS.get(fan_raw),
                       fan_raw, swing, sv, st)


# ----------------------------------------------------------------------------- Fujitsu

FUJI_HDR = [0x14, 0x63, 0x00, 0x10, 0x10]


class Fujitsu(Family):
    """Fujitsu General (14 63 00 10 10 ...). Long codes: 16 bytes (byte 5 = FE; ARRAH2E, ARRY4,
    ARREB1E, ARREW4E) with byte 15 = -(sum of bytes 7-14); 15 bytes (byte 5 = FC; ARDB1, ARJW2)
    with byte 14 = 0x9B - sum of bytes 0-13. Byte 7 protocol (0x30; 0x31 = ARREW4E), byte 8 power
    bit0 ("turn on" flag), Fahrenheit bit1, temp bits 2-7 (C = v/4 + 16; ARREW4E: v/2 + 8, or
    v + 44 F); byte 9 mode bits 0-2 (auto 0, cool 1, dry 2, fan 3, heat 4); byte 10 fan bits 0-2
    (0 auto, 1 high, 2 med, 3 low, 4 quiet), swing bits 4-5 (0 off, 1 vert, 2 horiz, 3 both).
    Short codes: 7 bytes (byte 6 = ~byte 5) or 6 bytes; byte 5 = command (0x02 = turn off).
    A long code's power bit only says "switch on"; 0 means "stay as is", so power is reported as
    True or None, never False, for long codes."""
    name = "fujitsu"
    MODES = {0: "auto", 1: "cool", 2: "dry", 3: "fan", 4: "heat"}
    FANS = {0: "auto", 1: "high", 2: "mid", 3: "low", 4: "quiet"}
    SWINGS = {0: "off", 1: "vertical", 2: "horizontal", 3: "both"}

    def _secs(self, t, fid):
        return [bs for n, bs in _sections(t, fid)]

    def _is(self, t, fid):
        s = self._secs(t, fid)
        return len(s) == 1 and len(s[0]) in (15, 16) and _starts(s[0], FUJI_HDR)

    def _decode(self, t, fid):
        s = self._secs(t, fid)
        if not s or not _starts(s[0], FUJI_HDR[:2]):
            return None
        if len(s) != 1:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        n = len(st)
        if n in (6, 7):
            cmd = st[5]
            ok = (n == 6) or st[6] == (~st[5]) & 0xFF
            if cmd == 0x02:
                return _result(ok, "off", False, raw=st, note="short cmd 02 (turn off)")
            return _result(ok, "command", None, raw=st, note="short cmd %02X" % cmd)
        if n == 16 and st[5] == 0xFE:
            ok = st[15] == (-sum(st[7:15])) & 0xFF
        elif n == 15 and st[5] == 0xFC:
            ok = st[14] == (0x9B - sum(st[0:14])) & 0xFF
        else:
            return _result(False, note="length %d byte5 %02X" % (n, st[5]), raw=st)
        proto = st[7]
        fahr = bool(st[8] >> 1 & 1)
        v = st[8] >> 2
        if proto == 0x31:
            temp, unit = (float(v + 44), "F") if fahr else (v / 2.0 + 8, "C")
        else:
            temp, unit = v / 4.0 + 16, "C"
        mode = self.MODES.get(st[9] & 7)
        fan_raw = st[10] & 7
        sw = st[10] >> 4 & 3
        return _result(ok, "state", True if st[8] & 1 else None, mode, temp, unit,
                       self.FANS.get(fan_raw), fan_raw, self.SWINGS.get(sw), sw, st,
                       "len=%d proto=%02X power-on-flag=%d" % (n, proto, st[8] & 1))


# ----------------------------------------------------------------------------- Hitachi


class Hitachi224(Family):
    """28 bytes, sent MSB-first (raw 80 08 0C 02 FD 80 7F 88 48 ...; read LSB-first this is
    01 10 30 40 BF ...). With v = LSB-first bytes (= reverseBits of the raw bytes): mode = v[10]
    (auto 2, heat 3, cool 4, dry 5, fan 0x0C), temp = v[11] >> 1, fan = v[13] (1 auto, 2 low,
    3 med, 5 high), power = v[17] bit 7, swingV = v[14] bit 0, swingH = v[15] bit 0,
    checksum v[27] = 62 - sum(v[0..26])."""
    name = "hitachi224"
    MODES = {2: "auto", 3: "heat", 4: "cool", 5: "dry", 0xC: "fan"}
    FANS = {1: "auto", 2: "low", 3: "mid", 4: "4", 5: "high"}

    def _secs(self, t, fid):
        return [bs for n, bs in _sections(t, fid)]

    def _is(self, t, fid):
        s = [x for x in self._secs(t, fid) if len(x) == 28]
        return bool(s) and _starts(s[0], [0x01, 0x10, 0x30, 0x40, 0xBF])

    def _decode(self, t, fid):
        s = self._secs(t, fid)
        main = [x for x in s if len(x) >= 26 and _starts(x, [0x01, 0x10, 0x30])]
        if not main:
            return None
        v = main[0]
        if len(v) != 28:
            return _result(False, note="structure %s" % [len(x) for x in s])
        ok = v[27] == (62 - sum(v[0:27])) & 0xFF
        power = bool(v[17] >> 7 & 1)
        mode = self.MODES.get(v[10])
        temp = float(v[11] >> 1)
        fan_raw = v[13]
        return _result(ok, "state" if power else "off", power, mode, temp, "C", self.FANS.get(fan_raw),
                       fan_raw, "on" if v[14] & 1 else "off", (v[14] & 1) | (v[15] & 1) << 1, v,
                       "sections=%s" % [len(x) for x in s])


class HitachiAc1(Family):
    """13 bytes sent MSB-first (raw B2 AE 4D 9x ...). Raw byte 5: fan low nibble (1 auto, 2 high,
    4 med, 8 low), mode high nibble (dry 2, fan 4, cool 6, heat 9, auto 14); byte 6 bits 2-6 =
    reverseBits(C - 7, 5); byte 11: swing toggle bit0, sleep bits 1-3, power toggle bit4, power
    bit5, swingV bit6, swingH bit7; byte 12 = reverseBits(sum of reverseBits(nibble) over bytes 5-11)."""
    name = "hitachi_ac1"
    MODES = {2: "dry", 4: "fan", 6: "cool", 9: "heat", 14: "auto"}
    FANS = {1: "auto", 2: "high", 4: "mid", 8: "low"}

    def _secs(self, t, fid):
        return [bs for n, bs in _sections(t, fid, lsb=False)]

    def _is(self, t, fid):
        s = self._secs(t, fid)
        return len(s) == 1 and len(s[0]) == 13 and _starts(s[0], [0xB2, 0xAE, 0x4D])

    def _decode(self, t, fid):
        s = self._secs(t, fid)
        if not s or not _starts(s[0], [0xB2, 0xAE]):
            return None
        if len(s) != 1 or len(s[0]) != 13:
            return _result(False, note="structure %s" % [len(x) for x in s])
        r = s[0]
        tot = 0
        for b in r[5:12]:
            tot += _rev(b & 0xF, 4) + _rev(b >> 4, 4)
        ok = r[12] == _rev(tot & 0xFF, 8)
        power = bool(r[11] >> 5 & 1)
        mode = self.MODES.get(r[5] >> 4)
        temp = float(_rev(r[6] >> 2 & 0x1F, 5) + 7)
        fan_raw = r[5] & 0xF
        return _result(ok, "state" if power else "off", power, mode, temp, "C", self.FANS.get(fan_raw),
                       fan_raw, "on" if r[11] >> 6 & 1 else "off", r[11] >> 6 & 3, r,
                       "power toggle=%d swing toggle=%d" % (r[11] >> 4 & 1, r[11] & 1))


class HitachiInv(Family):
    """Hitachi 264 / 296 / 344 / 424 (33 / 37 / 43 / 53 bytes, LSB-first, 01 10 00 ...), every
    byte from byte 3 on followed by its inverse. 264/344/424: byte 11 button, byte 13 temp bits
    2-7, byte 25 mode low nibble (fan 1, cool 3, dry 5, heat 6) / fan high nibble (1 min, 2 low,
    3 med, 4 high, 5 auto, 6 max), byte 27 power bit4. 296: byte 13 temp bits 2-6 (1 in auto),
    byte 25 mode low nibble (cool 3, dry-cool 4, dehumidify 5, heat 6, auto 7), fan bits 4-6
    (1 silent, 2 low, 3 med, 4 high, 5 auto), byte 27 power bit4."""
    LENS = {33: "hitachi264", 37: "hitachi296", 43: "hitachi344", 53: "hitachi424"}
    MODES = {1: "fan", 3: "cool", 5: "dry", 6: "heat"}
    # 296: ir_Hitachi.h names no fan mode; the captured remote SmartIR 1082 sends 1 for its fan
    # cells, the fan code of the sibling 264/344/424 layouts, so 1 is read as fan.
    MODES296 = {1: "fan", 3: "cool", 4: "dry", 5: "dry", 6: "heat", 7: "auto"}
    FANS = {1: "quiet", 2: "low", 3: "mid", 4: "high", 5: "auto", 6: "turbo"}
    FANS296 = {1: "quiet", 2: "low", 3: "mid", 4: "high", 5: "auto"}

    def __init__(self, nbytes):
        self.n = nbytes
        self.name = self.LENS[nbytes]

    def _secs(self, t, fid):
        return [bs for n, bs in _sections(t, fid)]

    def _is(self, t, fid):
        s = [x for x in self._secs(t, fid) if len(x) >= 26]
        return len(s) == 1 and len(s[0]) == self.n and _starts(s[0], [0x01, 0x10, 0x00])

    def _decode(self, t, fid):
        s = [x for x in self._secs(t, fid) if len(x) >= 20]
        if not s or not _starts(s[0], [0x01, 0x10, 0x00]):
            return None
        if len(s) != 1 or len(s[0]) != self.n:
            return _result(False, note="structure %s" % [len(x) for x in s])
        st = s[0]
        ok = _inv_pairs(st, 3)
        power = bool(st[27] >> 4 & 1)
        if self.n == 37:
            # ir_Hitachi.h names bits 2-6 (5 bits); the captured remotes SmartIR 1081 / 1082 encode
            # 32 C as 0x80 (bit 7), so the field is read as 6 bits like the 264/344/424 layouts.
            temp = float(st[13] >> 2 & 0x3F)
            mode = self.MODES296.get(st[25] & 0xF)
            fan_raw = st[25] >> 4 & 7
            fan = self.FANS296.get(fan_raw)
            swing, swr = None, None
        else:
            temp = float(st[13] >> 2 & 0x3F)
            mode = self.MODES.get(st[25] & 0xF)
            fan_raw = st[25] >> 4
            fan = self.FANS.get(fan_raw)
            if self.n == 33 and fan_raw == 1:
                fan = "low"
            swr = (st[37] >> 5 & 1) if self.n >= 43 else None
            swing = None if swr is None else ("on" if swr else "off")
        note = "button=%02X" % st[11]
        if self.n == 37 and mode == "auto" and temp == 1:
            temp = None
            note += " auto-mode temp code 1"
        return _result(ok, "state" if power else "off", power, mode, temp, "C", fan, fan_raw, swing,
                       swr, st, note)


FAMILIES = [
    Daikin280(), Daikin216(), Daikin152(), Daikin160(), Daikin176(), Daikin312(), Daikin64(),
    Daikin128(), PanasonicAc(), Mitsubishi144(), Mitsubishi136(), Tcl112(), MitsubishiHeavy152(),
    MitsubishiHeavy88(), Fujitsu(), Hitachi224(), HitachiAc1(), HitachiInv(33), HitachiInv(37),
    HitachiInv(43), HitachiInv(53),
]


def match(t):
    """(family, variant) for the first family that claims table t, or (None, None)."""
    for f in FAMILIES:
        v = f.match(t)
        if v:
            return f, v
    return None, None
