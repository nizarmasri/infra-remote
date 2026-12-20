"""Python port of the IRext air-conditioner decoder (status binaries -> IR timings).

Ported from the IRext decoder (https://github.com/irext/core, decoder/src/ir_ac_*.c,
ir_decode.c, ir_utils.c at commit 471f968), Copyright (c) 2017 IRext, MIT License (see NOTICE).
The C code was read as documentation; it was not compiled or run. This module reproduces its
behaviour, including C integer widths (UINT8 wrap-around, UINT16 timings), the order in which the
state fields are applied, and the quirks that decide whether a frame is produced at all.

Binary layout: byte 0 = tag count (29); then 29 little-endian uint16 offsets (0xffff = tag
absent), relative to the end of the header; then the tag values, ASCII text (hex strings for code
data, comma separated decimals for timings).

Anything the C code would do with undefined behaviour (out-of-bounds writes, shifts by negative
amounts, buffer overruns while parsing) raises BinaryError here, so such binaries are excluded
instead of silently producing garbage.
"""

TAG_COUNT = 29
TAG_INDEX = (1, 2, 3, 4, 5, 6, 7,
             21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34,
             41, 42, 43, 44, 45, 46, 47, 48)

# t_ac_power
POWER_ON, POWER_OFF = 0, 1
# t_ac_mode (IRext order)
MODE_COOL, MODE_HEAT, MODE_AUTO, MODE_FAN, MODE_DRY = range(5)
MODE_MAX = 5
MODE_NAMES = ("cool", "heat", "auto", "fan", "dry")
# t_ac_wind_speed
WS_AUTO, WS_LOW, WS_MEDIUM, WS_HIGH = range(4)
WS_MAX = 4
TEMP_MAX = 15  # 16..30 C
# t_ac_function (1-based)
FN_POWER, FN_MODE, FN_TEMP_UP, FN_TEMP_DOWN, FN_WIND_SPEED, FN_WIND_SWING, FN_WIND_FIX = range(1, 8)
FN_MAX = 8
FN_NAMES = {1: "power", 2: "mode", 3: "temp_up", 4: "temp_down", 5: "wind_speed", 6: "swing", 7: "fix"}
# swing_type
SWING_ONLY, SWING_NORMAL, SWING_NOT_SPECIFIED = 0, 1, 2
TEMP_DYNAMIC, TEMP_STATIC = 0, 1
MAX_DELAYCODE_NUM = 16
MAX_BITNUM = 16
USER_DATA_SIZE = 2048

CHECKSUM_BYTE = 1
CHECKSUM_BYTE_INVERSE = 2
CHECKSUM_HALF_BYTE = 3
CHECKSUM_HALF_BYTE_INVERSE = 4
CHECKSUM_SPEC_HALF_BYTE = 5
CHECKSUM_SPEC_HALF_BYTE_INVERSE = 6
CHECKSUM_SPEC_HALF_BYTE_ONE_BYTE = 7
CHECKSUM_SPEC_HALF_BYTE_INVERSE_ONE_BYTE = 8


class BinaryError(ValueError):
    """The binary is malformed or would make the C decoder misbehave."""


def _u8(v):
    return v & 0xFF


def _u16(v):
    return v & 0xFFFF


def _i16(v):
    v &= 0xFFFF
    return v - 0x10000 if v & 0x8000 else v


def strtol(text):
    """C strtol(s, &end, 10) on a NUL-terminated buffer: leading blanks, sign, decimal digits."""
    s = text.split(b"\0", 1)[0] if isinstance(text, bytes) else text
    if isinstance(s, bytes):
        s = s.decode("latin1")
    i = 0
    n = len(s)
    while i < n and s[i] in " \t\n\r\f\v":
        i += 1
    neg = False
    if i < n and s[i] in "+-":
        neg = s[i] == "-"
        i += 1
    v = 0
    while i < n and "0" <= s[i] <= "9":
        v = v * 10 + ord(s[i]) - 48
        i += 1
    return -v if neg else v


def _char_to_hex(c):
    if 48 <= c <= 57:
        return c - 48
    if 97 <= c <= 102:
        return c - 97 + 10
    if 65 <= c <= 70:
        return c - 65 + 10
    return 0


def hex_bytes(data, count):
    """string_to_hex_common: `count` bytes from 2*count ASCII hex characters."""
    if 2 * count > len(data):
        raise BinaryError("hex string shorter than its declared length")
    return [((_char_to_hex(data[2 * i]) << 4) + _char_to_hex(data[2 * i + 1])) & 0xFF
            for i in range(count)]


class Comp:
    """t_tag_comp: one segment (list of bytes) of a state field."""
    __slots__ = ("seg", "corrupt")

    def __init__(self, seg=None):
        self.seg = seg or []
        self.corrupt = False

    @property
    def seg_len(self):
        return len(self.seg)


def _unusable(c):
    return c.seg_len == 0 or c.corrupt


def _parse_comp(hexd, off):
    """parse_comp_data_type_1/2 (identical): length byte, then that many bytes."""
    if off >= len(hexd):
        raise BinaryError("segment read past end of tag")
    n = hexd[off]
    off += 1
    if n == 0:
        return Comp(), off
    if off + n > len(hexd):
        # The C parser copies past the end of the tag (heap garbage): the value is unusable.
        c = Comp([0] * n)
        c.corrupt = True
        return c, off + n
    return Comp(hexd[off:off + n]), off + n


def _parse_common(value, count):
    """parse_common_ac_parameter: up to `count` segments, stops at the end of the data."""
    hex_len = len(value) >> 1
    hexd = hex_bytes(value, hex_len)
    comps = [Comp() for _ in range(count)]
    off = 0
    for i in range(count):
        comps[i], off = _parse_comp(hexd, off)
        if off >= hex_len:
            break
    return comps


class AcProtocol:
    """t_ac_protocol after ir_ac_lib_parse()."""

    def __init__(self, binary):
        self.notes = []
        self.tags = self._parse_header(binary)
        self._parse()

    # ---- binary_parse_offset / len / data
    @staticmethod
    def _parse_header(b):
        if len(b) < 1 + 2 * TAG_COUNT:
            raise BinaryError("binary shorter than its header")
        if b[0] != TAG_COUNT:
            raise BinaryError("tag count %d != 29" % b[0])
        head = 1 + 2 * TAG_COUNT
        offs = [b[1 + 2 * i] | (b[2 + 2 * i] << 8) for i in range(TAG_COUNT)]
        body_len = len(b) - head
        tags = {}
        valid = [(TAG_INDEX[i], offs[i]) for i in range(TAG_COUNT) if offs[i] != 0xFFFF]
        for k, (tag, off) in enumerate(valid):
            end = valid[k + 1][1] if k + 1 < len(valid) else body_len
            if end < off or off > body_len or end > body_len:
                raise BinaryError("tag %d offset out of range" % tag)
            tags[tag] = b[head + off: head + end]
        return tags

    def _parse(self):
        t = self.tags
        self.endian = 0
        self.last_bit = 0
        self.repeat_times = 1
        self.boot_code = []
        self.zero = (0, 0)
        self.one = (0, 0)
        self.dc = []          # list of (pos, [times])
        self.bit_num = []     # list of [pos, bits]
        self.frame_length = 0
        self.default_code = []
        self.power1 = None    # list of Comp, or None when the tag is absent
        self.temp1 = None
        self.temp1_type = None
        self.temp2 = None
        self.temp2_type = None
        self.mode1 = None
        self.mode2 = None
        self.speed1 = None
        self.speed2 = None
        self.swing1 = None
        self.swing2 = None
        self.checksum = []
        self.checksum_present = False
        self.function1 = None
        self.function2 = None
        self.solo_codes = None
        self.solo_mark = 0
        self.n_mode = [dict(enable=True, all_speed=False, all_temp=False, temp=[], speed=[])
                       for _ in range(MODE_MAX)]

        # TAG 46 first (decides whether tags 26/33 are read at all)
        v = t.get(46, b"")
        if len(v):
            if len(v) == 1:
                if v == b"0":
                    self.si_type, self.si_count = SWING_NOT_SPECIFIED, 0
                elif v == b"1":
                    self.si_type, self.si_count = SWING_ONLY, 1
                else:
                    raise BinaryError("bad swing info %r" % v)
            else:
                self.si_type = SWING_NORMAL
                self.si_count = (1 + v.count(b",")) & 0xFF
        else:
            self.si_type, self.si_count = SWING_NORMAL, 2

        for tag in TAG_INDEX:
            v = t.get(tag, b"")
            if not len(v):
                continue
            ln = len(v)
            present8 = ((ln & 0xFF) >> 1) != 0  # (UINT8) tags[i].len >> 1, used as a flag
            if self.si_type == SWING_NORMAL and tag in (26, 33):
                comps = _parse_common(v, self.si_count)
                if tag == 26:
                    self.swing1 = comps if present8 else None
                else:
                    self.swing2 = comps if present8 else None
            if tag == 22:
                n = hex_bytes(v, 1)[0]
                if n > ((ln - 2) >> 1):
                    raise BinaryError("default code longer than its tag")
                self.default_code = hex_bytes(v[2:], n)
            elif tag == 21:
                comps = _parse_common(v, 2)
                self.power1 = comps if present8 else None
            elif tag == 23:
                self.temp1, self.temp1_type = self._parse_temp(v, 1)
            elif tag == 24:
                comps = _parse_common(v, MODE_MAX)
                self.mode1 = comps if present8 else None
            elif tag == 25:
                comps = _parse_common(v, WS_MAX)
                self.speed1 = comps if present8 else None
            elif tag == 27:
                self._parse_checksum(v)
            elif tag == 31:
                comps = _parse_common(v, MODE_MAX)
                self.mode2 = comps if present8 else None
            elif tag == 32:
                comps = _parse_common(v, WS_MAX)
                self.speed2 = comps if present8 else None
            elif tag == 30:
                self.temp2, self.temp2_type = self._parse_temp(v, 2)
            elif tag == 28:
                hex_len = ln >> 1
                if hex_len > FN_MAX:
                    raise BinaryError("solo function code exceeded")
                h = hex_bytes(v, hex_len)
                count = h[0]
                codes = h[1:hex_len]
                if count > len(codes):
                    # the C code reads past the copied codes into zeroed struct memory
                    codes = codes + [0] * (count - len(codes))
                self.solo_codes = codes[:count]
            elif tag == 29:
                self.function1 = self._parse_function(v, 29, self.notes)
            elif tag == 34:
                self.function2 = self._parse_function(v, 34, self.notes)
            elif tag == 5:
                self.frame_length = _u16(strtol(v))
            elif tag == 2:
                self.zero = self._parse_level(v)
            elif tag == 3:
                self.one = self._parse_level(v)
            elif tag == 1:
                items = v.split(b",")
                if len(items) > 16:
                    raise BinaryError("boot code longer than 16 entries")
                if any(len(it) > 15 for it in items):
                    raise BinaryError("boot code item too long")
                self.boot_code = [_u16(strtol(it)) for it in items]
            elif tag == 47:
                if ln > 7:
                    raise BinaryError("repeat tag too long")
                self.repeat_times = _u16(strtol(v))
            elif tag == 48:
                self._parse_bit_num(v)
            elif tag == 6:
                if ln > 7:
                    raise BinaryError("endian tag too long")
                self.endian = _u8(strtol(v))
            elif 41 <= tag <= 45:
                self._parse_nmode(v, tag - 41)  # 41 cool, 42 heat, 43 auto, 44 fan, 45 dry
        # second pass: delay codes and last bit
        if len(t.get(4, b"")):
            self._parse_delay(t[4])
        if len(t.get(7, b"")):
            if len(t[7]) > 7:
                raise BinaryError("last bit tag too long")
            self.last_bit = _u8(strtol(t[7]))

        if self.solo_codes is not None:
            for i in range(FN_POWER, FN_MAX):
                if i in self.solo_codes:
                    self.solo_mark |= 1 << (i - 1)

    @staticmethod
    def _parse_level(v):
        if b"," not in v:
            raise BinaryError("level without comma")
        lo, hi = v.split(b",", 1)
        if len(lo) > 15 or len(hi) > 15:
            raise BinaryError("level item too long")
        return (_u16(strtol(lo)), _u16(strtol(hi)))

    @staticmethod
    def _parse_temp(v, kind):
        hex_len = len(v) >> 1
        h = hex_bytes(v, hex_len)
        comps = [Comp() for _ in range(TEMP_MAX)]
        present = (hex_len & 0xFF) != 0
        if h[0] == hex_len - 1:
            seg_len = h[0]
            for idx in range(TEMP_MAX):
                seg = [0] * seg_len
                if kind == 1:
                    i = 1
                    while i < seg_len:
                        if i + 1 >= len(h):
                            raise BinaryError("dynamic temperature read past end")
                        seg[i - 1] = h[i]
                        seg[i] = _u8(h[i + 1] * idx)
                        i += 2
                else:
                    i = 2
                    while i < seg_len:
                        if i + 1 >= len(h):
                            raise BinaryError("dynamic temperature read past end")
                        seg[i - 2] = h[i - 1]
                        seg[i - 1] = h[i]
                        seg[i] = _u8(h[i + 1] * idx)
                        i += 3
                comps[idx] = Comp(seg)
            return (comps if present else None), TEMP_DYNAMIC
        off = 0
        for idx in range(TEMP_MAX):
            comps[idx], off = _parse_comp(h, off)
            if off >= hex_len:
                break
        return (comps if present else None), TEMP_STATIC

    @staticmethod
    def _parse_function(v, self_tag, notes):
        hex_len = len(v) >> 1
        h = hex_bytes(v, hex_len)
        comps = [Comp() for _ in range(FN_MAX - 1)]
        off = 0
        for _ in range(FN_POWER, FN_MAX):
            if off + 1 >= len(h):
                raise BinaryError("function entry past end")
            seg_len = h[off]
            off += 1
            fid = _u8(h[off] - 1)
            valid = fid <= FN_MAX - 1
            off += 1
            if valid and fid == FN_MAX - 1:
                # Function id 8 indexes one entry past the 7-entry table. In the C struct layout
                # that write lands on the next field (function2 after function1; temp2 after
                # function2). After function1 it is harmless for frame generation (function2 is
                # only consulted when function1 is absent, and in has_function() for the
                # swing/fix keys, which are never used for state frames); after function2 it
                # would corrupt temp2, so refuse that case.
                if self_tag == 34:
                    raise BinaryError("function id 8 in tag 34 corrupts the temperature table")
                notes.append("tag 29 function id 8 ignored (out-of-bounds entry in C)")
                valid = False
            if seg_len == 0:
                if valid:
                    comps[fid] = Comp()
            else:
                if off + seg_len - 1 > len(h):
                    raise BinaryError("function segment past end")
                if valid:
                    comps[fid] = Comp(h[off:off + seg_len - 1])
                off += seg_len - 1
                # the C parser returns the id as INT8: id byte 0 -> 255 -> IR_DECODE_FAILED
                if fid == 0xFF:
                    raise BinaryError("function id 0 makes the C parser fail")
            if off >= hex_len:
                break
        present = (hex_len & 0xFF) != 0
        return comps if present else None

    def _parse_checksum(self, v):
        for part in v.split(b"|"):
            length = (len(part) >> 1) & 0xFF  # (UINT8)(i - preindex) >> 1
            if length == 0:
                raise BinaryError("empty checksum entry")
            h = hex_bytes(part, length)
            if length != h[0] + 1:
                raise BinaryError("checksum length mismatch")
            cs = {"len": h[0], "type": h[1] if length > 1 else 0}
            ty = cs["type"]
            if ty in (CHECKSUM_BYTE, CHECKSUM_BYTE_INVERSE, CHECKSUM_HALF_BYTE,
                      CHECKSUM_HALF_BYTE_INVERSE):
                if length < 5:
                    raise BinaryError("checksum too short")
                cs.update(start=h[2], end=h[3], pos=h[4], plus=h[5] if length > 5 else 0)
            elif ty in (CHECKSUM_SPEC_HALF_BYTE, CHECKSUM_SPEC_HALF_BYTE_INVERSE,
                        CHECKSUM_SPEC_HALF_BYTE_ONE_BYTE,
                        CHECKSUM_SPEC_HALF_BYTE_INVERSE_ONE_BYTE):
                if length < 4:
                    raise BinaryError("checksum too short")
                cs.update(pos=h[2], plus=h[3], spec=h[4:length])
            else:
                raise BinaryError("unknown checksum type %d" % ty)
            self.checksum.append(cs)
        # checksum.len = (UINT8)(tag.len - '|' count) >> 1: presence flag
        self.checksum_present = (((len(v) - v.count(b"|")) & 0xFF) >> 1) != 0

    def _parse_bit_num(self, v):
        for part in v.split(b"|"):
            if len(part) > 63:
                raise BinaryError("bit num item too long")
            a, d = part.split(b"&", 1) if b"&" in part else (b"", b"")
            if len(a) > 7:
                raise BinaryError("bit num position too long")
            self.bit_num.append([_i16(strtol(a)), _u16(strtol(d))])
        if len(self.bit_num) > MAX_BITNUM:
            raise BinaryError("too many bit num entries")
        for e in self.bit_num:
            if e[0] == -1:
                e[0] = _i16(len(self.default_code) - 1)

    def _parse_delay(self, v):
        for part in v.split(b"|"):
            if len(part) > 63:
                raise BinaryError("delay code item too long")
            a, d = part.split(b"&", 1) if b"&" in part else (b"", b"")
            if len(a) > 7:
                raise BinaryError("delay code position too long")
            items = d.split(b",")
            if len(items) > 8:
                raise BinaryError("delay code with more than 8 times")
            if len(self.dc) >= MAX_DELAYCODE_NUM:
                raise BinaryError("too many delay codes")
            self.dc.append((_i16(strtol(a)), [_u16(strtol(x)) for x in items]))

    def _parse_nmode(self, v, mode):
        nm = self.n_mode[mode]
        if v[:2] == b"NA":
            nm["enable"] = False
            return
        nm["enable"] = True
        for part in v.split(b"|"):
            if len(part) > 63:
                raise BinaryError("ban item too long")
            if len(part) == 1:
                if part in (b"S", b"s"):
                    nm["all_speed"] = True
                elif part in (b"T", b"t"):
                    nm["all_temp"] = True
                continue
            data = part.split(b"&", 1)[1] if b"&" in part else b""
            items = data.split(b",")
            if part[:1] == b"S":
                if len(items) > WS_MAX:
                    raise BinaryError("speed ban list overflows")
                nm["speed"] = [_u8(strtol(x)) for x in items]
            else:
                if len(items) > TEMP_MAX:
                    raise BinaryError("temperature ban list overflows")
                nm["temp"] = [_u8(strtol(x) - 16) for x in items]
                nm["temp_raw"] = [strtol(x) for x in items]

    # ---------------------------------------------------------------- helpers (ir_decode.c)
    def is_solo(self, fn):
        return ((self.solo_mark >> (fn - 1)) & 1) == 1

    def supported_modes(self):
        out = []
        for m in range(MODE_MAX):
            if (not self.n_mode[m]["enable"]
                    or (self.mode1 is not None and _unusable(self.mode1[m]))
                    or (self.mode2 is not None and _unusable(self.mode2[m]))):
                continue
            out.append(m)
        return out

    def supported_temps(self, mode):
        """Indexes 0..14 (16..30 C), or None if this mode bans every temperature."""
        nm = self.n_mode[mode]
        if nm["all_temp"]:
            return None
        out = []
        for i in range(TEMP_MAX):
            if (i in nm["temp"]
                    or (self.temp1 is not None and _unusable(self.temp1[i]))
                    or (self.temp2 is not None and _unusable(self.temp2[i]))):
                continue
            out.append(i)
        return out

    def supported_speeds(self, mode):
        """Indexes 0..3 (auto, low, medium, high), or None if this mode bans every speed."""
        nm = self.n_mode[mode]
        if nm["all_speed"]:
            return None
        out = []
        for i in range(WS_MAX):
            if (i in nm["speed"]
                    or (self.speed1 is not None and _unusable(self.speed1[i]))
                    or (self.speed2 is not None and _unusable(self.speed2[i]))):
                continue
            out.append(i)
        return out

    def swing_positions(self):
        """Swing indexes usable as state (0 = swinging, 1.. = fixed), [] if swing is not a state."""
        if self.si_type != SWING_NORMAL:
            return []
        comps = self.swing1 if self.swing1 is not None else self.swing2
        if comps is None:
            return []
        return [i for i in range(len(comps)) if not _unusable(comps[i])]

    def has_function(self, fn):
        if fn < FN_POWER or fn > FN_WIND_FIX:
            return False
        if self.function1 is not None and self.function1[fn - 1].seg_len != 0:
            return True
        if self.function2 is not None and self.function2[fn - 1].seg_len != 0:
            return True
        return False

    # ---------------------------------------------------------------- apply (ir_ac_apply.c)
    @staticmethod
    def _type1(code, comp, i, is_temp):
        if comp.seg_len & 1:
            return False  # odd segment: every write is refused (return value ignored in C)
        pos = comp.seg[i]
        val = comp.seg[i + 1]
        if pos >= len(code):
            raise BinaryError("type-1 write past the end of the code")
        code[pos] = _u8(code[pos] + val) if is_temp else val
        return True

    @staticmethod
    def _type2(code, comp, i, is_temp):
        if comp.seg_len % 3:
            return False
        start_bit = comp.seg[i]
        end_bit = comp.seg[i + 1]
        hi = start_bit >> 3
        lo = _u8(end_bit - 1) >> 3
        raw = comp.seg[i + 2]
        if hi == lo:
            if lo >= len(code):
                raise BinaryError("type-2 write past the end of the code")
            s = _u8(start_bit - (hi << 3))
            e = _u8(end_bit - (lo << 3))
            rng = _u8(end_bit - start_bit)
            if s > 8 or e > 8 or 8 - s - rng < 0:
                raise BinaryError("type-2 shift out of range")
            mask = _u8((0xFF << (8 - s)) | (0xFF >> e))
            origin = code[lo]
            if is_temp:
                move = _u8(8 - e)
                value = (origin & mask) | (((((origin & ~mask) >> move) + raw) << move) & ~mask)
            else:
                value = (origin & mask) | ((raw << (8 - s - rng)) & ~mask)
            code[lo] = _u8(value)
            return True
        if hi > lo:
            return False
        if lo >= len(code):
            raise BinaryError("type-2 write past the end of the code")
        rng = _u8(end_bit - start_bit)
        if rng > 8:
            raise BinaryError("type-2 field wider than 8 bits")
        ohi = code[hi]
        olo = code[lo]
        s = _u8(start_bit - (hi << 3))
        e = _u8(end_bit - (lo << 3))
        mask_hi = _u8(0xFF << (8 - s))
        mask_lo = _u8(0xFF >> e)
        value = _u8(((ohi & ~mask_hi) << e) | ((olo & ~mask_lo) >> (8 - e)))
        if is_temp:
            raw = _u8(raw + value)
        code[hi] = _u8((ohi & mask_hi) | (((0xFF >> (8 - rng)) & raw) >> e))
        code[lo] = _u8((olo & mask_lo) | (((0xFF >> (8 - rng)) & raw) << (8 - e)))
        return True

    def _apply_list(self, code, comp, step, is_temp=False):
        if comp.corrupt:
            raise BinaryError("applying a segment that the C parser filled with garbage")
        fn = self._type1 if step == 2 else self._type2
        i = 0
        while i < comp.seg_len:
            fn(code, comp, i, is_temp)
            i += step

    def _apply_power(self, code, power):
        if self.power1 is None:
            return True
        c = self.power1[power]
        if c.seg_len == 0:
            return True
        self._apply_list(code, c, 2)
        return True

    def _apply_field(self, code, t1, t2, idx, is_temp1=False, is_temp2=False):
        if t1 is not None:
            c = t1[idx]
            if c.seg_len == 0:
                return False
            self._apply_list(code, c, 2, is_temp1)
            return True
        if t2 is None:
            return True
        c = t2[idx]
        if c.seg_len == 0:
            return False
        self._apply_list(code, c, 3, is_temp2)
        return True

    def _apply_mode(self, code, mode):
        return self._apply_field(code, self.mode1, self.mode2, mode)

    def _apply_speed(self, code, ws):
        return self._apply_field(code, self.speed1, self.speed2, ws)

    def _apply_temp(self, code, t):
        return self._apply_field(code, self.temp1, self.temp2, t,
                                 self.temp1_type == TEMP_DYNAMIC, self.temp2_type == TEMP_DYNAMIC)

    def _apply_swing(self, code, sw):
        comps, step = self.swing1, 2
        if comps is None:
            comps, step = self.swing2, 3
            if comps is None:
                return True
        if sw >= len(comps):
            return False
        c = comps[sw]
        if c.seg_len == 0:
            return False
        self._apply_list(code, c, step)
        return True

    def _apply_function(self, code, fn):
        if self.function1 is not None:
            c = self.function1[fn - 1]
            if c.seg_len:
                self._apply_list(code, c, 2)
            return
        if self.function2 is not None:
            c = self.function2[fn - 1]
            if c.seg_len:
                self._apply_list(code, c, 3)

    def _apply_checksum(self, code):
        if not self.checksum or not self.checksum_present:
            return
        n = len(code)
        for cs in self.checksum:
            ty = cs["type"]
            inv = ty in (CHECKSUM_BYTE_INVERSE, CHECKSUM_HALF_BYTE_INVERSE,
                         CHECKSUM_SPEC_HALF_BYTE_INVERSE, CHECKSUM_SPEC_HALF_BYTE_INVERSE_ONE_BYTE)
            if ty in (CHECKSUM_BYTE, CHECKSUM_BYTE_INVERSE, CHECKSUM_HALF_BYTE,
                      CHECKSUM_HALF_BYTE_INVERSE):
                if cs["len"] < 3:
                    continue
                if cs["end"] > n or cs["pos"] >= n:
                    raise BinaryError("checksum range past the end of the code")
                s = 0
                for i in range(cs["start"], cs["end"]):
                    if ty in (CHECKSUM_BYTE, CHECKSUM_BYTE_INVERSE):
                        s += code[i]
                    else:
                        s += (code[i] >> 4) + (code[i] & 0x0F)
                s = _u8(s + cs["plus"])
                if inv:
                    s = _u8(~s)
                code[cs["pos"]] = s
            else:
                if cs["len"] < 4:
                    continue
                s = 0
                for p in cs["spec"][:cs["len"] - 3]:
                    bp = p >> 1
                    if bp >= n:
                        raise BinaryError("checksum nibble past the end of the code")
                    s += (code[bp] >> 4) if (p & 1) == 0 else (code[bp] & 0x0F)
                s = _u8(s + cs["plus"])
                if inv:
                    s = _u8(~s)
                ap = cs["pos"] >> 1
                if ap >= n:
                    raise BinaryError("checksum position past the end of the code")
                if ty in (CHECKSUM_SPEC_HALF_BYTE, CHECKSUM_SPEC_HALF_BYTE_INVERSE):
                    if (cs["pos"] & 1) == 0:
                        code[ap] = _u8((code[ap] & 0x0F) | (s << 4))
                    else:
                        code[ap] = _u8((code[ap] & 0xF0) | (s & 0x0F))
                else:
                    code[ap] = s

    # ---------------------------------------------------------------- control (ir_decode.c)
    def code_for(self, power, mode, temp, speed, swing, fn):
        """The code bytes for a state and key, or None where ir_decode() returns 0.

        power: POWER_ON/POWER_OFF; mode 0..4 (IRext order); temp 0..14; speed 0..3;
        swing: internal swing index (0 = swinging); fn: FN_* key function.
        Mirrors ir_ac_control() with the swing index supplied directly instead of being derived
        from the decoder's key-press state machine (which only ever selects one of these indexes).
        """
        if not self.default_code:
            return None
        code = list(self.default_code)
        if power == POWER_OFF:
            self._apply_power(code, POWER_OFF)
        else:
            if not self.n_mode[mode]["enable"]:
                return None
            if self.is_solo(fn):
                # solo key: only that field is applied (return value ignored by the C code)
                if fn == FN_POWER:
                    self._apply_power(code, power)
                elif fn == FN_MODE:
                    self._apply_mode(code, mode)
                elif fn in (FN_TEMP_UP, FN_TEMP_DOWN):
                    self._wrap_temp(code, mode, temp, fn)
                elif fn == FN_WIND_SPEED:
                    self._wrap_speed(code, mode, speed, fn)
                else:
                    self._wrap_swing(code, swing, fn)
            else:
                if not self.is_solo(FN_POWER):
                    self._apply_power(code, power)
                if not self.is_solo(FN_MODE):
                    if not self._apply_mode(code, mode):
                        return None
                if not self.is_solo(FN_WIND_SPEED):
                    if not self._wrap_speed(code, mode, speed, fn):
                        return None
                if not self.is_solo(FN_WIND_SWING) and not self.is_solo(FN_WIND_FIX):
                    if not self._wrap_swing(code, swing, fn):
                        return None
                if not self.is_solo(FN_TEMP_UP) and not self.is_solo(FN_TEMP_DOWN):
                    if not self._wrap_temp(code, mode, temp, fn):
                        return None
        self._apply_function(code, fn)
        self._apply_checksum(code)
        return code

    def _wrap_speed(self, code, mode, speed, fn):
        nm = self.n_mode[mode]
        if not nm["all_speed"]:
            if speed not in nm["speed"]:
                if not self._apply_speed(code, speed) and fn == FN_WIND_SPEED:
                    return False
            elif fn == FN_WIND_SPEED:
                return False
        elif fn == FN_WIND_SPEED:
            return False
        return True

    def _wrap_temp(self, code, mode, temp, fn):
        nm = self.n_mode[mode]
        if not nm["all_temp"]:
            if temp not in nm["temp"]:
                if not self._apply_temp(code, temp) and fn in (FN_TEMP_UP, FN_TEMP_DOWN):
                    return False
            elif fn in (FN_TEMP_UP, FN_TEMP_DOWN):
                return False
        elif fn in (FN_TEMP_UP, FN_TEMP_DOWN):
            return False
        return True

    def _wrap_swing(self, code, swing, fn):
        if not self._apply_swing(code, swing):
            if fn == FN_WIND_SWING and not self.has_function(FN_WIND_SWING):
                return False
            if fn == FN_WIND_FIX and not self.has_function(FN_WIND_FIX):
                return False
        return True

    # ---------------------------------------------------------------- frame (ir_ac_build_frame.c)
    def bits_per_byte(self, index):
        if not self.bit_num:
            return 8
        for pos, bits in self.bit_num[:MAX_BITNUM]:
            if pos == index:
                return bits
            if pos > index:
                return 8
        return 8

    def timings(self, code):
        """create_ir_frame(): (flat list whose index parity is on/off, length of one copy)."""
        t = list(self.boot_code)
        n = len(code)
        z_lo, z_hi = self.zero
        o_lo, o_hi = self.one
        tail = None
        for pos, times in self.dc:
            if pos == -1:
                tail = times  # the last -1 entry wins
        for i in range(n):
            bn = self.bits_per_byte(i)
            if bn > 8:
                raise BinaryError("more than 8 bits per byte")
            for j in range(bn):
                mask = _u8((1 << (bn - 1)) >> j) if self.endian == 0 else _u8(1 << j)
                if code[i] & mask:
                    t += (o_lo, o_hi)
                else:
                    t += (z_lo, z_hi)
            for pos, times in self.dc:
                if pos == i:
                    t += times
            if self.last_bit == 0 and i == n - 1:
                t.append(o_lo)
            if tail is not None and i == n - 1:
                t += tail
        frame_len = len(t)
        for _ in range(self.repeat_times - 1):
            t += t[:frame_len]
        if len(t) > USER_DATA_SIZE:
            raise BinaryError("frame longer than the decoder buffer")
        return t, frame_len


def load(binary):
    return AcProtocol(binary)
