"""Decoders for the controller encodings found in AC code sources. All return microsecond lists
(alternating mark/space, starting with a mark)."""
import base64
import binascii
import re

# Broadlink IR packets: SmartIR's own converter writes ticks = us * 269 / 8192, i.e. one tick is
# 8192/269 = 30.45 us (python-broadlink's "32.84" constant is 7.8 % off; verified on known headers:
# Gree 9000/4500, Panasonic 3456/1728, LG2 3200/9900, Samsung 690/17844).
BROADLINK_US_PER_TICK = 8192.0 / 269.0


class DecodeError(ValueError):
    pass


def _b64(s):
    # Source strings carry stray newlines, excess or missing '=' padding: normalise.
    s = re.sub(r"[^A-Za-z0-9+/]", "", s)
    if len(s) % 4 == 1:
        s = s[:-1]
    s += "=" * (-len(s) % 4)
    try:
        return base64.b64decode(s, validate=False)
    except (binascii.Error, ValueError) as e:
        raise DecodeError("base64: %s" % e)


def broadlink(s):
    """Broadlink base64 packet -> (timings_us, repeat_count). Byte 0 0x26 = IR (0xb2/0xd7 = RF),
    byte 1 = repeat count, bytes 2-3 = payload length LE, then one byte per duration in ticks or
    0x00 hi lo for values >= 256. The capture ends with the 0x0d05 timeout gap."""
    if not isinstance(s, str):
        raise DecodeError("not a string")
    b = _b64(s)
    if len(b) < 6:
        raise DecodeError("packet too short (%d bytes)" % len(b))
    if b[0] != 0x26:
        raise DecodeError("not an IR packet (type 0x%02x)" % b[0])
    n = b[2] | (b[3] << 8)
    payload = b[4:4 + n]
    if len(payload) < n:
        raise DecodeError("truncated packet (%d of %d bytes)" % (len(payload), n))
    out = []
    i = 0
    while i < len(payload):
        v = payload[i]
        i += 1
        if v == 0:
            if i + 2 > len(payload):
                break  # zero padding at the end
            v = (payload[i] << 8) | payload[i + 1]
            i += 2
            if v == 0:
                continue
        out.append(int(round(v * BROADLINK_US_PER_TICK)))
    return out, b[1]


def signed_raw(value):
    """ESPHome / LOOKin style raw: list or whitespace/comma separated signed ints (negative =
    space). Merges consecutive same-sign entries."""
    if isinstance(value, str):
        parts = value.replace(",", " ").split()
        try:
            nums = [int(float(p)) for p in parts]
        except ValueError as e:
            raise DecodeError("raw: %s" % e)
    elif isinstance(value, list):
        try:
            nums = [int(v) for v in value]
        except (TypeError, ValueError) as e:
            raise DecodeError("raw: %s" % e)
    else:
        raise DecodeError("raw: unsupported %s" % type(value).__name__)
    out = []
    last_sign = None
    for v in nums:
        if v == 0:
            continue
        sign = v > 0
        if not out:
            if not sign:
                continue  # leading space
            out.append(abs(v))
        elif sign == last_sign:
            out[-1] += abs(v)
        else:
            out.append(abs(v))
        last_sign = sign
    return out


def unsigned_raw(value):
    """Plain alternating durations (Flipper raw 'data:' lines)."""
    if isinstance(value, str):
        value = value.split()
    try:
        return [abs(int(float(v))) for v in value]
    except ValueError as e:
        raise DecodeError("raw: %s" % e)


def pronto(hexstr):
    """Learned Pronto (0000 ...) -> (carrier_hz, once_us, repeat_us)."""
    words = [int(w, 16) for w in hexstr.split()]
    if len(words) < 4 or words[0] != 0:
        raise DecodeError("unsupported pronto")
    unit = words[1] * 0.241246
    n1, n2 = words[2], words[3]
    if len(words) < 4 + 2 * (n1 + n2):
        raise DecodeError("pronto too short")
    seq = [int(round(w * unit)) for w in words[4:4 + 2 * (n1 + n2)]]
    return int(round(1e6 / unit)), seq[:2 * n1], seq[2 * n1:]
