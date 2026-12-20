"""Print a table's frames as bits / bytes for manual inspection.

python3 -I inspect_table.py <hash> [lsb|msb] [mode-filter] [max]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bits  # noqa: E402
import common  # noqa: E402
import load  # noqa: E402


def main():
    h = sys.argv[1]
    lsb = (sys.argv[2] if len(sys.argv) > 2 else "lsb") == "lsb"
    mf = sys.argv[3] if len(sys.argv) > 3 else ""
    mx = int(sys.argv[4]) if len(sys.argv) > 4 else 60
    _, rows = load.codesets()
    prov, _ = load.provenance()
    row = next(r for r in rows if r["hash"] == h)
    t = common.Table(row)
    print(h, load.short_src(prov[h]), prov[h]["evidence"], "refs", row["refs"][:4])
    print("params", {k: (round(v) if isinstance(v, float) else v) for k, v in t.p.items()})
    print("sig", t.sig, "rawlen", t.rawlen, "modes", row["modes"], "fans", row["fans"], "swings", row["swings"],
          "axes", row["axes"], "F" if row["fahrenheit"] else "C", row["min"], row["max"], row["step"])

    def fmt(fid):
        secs = t.sections(fid)
        return " | ".join(bits.hexs(bits.to_bytes(b, lsb)) + ("+" + b[len(b) - len(b) % 8:] if len(b) % 8 else "")
                          for _, b in secs) + ("  [g%d sig%s raw%d]" % (t.dec[fid]["glitch"], "" if t.dec[fid]["sig"] == t.sig else "!", t.dec[fid]["raw"]))
    print("off      ", fmt(t.off))
    if t.power_on >= 0:
        print("power_on ", fmt(t.power_on))
    n = 0
    for s in t.states:
        if mf and not t.label(s).startswith(mf):
            continue
        print("%-22s" % t.label(s), fmt(s[4]))
        n += 1
        if n >= mx:
            break


if __name__ == "__main__":
    main()
