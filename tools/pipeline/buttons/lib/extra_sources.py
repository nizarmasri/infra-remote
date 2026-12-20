"""Adapters for additional sources (beyond irdb and Flipper-IRDB)."""
from __future__ import annotations

import os
import sqlite3

from .common import CACHE, log

# IRext category id -> device type string understood by categories.from_text / IREXT_TYPES
IREXT_CATEGORIES = {2: "irext:tv", 4: "irext:netbox", 5: "irext:iptv", 6: "irext:dvd", 7: "irext:fan",
                    8: "irext:projector", 9: "irext:stereo", 13: "irext:aircleaner", 14: "irext:dyson"}


def parse_irext(sid):
    path = os.path.join(CACHE, sid, "irext.db")
    if not os.path.exists(path):
        return None
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    brands = {bid: (en or tw or name or "").strip()
              for bid, name, en, tw in db.execute("select id, name, name_en, name_tw from brand")}
    cats = ",".join(str(c) for c in IREXT_CATEGORIES)
    remotes = db.execute(
        f"select id, category_id, brand_id, protocol, remote from remote_index "
        f"where category_id in ({cats}) and status = 1 order by id").fetchall()
    keys = {}
    for rid, kname, kval in db.execute(
            f"select remote_index_id, key_name, key_value from decode_remote where category_id in ({cats}) "
            f"order by remote_index_id, key_number, id"):
        if not kval or kval.strip() in ("", "null") or not kname or kname == "null":
            continue
        try:
            data = [int(x) for x in kval.replace(" ", "").split(",") if x]
        except ValueError:
            continue
        if len(data) < 4:
            continue
        keys.setdefault(rid, []).append({"n": kname, "cmd": ["raw", 38000, data]})
    records = []
    for rid, cat, bid, proto, remote in remotes:
        fns = keys.get(rid)
        if not fns:
            continue
        records.append({"src": sid, "file": f"remote_index/{rid}", "brand": brands.get(bid, ""),
                        "type": IREXT_CATEGORIES[cat], "models": [], "fns": fns,
                        "irext_protocol": proto or ""})
    log(f"parse irext: {len(records)} remotes, {sum(len(r['fns']) for r in records)} raw signals")
    return records


# ------------------------------------------------------------------ SmartIR (media_player, fan)

def broadlink_to_raw(b64):
    """Broadlink IR packet (base64) -> list of µs (mjg59/python-broadlink protocol.md)."""
    import base64
    b = base64.b64decode(b64)
    if len(b) < 4 or b[0] != 0x26:
        return None                      # 0xb2/0xd7 = RF, not IR
    length = b[2] | b[3] << 8
    payload = b[4:4 + length]
    out, i = [], 0
    while i < len(payload):
        v = payload[i]
        i += 1
        if v == 0:
            if i + 1 >= len(payload):
                break
            v = payload[i] << 8 | payload[i + 1]
            i += 2
        out.append(round(v * 8192 / 269))
    while out and out[-1] == 0:
        out.pop()
    return out or None


def pronto_to_raw(text):
    """Learned Pronto hex (0000 ...) -> (carrier Hz, list of µs)."""
    w = [int(x, 16) for x in text.split()]
    if len(w) < 6 or w[0] != 0 or w[1] == 0:
        return None
    period = w[1] * 0.241246
    n1, n2 = w[2], w[3]
    body = w[4:4 + 2 * (n1 + n2)]
    if len(body) < 2 * (n1 + n2):
        return None
    return round(1_000_000 / period), [max(1, round(x * period)) for x in body]


def _smartir_cmd(enc, value):
    try:
        if enc == "Base64":
            d = broadlink_to_raw(value)
            return ["raw", 38000, d] if d else None
        if enc == "Raw":
            vals = value if isinstance(value, list) else [int(x) for x in str(value).replace(",", " ").split()]
            vals = [abs(int(x)) for x in vals if int(x) != 0]
            return ["raw", 38000, vals] if vals else None
        if enc == "Pronto":
            r = pronto_to_raw(value)
            return ["raw", r[0], r[1]] if r else None
    except (ValueError, TypeError):
        return None
    return None


_SMARTIR_NAMES = {"off": "Power off", "on": "Power on", "previousChannel": "Channel down",
                  "nextChannel": "Channel up", "volumeDown": "Volume down", "volumeUp": "Volume up",
                  "mute": "Mute", "oscillate": "Oscillate", "power": "Power"}


_SMARTIR_AUDIO_MAKERS = {"denon", "marantz", "onkyo", "jbl", "kanto", "logitech", "bose", "sonos", "edifier",
                         "harman kardon", "klipsch", "polk", "yamaha"}
_SMARTIR_PROJECTOR_MAKERS = {"epson", "optoma", "benq", "viewsonic"}
_SMARTIR_BOX_MAKERS = {"sky", "apple", "roku", "nvidia", "amazon", "tivo"}


def parse_smartir(sid):
    import json
    import re
    from .parse import _src_root
    root = _src_root(sid)
    if not root:
        return None
    records = []
    for sub in ("media_player", "fan"):
        d = os.path.join(root, "codes", sub)
        if not os.path.isdir(d):
            continue
        for fn in sorted(os.listdir(d)):
            if not fn.endswith(".json"):
                continue
            try:
                with open(os.path.join(d, fn), encoding="utf-8") as f:
                    j = json.load(f)
            except (ValueError, OSError):
                continue
            enc = j.get("commandsEncoding", "")
            cmds = j.get("commands") or {}
            fns = []

            def add(name, value):
                if isinstance(value, list) and value and isinstance(value[0], str):
                    value = value[0]          # alternatives: take the first capture
                c = _smartir_cmd(enc, value)
                if c:
                    fns.append({"n": name, "cmd": c})

            if cmds.get("on") and cmds.get("on") == cmds.get("off"):
                cmds = dict(cmds)
                cmds["power"] = cmds.pop("on")      # same code for on and off: a toggle
                cmds.pop("off")
            for k, v in cmds.items():
                if isinstance(v, dict):
                    if k == "sources":
                        for sname, sv in v.items():
                            add(sname, sv)     # SmartIR also files plain buttons (digits, menu...) here
                    elif sub == "fan" and k in ("default", "forward"):
                        for speed, sv in v.items():
                            add("Speed " + re.sub(r"(?<=[a-z])(?=[A-Z])", " ", speed).lower(), sv)
                    elif k == "sound_modes":
                        for mname, sv in v.items():
                            add(mname, sv)
                    continue
                add(_SMARTIR_NAMES.get(k, re.sub(r"(?<=[a-z])(?=[A-Z0-9])", " ", k)), v)
            if not fns:
                continue
            names = {x["n"].lower() for x in fns}
            maker = str(j.get("manufacturer", "")).strip().lower()
            # every SmartIR media player has channel keys, so test what the device is first
            if sub == "fan":
                dtype = "smartir:fan"
            elif (any(re.search(r"\b(?:optical|opt ?\d|bluetooth|aux ?\d*|line|bass|treble|sound|coax|cd|phono|"
                                r"tuner|band|rca|6 ?channel|scene ?\d*)\b", n) for n in names)
                  or maker in _SMARTIR_AUDIO_MAKERS):
                dtype = "smartir:audio"
            elif maker in _SMARTIR_PROJECTOR_MAKERS:
                dtype = "smartir:projector"
            elif maker in _SMARTIR_BOX_MAKERS:
                dtype = "smartir:box"
            else:
                dtype = "smartir:tv"
            models = [m for m in j.get("supportedModels", []) if isinstance(m, str) and m.lower() != "unknown"]
            records.append({"src": sid, "file": f"codes/{sub}/{fn}", "brand": j.get("manufacturer", ""),
                            "type": dtype, "models": models[:12], "fns": fns})
    log(f"parse smartir: {len(records)} files, {sum(len(r['fns']) for r in records)} signals")
    return records


ADAPTERS = {"irext": parse_irext, "smartir": parse_smartir}
