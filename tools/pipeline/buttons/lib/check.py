"""Stage 7: Python-side sanity checks on the installed pack (fast; catches problems before Gradle)."""
from __future__ import annotations

import collections
import os

from . import keys, packread
from .common import PACK_PATH, WORK, log, read_json
from .pack import ref_of


def _longest_part(p, a, b):
    """Longest part of pattern p[a:b] (ending on an OFF) after the send engine's split rule: while a part's
    signal (final gap excluded) exceeds 450 ms, split it at its longest OFF gap of at least 10 ms."""
    signal = sum(p[a:b - 1])
    if signal <= 450_000:
        return signal
    g = -1
    for i in range(a + 1, b - 1, 2):
        if p[i] >= 10_000 and (g < 0 or p[i] > p[g]):
            g = i
    if g < 0:
        return signal
    return max(_longest_part(p, a, g + 1), _longest_part(p, g + 1, b))


def run():
    ok = True

    def expect(cond, msg):
        nonlocal ok
        if not cond:
            ok = False
            log("CHECK FAILED: " + msg)

    with open(PACK_PATH, "rb") as f:
        data = f.read()
    counts = packread.verify(data)
    r = packread.Reader(data)
    sets = {}
    for c in r.categories():
        for bi in range(c["first_brand"], c["first_brand"] + c["brands"]):
            b = r.brand(bi)
            sets[(c["id"], b["id"])] = [r.codeset(i) for i in range(b["first"], b["first"] + b["count"])]
    # refs are content-derived: recompute them from the decoded content
    packed = read_json(os.path.join(WORK, "packed.json.gz"))
    for cat, brands in packed.items():
        for b in brands:
            got = sets.get((cat, b["id"]), [])
            expect(len(got) == len(b["sets"]), f"{cat}/{b['id']} code set count")
            for s, cs in zip(b["sets"], got):
                btns = r.buttons(cs["body"])
                expect(ref_of(cat, b["id"], btns) == cs["ref"], f"ref of {cs['title']} is not content-derived")
                # transmit budget: a raw short press must fit 450 ms per transmit() call, unless OFF gaps
                # of 10 ms+ split it (the engine's rule) into parts that each fit
                for k, l, c in btns:
                    if c[0] == "R":
                        worst = _longest_part(c[2], 0, len(c[2]))
                        expect(worst <= 450_000, f"{cs['title']} {k or l}: short press {worst // 1000} ms "
                                                 f"exceeds the 450 ms call budget")
                # no RC5 remote with bit-reversed command numbers (IRext generator defect, fixed in merge)
                d = {k: c for k, _, c in btns if c[0] == "P" and c[1] == "RC5"}
                digs = [d.get(f"DIGIT_{i}", ["", "", {}])[2].get("F") for i in range(1, 10)]
                expect(digs != [32, 16, 48, 8, 40, 24, 56, 4, 36], f"{cs['title']}: bit-reversed RC5 digits")

    def first(cat, brand):
        lst = sets.get((cat, brand)) or []
        return {k: c for k, _, c in r.buttons(lst[0]["body"])} if lst else {}

    s = first("tv", "samsung")
    expect(s.get("POWER") == ["P", "NECx2", {"D": 7, "F": 2, "S": 7}], f"Samsung POWER {s.get('POWER')}")
    for k, f in (("VOL_UP", 7), ("VOL_DOWN", 11), ("MUTE", 15), ("APP_NETFLIX", 243), ("APP_PRIME_VIDEO", 244),
                 ("HOME", 121), ("POWER_ON", 153), ("POWER_OFF", 152), ("APP_YOUTUBE", 250)):
        expect(s.get(k, ["", "", {}])[2].get("F") == f, f"Samsung {k} {s.get(k)}")
    # grade-A YouTube codes (docs/research/app-keys-round2.md section 1) on first sets with that layout
    for cat, bid, want in (("tv", "sony", ["P", "Sony15", {"D": 196, "F": 71}]),
                           ("tv", "hisense", ["P", "NEC1", {"D": 0, "F": 170, "S": 191}]),
                           ("tv", "tcl", ["P", "RCA-38", {"D": 15, "F": 226}]),
                           ("tv", "roku", ["P", "NEC1", {"D": 234, "F": 86, "S": 199}]),
                           ("tv", "philips", ["P", "RC6", {"D": 0, "F": 121}]),
                           ("tv", "panasonic", ["P", "Panasonic", {"D": 128, "F": 236, "S": 9}])):
        got = first(cat, bid).get("APP_YOUTUBE")
        expect(got == want, f"{bid} first set YouTube {got}, expected {want}")
    # round-1 rows that round 2 contradicts must not survive under the wrong key
    for (cat, bid), lst in sets.items():
        for cs in lst:
            for k, l, c in r.buttons(cs["body"]):
                if c[0] != "P":
                    continue
                p = c[2]
                fam = (c[1], p.get("D"), p.get("S"))
                bad = ((bid == "lg" and fam[:2] == ("NEC1", 4) and p["F"] == 177 and l == "Live TV")
                       or (bid == "tcl" and fam[:2] == ("RCA-38", 15) and ((k == "APPS" and p["F"] == 236)
                                                                           or (k == "VOICE" and p["F"] == 92)))
                       or (bid == "hisense" and fam == ("NEC1", 0, 191) and k == "APP_YOUTUBE" and p["F"] == 90)
                       or (fam == ("NEC1", 2, 125) and k == "APP_HULU" and p["F"] == 165)
                       or (bid == "sharp" and fam == ("NEC1", 0, 127) and k == "APP_YOUTUBE" and p["F"] == 5))
                expect(not bad, f"{cs['title']} {k or l} {c}: contradicted by app-keys-round2.md section 9")
    # LG 67 opens Settings on webOS: the table files it under SETTINGS, never HOME (native NetCast captures keep Home)
    from .merge import load_app_keys
    lg_rows = load_app_keys().get(("lg", "NEC|D=4"), {})
    expect(lg_rows.get("HOME", [["", "", {}]])[0][2].get("F") != 67, f"LG table HOME {lg_rows.get('HOME')}")
    expect(lg_rows.get("SETTINGS", [["", "", {}]])[0][2].get("F") == 67, f"LG table SETTINGS {lg_rows.get('SETTINGS')}")
    lg = first("tv", "lg")
    expect(lg.get("POWER") == ["P", "NEC1", {"D": 4, "F": 8}], f"LG POWER {lg.get('POWER')}")
    expect(lg.get("APP_NETFLIX", ["", "", {}])[2].get("F") == 86, "LG Netflix")
    sony = first("tv", "sony")
    expect(sony.get("POWER") == ["P", "Sony12", {"D": 1, "F": 21}], f"Sony POWER {sony.get('POWER')}")
    expect(s.get("APP_DISNEY", ["", "", {}])[2].get("F") == 223, f"Samsung Disney+ {s.get('APP_DISNEY')}")
    tv_brands = [r.brand(i)["id"] for c in r.categories() if c["id"] == "tv"
                 for i in range(c["first_brand"], c["first_brand"] + c["brands"])]
    # data-audit regressions (docs/review/tv-data-audit.md)
    from .merge import FUNC_BITS
    from .normalize import family_of
    merged = read_json(os.path.join(WORK, "merged.json.gz"))["categories"]
    weights = {(cat, b["id"]): b.get("family_weights", {}) for cat, bl in merged.items() for b in bl}
    # Philips Tubi RC6 180 is a US-remote key (Search on EU TP Vision remotes): only where a US capture has it
    for b in merged.get("tv", []):
        for cs in b["codesets"] if b["id"] == "philips" else []:
            if any(k == "APP_TUBI" and c[0] == "P" and c[1] == "RC6" and c[2].get("F") == 180 for k, l, c in cs["buttons"]):
                expect(any("5766" in f for f in cs["files"]), f"{cs['title']}: Tubi 180 without a US 5766 capture")
    for (cat, bid), lst in sets.items():
        for i, cs in enumerate(lst):
            btns = r.buttons(cs["body"])
            fams = collections.Counter(family_of(c) for k, l, c in btns if c[0] == "P")
            dom = fams.most_common(1)[0][0] if fams else None
            ones = collections.Counter()
            for k, l, c in btns:
                if c[0] != "P":
                    continue
                p = c[2]
                expect(not (p.get("D") == 234 and p.get("S") in (194, 199) and p.get("F", 0) >= 128),
                       f"{cs['title']} {k or l}: Roku repeat-frame code F={p.get('F')}")
                w = FUNC_BITS.get(c[1])
                if w and p.get("F") == (1 << w) - 1:
                    ones[(family_of(c), p.get("F"))] += 1 if k else 0
                    expect(not (c[1] == "RC5" and p.get("D") == 31 and dom != "RC5|D=31"),
                           f"{cs['title']} {k or l}: IRext placeholder RC5 D=31 F=63 off the set's address")
            expect(all(v <= 1 for v in ones.values()), f"{cs['title']}: one all-ones placeholder code under two keys")
            if cat == "tv" and i == 0:
                rank = tv_brands.index(bid)
                keys0 = {k for k, l, c in btns}
                expect(rank >= 100 or "POWER" in keys0, f"TV brand #{rank + 1} {bid}: first set has no POWER")
                wt = weights.get((cat, bid), {})
                if rank < 30 and wt and dom:
                    expect(wt.get(dom, 0) * 2 >= max(wt.values()),
                           f"TV brand #{rank + 1} {bid}: first set {dom} is not a main family of the brand {wt}")
    expect(tv_brands[:3] == ["samsung", "lg", "sony"], f"TV brand order {tv_brands[:5]}")
    # determinism across processes (different hash seeds): rebuild in a subprocess and compare bytes
    import subprocess
    import sys
    import tempfile
    from .common import HERE
    with tempfile.TemporaryDirectory() as td:
        tmp = os.path.join(td, "rebuild.pack")
        r2 = subprocess.run([sys.executable, "-I", os.path.join(HERE, "build.py"), "pack", "--out", tmp],
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        if r2.returncode != 0 or not os.path.exists(tmp):
            expect(False, "rebuild in a subprocess failed: " + r2.stdout.decode(errors="replace")[-500:])
        else:
            with open(tmp, "rb") as f:
                again = f.read()
            expect(again == data, "pack is not reproducible across processes")
            if again != data:
                r3 = packread.Reader(again)
                a = {r.codeset(i)["ref"] for i in range(sum(c["sets"] for c in r.categories()))}
                b = {r3.codeset(i)["ref"] for i in range(sum(c["sets"] for c in r3.categories()))}
                expect(a == b, f"refs differ across processes ({len(a ^ b)} refs)")
    log(f"check: {counts['codesets']} code sets verified, " + ("all checks passed" if ok else "FAILURES"))
    return ok
