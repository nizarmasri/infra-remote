"""Per-table decoding context shared by the generic checks and the family decoders."""
from collections import Counter

import bits


class Table:
    """One stateful code set from the export, decoded with the generic threshold decoder.

    Attributes
      row      the export row (hash, refs, modes, fans, swings, axes, states, frames, off, ...)
      p        table params (bits.table_params)
      dec      per frame id: dict(secs=[(lead, bits)], glitch=int, sig=tuple, raw=len(pattern),
               tokens=[...])
      sig      majority signature over the state frames
      rawlen   majority raw entry count over the state frames
      states   [(mode, fan, swing, temp, fid)]
      good     states whose frame has the majority signature
    """

    def __init__(self, row):
        self.row = row
        self.hash = row["hash"]
        self.p = bits.table_params(row["frames"])
        self.dec = {}
        for fid, f in enumerate(row["frames"]):
            if self.p["kind"] == "unknown":
                self.dec[fid] = {"secs": None, "glitch": 0, "sig": None, "raw": len(f), "tokens": None}
                continue
            secs, g, tok = bits.decode(f, self.p)
            self.dec[fid] = {"secs": secs, "glitch": g, "sig": bits.signature(secs), "raw": len(f),
                             "tokens": tok}
        self.states = [tuple(s) for s in row["states"]]
        sc = Counter(self.dec[s[4]]["sig"] for s in self.states)
        self.sig = sc.most_common(1)[0][0] if sc else None
        rc = Counter(self.dec[s[4]]["raw"] for s in self.states)
        self.rawlen = rc.most_common(1)[0][0] if rc else None
        self.good = [s for s in self.states if self.dec[s[4]]["sig"] == self.sig and self.sig is not None]
        self.off = row["off"]
        self.power_on = row["powerOn"]

    def sections(self, fid):
        """[(lead, bits)] of non-empty sections of a frame."""
        secs = self.dec[fid]["secs"] or []
        return [(ld, b) for ld, b in secs if b]

    def section_bytes(self, fid, lsb=True):
        """Per non-empty section: list of bytes (trailing partial byte dropped)."""
        return [bits.to_bytes(b, lsb) for ld, b in self.sections(fid)]

    def flat(self, fid):
        return "".join(b for ld, b in self.sections(fid))

    def label(self, s):
        """Pipeline cell notation mode/fan/swing/temp ('-' for don't care)."""
        m, f, w, t, _ = s
        tt = "-" if t is None else (str(int(t)) if float(t).is_integer() else str(t))
        return "%s/%s/%s/%s" % (m, f or "-", w or "-", tt)


def tables(rows):
    for r in rows:
        yield Table(r)
