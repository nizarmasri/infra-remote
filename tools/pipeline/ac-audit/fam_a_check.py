"""Self-check of the group-A family decoders (fam_a.py) against every table of the export.

    python3 -I tools/pipeline/ac-audit/fam_a_check.py

For each family: tables matched (by source class), checksum / integrity pass rate, per table the
agreement of decoded mode / temperature / fan / swing / power with the labels, the off frame and
separate power-on frame decodes, temperature unit, whole-table temperature offsets, and the first
disagreeing cells. Gate per family (decoder trusted only if it passes): on captured tables the
integrity check passes on >= 97 % of state frames, and mode and temperature agree on >= 95 % of
states in at least two captured tables.

Writes work/fam_a_check.txt (the full output) and work/fam_a_results.json (per table, machine
readable, every disagreeing cell).
"""
import json
import os
import sys
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import common  # noqa: E402
import fam_a  # noqa: E402
import load  # noqa: E402

CAPTURED = ("smartir", "smartir_lit", "flipper_irdb")


def src_class(p):
    s = p.get("primarySource")
    if s in CAPTURED:
        return "captured"
    if s == "irext":
        return "decoded"
    if s == "gen":
        return "generated"
    return s or "?"


def num_label(tok, order):
    """Position of a fan token in a ladder, for comparing numbered labels with named levels."""
    return order.index(tok) if tok in order else None


FAN_LADDER = ["quiet", "low", "mid", "high", "turbo"]


def fan_semantic(label, dec, fans):
    """True / False / None (not comparable) for a fan label vs a decoded normalised fan."""
    if not label or dec is None:
        return None
    if label == dec:
        return True
    if label == "auto" or dec == "auto":
        return False
    if label.isdigit():
        return None  # numbered labels: judged by consistency only
    if dec.isdigit() or dec not in FAN_LADDER or label not in FAN_LADDER:
        return None
    return False


def main():
    head, rows = load.codesets()
    prov, _ = load.provenance()
    be = load.brand_entries()
    out_lines = []

    def w(s=""):
        out_lines.append(s)

    w("fam_a_check: pack %s" % head.get("sha256"))
    results = {}
    by_family = defaultdict(list)
    for r in rows:
        t = common.Table(r)
        fam, var = fam_a.identify(t)
        if not fam:
            continue
        by_family[fam.name].append((t, fam, var))

    for fam in fam_a.FAMILIES:
        items = by_family.get(fam.name, [])
        w("")
        w("=" * 100)
        w("FAMILY %s%s: %d tables" % (fam.name, "" if fam.gated else " (gated=False)", len(items)))
        w("  layout: " + fam.note)
        cls = Counter(src_class(prov[t.hash]) for t, _, _ in items)
        w("  by source class: %s" % dict(cls))
        w("  variants: %s" % dict(Counter(v for _, _, v in items)))
        cap_ok = cap_n = 0
        all_ok = all_n = 0
        good_cap_tables = []
        for t, f, var in items:
            p = prov[t.hash]
            sc = src_class(p)
            brands = [e["brandName"] for e in be.get(t.hash, [])]
            rec = {"hash": t.hash, "family": fam.name, "variant": var, "source": load.short_src(p),
                   "class": sc, "brands": brands[:6], "states": len(t.states),
                   "fahrenheit": t.row["fahrenheit"], "disagree": []}
            cnt = Counter()
            fan_map = defaultdict(Counter)
            swing_map = defaultdict(Counter)
            offsets = Counter()
            dis = []
            decoded = {}
            # modes whose cells all decode to one temperature while the labels vary: the protocol
            # (or the remote) does not carry the temperature there (placeholder / forced value)
            per_mode = defaultdict(lambda: [set(), set()])
            per_slice = defaultdict(lambda: [set(), set()])
            for s in t.states:
                if s[4] not in decoded:
                    try:
                        decoded[s[4]] = f.decode(t, s[4])
                    except Exception as e:
                        decoded[s[4]] = {"error": repr(e)}
                d = decoded[s[4]]
                if s[3] is not None and d and "error" not in d and d.get("temp") is not None:
                    per_mode[s[0]][0].add(s[3])
                    per_mode[s[0]][1].add(d["temp"])
                    per_slice[(s[0], s[1])][0].add(s[3])
                    per_slice[(s[0], s[1])][1].add(d["temp"])
            placeholder_modes = set(m for m, (labs, decs) in per_mode.items()
                                    if len(labs) >= 2 and len(decs) == 1)
            placeholder_slices = set(k for k, (labs, decs) in per_slice.items()
                                     if len(labs) >= 3 and len(decs) == 1)
            for s in t.states:
                m, fl, sw, temp, fid = s
                if fid not in decoded:
                    try:
                        decoded[fid] = f.decode(t, fid)
                    except Exception as e:  # keep going, record it
                        decoded[fid] = {"error": repr(e)}
                d = decoded[fid]
                cnt["states"] += 1
                if d is None or "error" in d:
                    cnt["undecodable"] += 1
                    dis.append((t.label(s), "undecodable", d and d.get("error"), ""))
                    continue
                cnt["checked"] += 1 if d.get("checked", True) else 0
                cnt["ok"] += 1 if d["ok"] else 0
                if not d["ok"]:
                    dis.append((t.label(s), "integrity", d.get("note", ""), d["raw"]))
                if d["kind"] in ("off", "command"):
                    cnt["kind_" + d["kind"]] += 1
                    dis.append((t.label(s), "kind=" + d["kind"], d.get("note", ""), d["raw"]))
                # power
                if d["power"] is False:
                    cnt["power_bad"] += 1
                else:
                    cnt["power_ok"] += 1
                # mode
                dm = d["mode"]
                if dm is not None:
                    if dm == m or (dm == "auto/fan" and m in ("auto", "fan")):
                        cnt["mode_ok"] += 1
                    else:
                        cnt["mode_bad"] += 1
                        dis.append((t.label(s), "mode", "decoded %s" % dm, d["raw"]))
                # temperature
                if temp is not None and d["temp"] is not None:
                    unit = "F" if t.row["fahrenheit"] else "C"
                    if d["unit"] != unit:
                        cnt["unit_bad"] += 1
                    dt = d["temp"]
                    if d["unit"] != unit:
                        dt = dt * 9.0 / 5.0 + 32.0 if unit == "F" else (dt - 32.0) * 5.0 / 9.0
                    off = round(dt - temp, 1)
                    offsets[off] += 1
                    tol = 0.01 if d["unit"] == unit else (1.0 if unit == "F" else 0.56)
                    if abs(off) <= tol:
                        cnt["temp_ok"] += 1
                        if d["unit"] != unit:
                            cnt["temp_ok_after_conversion"] += 1
                    elif m == "fan" or m in placeholder_modes or (m, fl) in placeholder_slices:
                        # a fixed placeholder temperature (fan mode, or a mode whose cells all carry
                        # one temperature): dead temperature steps, not a wrong state
                        cnt["temp_fanmode"] += 1
                        dis.append((t.label(s), "temp(placeholder)", "decoded %s%s" % (d["temp"], d["unit"]),
                                    d["raw"]))
                    else:
                        cnt["temp_bad"] += 1
                        dis.append((t.label(s), "temp", "decoded %s%s" % (d["temp"], d["unit"]), d["raw"]))
                elif temp is not None:
                    cnt["temp_na"] += 1
                # fan / swing consistency
                if fl:
                    fan_map[(m, fl)][d["fan_raw"]] += 1
                    sem = fan_semantic(fl, d["fan"], t.row["fans"])
                    if sem is True:
                        cnt["fan_sem_ok"] += 1
                    elif sem is False:
                        cnt["fan_sem_bad"] += 1
                if sw:
                    swing_map[(m, sw)][d["swing_raw"]] += 1
            # fan / swing: per (mode, label) majority code; a mode whose labels share one code has
            # dead options there; the reference code of a label is its majority over the modes in
            # which the axis is alive; a cell whose code differs from its label's reference (in a
            # live mode) is a disagreement. Naming against the decoder's level names is info only.
            def judge(axis_map, key_of, raw_of, what, okk, badk, deadk):
                major = {k: v.most_common(1)[0][0] for k, v in axis_map.items()}
                dead = set(k for k in major
                           if sum(1 for k2, v2 in major.items() if k2[0] == k[0] and v2 == major[k]) > 1)
                ref_count = defaultdict(Counter)
                for k, v in axis_map.items():
                    if k not in dead:
                        ref_count[k[1]].update(v)
                ref = {lab: c.most_common(1)[0][0] for lab, c in ref_count.items()}
                for s in t.states:
                    m, fl, sw, temp, fid = s
                    lab = key_of(s)
                    d = decoded.get(fid)
                    if not lab or not d or "error" in d:
                        continue
                    if (m, lab) in dead:
                        cnt[deadk] += 1
                        continue
                    r0 = ref.get(lab, major.get((m, lab)))
                    if raw_of(d) == r0:
                        cnt[okk] += 1
                    else:
                        cnt[badk] += 1
                        dis.append((t.label(s), what, "decoded %s (raw %s), label's reference raw %s"
                                    % (d[what], raw_of(d), r0), d["raw"]))
                return major, dead, ref

            fan_major, fan_dead, fan_ref = judge(fan_map, lambda s: s[1], lambda d: d["fan_raw"],
                                                 "fan", "fan_ok", "fan_bad", "fan_dead")
            swing_major, swing_dead, swing_ref = judge(swing_map, lambda s: s[2],
                                                       lambda d: d["swing_raw"], "swing",
                                                       "swing_ok", "swing_bad", "swing_dead")
            dead_fans = sorted("%s/%s" % k for k in fan_dead)
            dead_swings = sorted("%s/%s" % k for k in swing_dead)
            # off / power-on frames
            def any_decode(fid):
                """Decode with this family, else with any other group-A family (noted)."""
                try:
                    d0 = f.decode(t, fid)
                except Exception as e:
                    return {"error": repr(e)}
                if d0 is not None:
                    return d0
                for f2 in fam_a.FAMILIES:
                    if f2 is f:
                        continue
                    try:
                        d2 = f2.decode(t, fid)
                    except Exception:
                        d2 = None
                    if d2 is not None:
                        d2 = dict(d2)
                        d2["note"] = ("decoded as %s; " % f2.name) + d2.get("note", "")
                        return d2
                return None

            doff = any_decode(t.off)
            dpon = any_decode(t.power_on) if t.power_on >= 0 else None
            n = cnt["states"]
            rec.update(counts=dict(cnt), fan_map={"%s/%s" % k: dict(v) for k, v in fan_map.items()},
                       swing_map={"%s/%s" % k: dict(v) for k, v in swing_map.items()},
                       temp_offsets={str(k): v for k, v in offsets.items()},
                       dead_fans=dead_fans, dead_swings=dead_swings,
                       off=doff, power_on=dpon, disagree=dis)
            # constant offset
            tot = sum(offsets.values())
            const = None
            if tot:
                o, c = offsets.most_common(1)[0]
                if abs(o) > 0.01 and c >= 0.9 * tot:
                    const = o
            rec["const_offset"] = const
            results[t.hash] = rec
            integ = cnt["ok"] / float(n) if n else 0.0
            mt = cnt["mode_ok"] + cnt["mode_bad"]
            tt = cnt["temp_ok"] + cnt["temp_bad"]
            mode_rate = cnt["mode_ok"] / float(mt) if mt else None
            temp_rate = cnt["temp_ok"] / float(tt) if tt else None
            if sc == "captured":
                cap_ok += cnt["ok"]
                cap_n += n - cnt["undecodable"]
                if (mode_rate is None or mode_rate >= 0.95) and (temp_rate is None or temp_rate >= 0.95) \
                        and (mt or tt):
                    good_cap_tables.append(t.hash)
            all_ok += cnt["ok"]
            all_n += n - cnt["undecodable"]
            perfect = (cnt["ok"] == n and not cnt["mode_bad"] and not cnt["temp_bad"]
                       and not cnt["fan_bad"] and not cnt["swing_bad"] and not cnt["power_bad"]
                       and not cnt["undecodable"])
            rec["perfect"] = perfect
            w("")
            w("  %s %-10s %-24s %-9s %s" % ("OK " if perfect else "!! ", t.hash, rec["source"],
                                            sc, ", ".join(brands[:4])))
            w("      variant %s; states %d; integrity %d/%d%s; mode %d/%d; temp %d/%d%s; fan %d/%d "
              "(dead-option cells %d; level names vs decoder ok %d differ %d); swing %d/%d (dead %d); power ok %d bad %d; undecodable %d; "
              "kinds off %d command %d; placeholder-temperature cells (fan mode / fixed-temp modes) %d"
              % (var, n, cnt["ok"], n, "" if cnt["checked"] == n else " (unverifiable %d)" % (n - cnt["checked"]),
                 cnt["mode_ok"], mt, cnt["temp_ok"], tt,
                 "" if not cnt["temp_na"] else " (no decoded temp %d)" % cnt["temp_na"],
                 cnt["fan_ok"], cnt["fan_ok"] + cnt["fan_bad"], cnt["fan_dead"], cnt["fan_sem_ok"], cnt["fan_sem_bad"],
                 cnt["swing_ok"], cnt["swing_ok"] + cnt["swing_bad"], cnt["swing_dead"], cnt["power_ok"], cnt["power_bad"],
                 cnt["undecodable"], cnt["kind_off"], cnt["kind_command"], cnt["temp_fanmode"]))
            w("      fan (mode/label) -> raw: %s%s" % ({"%s/%s" % k: dict(v) for k, v in fan_map.items()},
                                                ("  DEAD (shared code): %s" % dead_fans) if dead_fans else ""))
            if swing_map:
                w("      swing (mode/label) -> raw: %s%s" % ({"%s/%s" % k: dict(v) for k, v in swing_map.items()},
                                                      ("  DEAD: %s" % dead_swings) if dead_swings else ""))
            if doff is None:
                w("      OFF frame: not a frame of this family")
            elif "error" in doff:
                w("      OFF frame: decode error %s" % doff["error"])
            else:
                if doff["kind"] == "off" or doff["power"] is False:
                    flag = ""
                elif "TOGGLE" in doff.get("note", ""):
                    flag = "  (toggle protocol: off = power-key toggle)"
                else:
                    flag = "  << OFF FRAME IS NOT AN OFF"
                w("      OFF frame: kind %s power %s ok %s mode %s temp %s raw %s %s%s"
                  % (doff["kind"], doff["power"], doff["ok"], doff["mode"], doff["temp"], doff["raw"],
                     doff.get("note", ""), flag))
            if dpon is not None:
                if "error" in dpon:
                    w("      POWER-ON frame: decode error %s" % dpon["error"])
                else:
                    w("      POWER-ON frame: kind %s power %s ok %s mode %s temp %s raw %s %s"
                      % (dpon["kind"], dpon["power"], dpon["ok"], dpon["mode"], dpon["temp"],
                         dpon["raw"], dpon.get("note", "")))
            elif t.power_on >= 0:
                w("      POWER-ON frame: not a frame of this family")
            if cnt["unit_bad"]:
                w("      UNIT: %d states decode in another unit than the table's (%s); %d of them agree "
                  "after conversion (+-1 F / 0.56 C)"
                  % (cnt["unit_bad"], "F" if t.row["fahrenheit"] else "C",
                     cnt["temp_ok_after_conversion"]))
            if const is not None:
                w("      CONSTANT TEMPERATURE OFFSET: decoded - label = %s on %d of %d states"
                  % (const, offsets[const], tot))
            elif len(offsets) > 1:
                w("      temp offsets (decoded - label): %s" % dict(offsets.most_common(6)))
            if not perfect:
                shown = Counter()
                for cell, what, why, raw in dis:
                    k = what.split("=")[0]
                    if shown[k] >= 4:
                        continue
                    shown[k] += 1
                    w("        %-28s %-14s %s  [%s]" % (cell, what, why, raw))
                more = len(dis) - sum(shown.values())
                if more > 0:
                    w("        ... %d more disagreeing cells (all in work/fam_a_results.json)" % more)
        w("")
        w("  GATE %s: captured integrity (decodable state frames) %d/%d (%.1f %%); captured tables with mode and temp >= 95 %%: "
          "%d (%s); all tables integrity (decodable) %d/%d"
          % (fam.name, cap_ok, cap_n, 100.0 * cap_ok / cap_n if cap_n else 0.0,
             len(good_cap_tables), " ".join(good_cap_tables[:8]), all_ok, all_n))
        passed = cap_n and cap_ok >= 0.97 * cap_n and len(good_cap_tables) >= 2
        w("  GATE %s: %s%s" % (fam.name, "PASS" if passed else "FAIL",
                               "" if fam.gated else " (family marked gated=False in fam_a.py)"))
        for t, _, _ in items:
            results[t.hash]["gate_pass"] = bool(passed) and fam.gated

    here = os.path.dirname(os.path.abspath(__file__))
    os.makedirs(os.path.join(here, "work"), exist_ok=True)
    with open(os.path.join(here, "work", "fam_a_check.txt"), "w") as f:
        f.write("\n".join(out_lines) + "\n")
    with open(os.path.join(here, "work", "fam_a_results.json"), "w") as f:
        json.dump(results, f, indent=0, default=str)
    print("\n".join(l for l in out_lines if l.startswith("FAMILY") or "GATE" in l))
    print("tables matched: %d; written work/fam_a_check.txt, work/fam_a_results.json" % len(results))


if __name__ == "__main__":
    main()
