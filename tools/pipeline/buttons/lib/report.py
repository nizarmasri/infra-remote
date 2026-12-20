"""Stage 6: out/REPORT.md (quality numbers) and out/ATTRIBUTION.md (sources, licences, notices)."""
from __future__ import annotations

import collections
import json
import os
import time

from . import keys
from .common import DATA, OUT, WORK, load_sources, read_json, write_text_atomic

CAT_NAMES = {"tv": "TV", "box": "Set-top box & player", "projector": "Projector", "audio": "Soundbar & audio",
             "fan": "Fan"}

NOTICES = {
    "irdb": {
        "notice": "Contains/accesses irdb by Simon Peter and contributors, used under permission.\n"
                  "For licensing details and for information on how to contribute to the database, see\n"
                  "https://github.com/probonopd/irdb",
        "obligations": [
            "Before release the owner must open an issue on https://github.com/probonopd/irdb/issues "
            "informing the irdb project about the app (licence condition 1; not done by the pipeline).",
            "Show the notice above verbatim in the app (About / data sources screen) (condition 2).",
            "Provide up to three fully licensed copies of the product to the irdb team on request "
            "(condition 3; the app is free, so this is trivially satisfied).",
        ],
        "licence_text": "irdb\nCopyright (c) 2013-15 Simon Peter and contributors\n(custom licence: see "
                        "https://github.com/probonopd/irdb/blob/master/LICENSE.md; conditions quoted above)",
    },
    "flipper_irdb": {
        "notice": "Infrared codes from Flipper-IRDB (https://github.com/Lucaslhm/Flipper-IRDB) by its "
                  "contributors. Contributions since 2025-08-07 are licensed CC0-1.0.",
        "obligations": [
            "Files added since commit 2319685 (2025-08-07): CC0-1.0. No notice is legally required; "
            "attribution is shown as a courtesy (the notice also covers the pre-2025 files below).",
        ],
        "licence_text": "CC0 1.0 Universal (https://creativecommons.org/publicdomain/zero/1.0/legalcode)",
    },
    "flipper_irdb_legacy": {
        "notice": "",
        "obligations": [
            "Files whose path or content already existed at commit 2319685 carry no stated licence "
            "(contributed before the CC0 grant). Only factual code values (protocol, address, command, "
            "timings) and button names are imported. Separately switchable in sources.json "
            "(`flipper_irdb_legacy`, licence class 'unclear'); the list of pre-cut-off files is "
            "tools/pipeline/buttons/data/flipper_irdb_2319685.txt.",
        ],
        "licence_text": "",
    },
    "irext": {
        "notice": "IR code data from IRext (https://irext.net, https://github.com/irext), MIT License, "
                  "Copyright (c) 2017-2019 IRext.",
        "obligations": ["Include the MIT licence text and copyright notice in the app's open-source notices."],
        "licence_text": "MIT License\n\nCopyright (c) 2019 IRext\n\nPermission is hereby granted, free of charge, "
                        "to any person obtaining a copy of this software and associated documentation files "
                        "(the \"Software\"), to deal in the Software without restriction, including without "
                        "limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, "
                        "and/or sell copies of the Software, and to permit persons to whom the Software is "
                        "furnished to do so, subject to the following conditions:\n\nThe above copyright notice "
                        "and this permission notice shall be included in all copies or substantial portions of "
                        "the Software.\n\nTHE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, "
                        "EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, "
                        "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR "
                        "COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN "
                        "ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE "
                        "SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.",
    },
    "smartir": {
        "notice": "Device codes from SmartIR (https://github.com/smartHomeHub/SmartIR), MIT License, "
                  "Copyright (c) 2019 Vassilis Panos.",
        "obligations": ["Include the MIT licence text and copyright notice in the app's open-source notices."],
        "licence_text": "MIT License, Copyright (c) 2019 Vassilis Panos (same MIT terms as above).",
    },
    "app_keys": {
        "notice": "",
        "obligations": [
            "App-key cross-check, not a bundled database: rows of docs/research/app-keys.tsv (round 1) and "
            "docs/research/app-keys-round2.tsv (round 2, grades A/B; grade C never) are merged into a code set "
            "only when an included source (Flipper-IRDB or irdb) corroborates them or two independent sources "
            "agree (confidence 'high'). Rows with flipper_files = 0 and irdb = False were derived from other "
            "references (the Logitech Harmony archive dump; for round 2 also JP1 device upgrades, the Global "
            "Cache database as quoted there, LG's webOS IR table as published in a gist, vendor PDFs) and only "
            "enter through the 'high' rule. Only code values (facts) are used; no text or files are copied.",
        ],
        "licence_text": "Factual code values; no notice required.",
    },
    "flipper_universal": {
        "notice": "",
        "obligations": [
            "GPL-3.0 firmware universal-remote lists are used only at build time to rank code sets whose power "
            "code also appears in an included source. No code from these lists is shipped.",
        ],
        "licence_text": "Not shipped.",
    },
}


def pct(n, d):
    return f"{100.0 * n / d:.0f}%" if d else "-"


def run():
    packed = read_json(os.path.join(WORK, "packed.json.gz"))
    summary = read_json(os.path.join(WORK, "pack_summary.json"))
    nstats = read_json(os.path.join(WORK, "normalize_stats.json"))
    merged_stats = read_json(os.path.join(WORK, "merged.json.gz")).get("stats", {})
    L = []
    L.append("# Button library report (buttons.pack)\n")
    L.append(f"Generated {time.strftime('%Y-%m-%d %H:%M')} by `python3 -I tools/pipeline/buttons/build.py report`.\n")
    L.append(f"Pack: **{summary['bytes'] / 1024 / 1024:.2f} MB** ({summary['bytes']:,} bytes), sha256 "
             f"`{summary['sha256'][:16]}...`. SUPPORTED_PROTOCOLS.txt present: {summary['supported_list_present']}.\n")

    L.append("## 1. Per category\n")
    L.append("| Category | Brands | Code sets | Buttons | Canonical keys | Custom keys | Raw commands | Avg keys/set |")
    L.append("|---|---|---|---|---|---|---|---|")
    proto_hist = collections.Counter()
    src_sets = collections.defaultdict(collections.Counter)
    for cat, brands in packed.items():
        nsets = sum(len(b["sets"]) for b in brands)
        btn = canon = custom = raw = 0
        for b in brands:
            for s in b["sets"]:
                for src in s["sources"]:
                    src_sets[src][cat] += 1
                for k, l, c in s["buttons"]:
                    btn += 1
                    canon += 1 if k else 0
                    custom += 0 if k else 1
                    if c[0] == "R":
                        raw += 1
                        proto_hist["(raw)"] += 1
                    else:
                        proto_hist[c[1]] += 1
        L.append(f"| {CAT_NAMES[cat]} | {len(brands)} | {nsets} | {btn:,} | {canon:,} | {custom:,} | {raw:,} | "
                 f"{btn / max(1, nsets):.1f} |")
    L.append("")

    L.append("## 2. Source contribution (code sets containing data from each source)\n")
    L.append("| Source | " + " | ".join(CAT_NAMES[c] for c in packed) + " |")
    L.append("|---|" + "---|" * len(packed))
    for src in sorted(src_sets):
        L.append(f"| {src} | " + " | ".join(str(src_sets[src][c]) for c in packed) + " |")
    L.append("\nNormalized records per source and category: " +
             ", ".join(f"{k} {v}" for k, v in nstats["records"]) + "\n")

    L.append("## 3. Key coverage\n")
    groups = [("POWER", ["POWER"]), ("POWER_ON/OFF", ["POWER_ON", "POWER_OFF"]), ("VOL_UP", ["VOL_UP"]),
              ("VOL_DOWN", ["VOL_DOWN"]), ("MUTE", ["MUTE"]), ("CH_UP/DOWN", ["CH_UP", "CH_DOWN"]),
              ("D-pad (4 + OK)", ["UP", "DOWN", "LEFT", "RIGHT", "OK"]), ("HOME", ["HOME"]), ("BACK", ["BACK"]),
              ("MENU", ["MENU"]), ("EXIT", ["EXIT"]), ("INFO", ["INFO"]), ("GUIDE", ["GUIDE"]),
              ("INPUT", ["INPUT"]), ("HDMI 1-2", ["INPUT_HDMI1", "INPUT_HDMI2"]),
              ("digits 0-9", [f"DIGIT_{d}" for d in range(10)]), ("colour keys", ["RED", "GREEN", "YELLOW", "BLUE"]),
              ("any APP_*", None), ("APP_NETFLIX", ["APP_NETFLIX"]), ("APP_YOUTUBE", ["APP_YOUTUBE"]),
              ("APP_PRIME_VIDEO", ["APP_PRIME_VIDEO"]), ("play/pause/stop", ["PLAY", "STOP"])]
    L.append("Share of code sets having every key of the group. \"first\" = only each brand's first code set.\n")
    hdr = "| Group | " + " | ".join(f"{CAT_NAMES[c]} (all / first)" for c in packed) + " |"
    L.append(hdr)
    L.append("|---|" + "---|" * len(packed))
    for name, ks in groups:
        row = [name]
        for cat, brands in packed.items():
            def has(s):
                present = {b[0] for b in s["buttons"]}
                return any(k.startswith("APP_") for k in present) if ks is None else all(k in present for k in ks)
            alls = [s for b in brands for s in b["sets"]]
            firsts = [b["sets"][0] for b in brands]
            row.append(f"{pct(sum(map(has, alls)), len(alls))} / {pct(sum(map(has, firsts)), len(firsts))}")
        L.append("| " + " | ".join(row) + " |")
    L.append("")

    L.append("## 4. App keys of the top 25 TV brands\n")
    base_path = os.path.join(DATA, "app_coverage_baseline.json")
    base = read_json(base_path) if os.path.exists(base_path) else None
    cov_keys = ["APP_NETFLIX", "APP_YOUTUBE", "APP_PRIME_VIDEO", "APP_DISNEY"]
    if base:
        L.append("Netflix / YouTube / Prime Video / Disney+ on each brand's **first** code set: code (F) before the "
                 "round-2 app-key merge -> now (`-` = no key). Before = pack "
                 f"`{base['pack_sha256'][:12]}` (data/app_coverage_baseline.json).\n")
        L.append("| # | Brand | Netflix | YouTube | Prime Video | Disney+ |")
        L.append("|---|---|---|---|---|---|")
        n_before = collections.Counter()
        n_after = collections.Counter()
        any_before = collections.Counter()
        any_after = collections.Counter()
        for i, b in enumerate(packed.get("tv", [])[:25], 1):
            old = base["brands"].get(b["id"], {})
            now = {k: (str(c[2].get("F")) if c[0] == "P" else "raw") for k, _, c in b["sets"][0]["buttons"] if k in cov_keys}
            now3 = {k for s in b["sets"][:3] for k, _, _ in s["buttons"] if k in cov_keys}
            cells = []
            for k in cov_keys:
                o, n = old.get("first", {}).get(k, "-"), now.get(k, "-")
                cells.append(n if o == n else f"{o} -> **{n}**")
                n_before[k] += o != "-"
                n_after[k] += n != "-"
                any_before[k] += k in old.get("first3", [])
                any_after[k] += k in now3
            L.append(f"| {i} | {b['name']} | " + " | ".join(cells) + " |")
        L.append("")
        L.append("Brands of the top 25 with the key, before -> now: "
                 + "; ".join(f"{keys.label_for(k)} {n_before[k]} -> {n_after[k]} on the first set, "
                             f"{any_before[k]} -> {any_after[k]} on any of the first three" for k in cov_keys) + ".\n")
    L.append("All app keys of the first three code sets:\n")
    L.append("| # | Brand | Set 1 | Set 2 | Set 3 |")
    L.append("|---|---|---|---|---|")
    for i, b in enumerate(packed.get("tv", [])[:25], 1):
        cells = []
        for s in b["sets"][:3]:
            apps = [k[4:].lower() for k, _, _ in s["buttons"] if k.startswith("APP_")] + \
                   (["apps"] if any(k == "APPS" for k, _, _ in s["buttons"]) else [])
            cells.append(", ".join(apps) or "-")
        while len(cells) < 3:
            cells.append("")
        L.append(f"| {i} | {b['name']} | " + " | ".join(cells) + " |")
    L.append("")

    L.append("## 5. Protocols\n")
    total = sum(proto_hist.values())
    L.append("| Protocol | Commands | Share |")
    L.append("|---|---|---|")
    for p, n in proto_hist.most_common():
        L.append(f"| {p} | {n:,} | {pct(n, total)} |")
    L.append("\nDropped while packing (protocol not supported / parameters invalid):\n")
    for k, v in sorted(summary["stats"].items(), key=lambda x: -x[1]):
        L.append(f"- {k}: {v}")
    L.append("\nDropped while normalizing:\n")
    for k, v in nstats["dropped_cmd"]:
        L.append(f"- command, {k}: {v}")
    for k, v in nstats["dropped_records"]:
        L.append(f"- file, {k}: {v}")
    L.append("\nMerge: " + ", ".join(f"{k} {v}" for k, v in sorted(merged_stats.items())) + "\n")

    L.append("## 6. Top unmapped function names (kept as custom keys)\n")
    agg = collections.Counter()
    for cat, n, k in nstats["unmapped"]:
        agg[(n, cat)] += k
    L.append("| Name (normalised) | Category | Files |")
    L.append("|---|---|---|")
    for (n, cat), k in agg.most_common(80):
        L.append(f"| `{n}` | {cat} | {k} |")
    L.append("")

    L.append("## 7. Corrections applied to source data\n")
    mstats = read_json(os.path.join(WORK, "merged.json.gz")).get("stats", {})
    ns = dict(nstats["dropped_cmd"]) if isinstance(nstats["dropped_cmd"], dict) else dict(nstats["dropped_cmd"])
    L.append(f"- Raw captures identified by `:ir:recognize` (verified by re-encoding): "
             f"{mstats.get('recognized raw commands', 0):,} commands.")
    L.append(f"- IRext placeholder codes removed (F=255, address-0/F=0 outside the remote's family, shared "
             f"unrecognised codes, OK duplicating MENU): {mstats.get('IRext placeholder commands dropped', 0):,}; "
             f"same-name duplicates: {ns.get('irext same-name duplicate', 0):,}.")
    L.append(f"- IRext RC5 remotes generated with each field LSB-first, corrected (D 5 bits, F 6 bits "
             f"reversed): {mstats.get('IRext RC5 remotes bit-order corrected', 0)}. Evidence: all nine IRext "
             f"Philips TV remotes read volume up = 2 instead of 16; reversed digits occur in no other source.")
    L.append(f"- Source errata (lib/normalize.py ERRATA, each verified against independent records): "
             f"{ns.get('source erratum applied', 0)} button names; brand names stripped from key names "
             f"(\"Power seiki\"): {ns.get('brand name stripped from key name', 0)}.")
    L.append("- Data audit (docs/review/tv-data-audit.md) repairs, as rules:")
    for k in ("Roku repeat-frame codes folded", "IRext remotes F bit-order corrected (other protocols)",
              "IRext back renamed CH_PREV", "IRext back renamed EXIT", "IRext back dropped",
              "discrete power on the toggle code renamed POWER", "core key on another address dropped",
              "Roku player remote moved to box", "Roku TV remotes copied to tv/roku",
              "box record with the brand's TV layout moved to tv",
              "app key not added (different core layout)", "app key not added (no record of the brand carries it)"):
        L.append(f"  - {k}: {mstats.get(k, 0)}")
    L.append("- App-key tables (docs/research/app-keys.tsv, round 1; app-keys-round2.tsv, round 2, grades A/B; grade C "
             "never ships). Round-1 rows contradicted by round 2 (app-keys-round2.md section 9) are dropped or re-filed "
             "in lib/merge.py TABLE_FIXES. A top-confidence key that no bundled record carries is added only beside "
             "another table-confirmed app key of the brand in that family (Samsung YouTube 250 beside Netflix 243 / "
             "Prime 244); a code the brand used for another key on older remotes (ERA_SCOPED: LG region keys, Vizio "
             "re-used codes) only where the code set's own records carry such a key:")
    for k in sorted(k for k in mstats if k.startswith(("app-key ", "app keys added", "app key not added"))):
        L.append(f"  - {k}: {mstats[k]}")
    tiers = sorted(k for k in mstats if ": tier" in k or ": sets demoted" in k or "pruned" in k)
    L.append("- Candidate order (tiers A/B/C, demotions, pruned copies of another brand's set):")
    for k in tiers:
        L.append(f"  - {k}: {mstats[k]}")
    L.append("")
    L.append("## 8. Pack size breakdown\n")
    L.append("| Section | Bytes |")
    L.append("|---|---|")
    for k, v in summary["sections"].items():
        L.append(f"| {k} | {v:,} |")
    L.append("")
    write_text_atomic(os.path.join(OUT, "REPORT.md"), "\n".join(L) + "\n")
    write_attribution(src_sets)


def write_attribution(src_sets):
    A = ["# Attribution: button library (buttons.pack)\n",
         "Generated by the pipeline from `tools/pipeline/buttons/sources.json`. Every source that contributed to "
         "the shipped pack is listed with its licence and the exact notice the app's About screen must show.\n"]
    shipped, other = [], []
    for s in load_sources():
        if not s.get("enabled", True):
            other.append(s)
            continue
        (shipped if s["id"] in src_sets or s.get("role") != "codes" else other).append(s)
    A.append("## Notices to show in the app\n")
    for s in shipped:
        n = NOTICES.get(s["id"], {})
        if n.get("notice"):
            A.append(f"**{s['name']}**\n\n```\n{n['notice']}\n```\n")
    A.append("## Sources\n")
    for s in shipped:
        n = NOTICES.get(s["id"], {})
        meta_path = os.path.join(DATA, "sources", s.get("subset_of") or s["id"], "meta.json")
        meta = json.load(open(meta_path)) if os.path.exists(meta_path) else {}
        A.append(f"### {s['name']}\n")
        A.append(f"- URL: {s['url']}")
        A.append(f"- Role: {s.get('role')}; licence class: {s['licence_class']}; licence: {s['licence']}")
        if meta.get("top"):
            A.append(f"- Snapshot: {meta['top']} (fetched {meta.get('fetched', '?')})")
        elif meta.get("sha256"):
            A.append(f"- Snapshot: {meta.get('url', '')} sha256 {meta['sha256']} (fetched {meta.get('fetched', '?')})")
        if s["id"] in src_sets:
            A.append("- Code sets using it: " + ", ".join(f"{c} {v}" for c, v in sorted(src_sets[s['id']].items())))
        for o in n.get("obligations", []):
            A.append(f"- {o}")
        text = n.get("licence_text")
        import glob
        lic = sorted(glob.glob(os.path.join(DATA, "sources", s["id"], "LICENSE*")))
        if lic and s["id"] in ("smartir", "irext", "irdb"):
            with open(lic[0], encoding="utf-8", errors="replace") as lf:
                text = lf.read().strip()
        if text:
            A.append(f"\nLicence text:\n\n```\n{text}\n```\n")
        A.append("")
    if other:
        A.append("## Not included (disabled or contributed nothing)\n")
        for s in other:
            A.append(f"- {s['name']} ({s['licence_class']}): {'disabled' if not s.get('enabled', True) else 'no data in pack'}")
    A.append("\n## Not used at all\n")
    A.append("- Logitech Harmony IR archive: licence red flag (codes are Logitech's); not a source.")
    A.append("- Flipper-IRDB `_Converted_/` folders: machine conversions with wrong protocols / unclear origin.")
    write_text_atomic(os.path.join(OUT, "ATTRIBUTION.md"), "\n".join(A) + "\n")
