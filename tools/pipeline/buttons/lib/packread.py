"""Independent reader for buttons.pack, used to verify a pack before it is installed and by `check`."""
from __future__ import annotations

import struct
import zlib

from . import keys


class PackError(Exception):
    pass


class Reader:
    def __init__(self, data: bytes):
        self.d = data
        if len(data) < 24 or data[:8] != b"INFRABTN":
            raise PackError("bad magic")
        ver, hsize, fsize, crc, nsec = struct.unpack_from("<HHIII", data, 8)
        if ver != 2 or hsize != 24 or fsize != len(data):
            raise PackError(f"bad header version={ver} size={fsize}/{len(data)}")
        if zlib.crc32(data[24:]) & 0xFFFFFFFF != crc:
            raise PackError("crc mismatch")
        self.sec = {}
        for i in range(nsec):
            tag, off, ln = struct.unpack_from("<4sII", data, 24 + 12 * i)
            if off + ln > len(data):
                raise PackError(f"section {tag} out of bounds")
            self.sec[tag.decode()] = (off, ln)
        off, ln = self.sec["STRS"]
        n = struct.unpack_from("<I", data, off)[0]
        offs = struct.unpack_from(f"<{n + 1}I", data, off + 4)
        base = off + 4 + 4 * (n + 1)
        self.strings = [data[base + offs[i]:base + offs[i + 1]].decode("utf-8") for i in range(n)]
        self.keys = self._idx_table("KEYS")
        self.protos = self._idx_table("PROT")
        self.pnames = self._idx_table("PNAM")

    def _idx_table(self, tag):
        off, _ = self.sec[tag]
        n = struct.unpack_from("<I", self.d, off)[0]
        return [self.strings[i] for i in struct.unpack_from(f"<{n}I", self.d, off + 4)]

    def varint(self, pos, end):
        v = shift = 0
        while True:
            if pos >= end or shift > 63:
                raise PackError("varint out of bounds")
            b = self.d[pos]
            pos += 1
            v |= (b & 0x7F) << shift
            if not b & 0x80:
                return v, pos
            shift += 7

    def categories(self):
        off, _ = self.sec["CATS"]
        n = struct.unpack_from("<I", self.d, off)[0]
        out = []
        for i in range(n):
            vals = struct.unpack_from("<7I", self.d, off + 4 + 28 * i)
            out.append({"id": self.strings[vals[0]], "first_brand": vals[1], "brands": vals[2],
                        "first_set": vals[3], "sets": vals[4], "ref_first": vals[5], "refs": vals[6]})
        return out

    def brand(self, i):
        off, _ = self.sec["BRND"]
        a, b, pop, first, cnt = struct.unpack_from("<IIiII", self.d, off + 20 * i)
        return {"id": self.strings[a], "name": self.strings[b], "popularity": pop, "first": first, "count": cnt}

    def codeset(self, i):
        off, _ = self.sec["CSET"]
        t, moff, boff, blen, nkeys, flags, brand, rhi, rlo = struct.unpack_from("<IIIIHHIII", self.d, off + 32 * i)
        mo, ml = self.sec["MODL"]
        n, p = self.varint(mo + moff, mo + ml)
        models = []
        for _ in range(n):
            s, p = self.varint(p, mo + ml)
            models.append(self.strings[s])
        return {"title": self.strings[t], "models": models, "body": (boff, blen), "keys": nkeys,
                "brand": brand, "ref": f"{(rhi << 32) | rlo:012x}"}

    def buttons(self, body):
        bo, bl = self.sec["BODY"]
        pos, end = bo + body[0], bo + body[0] + body[1]
        if end > bo + bl:
            raise PackError("body out of bounds")
        nb, pos = self.varint(pos, end)
        bases = []
        for _ in range(nb):
            pi, pos = self.varint(pos, end)
            np_, pos = self.varint(pos, end)
            params = {}
            for _ in range(np_):
                ni, pos = self.varint(pos, end)
                v, pos = self.varint(pos, end)
                params[self.pnames[ni]] = v
            bases.append((self.protos[pi], params))
        ns, pos = self.varint(pos, end)
        symbols = []
        for _ in range(ns):
            v, pos = self.varint(pos, end)
            symbols.append(v)
        n, pos = self.varint(pos, end)
        out = []
        for _ in range(n):
            kref, pos = self.varint(pos, end)
            k = self.keys[(kref >> 1) - 1] if kref >> 1 else ""
            if kref & 1:
                li, pos = self.varint(pos, end)
                label = self.strings[li]
            else:
                label = keys.KEY_LABELS[k]
            cref, pos = self.varint(pos, end)
            if cref < nb:
                f, pos = self.varint(pos, end)
                proto, params = bases[cref]
                params = dict(params)
                if f:
                    params["F"] = f - 1
                cmd = ["P", proto, dict(sorted(params.items()))]
            elif cref == nb:
                carrier, pos = self.varint(pos, end)
                fl, pos = self.varint(pos, end)
                mode, pos = self.varint(pos, end)
                rl = 0
                if mode == 2:
                    rl, pos = self.varint(pos, end)
                enc, pos = self.varint(pos, end)
                total = fl + rl
                stream = []
                if enc == 0:
                    for _ in range(total):
                        v, pos = self.varint(pos, end)
                        stream.append(v)
                elif enc == 1:
                    nbytes = (total + 1) // 2
                    if pos + nbytes > end:
                        raise PackError("raw data out of bounds")
                    for i in range(total):
                        b = self.d[pos + i // 2]
                        stream.append(symbols[(b >> 4) if i % 2 else (b & 0xF)])
                    pos += nbytes
                elif enc == 2:
                    if pos + total > end:
                        raise PackError("raw data out of bounds")
                    stream = [symbols[self.d[pos + i]] for i in range(total)]
                    pos += total
                else:
                    raise PackError("bad raw encoding")
                first = stream[:fl]
                rep = first if mode == 1 else (stream[fl:] if mode == 2 else None)
                cmd = ["R", carrier, first, rep]
            else:
                raise PackError("bad command ref")
            out.append([k, label, cmd])
        if pos != end:
            raise PackError("trailing bytes in body")
        return out


def verify(data: bytes):
    """Decodes every code set; raises PackError on any inconsistency. Returns counts."""
    r = Reader(data)
    total = 0
    refs = set()
    for c in r.categories():
        prev = None
        ro, _ = r.sec["REFS"]
        for j in range(c["refs"]):
            hi, lo, idx = struct.unpack_from("<III", data, ro + 12 * (c["ref_first"] + j))
            v = (hi << 32) | lo
            if prev is not None and v <= prev:
                raise PackError("ref index not sorted/unique")
            prev = v
            if not c["first_set"] <= idx < c["first_set"] + c["sets"]:
                raise PackError("ref index points outside category")
        for bi in range(c["first_brand"], c["first_brand"] + c["brands"]):
            b = r.brand(bi)
            for si in range(b["first"], b["first"] + b["count"]):
                cs = r.codeset(si)
                btns = r.buttons(cs["body"])
                if len(btns) != cs["keys"]:
                    raise PackError(f"key count mismatch in {cs['title']}")
                if (c["id"], cs["ref"]) in refs:
                    raise PackError("duplicate ref")
                refs.add((c["id"], cs["ref"]))
                order = [keys.sort_key(k, l) for k, l, _ in btns]
                if order != sorted(order):
                    raise PackError(f"button order wrong in {cs['title']}")
                total += 1
    return {"codesets": total}
