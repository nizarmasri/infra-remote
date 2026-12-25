"""Stage `pack`: write app/src/main/assets/irdb/ac.pack (format below) and the test fixture.

Pack format v1 (little-endian; the reader is lib-ac's AcPack.kt):

  Header (48 bytes)
    0  "IACP"                magic
    4  u16 version = 1
    6  u16 reserved
    8  u32 brandCount
    12 u32 entryCount        one entry per (brand, code set) pair; its ref is unique
    16 u32 blobCount         one blob per distinct code set (shared by brands)
    20 u32 brandsOffset      brandCount x 16 bytes, sorted popularity desc, then name
    24 u32 entriesOffset     entryCount x 24 bytes, grouped by brand in brand order, each group
                             in pairing order (most likely first)
    28 u32 refIndexOffset    entryCount x u32 entry indices sorted by ref (ASCII)
    32 u32 blobTableOffset   blobCount x 12 bytes: u32 offset (absolute), u32 length, u32 crc32
    36 u32 stringsOffset     strings: varint byte length + UTF-8, referenced by offset from here
    40 u32 stringsSize
    44 u32 totalSize
  Brand (16): u32 slug, u32 name, u16 popularity, u16 codesetCount, u32 firstEntry
  Entry (24): u32 ref, u32 models ("\n"-joined), u32 blobIndex, u16 brandIndex, u16 ordinal,
              u16 keyCount, u8 flags (bit 0 = stateful), u8 reserved, u32 reserved
  Blob: raw deflate (java.util.zip.Inflater(nowrap = true)) of a code-set payload:
    u8 payloadVersion (2; 3 for a state table with flags bit 2 or 3), u8 kind (0 = state table,
    1 = buttons), varint carrierHz,
    varint alphabetSize, alphabetSize x varint duration_us,
    varint pairCount, pairCount x (u8 markSymbol, u8 spaceSymbol)   (symbols index the alphabet)
    varint zeroPair + 1, varint onePair + 1                            (0 = none)
    varint templateCount, per template: varint tokenCount, tokens: varint (0 = one data bit,
      k + 1 = literal pair k); a frame expands to 2 x tokenCount durations (mark, space, ...)
    varint frameCount, per frame: varint template, varint back
    then per frame ceil(dataBits / 8) bytes of bits (LSB first; 1 = onePair), XOR-ed with the
      bits of frame k - back when back > 0 (that frame has the same template)
    kind 0: u8 flags (bit 0 = Fahrenheit, bit 1 = has a power-on frame, bit 2 = the swing is sent
            as a frame of its own, bit 3 = has stateless keys), u8 step x 2, varint tempCount, tempCount x zigzag
            varint (temp x 2) ascending, u8 modeCount, modeCount x u8 AcMode ordinal,
            varint fanCount + strings, varint swingCount + strings, varint offFrame,
            [varint powerOnFrame if flags bit 1: the remote's separate power-on / power-key frame],
            per mode: u8 axes (bit 0 fan, bit 1 swing, bit 2 temperature), then the grid
            (fan-major, then swing, then temperature; an absent axis has size 1) of
            varint (frame index + 1), 0 = no such state.
            [if flags bit 2: swingCount x varint frame, the frame that sets each swing option (absolute
             commands, all different); no mode then has the swing axis: the state frames ignore the swing]
            [if flags bit 3: varint keyCount, per key: string key, string label, varint frame]
            (bits 2 and 3 come from the `augment` stage: code-set fields `swingSep` and `keys`).
    kind 1: varint buttonCount, per button: string key, string label, varint frame.
    strings in payloads: varint byte length + UTF-8.
"""
import collections
import json
import os
import struct
import zlib

from .util import FIXTURE_PATH, OUT, PACK_PATH, WORK, atomic_write_bytes, atomic_write_json, log

PAYLOAD_VERSION = 2          # every code set without frames outside its state: bytes as before
PAYLOAD_VERSION_OUTSIDE = 3  # a state table with a separate swing (flags bit 2) or keys (bit 3)
MODE_ORD = {"cool": 0, "heat": 1, "dry": 2, "fan": 3, "auto": 4}  # app.infra.core.AcMode order


def varint(n):
    if n < 0:
        raise ValueError("negative varint")
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def zigzag(n):
    return varint((n << 1) ^ (n >> 63) if n < 0 else n << 1)


def pstr(s):
    b = s.encode("utf-8")
    return varint(len(b)) + b


def _choose_back(frames, k, cands):
    best_d, best_nz = 0, len(frames[k])
    fk = frames[k]
    for d in cands:
        if d <= 0 or d > k:
            continue
        ref = frames[k - d]
        if len(ref) != len(fk):
            continue
        nz = sum(1 for a, b in zip(fk, ref) if a != b)
        if nz < best_nz:
            best_d, best_nz = d, nz
            if nz == 0:
                break
    return best_d


def encode_payload(cs):
    alpha = cs["alphabet"]
    if len(alpha) > 255:
        raise ValueError("alphabet too large (%d)" % len(alpha))
    frames = []
    index = {}

    def fid(sym):
        key = bytes(sym)
        if key not in index:
            index[key] = len(frames)
            frames.append(key)
        return index[key]

    body = bytearray()
    version = PAYLOAD_VERSION
    if cs["kind"] == "table":
        off = fid(cs["off"])
        fans, swings, temps, modes = cs["fans"], cs["swings"], cs["temps"], cs["modes"]
        sep = cs.get("swingSep") or []
        side_keys = cs.get("keys") or []   # stateless keys of a state table
        if sep:
            if swings or len(sep) < 2:
                raise ValueError("a separate swing needs two or more options and no swing in the states")
            swings = [t for t, _ in sep]
        if sep or side_keys:
            version = PAYLOAD_VERSION_OUTSIDE
        cellmap = {}
        for m, fa, sw, t, sym in cs["cells"]:
            cellmap[(m, fa, sw, t)] = sym
        grids = []
        for m in modes:
            keys = [k for k in cellmap if k[0] == m]
            has_fan = any(k[1] != "" for k in keys)
            has_sw = any(k[2] != "" for k in keys)
            has_t = any(k[3] is not None for k in keys)
            grid = []
            for fa in (fans if has_fan else [""]):
                for sw in (swings if has_sw else [""]):
                    for t in (temps if has_t else [None]):
                        sym = cellmap.get((m, fa, sw, t))
                        grid.append(0 if sym is None else fid(sym) + 1)
            grids.append((has_fan, has_sw, has_t, grid))
        on = fid(cs["on"]) if cs.get("on") else None
        # frames outside the states go last, so the frame numbers of the states stay as they were
        sep_frames = [fid(sym) for _, sym in sep]
        if len(set(sep_frames)) != len(sep_frames):
            raise ValueError("two swing options share a frame (a toggle is a key, not a swing option)")
        key_rows = [(k, label, fid(sym)) for k, label, sym in side_keys]
        body.append((1 if cs["fahrenheit"] else 0) | (2 if on is not None else 0) | (4 if sep else 0) | (8 if key_rows else 0))
        body.append(int(round(cs["step"] * 2)))
        body += varint(len(temps))
        for t in temps:
            body += zigzag(int(round(t * 2)))
        body.append(len(modes))
        for m in modes:
            body.append(MODE_ORD[m])
        body += varint(len(fans))
        for f in fans:
            body += pstr(f)
        body += varint(len(swings))
        for s in swings:
            body += pstr(s)
        body += varint(off)
        if on is not None:
            body += varint(on)
        for has_fan, has_sw, has_t, grid in grids:
            if has_sw and sep:
                raise ValueError("swing both separate and in the states")
            body.append((1 if has_fan else 0) | (2 if has_sw else 0) | (4 if has_t else 0))
            for g in grid:
                body += varint(g)
        for f in sep_frames:
            body += varint(f)
        if key_rows:
            body += varint(len(key_rows))
            for key, label, f in key_rows:
                body += pstr(key) + pstr(label) + varint(f)
        nt = max(1, len(temps))
        cands = [1, 2, nt, nt + 1, nt * max(1, len(swings)), nt * max(1, len(fans)), 3, 4]
    else:
        rows = [(b[0], b[1], fid(b[2])) for b in cs["buttons"]]
        body += varint(len(rows))
        for key, label, f in rows:
            body += pstr(key) + pstr(label) + varint(f)
        cands = [1, 2, 3, 4]
    head = bytearray([version, 0 if cs["kind"] == "table" else 1])
    head += varint(cs["carrierHz"])
    head += varint(len(alpha))
    for a in alpha:
        head += varint(a)
    # pair table and the two data pairs (the most frequent mark/space pairs)
    pc = collections.Counter()
    for fr in frames:
        for i in range(0, len(fr), 2):
            pc[(fr[i], fr[i + 1])] += 1
    pairs = [p for p, _ in sorted(pc.items(), key=lambda kv: (-kv[1], kv[0]))]
    pidx = {p: i for i, p in enumerate(pairs)}
    zero = one = None
    if len(pairs) >= 2:
        a, b = pairs[0], pairs[1]
        zero, one = (a, b) if a[1] <= b[1] else (b, a)
    head += varint(len(pairs))
    for m, s in pairs:
        head += bytes([m, s])
    head += varint(pidx[zero] + 1 if zero else 0) + varint(pidx[one] + 1 if one else 0)
    templates = []
    tindex = {}
    fbits = []
    ftpl = []
    for fr in frames:
        toks = []
        bits = []
        for i in range(0, len(fr), 2):
            p = (fr[i], fr[i + 1])
            if p == zero or p == one:
                toks.append(0)
                bits.append(1 if p == one else 0)
            else:
                toks.append(pidx[p] + 1)
        key = tuple(toks)
        if key not in tindex:
            tindex[key] = len(templates)
            templates.append(key)
        bb = bytearray((len(bits) + 7) // 8)
        for j, bit in enumerate(bits):
            if bit:
                bb[j >> 3] |= 1 << (j & 7)
        fbits.append(bytes(bb))
        ftpl.append(tindex[key])
    head += varint(len(templates))
    for tp in templates:
        head += varint(len(tp))
        for x in tp:
            head += varint(x)
    head += varint(len(frames))
    data = bytearray()
    for k in range(len(frames)):
        best_d, best_nz = 0, None
        for d in cands:
            if d <= 0 or d > k or ftpl[k - d] != ftpl[k]:
                continue
            nz = sum(1 for x, y in zip(fbits[k], fbits[k - d]) if x != y)
            if best_nz is None or nz < best_nz:
                best_d, best_nz = d, nz
                if nz == 0:
                    break
        if best_d == 0:
            # fall back to the latest earlier frame with the same template
            for d in range(1, min(k, 64) + 1):
                if ftpl[k - d] == ftpl[k]:
                    best_d = d
                    break
        head += varint(ftpl[k]) + varint(best_d)
        if best_d:
            data += bytes(x ^ y for x, y in zip(fbits[k], fbits[k - best_d]))
        else:
            data += fbits[k]
    payload = bytes(head + data + body)
    co = zlib.compressobj(9, zlib.DEFLATED, -15, 9)
    return co.compress(payload) + co.flush(), len(payload), len(frames)


def build(merged):
    brands = merged["brands"]
    sets = merged["codesets"]
    strings = bytearray()
    smap = {}

    def s(x):
        if x not in smap:
            smap[x] = len(strings)
            strings.extend(pstr(x))
        return smap[x]

    blob_order = []
    blob_idx = {}
    entries = []
    brand_recs = []
    for bi, b in enumerate(brands):
        first = len(entries)
        for ordinal, h in enumerate(b["codesets"]):
            cs = sets[h]
            if h not in blob_idx:
                blob_idx[h] = len(blob_order)
                blob_order.append(h)
            ref = "%s/%s" % (b["slug"], h)
            assert ref.isascii()
            keys = len(cs["cells"]) if cs["kind"] == "table" else len(cs["buttons"])
            models = "\n".join(cs["models"][:60])
            entries.append((ref, models, blob_idx[h], bi, ordinal, min(keys, 65535), 1 if cs["kind"] == "table" else 0))
        brand_recs.append((b["slug"], b["name"], b["popularity"], len(b["codesets"]), first))
    blobs = []
    stats = collections.Counter()
    sizes = {}
    for h in blob_order:
        comp, raw_len, nframes = encode_payload(sets[h])
        blobs.append(comp)
        sizes[h] = len(comp)
        stats["raw_payload"] += raw_len
        stats["frames"] += nframes
    # layout
    HDR = 48
    brands_off = HDR
    entries_off = brands_off + 16 * len(brand_recs)
    refidx_off = entries_off + 24 * len(entries)
    blobtab_off = refidx_off + 4 * len(entries)
    for e in entries:
        s(e[0])
        s(e[1])
    for b in brand_recs:
        s(b[0])
        s(b[1])
    strings_off = blobtab_off + 12 * len(blobs)
    blobs_off = strings_off + len(strings)
    out = bytearray()
    total = blobs_off + sum(len(b) for b in blobs)
    out += b"IACP" + struct.pack("<HHIIIIIIIIII", 1, 0, len(brand_recs), len(entries), len(blobs),
                                 brands_off, entries_off, refidx_off, blobtab_off, strings_off, len(strings), total)
    assert len(out) == HDR
    for slug, name, pop, count, first in brand_recs:
        out += struct.pack("<IIHHI", s(slug), s(name), pop, count, first)
    for ref, models, blob, bi, ordinal, keys, flags in entries:
        out += struct.pack("<IIIHHHBBI", s(ref), s(models), blob, bi, ordinal, keys, flags, 0, 0)
    for i in sorted(range(len(entries)), key=lambda i: entries[i][0].encode()):
        out += struct.pack("<I", i)
    pos = blobs_off
    for b in blobs:
        out += struct.pack("<III", pos, len(b), zlib.crc32(b) & 0xFFFFFFFF)
        pos += len(b)
    out += strings
    for b in blobs:
        out += b
    assert len(out) == total
    stats["blobs"] = sum(len(b) for b in blobs)
    stats["index"] = blobs_off
    return bytes(out), entries, stats, sizes


def symbols_to_us(cs, sym):
    return [cs["alphabet"][i] for i in sym]


def frame_digest(cs):
    """Order-independent digest of every distinct frame of a code set (expanded to microseconds):
    [count, crc32 of the sorted per-frame crc32s]. lib-ac's tests recompute it from the pack."""
    frames = set()
    if cs["kind"] == "table":
        frames.add(tuple(symbols_to_us(cs, cs["off"])))
        if cs.get("on"):
            frames.add(tuple(symbols_to_us(cs, cs["on"])))
        for c in cs["cells"]:
            frames.add(tuple(symbols_to_us(cs, c[4])))
        for _, sym in cs.get("swingSep") or []:
            frames.add(tuple(symbols_to_us(cs, sym)))
        for _, _, sym in cs.get("keys") or []:
            frames.add(tuple(symbols_to_us(cs, sym)))
    else:
        for b in cs["buttons"]:
            frames.add(tuple(symbols_to_us(cs, b[2])))
    crcs = sorted(zlib.crc32(struct.pack("<%di" % len(f), *f)) & 0xFFFFFFFF for f in frames)
    return [len(crcs), zlib.crc32(struct.pack("<%dI" % len(crcs), *crcs)) & 0xFFFFFFFF]


def _fixture(merged, entries):
    """Expected frames for a sample of code sets from every source, plus original captures."""
    sets = merged["codesets"]
    by_source = collections.defaultdict(list)
    ref_of = {}
    for e in entries:
        h = e[0].split("/", 1)[1]
        ref_of.setdefault(h, e[0])
    for h, cs in sorted(sets.items()):
        by_source[cs["primarySource"]].append(h)
    wanted = {}
    for src, hs in sorted(by_source.items()):
        step = max(1, len(hs) // 12)
        for h in hs[::step][:12]:
            wanted[sets[h]["primarySource"] + ":" + sets[h]["primaryRef"]] = h
    # every code set with frames outside its states (augment stage): few, and the reader must give them exactly
    for h, cs in sorted(sets.items()):
        if cs.get("swingSep") or cs.get("keys"):
            wanted[cs["primarySource"] + ":" + cs["primaryRef"]] = h
    originals = {}
    import glob
    for path in glob.glob(os.path.join(WORK, "norm", "*.jsonl")):
        with open(path, encoding="utf-8") as f:
            for line in f:
                if not line.strip():
                    continue
                t = json.loads(line)
                if t["id"] in wanted:
                    # the clean stage verifies against the capture after these repairs
                    from .clean import collapse_repeats, drop_truncated
                    from .stats import Stats
                    collapse_repeats(t, Stats())
                    drop_truncated(t, Stats())
                    from .structure import glitch_merge
                    glitch_merge(t, Stats())
                    t.pop("_undecodable", None)
                    originals[t["id"]] = t
    items = []
    for tid, h in sorted(wanted.items()):
        cs = sets[h]
        orig = originals.get(tid)
        item = {"ref": ref_of[h], "source": cs["primarySource"], "kind": cs["kind"], "carrierHz": cs["carrierHz"],
                "states": []}
        if cs["kind"] == "table":
            ocells = {}
            if orig:
                for c in orig["cells"]:
                    ocells[(c[0], c[1], c[2], c[3])] = c[4]
            item["states"].append({"power": False, "mode": cs["modes"][0], "fan": "", "swing": "", "temp": 24,
                                   "frame": symbols_to_us(cs, cs["off"]), "original": orig["off"] if orig else None})
            cells = cs["cells"]
            step = max(1, len(cells) // 10)
            okey = cs.get("origKey", {})
            for c in cells[::step][:10]:
                k = okey.get(json.dumps(list(c[:4])), list(c[:4]))
                o = ocells.get(tuple(k))
                if o is None and k[3] is None:   # a temperature-less representative: any sibling
                    o = next((v for kk, v in ocells.items() if kk[:3] == tuple(k[:3])), None)
                item["states"].append({"power": True, "mode": c[0], "fan": c[1], "swing": c[2], "temp": c[3],
                                       "frame": symbols_to_us(cs, c[4]),
                                       "original": o if k[3] is not None else None})
            if cs.get("swingSep"):
                item["swingSep"] = [{"swing": t, "frame": symbols_to_us(cs, sym)} for t, sym in cs["swingSep"]]
            if cs.get("keys"):
                item["keys"] = [{"key": k, "label": label, "frame": symbols_to_us(cs, sym)} for k, label, sym in cs["keys"]]
        else:
            ob = {}
            if orig:
                for b in orig["buttons"]:
                    ob.setdefault((b[0], b[1]), b[2])
            for bi, b in enumerate(cs["buttons"][:10]):
                item["states"].append({"index": bi, "key": b[0], "label": b[1], "frame": symbols_to_us(cs, b[2]),
                                       "original": ob.get((b[0], b[1]))})
        items.append(item)
    return items


def run():
    with open(os.path.join(WORK, "merged.json"), encoding="utf-8") as f:
        merged = json.load(f)
    if not merged.get("augmented"):
        raise SystemExit("pack: work/merged.json has not been through the `augment` stage (LG's swing frames "
                         "would be missing from the pack); run build.py augment, or build.py build")
    data, entries, stats, sizes = build(merged)
    # guard against shipping a regression: refuse a pack that lost >10 % of its stateful code sets
    prev_meta = os.path.join(WORK, "pack-meta.json")
    if os.path.exists(prev_meta) and not os.environ.get("AC_PACK_FORCE"):
        with open(prev_meta, encoding="utf-8") as f:
            prev = json.load(f)["summary"]
        now = sum(1 for c in merged["codesets"].values() if c["kind"] == "table")
        if now < 0.9 * prev.get("stateful", 0):
            raise SystemExit("pack: only %d stateful code sets (previous pack %d): refusing to replace the "
                             "pack; investigate, or set AC_PACK_FORCE=1" % (now, prev["stateful"]))
    if len(data) > 6 * 1024 * 1024:
        raise SystemExit("pack too large: %d bytes (ceiling 6 MB)" % len(data))
    atomic_write_bytes(PACK_PATH, data, tmpdir=OUT)
    log("pack: %s %d bytes (index %d, blobs %d, raw payload %d), %d entries, %d blobs, %d frames" % (
        PACK_PATH, len(data), stats["index"], stats["blobs"], stats["raw_payload"], len(entries),
        len(sizes), stats["frames"]))
    sets = merged["codesets"]
    summary = {
        "packBytes": len(data), "brands": len(merged["brands"]), "entries": len(entries),
        "codesets": len(sets),
        "stateful": sum(1 for c in sets.values() if c["kind"] == "table"),
        "simple": sum(1 for c in sets.values() if c["kind"] == "buttons"),
        "states": sum(len(c["cells"]) for c in sets.values() if c["kind"] == "table"),
        "topBrands": [b["slug"] for b in merged["brands"][:12]],
        "refs": sorted(e[0] for e in entries),
        "digests": {h: frame_digest(cs) for h, cs in sorted(sets.items())},
        "transmitRisk": sorted(h for h, cs in sets.items() if cs.get("transmitRisk")),
        "toggles": sorted(h for h, cs in sets.items() if cs["kind"] == "table" and cs.get("on")
                          and cs["on"] == cs["off"]),
        "separateSwing": sorted(h for h, cs in sets.items() if cs.get("swingSep")),
        "keyed": sorted(h for h, cs in sets.items() if cs.get("keys")),
    }
    fixture = {"summary": summary, "codesets": _fixture(merged, entries)}
    atomic_write_json(FIXTURE_PATH, fixture)
    meta = {"summary": {k: v for k, v in summary.items()
                        if k not in ("refs", "digests", "transmitRisk", "toggles", "separateSwing", "keyed")}, "blobSizes": sizes,
            "stats": dict(stats)}
    atomic_write_json(os.path.join(WORK, "pack-meta.json"), meta, indent=1)
