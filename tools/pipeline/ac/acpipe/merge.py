"""Stage `merge`: dedupe equivalent tables across all sources, attach every code set to every brand
that names it, and order each brand's candidates most-likely-first.

Equivalence uses the bit signatures computed in `clean` (timing-independent), so two captures of
the same remote by different people, or the same OEM remote sold under several brands, collapse
into one code set: identical signatures for every state, or one table contained in another (all
shared states identical and the shared states cover >= 80 % of the smaller table).
"""
import base64
import collections
import glob
import hashlib
import json
import math
import os

from .normalize import Brands
from .util import WORK, atomic_write_json, log

EVIDENCE_SCORE = {"captured": 30, "decoded": 15, "generated": 0}


def _cell_key(c):
    return "%s|%s|%s|%s" % (c[0], c[1], c[2], "" if c[3] is None else c[3])


def _sigmap(t):
    if t["kind"] == "buttons":
        return {"%s|%s" % (b[0], b[1]): s for b, s in zip(t["buttons"], t["sigs"])}
    m = {"off": t["sigs"][0]}
    for c, s in zip(t["cells"], t["sigs"][1:]):
        m[_cell_key(c)] = s
    if t.get("on"):
        m["on"] = t["sigs"][-1]
    return m


def content_hash(t):
    """Stable hash of the cleaned content (what the remote transmits), not of names/models."""
    h = hashlib.sha256()
    h.update(("%s|%d|%s|" % (t["kind"], t["carrierHz"], ",".join(map(str, t["alphabet"])))).encode())
    if t["kind"] == "buttons":
        for b in t["buttons"]:
            h.update(("%s|%s|%s;" % (b[0], b[1], bytes(b[2]).hex() if max(b[2]) < 256 else str(b[2]))).encode())
    else:
        h.update(("%s|%s|%s|%s|%s|" % (int(t["fahrenheit"]), t["modes"], t["fans"], t["swings"], t["temps"])).encode())
        h.update(str(t["off"]).encode())
        if t.get("on"):
            h.update(("on=%s;" % t["on"]).encode())
        for c in t["cells"]:
            h.update(("%s=%s;" % (_cell_key(c), c[4])).encode())
    return base64.b32encode(h.digest()[:5]).decode().lower()


def evidence_tier(t):
    """3 = captured SmartIR or bit-exact validated (quality >= 75), 2 = partial / unvalidated,
    1 = capped (toggle, key-code, prefix-only, wrong repeat count or gap; quality <= 60),
    0 = simple button remote."""
    if t["kind"] == "buttons":
        return 0
    if t.get("capped"):
        return 1
    return 3 if (t.get("quality") or 50) >= 75 else 2


SPLIT_GAP_US = 10_000      # the send engine splits only at OFF gaps of at least this
CALL_BUDGET_US = 450_000   # longest single transmit call on POCO-class phones (limit ~500 ms)


def transmit_ok(us):
    """True if the pattern lasts at most 450 ms, or splits at OFF gaps >= 10 ms into parts of at
    most 450 ms each."""
    if sum(us) <= CALL_BUDGET_US:
        return True
    part = 0
    for i, v in enumerate(us):
        if i % 2 == 1 and v >= SPLIT_GAP_US:
            if part > CALL_BUDGET_US:
                return False
            part = 0
        else:
            part += v
    return part <= CALL_BUDGET_US


def table_frames_us(t):
    al = t["alphabet"]
    if t["kind"] == "buttons":
        syms = [b[2] for b in t["buttons"]]
    else:
        syms = [t["off"]] + [c[4] for c in t["cells"]] + ([t["on"]] if t.get("on") else [])
    return [[al[x] for x in s] for s in syms]


def table_score(t):
    if t["kind"] == "buttons":
        base = 0
        compl = min(len(t["buttons"]), 20) * 2
    else:
        base = 1000 * evidence_tier(t)
        compl = len(t["modes"]) * 8 + min(len(t["cells"]), 600) / 25 + len(t["fans"]) * 2 + (6 if t["swings"] else 0)
        if len(t["temps"]) >= 10:
            compl += 10
    return base + compl + (t.get("quality") or 50) * 0.4 + EVIDENCE_SCORE.get(t.get("evidence"), 10) + \
        min(len(t.get("models", [])), 12) * 3


def run():
    tables = []
    for path in sorted(glob.glob(os.path.join(WORK, "clean", "*.jsonl"))):
        with open(path, encoding="utf-8") as f:
            for line in f:
                if line.strip():
                    tables.append(json.loads(line))
    log("merge: %d tables in" % len(tables))
    brands = Brands()
    # 1. exact equivalence by signature set
    groups = collections.OrderedDict()
    for t in tables:
        sm = _sigmap(t)
        key = hashlib.sha1(json.dumps([t["kind"], sorted(sm.items())]).encode()).hexdigest()
        groups.setdefault(key, []).append(t)
    log("merge: %d groups after exact signature dedupe" % len(groups))
    merged = []
    for g in groups.values():
        g.sort(key=lambda t: -table_score(t))
        merged.append({"primary": g[0], "members": g})
    # 2. containment: bucket stateful tables by off signature
    bucket = collections.defaultdict(list)
    for i, m in enumerate(merged):
        p = m["primary"]
        if p["kind"] == "table":
            bucket[p["sigs"][0]].append(i)
    absorbed = set()
    for idxs in bucket.values():
        if len(idxs) < 2:
            continue
        idxs.sort(key=lambda i: -len(merged[i]["primary"]["cells"]))
        maps = {i: _sigmap(merged[i]["primary"]) for i in idxs}
        for a_pos, a in enumerate(idxs):
            if a in absorbed:
                continue
            for b in idxs[a_pos + 1:]:
                if b in absorbed:
                    continue
                ma, mb = maps[a], maps[b]
                if ("on" in ma) != ("on" in mb):
                    continue  # a separate power-on frame is behaviour the other table lacks
                common = set(ma) & set(mb)
                if len(common) < 0.8 * min(len(ma), len(mb)):
                    continue
                if all(ma[k] == mb[k] for k in common):
                    merged[a]["members"] += merged[b]["members"]
                    absorbed.add(b)
    # simple remotes: A is absorbed by B when every frame of A (by bit signature) is also in B
    simple = [i for i, m in enumerate(merged) if m["primary"]["kind"] == "buttons" and i not in absorbed]
    simple.sort(key=lambda i: -len(merged[i]["primary"]["sigs"]))
    sigsets = {i: set(merged[i]["primary"]["sigs"]) for i in simple}
    owner = {}
    for i in simple:
        for s in sigsets[i]:
            owner.setdefault(s, []).append(i)
    for pos, b in enumerate(simple):
        if b in absorbed:
            continue
        cands = None
        for s in sigsets[b]:
            c = {i for i in owner[s] if i != b and i not in absorbed and len(sigsets[i]) >= len(sigsets[b])}
            cands = c if cands is None else cands & c
            if not cands:
                break
        if cands:
            a = min(cands, key=lambda i: simple.index(i))
            merged[a]["members"] += merged[b]["members"]
            absorbed.add(b)
    merged = [m for i, m in enumerate(merged) if i not in absorbed]
    log("merge: %d code sets after containment dedupe" % len(merged))

    # 3. attach to brands, collect models
    codesets = []
    for m in merged:
        p = m["primary"]
        brand_list = []
        models = []
        sources = []
        for t in [p] + [x for x in m["members"] if x is not p]:
            for b in t["brands"]:
                if b not in brand_list:
                    brand_list.append(b)
            for mo in t.get("models", []):
                if mo not in models:
                    models.append(mo)
            sources.append(t["id"])
        info = {}
        for t in m["members"]:
            for bi in t["brandInfo"]:
                info.setdefault(bi["slug"], bi)
        # brand specificity: a table filed under 212 brands (IRext indexes one binary under many) is weak
        # evidence for each of them; a capture filed under one brand is strong evidence for it
        per_brand = collections.Counter()
        for t in m["members"]:
            for b in t["brands"]:
                per_brand[b] += 1.0 / len(t["brands"])
        risk = not all(transmit_ok(f) for f in table_frames_us(p))
        cs = {
            "hash": content_hash(p), "primary": p, "brands": brand_list, "brandInfo": info,
            "models": models, "sources": sources, "nativeBrands": set(p["brands"]),
            "memberBrands": per_brand,
            # duplicates are evidence that the code set is real, capped so that a generic OEM
            # protocol shared by many brands does not outrank a brand's own remote
            "score": table_score(p) + min(12, 4 * (len(m["members"]) - 1)) - (10_000 if risk else 0),
            "nmembers": len(m["members"]),
            "transmitRisk": risk,
            "rankLast": next((x["rankLast"] for x in m["members"] if x.get("rankLast")), None),
        }
        codesets.append(cs)
    # 4. brand -> ordered code sets
    by_brand = collections.defaultdict(list)
    brand_meta = {}
    for cs in codesets:
        for b in cs["brands"]:
            # brand specificity: share of the merged copies that were filed under this brand
            spec = cs["memberBrands"].get(b, 0) / cs["nmembers"]
            by_brand[b].append(dict(cs, score=cs["score"] + 40 * spec))
            bi = cs["brandInfo"][b]
            known = brands.by_slug.get(b)
            brand_meta[b] = known or bi
    # OEM families: append the sister brands' best code sets after the brand's own ones
    family_added = collections.Counter()
    own = {slug: list(lst) for slug, lst in by_brand.items()}
    for slug, fams in brands.families.items():
        have = {cs["hash"] for cs in own.get(slug, [])}
        extra = []
        for fam in fams:
            cand = sorted(own.get(fam, []), key=lambda cs: (-cs["score"], cs["hash"]))
            extra += [cs for cs in cand if cs["hash"] not in have][:8]
        if not extra:
            continue
        by_brand.setdefault(slug, [])
        brand_meta.setdefault(slug, brands.by_slug[slug])
        for cs in extra:
            if cs["hash"] in have:
                continue
            have.add(cs["hash"])
            by_brand[slug].append(dict(cs, family=True))
            family_added[slug] += 1
    log("merge: family code sets appended: %s" % dict(family_added))
    out_brands = []
    def rank_class(cs):
        """Per-brand order: own captured / validated (5), own partial / unvalidated (4), family
        non-capped (3), own capped (2), family capped (1), simple remotes (0 own, -1 family);
        code sets that break the transmit rule after all of them."""
        tier = evidence_tier(cs["primary"])
        fam = bool(cs.get("family"))
        if tier == 0:
            c = -1 if fam else 0
        elif tier >= 2:
            c = 3 if fam else tier + 2
        else:
            c = 1 if fam else 2
        return (0 if cs["transmitRisk"] else 1, c)

    for slug, lst in by_brand.items():
        lst.sort(key=lambda cs: (tuple(-x for x in rank_class(cs)), -cs["score"], cs["hash"]))
        meta = brand_meta[slug]
        out_brands.append({"slug": slug, "name": meta["name"], "popularity": meta.get("popularity", 0),
                           "codesets": [cs["hash"] for cs in lst],
                           "family": [cs["hash"] for cs in lst if cs.get("family")]})
    out_brands.sort(key=lambda b: (-b["popularity"], b["name"].lower()))
    out_sets = {}
    for cs in codesets:
        p = cs["primary"]
        rec = {k: p[k] for k in ("kind", "carrierHz", "alphabet") if k in p}
        if p["kind"] == "buttons":
            rec["buttons"] = p["buttons"]
        else:
            for k in ("fahrenheit", "modes", "fans", "swings", "temps", "step", "off", "cells"):
                rec[k] = p[k]
            if p.get("on"):
                rec["on"] = p["on"]
            if p.get("origKey"):
                rec["origKey"] = p["origKey"]
        rec.update({"hash": cs["hash"], "models": cs["models"], "sources": cs["sources"],
                    "transmitRisk": cs["transmitRisk"], "tier": evidence_tier(p), "rankLast": cs["rankLast"],
                    "quality": p.get("quality"), "capped": bool(p.get("capped")),
                    "primarySource": p["source"], "primaryRef": p["sourceRef"], "evidence": p.get("evidence"),
                    "license": p.get("license", "")})
        if cs["hash"] in out_sets:
            log("merge: hash collision %s" % cs["hash"])
        out_sets[cs["hash"]] = rec
    atomic_write_json(os.path.join(WORK, "merged.json"), {"brands": out_brands, "codesets": out_sets})
    log("merge: %d brands, %d code sets (%d stateful)" % (
        len(out_brands), len(out_sets), sum(1 for c in out_sets.values() if c["kind"] == "table")))
