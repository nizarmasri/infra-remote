"""Published integrity rules of well-documented AC protocols (checksums, inverted byte pairs).

Used by speccheck.py (report) and gen_irext.py (exclusion of frames that break their protocol's
public rule). The rules come from public protocol descriptions (e.g. the IRremoteESP8266
documentation); they are independent of the checksum descriptions stored in the IRext binaries.
"""


def sum_last(c):
    """Last byte = sum of all previous bytes (Haier YRW02 / HSU, Mitsubishi Electric 144 and
    112, TCL112, Electra/AUX, Samsung-style 8-bit sums)."""
    return (sum(c[:-1]) & 0xFF) == c[-1]


def xor_last(c):
    """Last byte = XOR of all previous bytes (Toshiba)."""
    x = 0
    for b in c[:-1]:
        x ^= b
    return x == c[-1]


def lg_nibble(c):
    """LG 28-bit: the last nibble = sum of the six data nibbles & 0xF (frames stored as 3 data
    bytes + one byte holding the checksum nibble)."""
    if len(c) != 4:
        return False
    s = sum((b >> 4) + (b & 0xF) for b in c[:3]) & 0xF
    return s == (c[3] & 0xF) or s == (c[3] >> 4)


def daikin_sections(c):
    """Daikin: every section starts with 11 DA 27 and ends with the 8-bit sum of its bytes."""
    starts = [i for i in range(len(c) - 2) if c[i:i + 3] == [0x11, 0xDA, 0x27]]
    if not starts or starts[0] != 0:
        return False
    bounds = starts + [len(c)]
    for a, b in zip(bounds, bounds[1:]):
        if (sum(c[a:b - 1]) & 0xFF) != c[b - 1]:
            return False
    return True


def panasonic(c):
    """Panasonic AC (27 bytes: 8-byte fixed section + 19-byte state section): the last byte is
    the 8-bit sum of the state section plus 0xF4... or of bytes 8..25; both forms are tested."""
    if len(c) != 27 or c[:4] != [0x02, 0x20, 0xE0, 0x04]:
        return False
    return (sum(c[8:26]) & 0xFF) == c[26] or ((sum(c[0:26]) + 0xF4) & 0xFF) == c[26]


def gree(c):
    """Gree / Kelvinator (8 bytes): checksum nibble (upper nibble of byte 7) = (10 + low nibbles
    of bytes 0..3 + high nibbles of bytes 4..6) & 0xF."""
    if len(c) != 8:
        return False
    s = 10 + sum(b & 0xF for b in c[0:4]) + sum(b >> 4 for b in c[4:7])
    return (s & 0xF) == (c[7] >> 4)


def inverted_pairs(c):
    """Coolix/Midea (4D B2 ...): bytes come in (value, ~value) pairs."""
    if len(c) % 2 or len(c) < 4:
        return False
    return all(c[i] ^ c[i + 1] == 0xFF for i in range(0, len(c), 2))


RULES = {"sum_last": sum_last, "xor_last": xor_last, "lg_nibble": lg_nibble,
         "daikin_sections": daikin_sections, "panasonic": panasonic, "gree": gree,
         "inverted_pairs": inverted_pairs}


def family_name(d):
    h = d[:3]
    if h[:2] in ([0x4D, 0xB2], [0xB2, 0x4D]):
        return "Coolix/Midea (4D B2)"
    if h == [0x11, 0xDA, 0x27]:
        return "Daikin (11 DA 27)"
    if d[:4] == [0x02, 0x20, 0xE0, 0x04]:
        return "Panasonic AC (02 20 E0 04)"
    if h == [0x23, 0xCB, 0x26]:
        return "Mitsubishi Electric / TCL112 (23 CB 26), %dB" % len(d)
    if h[:1] == [0xA6]:
        return "Haier YRW02 (A6), %dB" % len(d)
    if h[:1] == [0xA5]:
        return "Haier HSU (A5), %dB" % len(d)
    if h[:2] == [0xF2, 0x0D]:
        return "Toshiba (F2 0D), %dB" % len(d)
    if h[:1] == [0x88] and len(d) == 4:
        return "LG (88)"
    if h[:2] == [0x52, 0xAE]:
        return "Mitsubishi Heavy (52 AE), %dB" % len(d)
    if h[:1] == [0xC3]:
        return "Electra/AUX (C3), %dB" % len(d)
    if h[:2] == [0x83, 0x06]:
        return "Kelon/Hisense (83 06), %dB" % len(d)
    if len(d) == 8:
        return "other 8-byte (Gree-like?)"
    return None



# family -> rule that every frame of that family must satisfy (only where the rule is certain)
ESTABLISHED = {
    "Coolix/Midea (4D B2)": "inverted_pairs",
    "Daikin (11 DA 27)": "daikin_sections",
    "Panasonic AC (02 20 E0 04)": "panasonic",
    "Mitsubishi Electric / TCL112 (23 CB 26), 14B": "sum_last",
    "Mitsubishi Electric / TCL112 (23 CB 26), 18B": "sum_last",
    "Haier YRW02 (A6), 14B": "sum_last",
    "Haier YRW02 (A6), 11B": "sum_last",
    "Haier HSU (A5), 9B": "sum_last",
    "Electra/AUX (C3), 13B": "sum_last",
    "LG (88)": "lg_nibble",
}


def established_rule(default):
    name = family_name(default)
    r = ESTABLISHED.get(name)
    return name, (RULES[r] if r else None), r
