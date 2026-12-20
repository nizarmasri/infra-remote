#!/usr/bin/env python3
"""Python-side checks of the AC pipeline. Run: python3 -I tools/pipeline/ac/test_pipeline.py
Unit tests run always; data tests use work/ and the pack when they exist."""
import base64
import json
import os
import struct
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from acpipe import clean, decoders, normalize, pack  # noqa: E402
from acpipe.util import PACK_PATH, WORK  # noqa: E402


def broadlink_packet(us):
    """SmartIR's own lirc2broadlink (custom_components/smartir/__init__.py), re-expressed."""
    arr = bytearray()
    for p in us:
        t = int(p * 269 / 8192)
        arr += bytes([t]) if t < 256 else bytes([0]) + struct.pack(">H", t)
    pkt = bytearray([0x26, 0]) + struct.pack("<H", len(arr)) + arr + bytes([0x0D, 0x05])
    pkt += bytes(-(len(pkt) + 4) % 16)
    return base64.b64encode(bytes(pkt)).decode()


class Decoders(unittest.TestCase):
    def test_broadlink_round_trip(self):
        us = [9000, 4500] + [560, 1690, 560, 560] * 16 + [560, 20000, 9000, 4500, 560]
        frame, rep = decoders.broadlink(broadlink_packet(us))
        self.assertEqual(rep, 0)
        # SmartIR's converter appends 0x0d05 outside the declared length, so it is not a pulse
        # (device captures carry it inside, as the 3-byte value 00 0d 05 = 101.5 ms)
        self.assertEqual(len(frame), len(us))
        for a, b in zip(us, frame):
            self.assertLessEqual(abs(a - b), 31, (a, b))  # one tick = 30.45 us

    def test_broadlink_tolerates_padding_noise(self):
        s = broadlink_packet([3000, 1500, 400, 1200, 400, 400, 400])
        a, _ = decoders.broadlink(s)
        b, _ = decoders.broadlink(s.rstrip("=") + "===\n")
        self.assertEqual(a, b)

    def test_signed_raw(self):
        self.assertEqual(decoders.signed_raw([-100, 3500, -3500, 850, 50, -2600]), [3500, 3500, 900, 2600])
        self.assertEqual(decoders.signed_raw("9000 -4460 630 -1610"), [9000, 4460, 630, 1610])


class Cleaning(unittest.TestCase):
    def test_distinct_symbols_never_merge(self):
        import collections
        c = collections.Counter()
        for v, n in [(1280, 400), (1310, 300), (1250, 200), (1700, 20), (1730, 15), (1670, 10),
                     (29500, 3), (34700, 3), (420, 900), (450, 800)]:
            c[v] = n
        rep = clean.cluster(c)
        self.assertNotEqual(rep[1280], rep[1700])
        self.assertNotEqual(rep[29500], rep[34700])
        self.assertEqual(rep[420], rep[450])
        self.assertEqual(rep[1250], rep[1310])

    def test_classes_match_detects_a_flipped_bit(self):
        f = [3500, 1700] + [430, 430, 430, 1300] * 20 + [430, 40000]
        g = list(f)
        self.assertTrue(clean.classes_match(f, g))
        g[5] = 430  # a "one" space became a "zero"
        self.assertFalse(clean.classes_match(f, g))

    def test_repair_merges_glitches(self):
        f = [9000, 4500, 300, 120, 260, 1690, 560, 560] + [560, 560] * 10 + [560]
        r = normalize.repair_frame(f)
        self.assertEqual(r[2], 680)
        self.assertEqual(len(r) % 2, 0)
        self.assertEqual(r[-1], normalize.TRAIL_GAP)
        with self.assertRaises(normalize.FrameError):
            normalize.repair_frame([500, 500] * 1000000)

    def test_fan_and_swing_tokens(self):
        m, toks = normalize.map_fans(["low", "mid", "high", "auto"])
        self.assertEqual(toks, ["auto", "low", "mid", "high"])
        m, toks = normalize.map_fans(["level1", "level2", "level3", "auto", "turbo"])
        self.assertEqual(toks, ["auto", "1", "2", "3", "turbo"])
        m, toks = normalize.map_fans(["low", "lowMedium", "medium", "mediumHigh", "high", "auto"])
        self.assertEqual(toks, ["auto", "1", "2", "3", "4", "5"])
        m, toks = normalize.map_fans(["quiet", "silent", "low"])
        self.assertIn("silent", toks)  # collision keeps its own name
        m, toks = normalize.map_swings(["stop", "swing"])
        self.assertEqual(toks, ["off", "on"])
        m, toks = normalize.map_swings(["off", "vSwing", "hSwing", "both"])
        self.assertEqual(toks, ["off", "vertical", "horizontal", "both"])

    def test_decoder_separates_bits_next_to_a_lone_long_space(self):
        # SmartIR 1941: 48 x 457 us, 48 x 1462 us and one 4751 us inter-frame space
        bits = [457, 1462] * 24
        f = [4142, 4020] + sum(([579, s] for s in bits), []) + [579, 4751] + [579, 457, 579, 40000]
        g = list(f)
        g[3], g[5] = g[5], g[3]  # swap one 0 and one 1
        self.assertNotEqual(clean.frame_signature(f), clean.frame_signature(g))
        # SmartIR 3641: 853 / 1249 us spaces (ratio 1.46)
        f = sum(([365, 853] for _ in range(30)), []) + [365, 1249, 365, 40000]
        g = sum(([365, 853] for _ in range(30)), []) + [365, 853, 365, 40000]
        self.assertNotEqual(clean.frame_signature(f), clean.frame_signature(g))

    def test_no_state_sends_the_off_frame(self):
        from acpipe.stats import Stats
        def sig(n):  # 8-bit frames as signatures
            return "MH" + "".join("m1" if n >> i & 1 else "m0" for i in range(8))
        cells = [["cool", "", "", float(16 + i), [0]] for i in range(8)]
        # states 16..23 = codes 0x10..0x17; off = 0xA5 far away; the 20-degree cell holds the off frame
        sigs = [sig(0xA5)] + [sig(0x10 + i) for i in range(8)]
        sigs[5] = sig(0xA5)
        t = {"source": "x", "sourceRef": "a", "cells": [list(c) for c in cells], "sigs": list(sigs), "on": None}
        self.assertTrue(clean.check_off_frame(t, Stats()))
        self.assertEqual([c[3] for c in t["cells"]], [16, 17, 18, 19, 21, 22, 23])
        self.assertEqual(len(t["sigs"]), 8)
        # off frame one bit from an ordinary state: the off capture is a state, drop the table
        sigs = [sig(0x10)] + [sig(0x10 + i) for i in range(8)]
        t = {"source": "x", "sourceRef": "b", "cells": [list(c) for c in cells], "sigs": sigs, "on": None}
        self.assertFalse(clean.check_off_frame(t, Stats()))

    def test_duplicate_frame_keys_collapse(self):
        from acpipe.stats import Stats
        t = {"source": "x", "sourceRef": "a", "sigs": ["A", "B", "B", "C", "C"],
             "buttons": [["POWER", "", [1]], ["TEMP_UP", "", [2]], ["TEMP_DOWN", "", [2]],
                         ["", "Cool 24", [3]], ["AC_COOL", "", [3]]]}
        self.assertTrue(clean.dedupe_buttons(t, Stats()))
        self.assertEqual([(b[0], b[1]) for b in t["buttons"]], [("POWER", ""), ("", "Temp"), ("AC_COOL", "")])
        self.assertEqual(t["sigs"], ["A", "B", "C"])
        t = {"source": "x", "sourceRef": "b", "sigs": ["A", "A"], "buttons": [["POWER", "", [1]], ["", "On", [1]]]}
        self.assertFalse(clean.dedupe_buttons(t, Stats()))
        # power keys win (full-state remotes: Power and Temp- at the minimum send one frame)
        t = {"source": "x", "sourceRef": "c", "sigs": ["A", "A", "B", "B"],
             "buttons": [["TEMP_DOWN", "", [1]], ["POWER", "", [1]], ["", "Clean on", [2]], ["", "Clean off", [2]]]}
        self.assertTrue(clean.dedupe_buttons(t, Stats()))
        self.assertEqual([(b[0], b[1]) for b in t["buttons"]], [("POWER", ""), ("", "Clean")])

    def test_duplicate_axis_values_are_dropped(self):
        from acpipe.stats import Stats
        cells, sigs = [], ["OFF"]
        for fan in ("low", "high", "hda"):
            for tmp in (20.0, 21.0):
                cells.append(["cool", fan, "", tmp, [0]])
                sigs.append("%s%g" % ("high" if fan == "hda" else fan, tmp))
        t = {"source": "x", "sourceRef": "a", "cells": cells, "sigs": sigs, "fans": ["low", "high", "hda"],
             "swings": []}
        clean.drop_duplicate_axis_values(t, Stats())
        self.assertEqual(t["fans"], ["low", "high"])
        self.assertEqual(len(t["sigs"]), len(t["cells"]) + 1)

    def test_simple_ac_labels_are_plain(self):
        pl = normalize.plain_label
        self.assertEqual(pl("Swing V Pos1"), "Swing position 1")
        self.assertEqual(pl("Swing H On"), "Horizontal swing on")
        self.assertEqual(pl("Capacity 40"), "Capacity 40%")
        self.assertEqual(pl("Cool 16 Fan1"), "Cool 16° fan 1")
        self.assertEqual(pl("Temp heat 16c"), "Heat 16°")
        self.assertEqual(pl("Cool 64°"), "Cool 18°")       # Fahrenheit preset -> Celsius digits
        self.assertEqual(pl("62°"), "16.5°")               # 0.5 steps keep whole-°F presets distinct
        self.assertEqual(pl("Sleep 10h"), "Sleep 10h")     # not a temperature
        self.assertEqual(pl("FAN Auto"), "Fan auto")
        self.assertEqual(pl("Remote"), "Remote sensor")
        m, toks = normalize.map_swings(["auto", "highest", "middle", "lowest", "swing"])
        self.assertEqual(m["swing"], "vertical")

    # ---- audit rules (docs/review/ac-data-audit.md) ---------------------------------------
    @staticmethod
    def _bits_frame(n, nbits=16):
        f = [9000, 4500]
        for i in range(nbits):
            f += [560, 1690 if (n >> i) & 1 else 560]
        return f + [560, 40000]

    def _table(self, cells):
        """cells: [(mode, fan, swing, temp, code)] -> cleaned-looking table (alphabet + symbols)."""
        alpha = [560, 1690, 4500, 9000, 40000]
        idx = {v: i for i, v in enumerate(alpha)}
        sym = lambda n: [idx[v] for v in self._bits_frame(n)]
        out = {"source": "x", "sourceRef": "t", "kind": "table", "alphabet": alpha, "fahrenheit": False,
               "off": sym(0xFFFF), "on": None, "cells": [], "sigs": ["OFF"]}
        for m, fa, sw, tp, code in cells:
            out["cells"].append([m, fa, sw, tp, sym(code)])
            out["sigs"].append("S%d" % code)
        out["fans"] = sorted({c[1] for c in out["cells"] if c[1]})
        out["swings"] = sorted({c[2] for c in out["cells"] if c[2]})
        return out

    def test_two_modes_never_share_a_frame(self):
        from acpipe.stats import Stats
        cells = [("cool", "", "", float(tp), 0x100 + tp) for tp in range(16, 20)]
        cells += [("auto", "", "", None, 0x100 + 16)]                 # fake Auto = Cool 16
        cells += [("heat", "", "", float(tp), 0x200 + tp) for tp in range(16, 20)]
        cells += [("dry", "", "", 18.0, 0x200 + 17), ("dry", "", "", 19.0, 0x300)]  # one shared pair
        t = self._table(cells)
        clean.two_modes_one_frame(t, Stats())
        modes = sorted({c[0] for c in t["cells"]})
        self.assertEqual(modes, ["cool", "dry", "heat"])
        self.assertNotIn(("heat", 17.0), [(c[0], c[3]) for c in t["cells"]])
        self.assertNotIn(("dry", 18.0), [(c[0], c[3]) for c in t["cells"]])
        self.assertEqual(len(t["sigs"]), len(t["cells"]) + 1)

    def test_dead_options_per_mode(self):
        from acpipe.stats import Stats
        cells = []
        for fa in ("auto", "low", "high"):
            for tp in range(16, 21):
                code = 0x400 + tp + ({"auto": 0, "low": 0x10, "high": 0x20}[fa])
                cells.append(("cool", fa, "", float(tp), code))
                cells.append(("dry", fa, "", float(tp), 0x500 + tp))      # fan dead in dry
        cells.append(("cool", "auto", "", 15.0, 0x400 + 16))             # clamped edge 15 = 16
        t = self._table(cells)
        clean.dead_options_per_mode(t, Stats())
        dry = [c for c in t["cells"] if c[0] == "dry"]
        self.assertEqual({c[1] for c in dry}, {""})
        self.assertEqual(len(dry), 5)
        self.assertNotIn(15.0, [c[3] for c in t["cells"] if c[0] == "cool"])

    def test_layout_outliers_and_glitches(self):
        from acpipe import structure
        from acpipe.stats import Stats
        cells = [["cool", "", "", float(16 + i), self._bits_frame(0x1000 + i, 32)] for i in range(12)]
        lost = self._bits_frame(0x1000, 32)
        del lost[10:12]                                                  # a lost bit
        cells.append(["cool", "", "", 28.0, lost])
        spiky = self._bits_frame(0x1001, 32)
        spiky[5:6] = [800, 200, 690]                                     # a 200 us spike in a space
        cells[1][4] = spiky
        t = {"source": "x", "sourceRef": "t", "kind": "table", "off": self._bits_frame(0, 32), "on": None,
             "cells": cells}
        structure.glitch_merge(t, Stats())
        f = self._bits_frame(0x1001, 32)
        self.assertEqual(t["cells"][1][4], f[:5] + [1690] + f[6:])      # space + spike + space
        # layout check runs on cleaned frames (alphabet + symbols)
        alpha = sorted({v for c in t["cells"] for v in c[4]} | set(t["off"]))
        ix = {v: i for i, v in enumerate(alpha)}
        t["alphabet"] = alpha
        t["sigs"] = ["off"] + ["s"] * len(t["cells"])
        for c in t["cells"]:
            c[4] = [ix[v] for v in c[4]]
        t["off"] = [ix[v] for v in t["off"]]
        self.assertTrue(structure.layout_outliers(t, Stats()))
        self.assertNotIn(28.0, [c[3] for c in t["cells"]])
        self.assertIn(17.0, [c[3] for c in t["cells"]])
        self.assertEqual(len(t["sigs"]), len(t["cells"]) + 1)

    def test_audit_gate_fires(self):
        """The build gate must catch every certain class it names: on the frozen audit (pack 9a02)
        and on one synthetic row per class."""
        import tempfile
        from acpipe import audit
        from acpipe.corrections import BASELINE
        if os.path.isdir(BASELINE):
            got = {g for g, *_ in audit.gate(BASELINE)}
            for g in ("temperature-not-as-labelled", "layout-outlier", "two-modes-one-frame",
                      "state-switches-off-or-toggles", "toggle-without-power-on", "off-is-on-state"):
                self.assertIn(g, got)
        hdr = "hash\tref\tsource\tcell\tclass\tcertainty\torigin\tproblem\tfix\n"
        rows = {
            "power.tsv": [("off", "off-equals-state", "certain"), ("off", "toggle-without-power-on", "certain (decoded)"),
                          ("off", "off-is-on-state", "certain (decoded)")],
            "wrong-state.tsv": [("cool/-/-/24", "same-frame-mode", "certain"), ("cool/-/-/24", "temp", "certain (decoded)"),
                                ("cool/-/-/25", "sends-off", "certain (decoded)"), ("cool/-/-/26", "temp", "heuristic-strong")],
            "dead-frames.tsv": [("cool/-/-/27", "malformed", "certain"), ("cool/-/-/28", "glitch", "likely")],
        }
        with tempfile.TemporaryDirectory() as d:
            for name, rs in rows.items():
                with open(os.path.join(d, name), "w", encoding="utf-8") as f:
                    f.write(hdr)
                    for cell, cls, cert in rs:
                        f.write("h\tb/h\tx:t\t%s\t%s\t%s\tgeneric\tp\tf\n" % (cell, cls, cert))
            got = sorted(g for g, *_ in audit.gate(d))
        self.assertEqual(got, sorted(["off-equals-state", "toggle-without-power-on", "off-is-on-state",
                                      "two-modes-one-frame", "temperature-not-as-labelled",
                                      "state-switches-off-or-toggles", "layout-outlier"]))

    def test_corrections_apply(self):
        from acpipe import corrections
        from acpipe.stats import Stats
        cells = [("cool", "", "", float(tp), 0x100 + tp) for tp in range(16, 21)]
        cells += [("heat", "", "", float(tp), 0x200 + tp) for tp in range(16, 21)]
        t = self._table(cells)
        corrections._CACHE = {"x:t": [
            {"op": "relabel_temp", "cell": "cool/-/-/%d" % tp, "to": tp + 2, "unit": "C", "why": "shift"}
            for tp in range(16, 21)] + [
            {"op": "relabel_mode", "cell": "heat/-/-/18", "to": "cool", "why": "decoded cool"},
            {"op": "power_toggle", "why": "toggle"}]}
        try:
            self.assertTrue(corrections.apply(t, Stats()))
        finally:
            corrections._CACHE = None
        cool = sorted(c[3] for c in t["cells"] if c[0] == "cool")
        self.assertEqual(cool, [18.0, 19.0, 20.0])          # 19/20 would leave the range: dropped
        self.assertNotIn(("heat", 18.0), [(c[0], c[3]) for c in t["cells"]])  # target cool/18 held
        self.assertEqual(t["on"], t["off"])
        self.assertEqual(len(t["sigs"]), len(t["cells"]) + 2)

    def test_dead_temperatures_are_trimmed(self):
        from acpipe.stats import Stats
        cells, sigs = [], ["OFF"]
        for tmp in range(10, 31):
            cells.append(["cool", "auto", "", float(tmp), [0]])
            sigs.append("A" if tmp <= 18 else "T%d" % tmp)
        for tmp in range(16, 31):
            cells.append(["dry", "", "", float(tmp), [0]])
            sigs.append("D")
        t = {"cells": cells, "sigs": sigs, "on": None}
        clean.trim_dead_temperatures(t, Stats())
        self.assertEqual(min(c[3] for c in t["cells"] if c[0] == "cool"), 18.0)
        self.assertEqual([c[3] for c in t["cells"] if c[0] == "dry"], [None])
        self.assertEqual(len(t["sigs"]), len(t["cells"]) + 1)

    def test_held_button_repeats_collapse(self):
        from acpipe.stats import Stats
        fr = [9000, 4500] + [560, 1690, 560, 560] * 16 + [560, 7000]
        held = fr * 6
        held[-1] = 40000
        one = fr[:-1] + [40000]
        t = {"kind": "buttons", "buttons": [["POWER", "", list(held)], ["TEMP_UP", "", list(one)]]}
        clean.collapse_repeats(t, Stats())
        self.assertEqual(t["buttons"][0][2], one)
        # most states with two copies (one truncated capture): the protocol, kept
        two = fr * 2
        two[-1] = 40000
        t = {"kind": "buttons", "buttons": [["POWER", "", list(two)], ["A", "", list(two)], ["B", "", list(one)]]}
        clean.collapse_repeats(t, Stats())
        self.assertEqual(t["buttons"][0][2], two)
        # every state with exactly two copies: that is the protocol, kept
        two = fr * 2
        two[-1] = 40000
        t = {"kind": "buttons", "buttons": [["POWER", "", list(two)], ["TEMP_UP", "", list(two)]]}
        clean.collapse_repeats(t, Stats())
        self.assertEqual(t["buttons"][0][2], two)

    def test_transmit_rule(self):
        from acpipe.merge import transmit_ok
        self.assertTrue(transmit_ok([500, 500] * 400))                  # 400 ms
        self.assertFalse(transmit_ok([500, 500] * 300 + [500, 7000] * 2 + [500, 500] * 300))
        self.assertTrue(transmit_ok([500, 500] * 300 + [500, 20000] + [500, 500] * 300))

    def test_tokens_are_reviewed(self):
        m, toks = normalize.map_fans(["auto", "low", "mid", "high", "hight", "-"])
        self.assertEqual(toks, ["auto", "low", "mid", "high"])
        self.assertEqual(m["-"], "")
        self.assertTrue(normalize.token_allowed("fans", "breeze"))
        self.assertFalse(normalize.token_allowed("fans", "sparkle"))
        m, toks = normalize.map_swings(["off", "up off", "left-swing"])
        self.assertTrue(all(normalize.token_allowed("swings", x) for x in toks))

    def test_brands(self):
        b = normalize.Brands()
        self.assertEqual(b.resolve("Dalkin")[0]["slug"], "daikin")
        self.assertEqual(b.resolve("Mitsubishi Electric ")[0]["slug"], "mitsubishi-electric")
        self.assertEqual(b.resolve("Ggeneral Electric")[0]["slug"], "ge")
        self.assertEqual([x["slug"] for x in b.resolve("Gree / Tosot")], ["gree", "tosot"])
        self.assertEqual(b.resolve("格力")[0]["slug"], "gree")


def _bytes_lsb(frame):
    """Pulse-distance bytes (LSB first) of the data bits after the first header."""
    p = clean.bit_params(frame)
    cls = clean.bit_classes(frame, p)
    bits = [cls[i] for i in range(1, len(cls), 2) if cls[i] in "01" and cls[i - 1] == "m"]
    out = []
    for i in range(0, len(bits) - 7, 8):
        out.append(sum((1 << k) for k in range(8) if bits[i + k] == "1"))
    return out


class Data(unittest.TestCase):
    @unittest.skipUnless(os.path.isdir(os.path.join(WORK, "norm")), "no work/norm data (run build.py build)")
    def test_complement_pairs_survive_cleaning(self):
        """Frames whose captured bytes carry byte/complement pairs (Midea/Coolix family) keep them
        after cleaning: a protocol-level proof that cleaning did not flip bits."""
        import collections
        checked = 0
        path = os.path.join(WORK, "norm", "smartir.jsonl")
        if not os.path.exists(path):
            self.skipTest("no smartir data")
        st = __import__("acpipe.stats", fromlist=["Stats"]).Stats()
        with open(path) as f:
            for line in f:
                t = json.loads(line)
                frames = [t["off"]] + [c[4] for c in t["cells"]]
                b = _bytes_lsb(frames[0])
                if len(b) < 6 or any(b[i] ^ b[i + 1] != 0xFF for i in range(0, 6, 2)):
                    continue
                orig = {i: fr for i, fr in enumerate(frames)}
                t2 = json.loads(line)
                self.assertTrue(clean.clean_table(t2, st))
                al = t2["alphabet"]
                cleaned = [[al[x] for x in t2["off"]]] + [[al[x] for x in c[4]] for c in t2["cells"]]
                for o, c in zip([orig[0]], cleaned[:1]):
                    self.assertEqual(_bytes_lsb(o), _bytes_lsb(c))
                ok = 0
                for c in cleaned:
                    bb = _bytes_lsb(c)
                    if len(bb) >= 6 and all(bb[i] ^ bb[i + 1] == 0xFF for i in range(0, 6, 2)):
                        ok += 1
                self.assertGreaterEqual(ok, 0.95 * len(cleaned), t["sourceRef"])
                checked += 1
                if checked >= 6:
                    break
        self.assertGreater(checked, 0)

    @unittest.skipUnless(os.path.exists(os.path.join(WORK, "merged.json")), "no merged data")
    def test_transmit_budget_violators_rank_last(self):
        from acpipe.merge import table_frames_us, transmit_ok
        with open(os.path.join(WORK, "merged.json")) as f:
            merged = json.load(f)
        sets = merged["codesets"]
        for h, cs in sets.items():
            self.assertEqual(bool(cs.get("transmitRisk")), not all(transmit_ok(x) for x in table_frames_us(cs)), h)
        for b in merged["brands"]:
            flags = [bool(sets[h].get("transmitRisk")) for h in b["codesets"]]
            if True in flags:
                self.assertTrue(all(flags[flags.index(True):]), b["slug"])

    @unittest.skipUnless(os.path.exists(os.path.join(WORK, "merged.json")), "no merged data")
    def test_brand_order_follows_evidence_tiers(self):
        """Per brand: transmit-rule violators last; before them stateful code sets by audit trust
        class (1 confirmed, 2 consistent but unverified, 3 findings remain), simple remotes after;
        inside one trust class own code sets by tier (captured / validated, then partial /
        unvalidated, then capped) and family code sets after the own non-capped ones."""
        with open(os.path.join(WORK, "merged.json")) as f:
            merged = json.load(f)
        sets = merged["codesets"]
        n_checked = 0
        for b in merged["brands"]:
            ok = [h for h in b["codesets"] if not sets[h]["transmitRisk"]]
            self.assertEqual(ok, b["codesets"][:len(ok)], b["slug"])
            klass = [sets[h].get("trust", 2) if sets[h]["kind"] == "table" else 4 for h in ok]
            self.assertEqual(klass, sorted(klass), b["slug"])
            fam = set(b.get("family", []))
            pos = {h: i for i, h in enumerate(b["codesets"])}
            for k in set(klass):
                group = [h for h, kk in zip(ok, klass) if kk == k]
                own = [sets[h] for h in group if h not in fam]
                tiers = [cs["tier"] for cs in own]
                self.assertEqual(tiers, sorted(tiers, reverse=True), (b["slug"], k))
                last_own_ok = max([pos[cs["hash"]] for cs in own if cs["tier"] >= 2], default=-1)
                for h in group:
                    if h in fam:
                        self.assertGreater(pos[h], last_own_ok, (b["slug"], k))
            n_checked += 1
        self.assertGreater(n_checked, 300)
        capped = [cs for cs in sets.values() if cs.get("capped")]
        self.assertTrue(capped and all(cs["evidence"] != "captured" for cs in capped))

    @unittest.skipUnless(os.path.exists(os.path.join(WORK, "merged.json")), "no merged data")
    def test_pack_is_deterministic_and_refs_unique(self):
        with open(os.path.join(WORK, "merged.json")) as f:
            merged = json.load(f)
        a, entries, _, _ = pack.build(merged)
        b, _, _, _ = pack.build(json.loads(json.dumps(merged)))
        self.assertEqual(a, b)
        refs = [e[0] for e in entries]
        self.assertEqual(len(refs), len(set(refs)))
        if os.path.exists(PACK_PATH):
            with open(PACK_PATH, "rb") as f:
                self.assertEqual(f.read(), a, "pack on disk is stale: run build.py pack")
        self.assertLess(len(a), 6 * 1024 * 1024)


if __name__ == "__main__":
    unittest.main(verbosity=1)
