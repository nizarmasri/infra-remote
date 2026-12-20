"""Stage 5: write app/src/main/assets/irdb/buttons.pack (format documented in the KDoc of
lib-buttons/src/main/kotlin/app/infra/lib/buttons/PackData.kt).

Deterministic: the same merged input and SUPPORTED_PROTOCOLS.txt give identical bytes. The pack is
written to a temporary file, verified by re-reading it, and moved into place atomically.
"""
from __future__ import annotations

import hashlib
import json
import os
import struct
import zlib

from . import keys, signals
from .common import CATEGORIES, PACK_PATH, WORK, log, read_json, write_json_atomic

MAGIC = b"INFRABTN"
VERSION = 2
HEADER_SIZE = 24
CSET_SIZE = 32
BRAND_SIZE = 20
CAT_SIZE = 28
REF_SIZE = 12
MAX_PATTERN_US = 1_900_000


def uvarint(v: int) -> bytes:
    if v < 0:
        raise ValueError(f"negative varint {v}")
    out = bytearray()
    while True:
        b = v & 0x7F
        v >>= 7
        if v:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def ref_of(cat, bid, buttons):
    canon = json.dumps([cat, bid, buttons], ensure_ascii=False, separators=(",", ":"), sort_keys=True)
    return hashlib.sha256(canon.encode("utf-8")).hexdigest()[:12]


class Strings:
    def __init__(self):
        self.items = set()

    def add(self, s):
        self.items.add(s)

    def freeze(self):
        self.order = sorted(self.items)
        self.index = {s: i for i, s in enumerate(self.order)}

    def __getitem__(self, s):
        return self.index[s]

    def blob(self):
        data = bytearray()
        offs = []
        for s in self.order:
            offs.append(len(data))
            data += s.encode("utf-8")
        offs.append(len(data))
        return struct.pack("<I", len(self.order)) + b"".join(struct.pack("<I", o) for o in offs) + bytes(data)


def filter_command(cmd, supported, ranges, stats):
    """Returns the command as it will be packed, or None if the app cannot send it."""
    if cmd[0] == "R":
        first, rep = cmd[2], cmd[3]
        if (len(first) % 2 or (rep and len(rep) % 2) or sum(first) > MAX_PATTERN_US
                or (rep and sum(rep) > MAX_PATTERN_US) or len(first) > 4096 or (rep and len(rep) > 4096)):
            stats["dropped: bad raw"] += 1
            return None
        return cmd
    proto, params = cmd[1], dict(cmd[2])
    if proto not in supported:
        stats[f"dropped: unsupported protocol {proto}"] += 1
        return None
    spec = ranges.get(proto)
    if spec:
        params = {k: v for k, v in params.items() if k in spec and k != "T"}
        for name, (lo, hi, has_default) in spec.items():
            if name == "T":
                continue
            if name not in params:
                if not has_default:
                    stats[f"dropped: {proto} missing {name}"] += 1
                    return None
                continue
            if not lo <= params[name] <= hi:
                stats[f"dropped: {proto} {name} out of range"] += 1
                return None
    return ["P", proto, dict(sorted(params.items()))]


def encode_body(buttons, strings, key_idx, proto_idx, pname_idx):
    bases = []
    base_index = {}
    for k, label, cmd in buttons:
        if cmd[0] == "P":
            b = (cmd[1], tuple((n, v) for n, v in cmd[2].items() if n != "F"))
            if b not in base_index:
                base_index[b] = len(bases)
                bases.append(b)
    out = bytearray()
    out += uvarint(len(bases))
    for proto, params in bases:
        out += uvarint(proto_idx[proto])
        out += uvarint(len(params))
        for n, v in params:
            out += uvarint(pname_idx[n])
            out += uvarint(v)
    # raw durations: one table of distinct values per code set, indexed with 4 or 8 bits when it fits
    values = sorted({v for _, _, c in buttons if c[0] == "R" for v in c[2] + (c[3] or [])})
    symbols = values if len(values) <= 256 else []
    sym_index = {v: i for i, v in enumerate(symbols)}
    enc = 1 if 0 < len(symbols) <= 16 else (2 if symbols else 0)
    out += uvarint(len(symbols))
    for v in symbols:
        out += uvarint(v)
    out += uvarint(len(buttons))
    for k, label, cmd in buttons:
        listed = k in keys.LISTED
        has_label = not listed
        kref = ((key_idx[k] + 1) << 1 if k else 0) | (1 if has_label else 0)
        out += uvarint(kref)
        if has_label:
            out += uvarint(strings[label])
        if cmd[0] == "P":
            b = (cmd[1], tuple((n, v) for n, v in cmd[2].items() if n != "F"))
            out += uvarint(base_index[b])
            f = cmd[2].get("F")
            out += uvarint(0 if f is None else f + 1)
        else:
            _, carrier, first, rep = cmd
            out += uvarint(len(bases))
            out += uvarint(carrier)
            out += uvarint(len(first))
            mode = 0 if not rep else (1 if rep == first else 2)
            out += uvarint(mode)
            if mode == 2:
                out += uvarint(len(rep))
            out += uvarint(enc)
            stream = first + (rep if mode == 2 else [])
            if enc == 0:
                for v in stream:
                    out += uvarint(v)
            elif enc == 1:
                idx = [sym_index[v] for v in stream]
                for i in range(0, len(idx), 2):
                    out.append(idx[i] | ((idx[i + 1] << 4) if i + 1 < len(idx) else 0))
            else:
                out += bytes(sym_index[v] for v in stream)
    return bytes(out)


def build(merged, supported, ranges):
    stats = {}

    class C(dict):
        def __missing__(self, k):
            return 0
    stats = C()
    strings = Strings()
    key_ids, protos, pnames = set(), set(), set()
    cats = []
    total_sets = 0
    for cat in CATEGORIES:
        blist = []
        for b in merged["categories"].get(cat, []):
            sets = []
            for cs in b["codesets"]:
                buttons = []
                for k, label, cmd in cs["buttons"]:
                    c = filter_command(cmd, supported, ranges, stats)
                    if c is None:
                        continue
                    buttons.append([k, label, c])
                canon = [x for x in buttons if x[0]]
                if len(buttons) < 2 or (not canon and len(buttons) < 4):
                    stats["code sets dropped after protocol filter"] += 1
                    continue
                buttons.sort(key=lambda x: keys.sort_key(x[0], x[1]))
                sets.append({"title": cs["title"], "models": cs["models"], "buttons": buttons,
                             "sources": cs["sources"]})
            if not sets:
                continue
            # renumber titles after drops ("Samsung TV 1", "Samsung TV 2"...)
            counters = {}
            for s in sets:
                base = s["title"].rsplit(" ", 1)[0]
                counters[base] = counters.get(base, 0) + 1
                s["title"] = f"{base} {counters[base]}"
            blist.append({"id": b["id"], "name": b["name"], "popularity": b["popularity"], "sets": sets})
        # refs: content-derived, unique within the category
        seen = set()
        for b in blist:
            for s in b["sets"]:
                r = ref_of(cat, b["id"], s["buttons"])
                if r in seen:
                    raise SystemExit(f"pack: ref collision {r} in {cat}/{b['id']}")
                seen.add(r)
                s["ref"] = r
        cats.append((cat, blist))
        total_sets += sum(len(b["sets"]) for b in blist)
    for cat, blist in cats:
        strings.add(cat)
        for b in blist:
            strings.add(b["id"])
            strings.add(b["name"])
            for s in b["sets"]:
                strings.add(s["title"])
                for m in s["models"]:
                    strings.add(m)
                for k, label, cmd in s["buttons"]:
                    if k:
                        key_ids.add(k)
                    if k not in keys.LISTED:
                        strings.add(label)
                    if cmd[0] == "P":
                        protos.add(cmd[1])
                        for n in cmd[2]:
                            pnames.add(n)
    key_list = sorted(key_ids, key=lambda k: keys.sort_key(k, ""))
    proto_list = sorted(protos)
    pname_list = sorted(pnames)
    for s in key_list + proto_list + pname_list:
        strings.add(s)
    strings.freeze()
    key_idx = {k: i for i, k in enumerate(key_list)}
    proto_idx = {p: i for i, p in enumerate(proto_list)}
    pname_idx = {p: i for i, p in enumerate(pname_list)}

    body = bytearray()
    modl = bytearray()
    cset = bytearray()
    brnd = bytearray()
    refs = bytearray()
    catr = bytearray()
    gset = 0
    gbrand = 0
    for cat, blist in cats:
        first_brand, first_set = gbrand, gset
        cat_refs = []
        for b in blist:
            brnd += struct.pack("<IIiII", strings[b["id"]], strings[b["name"]], b["popularity"], gset, len(b["sets"]))
            for s in b["sets"]:
                data = encode_body(s["buttons"], strings, key_idx, proto_idx, pname_idx)
                moff = len(modl)
                modl += uvarint(len(s["models"]))
                for m in s["models"]:
                    modl += uvarint(strings[m])
                r = int(s["ref"], 16)
                cset += struct.pack("<IIIIHHIII", strings[s["title"]], moff, len(body), len(data),
                                    len(s["buttons"]), 0, gbrand, r >> 32, r & 0xFFFFFFFF)
                body += data
                cat_refs.append((r, gset))
                gset += 1
            gbrand += 1
        ref_first = len(refs) // REF_SIZE
        for r, i in sorted(cat_refs):
            refs += struct.pack("<III", r >> 32, r & 0xFFFFFFFF, i)
        catr += struct.pack("<IIIIIII", strings[cat], first_brand, gbrand - first_brand, first_set,
                            gset - first_set, ref_first, len(cat_refs))
    sections = [
        (b"STRS", strings.blob()),
        (b"KEYS", struct.pack("<I", len(key_list)) + b"".join(struct.pack("<I", strings[k]) for k in key_list)),
        (b"PROT", struct.pack("<I", len(proto_list)) + b"".join(struct.pack("<I", strings[p]) for p in proto_list)),
        (b"PNAM", struct.pack("<I", len(pname_list)) + b"".join(struct.pack("<I", strings[p]) for p in pname_list)),
        (b"CATS", struct.pack("<I", len(cats)) + bytes(catr)),
        (b"BRND", bytes(brnd)),
        (b"CSET", bytes(cset)),
        (b"REFS", bytes(refs)),
        (b"MODL", bytes(modl)),
        (b"BODY", bytes(body)),
    ]
    table_size = 12 * len(sections)
    offset = HEADER_SIZE + table_size
    table = bytearray()
    payload = bytearray()
    for tag, data in sections:
        pad = (-offset) % 4
        payload += b"\0" * pad
        offset += pad
        table += tag + struct.pack("<II", offset, len(data))
        payload += data
        offset += len(data)
    rest = bytes(table) + bytes(payload)
    crc = zlib.crc32(rest) & 0xFFFFFFFF
    header = MAGIC + struct.pack("<HHIII", VERSION, HEADER_SIZE, HEADER_SIZE + len(rest), crc, len(sections))
    assert len(header) == HEADER_SIZE
    sizes = {tag.decode(): len(data) for tag, data in sections}
    return header + rest, cats, sizes, dict(stats), {"keys": key_list, "protocols": proto_list}


def run(out_path=None):
    """Builds the pack. With out_path, only writes the bytes there (used by `check` to rebuild the pack in
    a separate process and compare: determinism across hash seeds)."""
    merged = read_json(os.path.join(WORK, "merged.json.gz"))
    supported, real = signals.supported_protocols()
    ranges = signals.protocol_ranges()
    data, cats, sizes, stats, tables = build(merged, supported, ranges)
    if out_path:
        with open(out_path, "wb") as f:
            f.write(data)
        return
    if len(data) > 7 * 1024 * 1024:
        raise SystemExit(f"pack: {len(data)} bytes exceeds the 7 MB ceiling")
    # sanity: a second build must be byte-identical (determinism)
    data2 = build(merged, supported, ranges)[0]
    if data2 != data:
        raise SystemExit("pack: output is not deterministic")
    from . import packread
    packread.verify(data)
    # guard against thin input (a source missing, a parse regression): never replace the installed pack
    # with one that lost more than 15% of any category's code sets, unless PACK_ALLOW_SHRINK=1
    if os.path.exists(PACK_PATH) and os.environ.get("PACK_ALLOW_SHRINK") != "1":
        try:
            with open(PACK_PATH, "rb") as f:
                old = {c["id"]: c["sets"] for c in packread.Reader(f.read()).categories()}
        except Exception:      # unreadable old pack: replacing it is always right
            old = {}
        new = {c["id"]: c["sets"] for c in packread.Reader(data).categories()}
        shrunk = [f"{k} {v} -> {new.get(k, 0)}" for k, v in old.items() if new.get(k, 0) < 0.85 * v]
        if shrunk:
            raise SystemExit("pack: refusing to replace the installed pack, code sets dropped: "
                             + ", ".join(shrunk) + " (set PACK_ALLOW_SHRINK=1 if intended)")
    os.makedirs(os.path.dirname(PACK_PATH), exist_ok=True)
    tmp = PACK_PATH + ".tmp"
    with open(tmp, "wb") as f:
        f.write(data)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, PACK_PATH)
    summary = {
        "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(), "sections": sizes,
        "supported_list_present": real, "stats": stats, "protocols": tables["protocols"],
        "categories": {cat: {"brands": len(bl), "codesets": sum(len(b["sets"]) for b in bl),
                             "buttons": sum(len(s["buttons"]) for b in bl for s in b["sets"])}
                       for cat, bl in cats},
    }
    write_json_atomic(os.path.join(WORK, "pack_summary.json"), summary)
    # what was packed, for the report and the reviewers
    write_json_atomic(os.path.join(WORK, "packed.json.gz"),
                      {cat: [{"id": b["id"], "name": b["name"], "popularity": b["popularity"],
                              "sets": b["sets"]} for b in bl] for cat, bl in cats}, compress=True)
    log(f"pack: {len(data)} bytes -> {PACK_PATH}")
    for cat, v in summary["categories"].items():
        log(f"pack: {cat}: {v['brands']} brands, {v['codesets']} code sets, {v['buttons']} buttons")
    dropped = {k: v for k, v in stats.items() if k.startswith("dropped") or "dropped" in k}
    if dropped:
        log("pack: " + ", ".join(f"{k}={v}" for k, v in sorted(dropped.items(), key=lambda x: -x[1])[:12]))
