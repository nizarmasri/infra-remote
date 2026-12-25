#!/usr/bin/env python3
"""What the IRext LG 28-bit binaries send for their swing keys (evidence for acpipe/augment.py).

Usage: python3 -I tools/pipeline/ac-gen/swingkeys.py   (after fetch.py; reads .cache/irext_data)

LG's 28-bit protocol keeps the louvre out of the state word (0x88, power, mode, temperature, fan,
checksum nibble), so the state tables the AC pipeline builds have no swing for it. IRext models the
swing of these remotes as keys: its "swing" key and its "fix" (wind direction) key send a word of
their own, whatever the state. This prints those words per binary, decoded with the port in
irext_ac.py; nothing is written. The AC pipeline's `augment` stage adds the swing key word to LG
code sets only where a captured remote in the library sends the same word; this is the second,
independent source for it.
"""
import collections
import glob
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import irext_ac as ia  # noqa: E402


def word(code):
    """The 28-bit word of an LG code (three bytes and the low nibble of the fourth), or None."""
    if code is None or len(code) != 4 or code[0] != 0x88:
        return None
    return (code[0] << 20) | (code[1] << 12) | (code[2] << 4) | (code[3] & 0xF)


def checksum_ok(w):
    return (sum((w >> k) & 0xF for k in (16, 12, 8, 4)) & 0xF) == (w & 0xF)


def main():
    dirs = glob.glob(os.path.join(HERE, ".cache", "irext_data", "bins", "*"))
    if not dirs:
        raise SystemExit("no IRext binaries: run fetch.py irext_data first")
    seen = collections.defaultdict(list)
    for path in sorted(glob.glob(os.path.join(dirs[0], "irda_new_ac_*.bin"))):
        ref = os.path.basename(path)[5:-4]
        try:
            with open(path, "rb") as f:
                p = ia.load(f.read())
            state = word(p.code_for(ia.POWER_ON, ia.MODE_COOL, 8, ia.WS_AUTO, 0, ia.FN_TEMP_UP))
        except Exception:  # not decodable: not an LG 28-bit binary we use
            continue
        if state is None or p.bits_per_byte(3) != 4 or not checksum_ok(state):
            continue
        keys = {}
        for name, fn in (("swing", ia.FN_WIND_SWING), ("fix", ia.FN_WIND_FIX)):
            if not p.has_function(fn):
                continue
            # a key word must not depend on the state: the same for every swing index and temperature
            words = {word(p.code_for(ia.POWER_ON, ia.MODE_COOL, t, ia.WS_AUTO, sw, fn)) for sw in (0, 1) for t in (2, 8)}
            if len(words) == 1 and None not in words and checksum_ok(next(iter(words))):
                keys[name] = next(iter(words))
        hdr = "LG2" if p.boot_code[0] < 6000 else "LG"
        seen[(hdr, tuple(sorted(keys.items())))].append(ref)
    for (hdr, keys), refs in sorted(seen.items(), key=lambda kv: -len(kv[1])):
        what = ", ".join("%s key 0x%07X" % (k, w) for k, w in keys) or "no state-independent swing key"
        print("%-3s %-52s %d: %s" % (hdr, what, len(refs), " ".join(refs)))


if __name__ == "__main__":
    main()
