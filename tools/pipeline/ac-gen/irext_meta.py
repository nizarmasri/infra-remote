#!/usr/bin/env python3
"""Extract the IRext air-conditioner index (brands, binaries, priorities) from the IRext SQLite DB.

Usage: python3 -I tools/pipeline/ac-gen/irext_meta.py [db_path]

Writes .cache/irext_meta.json.gz (small), so the 113 MB database can be deleted afterwards.
"""
import gzip
import json
import os
import sqlite3
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_DB = os.path.join(HERE, ".cache", "irext_data", "irext_db_20260929_sqlite3.db")
OUT = os.path.join(HERE, ".cache", "irext_meta.json.gz")


def main(db_path):
    con = sqlite3.connect("file:%s?mode=ro" % db_path, uri=True)
    brands = {}
    for bid, name, name_en, name_tw, prio in con.execute(
            "select id, name, name_en, name_tw, priority from brand where category_id = 1"):
        brands[bid] = {"id": bid, "name": name or "", "name_en": (name_en or "").strip(),
                       "name_tw": name_tw or "", "priority": prio}
    rows = []
    for (rid, bid, bname, proto, remote, rmap, status, sub, prio, number, bname_tw, md5,
         contributor, upd) in con.execute(
            "select id, brand_id, brand_name, protocol, remote, remote_map, status, sub_cate, "
            "priority, remote_number, brand_name_tw, binary_md5, contributor, update_time "
            "from remote_index where category_id = 1 order by id"):
        rows.append({"id": rid, "brand_id": bid, "brand_name": bname, "protocol": proto,
                     "remote": remote, "remote_map": rmap, "status": status, "sub_cate": sub,
                     "priority": prio, "remote_number": number, "brand_name_tw": bname_tw,
                     "binary_md5": md5, "contributor": contributor, "update_time": upd})
    out = {"db": os.path.basename(db_path), "brands": brands, "rows": rows}
    tmp = OUT + ".tmp"
    with gzip.open(tmp, "wt", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False)
    os.replace(tmp, OUT)
    print("brands %d, AC index rows %d -> %s" % (len(brands), len(rows), OUT))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_DB)
