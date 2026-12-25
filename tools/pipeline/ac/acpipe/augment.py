"""Stage `augment`: frames a protocol sends outside its state frame.

A state table holds one frame per (mode, fan, swing, temperature). A few protocols keep a setting
out of that frame and send it as a short frame of its own, so captured tables of such remotes
(SmartIR records states only) simply lack the setting, and the app has nothing to offer for it.
This stage recognises those protocol families from a code set's own frames and adds the missing
frames, written with the code set's own timings (the mark / space symbols its frames already use):

    swingSep  [[token, symbols], ...]   one absolute frame per swing option. The app shows the
                                        tokens as its swing selector and sends the frame of the
                                        chosen one on its own (lib-ac: AcRemote.swingCommand).
    keys      [[key, label, symbols]]   stateless keys: commands the unit only toggles, so no
                                        state exists for them (lib-ac: AcRemote.keys).
    augment   {...}                     which rule added them and on what evidence (report).

Neither enters `merge.content_hash`, and no duration is added to the alphabet, so the code set
keeps its hash: refs stay valid and the app can renew remotes that were saved before.

LG 28-bit family
----------------
Frames: header ("LG" 8.5 / 4.25 ms or "LG2" 3.2 / 9.9 ms), 28 bits MSB first (space 0.55 ms = 0,
1.6 ms = 1), one mark. Word: 0x88 signature, 16 data bits, one nibble = sum of the four data
nibbles. The state word carries power, mode, temperature and fan; the louvre is not in it. The off
word is always 0x88C0051. Louvre commands are words of their own:

  0x8810001             swing key: the unit toggles its up-down swing (starts, or stops where it is)
  0x8813004             the swing key of remotes that also send 0x884 state words (window units)
  0x8813149 / 0x881315A up-down swing on / off, absolute
  0x8813048 .. 0x881309D the vane at one of six fixed heights, lowest to highest, absolute

Rules (by what the code set's own state words look like, never by brand):

  dialect 0x884: some state word starts 0x884 (the others start 0x880)
                                        -> keys: SWING = 0x8813004
  dialect 0x880, some state word has bit 0x80 (fan codes 9 and 10: the five-speed remotes of
      the AKB74955603 generation)       -> swingSep: off, on and the six heights (absolute words)
  dialect 0x880 otherwise               -> keys: SWING = 0x8810001

Evidence. The key words are captured: this stage only adds a key word when a captured button remote
of the same dialect in this very library sends it as its swing key (Flipper-IRDB LG_LP1419IVSM:
0x8810001; Friedrich_AKB73756214: 0x8813004); without such a capture the rule adds nothing. The
same swing key word is what IRext's own LG binaries send for their swing key (new_ac_2722, 2827,
2832, 2837, 2847, 3482, 3532, 3577 and 25116, three of them merged into LG code sets here; decoded
with tools/pipeline/ac-gen/irext_ac.py, see ac-gen/swingkeys.py). The absolute words and the bit
0x80 rule are documented by IRremoteESP8266 v2.9.0 (src/ir_LG.h/.cpp, LGPL-2.1; read as
documentation, no code copied). There they come from the captures of a real AKB74955603 remote
(its issue 1513, whose reporter confirmed the unit following them), but no capture in the bundled
sources holds them, so code sets that get them are marked `unvalidated` here and in out/REPORT.md.

Tables of other protocols are not touched, whatever the brand: a brand's code set that is not of
this family and has no swing in its captured states stays without one (listed in
work/augment.json as `withoutSwing` for the brands this stage mostly covers).
"""
import collections
import json
import os

from .util import WORK, atomic_write_json, log

LG_OFF = 0x88C0051
LG_SWING_KEY = {0x880: 0x8810001, 0x884: 0x8813004}
# display order: resting first, then moving, then top to bottom (tokens of the app's vocabulary)
LG_SWING_ABSOLUTE = [
    ("off", 0x881315A), ("on", 0x8813149),
    ("top", 0x881309D), ("high", 0x881308C), ("mid high", 0x881307B),
    ("middle", 0x881306A), ("low", 0x8813059), ("bottom", 0x8813048),
]
LG_AKB74955603_BIT = 0x80
FIELDS = ("swingSep", "keys", "augment")


def lg_checksum_ok(v):
    return (v >> 20) == 0x88 and (sum((v >> k) & 0xF for k in (16, 12, 8, 4)) & 0xF) == (v & 0xF)


def lg_decode(us):
    """(word, "LG" | "LG2") of a 28-bit LG frame in microseconds, or None."""
    if len(us) != 60:
        return None
    hm, hs = us[0], us[1]
    if 6500 < hm < 10500 and 3200 < hs < 5300:
        timing = "LG"
    elif 2400 < hm < 4200 and 8000 < hs < 11500:
        timing = "LG2"
    else:
        return None
    v = 0
    for k in range(28):
        m, s = us[2 + 2 * k], us[3 + 2 * k]
        if not 250 < m < 900 or not 250 < s < 2600:
            return None
        v = (v << 1) | (1 if s > 1050 else 0)
    if not 250 < us[58] < 900 or us[59] < 5000:
        return None
    return v, timing


class Lg28:
    """An LG 28-bit code set seen through its own symbols: decoded words and a frame writer."""

    def __init__(self, cs):
        self.ok = False
        al = cs["alphabet"]
        if cs["kind"] == "table":
            named = [("off", cs["off"])] + [(tuple(c[:4]), c[4]) for c in cs["cells"]]
            if cs.get("on"):
                named.append(("on", cs["on"]))
        else:
            named = [((b[0], b[1]), b[2]) for b in cs["buttons"]]
        self.words = []          # (name, word) of every frame that decodes with a valid checksum
        self.off = None          # the word of a table's off frame
        hdr, zero, one, tail, timing = (collections.Counter() for _ in range(5))
        for name, sym in named:
            d = lg_decode([al[x] for x in sym])
            if d is None or not lg_checksum_ok(d[0]):
                continue
            v, tm = d
            self.words.append((name, v))
            if name == "off":
                self.off = v
            timing[tm] += 1
            hdr[(sym[0], sym[1])] += 1
            tail[(sym[58], sym[59])] += 1
            for k in range(28):
                pair = (sym[2 + 2 * k], sym[3 + 2 * k])
                (one if (v >> (27 - k)) & 1 else zero)[pair] += 1
        self.total = len(named)
        if not self.words or not zero or not one:
            return
        # the pairs the code set uses most for each role (captures carry a little symbol noise)
        self.hdr, self.zero, self.one, self.tail = (c.most_common(1)[0][0] for c in (hdr, zero, one, tail))
        self.timing = timing.most_common(1)[0][0]
        self.alphabet = al
        states = [v for _, v in self.words if (v >> 16) in (0x880, 0x884)]
        # 0x884 words appear only on the remotes of that dialect, next to ordinary 0x880 ones
        self.dialect = None if not states else 0x884 if any(v >> 16 == 0x884 for v in states) else 0x880
        self.bit80 = sum(1 for v in states if v & LG_AKB74955603_BIT)
        self.ok = True

    def is_table_family(self, cs):
        """A stateful LG code set: its off frame is the LG off word and (almost) every frame decodes."""
        return (self.ok and cs["kind"] == "table" and self.dialect is not None
                and self.off == LG_OFF and len(self.words) >= 0.9 * self.total)

    def frame(self, word):
        """Symbols of the frame that sends `word`, verified by decoding it again."""
        sym = list(self.hdr)
        for k in range(28):
            sym += self.one if (word >> (27 - k)) & 1 else self.zero
        sym += self.tail
        back = lg_decode([self.alphabet[x] for x in sym])
        if not lg_checksum_ok(word) or back is None or back[0] != word:
            raise ValueError("LG frame for 0x%07X does not decode back" % word)
        return sym


def captured_swing_keys(sets):
    """{dialect: {word: [source refs]}}: the swing key of captured LG 28-bit button remotes."""
    out = collections.defaultdict(lambda: collections.defaultdict(list))
    for h, cs in sorted(sets.items()):
        if cs["kind"] != "buttons" or cs.get("evidence") != "captured":
            continue
        lg = Lg28(cs)
        if not lg.ok or lg.dialect is None:
            continue
        for (key, _label), word in lg.words:
            if key == "SWING":
                out[lg.dialect][word].append("%s %s" % (cs["primarySource"], cs["primaryRef"]))
    return {d: dict(w) for d, w in out.items()}


def augment_lg(cs, captured):
    """Adds the louvre frames to one stateful code set. -> augment record or None."""
    if cs["kind"] != "table" or cs.get("swings"):
        return None  # the swing is in the state frame: not this family
    lg = Lg28(cs)
    if not lg.is_table_family(cs):
        return None
    base = {"family": "lg28", "timing": lg.timing, "dialect": "0x%03X" % lg.dialect}
    if lg.dialect == 0x880 and lg.bit80:
        cs["swingSep"] = [[token, lg.frame(word)] for token, word in LG_SWING_ABSOLUTE]
        return dict(base, rule="absolute", unvalidated=True,
                    words={t: "0x%07X" % w for t, w in LG_SWING_ABSOLUTE},
                    evidence="reference only (IRremoteESP8266 v2.9.0 ir_LG, AKB74955603): %d state words carry "
                             "bit 0x80; no capture of these words in the bundled sources" % lg.bit80)
    word = LG_SWING_KEY.get(lg.dialect)
    refs = captured.get(lg.dialect, {}).get(word)
    if not refs:
        return dict(base, rule="none", evidence="no captured swing key for this dialect: nothing added")
    cs["keys"] = [["SWING", "", lg.frame(word)]]
    return dict(base, rule="swing-key", unvalidated=False, words={"SWING": "0x%07X" % word},
                evidence="captured swing key of the same dialect: %s" % "; ".join(sorted(refs)))


def apply(merged):
    """Augments merged code sets in place (idempotent). -> {hash: record}."""
    sets = merged["codesets"]
    for cs in sets.values():
        for f in FIELDS:
            cs.pop(f, None)
    captured = captured_swing_keys(sets)
    records = {}
    for h, cs in sorted(sets.items()):
        rec = augment_lg(cs, captured)
        if rec is not None:
            cs["augment"] = rec
            records[h] = rec
    merged["augmented"] = True
    return records, captured


def run():
    path = os.path.join(WORK, "merged.json")
    with open(path, encoding="utf-8") as f:
        merged = json.load(f)
    records, captured = apply(merged)
    atomic_write_json(path, merged)
    brands = collections.defaultdict(list)
    order = {}
    for bi, b in enumerate(merged["brands"]):
        for i, h in enumerate(b["codesets"]):
            if h in records:
                order.setdefault(h, (bi, i))
                brands[h].append("%s AC %d" % (b["name"], i + 1))
    # Stateful code sets left without any swing, in brands that are mostly of this family (LG itself).
    without = []
    for b in merged["brands"]:
        tables = [(i, h) for i, h in enumerate(b["codesets"]) if merged["codesets"][h]["kind"] == "table"]
        if 2 * sum(1 for _, h in tables if h in records) <= len(tables):
            continue
        for i, h in tables:
            cs = merged["codesets"][h]
            if h not in records and not cs["swings"]:
                without.append({"entry": "%s AC %d" % (b["name"], i + 1), "hash": h,
                                "source": "%s %s" % (cs["primarySource"], cs["primaryRef"]),
                                "frameEntries": len(cs["off"])})
    summary = {
        "withoutSwing": without,
        "captured": {"0x%03X" % d: {"0x%07X" % w: refs for w, refs in ws.items()} for d, ws in sorted(captured.items())},
        # in the order the app lists them: by brand, then by position in the brand's list
        "codesets": [dict(rec, hash=h, entries=brands[h],
                          source="%s %s" % (merged["codesets"][h]["primarySource"], merged["codesets"][h]["primaryRef"]))
                     for h, rec in sorted(records.items(), key=lambda kv: order.get(kv[0], (1 << 30, 0)))],
    }
    atomic_write_json(os.path.join(WORK, "augment.json"), summary, indent=1)
    rules = collections.Counter(r["rule"] for r in records.values())
    log("augment: %d LG 28-bit code sets: %s" % (len(records), dict(sorted(rules.items()))))
