"""Captured AC state tables used as ground truth (SmartIR climate codes, MIT).

Everything read here is untrusted data: it is parsed, never executed.
"""
import base64
import binascii
import glob
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
SMARTIR_DIR = glob.glob(os.path.join(HERE, ".cache", "smartir", "x", "*", "codes", "climate"))

# SmartIR's Broadlink converter writes ticks = round(us * 269 / 8192): one tick = 30.45 us.
US_PER_TICK = 8192.0 / 269.0

# litinoveweedle/SmartIR renamed these upstream files to .invalid (known bad captures).
INVALID = {"1091", "1120", "1124", "1133", "1262", "1265", "1300", "1393", "1406", "1720", "1761",
           "1801", "1945", "2420", "2540", "3200", "4381", "7741", "8800"}

MODE_MAP = {"cool": "cool", "heat": "heat", "dry": "dry", "fan_only": "fan", "fan": "fan",
            "auto": "auto", "heat_cool": "auto"}
FAN_MAP = {"auto": "auto", "low": "low", "mid": "mid", "medium": "mid", "middle": "mid",
           "high": "high", "quiet": "quiet", "silent": "quiet", "turbo": "turbo",
           "powerful": "turbo", "med": "mid", "highest": "highest", "lowest": "lowest"}
SWING_MAP = {"on": "on", "swing": "on", "auto": "on", "both": "both", "vertical": "on",
             "off": "off", "stop": "off", "fixed": "off", "fix": "off", "static": "off",
             "horizontal": "horizontal"}


class DecodeError(ValueError):
    pass


def broadlink(s):
    s = re.sub(r"[^A-Za-z0-9+/]", "", s)
    if len(s) % 4 == 1:
        s = s[:-1]
    s += "=" * (-len(s) % 4)
    try:
        b = base64.b64decode(s)
    except (binascii.Error, ValueError) as e:
        raise DecodeError(str(e))
    if len(b) < 6 or b[0] != 0x26:
        raise DecodeError("not a Broadlink IR packet")
    n = b[2] | (b[3] << 8)
    payload = b[4:4 + n]
    out = []
    i = 0
    while i < len(payload):
        v = payload[i]
        i += 1
        if v == 0:
            if i + 2 > len(payload):
                break
            v = (payload[i] << 8) | payload[i + 1]
            i += 2
            if v == 0:
                continue
        out.append(int(round(v * US_PER_TICK)))
    reps = b[1]
    return out, reps


def signed_raw(v):
    if isinstance(v, str):
        nums = [int(float(x)) for x in v.replace(",", " ").split()]
    else:
        nums = [int(x) for x in v]
    out = []
    last = None
    for x in nums:
        if x == 0:
            continue
        pos = x > 0
        if not out:
            if not pos:
                continue
            out.append(abs(x))
        elif pos == last:
            out[-1] += abs(x)
        else:
            out.append(abs(x))
        last = pos
    return out


def _decode(enc, ctrl, value):
    if isinstance(value, list):
        if value and all(isinstance(x, str) for x in value):
            value = value[0]  # a list of alternatives: use the first
        elif enc == "Base64":
            raise DecodeError("list value in a Base64 file")
    if enc == "Base64":
        t, _ = broadlink(value)
        return t
    if enc.lower() == "raw" and ctrl != "Xiaomi":
        return signed_raw(value)
    raise DecodeError("unsupported encoding %s/%s" % (ctrl, enc))


def _num(k):
    try:
        v = float(str(k).strip())
    except ValueError:
        return None
    return v


def load_smartir():
    """-> list of tables: {ref, manufacturer, models, off, states: [(mode, fan, swing, temp, t)]}."""
    out = []
    if not SMARTIR_DIR:
        return out
    for path in sorted(glob.glob(os.path.join(SMARTIR_DIR[0], "*.json"))):
        ref = os.path.basename(path)[:-5]
        if ref in INVALID:
            continue
        try:
            with open(path, encoding="utf-8") as f:
                txt = f.read()
            txt = re.sub(r",(\s*[}\]])", r"\1", txt)  # trailing commas (1541.json)
            d = json.loads(txt)
        except (ValueError, OSError):
            continue
        enc = d.get("commandsEncoding", "Base64")
        ctrl = d.get("supportedController", "Broadlink")
        if ctrl == "Xiaomi":
            continue
        fans = {str(f).lower() for f in d.get("fanModes", []) or []}
        swings = {str(s).lower() for s in d.get("swingModes", []) or []}
        cmds = d.get("commands", {})
        t = {"ref": ref, "manufacturer": d.get("manufacturer", ""),
             "models": d.get("supportedModels", []), "off": None, "states": [], "raw": []}
        if "off" in cmds and isinstance(cmds["off"], str):
            try:
                t["off"] = _decode(enc, ctrl, cmds["off"])
            except (DecodeError, ValueError):
                pass

        def walk(node, path):
            if isinstance(node, dict):
                for k, v in node.items():
                    walk(v, path + [str(k)])
            elif isinstance(node, (str, list)) and path and path[0].lower() != "off":
                mode = MODE_MAP.get(path[0].lower())
                if mode is None:
                    return
                fan = swing = None
                temp = None
                fan_set = swing_set = False
                for k in path[1:]:
                    kl = k.lower()
                    v = _num(k)
                    if v is not None and kl not in fans and kl not in swings:
                        temp = v
                    elif kl in fans and not fan_set:
                        fan, fan_set = FAN_MAP.get(kl, "?" + kl), True
                    elif kl in swings and not swing_set:
                        swing, swing_set = SWING_MAP.get(kl, "?" + kl), True
                    else:
                        return
                try:
                    frame = _decode(enc, ctrl, node)
                except (DecodeError, ValueError):
                    return
                if frame:
                    t["states"].append((mode, fan, swing, temp, frame))
                    t["raw"].append({"path": path})
        walk(cmds, [])
        if t["states"] or t["off"]:
            out.append(t)
    return out
