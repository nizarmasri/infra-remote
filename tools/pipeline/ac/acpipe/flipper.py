"""Parser for Flipper Zero `.ir` files: Flipper-IRDB `ACs/` (one file per remote) and the
firmware universal `ac.ir` libraries (groups of signals introduced by `# Model:` comments).

Each remote becomes a simple ("buttons") table with canonical AC keys. When a remote holds a
regular grid of captured states (Cool_16 ... Cool_30, Heat_xx ...) plus an explicit off signal,
it is also promoted to a stateful table (mode x temperature).
Parsed (protocol) signals are rendered for NEC, NECext and Samsung32; other protocols are
skipped (Flipper's AC captures are almost all raw).
"""
import collections
import glob
import os
import re

from .util import log

# ----------------------------------------------------------------------------- file format


def read_signals(text):
    """-> list of dicts (name, type, frequency, data | protocol/address/command, model)."""
    sigs = []
    cur = None
    model = ""
    for raw in text.splitlines():
        line = raw.strip()
        if not line:
            continue
        if line.startswith("#"):
            m = re.match(r"#\s*Model\s*:\s*(.+)", line, re.I)
            if m:
                model = m.group(1).strip()
            continue
        if ":" not in line:
            continue
        k, v = line.split(":", 1)
        k = k.strip().lower()
        v = v.strip()
        if k == "name":
            cur = {"name": v, "model": model}
            sigs.append(cur)
        elif cur is not None:
            cur[k] = v
    return sigs


def _nec_like(hdr_mark, hdr_space, bytes_, freq=38000):
    f = [hdr_mark, hdr_space]
    for b in bytes_:
        for i in range(8):
            f += [560, 1690 if (b >> i) & 1 else 560]
    f.append(560)
    total = sum(f)
    f.append(max(108000 - total, 20000))
    return f


def render(sig):
    """-> (carrier_hz, timings) or None."""
    t = sig.get("type", "").lower()
    if t == "raw":
        try:
            data = [abs(int(float(x))) for x in sig.get("data", "").split()]
            freq = int(float(sig.get("frequency", "38000")))
        except ValueError:
            return None
        return (freq, data) if len(data) >= 8 else None
    if t == "parsed":
        proto = sig.get("protocol", "")
        try:
            a = [int(x, 16) for x in sig.get("address", "").split()]
            c = [int(x, 16) for x in sig.get("command", "").split()]
        except ValueError:
            return None
        if len(a) < 2 or len(c) < 2:
            return None
        if proto == "NEC":
            return 38000, _nec_like(9000, 4500, [a[0], a[0] ^ 0xFF, c[0], c[0] ^ 0xFF])
        if proto == "NECext":
            return 38000, _nec_like(9000, 4500, [a[0], a[1], c[0], c[1]])
        if proto == "Samsung32":
            return 38000, _nec_like(4500, 4500, [a[0], a[0], c[0], c[0] ^ 0xFF])
    return None


# ----------------------------------------------------------------------------- names -> keys

KEYMAP = {
    "power": "POWER", "onoff": "POWER", "on_off": "POWER", "pwr": "POWER", "power_toggle": "POWER",
    "toggle": "POWER", "power_on_off": "POWER",
    "off": "POWER_OFF", "power_off": "POWER_OFF", "poweroff": "POWER_OFF", "turn_off": "POWER_OFF",
    "on": "POWER_ON", "power_on": "POWER_ON", "poweron": "POWER_ON", "turn_on": "POWER_ON",
    "cool": "AC_COOL", "mode_cool": "AC_COOL", "cooling": "AC_COOL", "cold": "AC_COOL",
    "heat": "AC_HEAT", "mode_heat": "AC_HEAT", "heating": "AC_HEAT", "hot": "AC_HEAT",
    "dry": "AC_DRY", "dh": "AC_DRY", "mode_dry": "AC_DRY", "dehumidify": "AC_DRY", "dehum": "AC_DRY",
    "dehumidifier": "AC_DRY",
    "fan_only": "AC_FAN", "mode_fan": "AC_FAN", "fanonly": "AC_FAN", "ventilate": "AC_FAN",
    "auto": "AC_AUTO", "mode_auto": "AC_AUTO", "automatic": "AC_AUTO",
    "temp+": "TEMP_UP", "temp_up": "TEMP_UP", "tempup": "TEMP_UP", "temp_plus": "TEMP_UP", "up": "TEMP_UP",
    "temp_inc": "TEMP_UP", "temperature_up": "TEMP_UP", "t+": "TEMP_UP", "+": "TEMP_UP", "plus": "TEMP_UP",
    "temp-": "TEMP_DOWN", "temp_down": "TEMP_DOWN", "temp_dn": "TEMP_DOWN", "tempdown": "TEMP_DOWN",
    "temp_minus": "TEMP_DOWN", "down": "TEMP_DOWN", "temp_dec": "TEMP_DOWN", "temperature_down": "TEMP_DOWN",
    "t-": "TEMP_DOWN", "-": "TEMP_DOWN", "minus": "TEMP_DOWN",
    "swing": "SWING", "swing_on": "SWING", "oscillate": "SWING", "louver": "SWING", "vane": "SWING",
    "swing_toggle": "SWING", "airflow": "SWING", "rotate": "SWING",
    "fan": "FAN_SPEED", "speed": "FAN_SPEED", "fan_speed": "FAN_SPEED", "fanspeed": "FAN_SPEED",
    "wind_speed": "FAN_SPEED", "fan_spd": "FAN_SPEED",
    "fan_up": "FAN_SPEED_UP", "speed_up": "FAN_SPEED_UP", "fan+": "FAN_SPEED_UP", "fan_faster": "FAN_SPEED_UP",
    "speed+": "FAN_SPEED_UP",
    "fan_down": "FAN_SPEED_DOWN", "speed_down": "FAN_SPEED_DOWN", "fan-": "FAN_SPEED_DOWN", "fan_slower": "FAN_SPEED_DOWN",
    "speed-": "FAN_SPEED_DOWN",
    "up_temp": "TEMP_UP", "down_temp": "TEMP_DOWN", "+_temp": "TEMP_UP", "-_temp": "TEMP_DOWN",
    "tmp_up": "TEMP_UP", "tmp_dn": "TEMP_DOWN", "pwr_sw": "POWER", "power_on/off": "POWER", "temp_+": "TEMP_UP", "temp_-": "TEMP_DOWN", "tmp+": "TEMP_UP", "tmp-": "TEMP_DOWN", "temp_dwn": "TEMP_DOWN",
    "timer": "TIMER", "sleep": "SLEEP", "light": "LIGHT", "led": "LIGHT", "display": "LIGHT", "lamp": "LIGHT",
}
MODE_WORD = {"cool": "cool", "cold": "cool", "heat": "heat", "hot": "heat", "dry": "dry", "dh": "dry",
             "fan": "fan", "auto": "auto"}
MODE_LABEL = {"cool": "Cool", "heat": "Heat", "dry": "Dry", "fan": "Fan", "auto": "Auto"}


def classify(name):
    """-> (key, label, grid) where grid is (mode, temp) for a captured state, else None."""
    raw = name.strip()
    raw = re.sub(r"(?<=[a-z])(?=[A-Z])", "_", raw)  # camelCase -> camel_Case
    n = raw.lower().replace("°", "").replace("º", "").replace(":", "")
    n = re.sub(r"\s*\+$", "+", n)
    n = re.sub(r"\s*-$", "-", n) if re.search(r"[a-z]\s*-$", n) else n
    n = re.sub(r"[\s\-]+(?=.)", "_", n) if not n.endswith(("+", "-")) else re.sub(r"[\s\-]+(?=.)", "_", n[:-1]) + n[-1]
    m = re.fullmatch(r"(cool|cold|heat|hot|dry|dh|fan|auto)_?(\d{2}(?:\.5)?)(?:c|f)?", n)
    if m:
        mode = MODE_WORD[m.group(1)]
        temp = float(m.group(2))
        return "", "%s %s°" % (MODE_LABEL[mode], m.group(2)), (mode, temp)
    m = re.fullmatch(r"(cool|heat)_(hi|lo|high|low)", n)
    if m:
        return "", "%s %s" % (MODE_LABEL[m.group(1)], "high" if m.group(2).startswith("h") else "low"), None
    m = re.fullmatch(r"(?:temp_?)?(\d{2})(?:c|f)?", n)
    if m and 16 <= int(m.group(1)) <= 90:
        return "", "%s°" % m.group(1), None
    if n in KEYMAP:
        key = KEYMAP[n]
        return key, "", None
    label = re.sub(r"(?<=[A-Za-z])-(?=[A-Za-z])", " ", re.sub(r"[_\s]+", " ", raw)).strip()
    if label.isupper() and len(label) > 3:
        label = label.lower()
    elif re.search(r"[a-z] [A-Z][a-z]", label):  # "Swing Off", split camelCase -> lower case
        label = label.lower()
    label = label[:1].upper() + label[1:] if label else name
    return "", label[:24], None


# ----------------------------------------------------------------------------- tables


def make_tables(source, ref, manufacturer, models, sigs, stats, license_):
    buttons = []
    seen_names = set()
    grid = {}
    carriers = collections.Counter()
    for s in sigs:
        nm = s.get("name", "").strip()
        if not nm or nm.lower() in seen_names:
            continue
        r = render(s)
        if r is None:
            stats.count("flipper_signals_unrenderable")
            continue
        seen_names.add(nm.lower())
        freq, frame = r
        carriers[freq] += 1
        key, label, cell = classify(nm)
        buttons.append({"key": key, "label": label, "frame": frame})
        if cell and cell not in grid:
            grid[cell] = frame
    if not buttons:
        return []
    carrier = carriers.most_common(1)[0][0]
    # canonical keys must be unique within a remote
    used = set()
    for b in buttons:
        if b["key"]:
            if b["key"] in used:
                from_key = b["key"]
                b["key"] = ""
                b["label"] = b["label"] or from_key.replace("_", " ").capitalize()
            used.add(b["key"])
    base = {"schema": "infra.ac.table/1", "source": source, "license": license_, "manufacturer": manufacturer,
            "models": models, "carrierHz": carrier}
    out = [dict(base, sourceRef=ref, kind="buttons", buttons=buttons)]
    off = next((b["frame"] for b in buttons if b["key"] == "POWER_OFF"), None)
    by_mode = collections.Counter(m for m, _ in grid)
    if off is not None and by_mode and max(by_mode.values()) >= 5:
        states = [{"mode": m, "fan": "", "swing": "", "temp": t, "frame": f}
                  for (m, t), f in sorted(grid.items()) if by_mode[m] >= 3]
        out.append(dict(base, sourceRef=ref + "#grid", kind="table", off=off, states=states,
                        temperatureUnit="F" if max(t for _, t in grid) > 45 else "C"))
        stats.count("flipper_grid_promoted")
    return out


def _brand_from_model(model, known):
    """Longest leading word sequence (up to 3 words) that is a known brand name, else the first word."""
    from .normalize import Brands
    m = re.split(r"[.;(]", model)[0].strip()
    words = [w for w in re.split(r"[\s_\-/]+", m) if w]
    for n in (3, 2, 1):
        if len(words) > n or (len(words) == n and n == 1):
            cand = " ".join(words[:n])
            if Brands.key(cand) in known:
                return cand, m
    return (words[0] if words else ""), m


def parse_source(sid, cache_dir, stats):
    if sid == "flipper_irdb":
        roots = glob.glob(os.path.join(cache_dir, "x", "*", "*", "ACs"))
        if not roots:
            log("flipper_irdb: no extracted ACs directory")
            return
        root = roots[0]
        for path in sorted(glob.glob(os.path.join(root, "**", "*.ir"), recursive=True)):
            rel = os.path.relpath(path, os.path.dirname(root))
            parts = os.path.relpath(path, root).split(os.sep)
            brand = parts[0].replace("_", " ").strip()
            stem = os.path.splitext(parts[-1])[0]
            model = re.sub(r"^%s[\s_\-]*" % re.escape(parts[0]), "", stem, flags=re.I).replace("_", " ").strip()
            model = re.sub(r"\b(ac|a/c|air ?con(ditioner)?|remote)\b", "", model, flags=re.I).strip(" -_")
            try:
                text = open(path, encoding="utf-8", errors="replace").read()
            except OSError as e:
                stats.drop(sid, rel, "unreadable: %s" % e)
                continue
            sigs = read_signals(text)
            tables = make_tables(sid, rel, brand, [model] if model else [], sigs, stats, "unclear")
            if not tables:
                stats.drop(sid, rel, "no renderable signals")
            yield from tables
    elif sid == "flipper_fw":
        from .normalize import Brands
        known = set(Brands().alias)
        for d in glob.glob(os.path.join(os.path.dirname(cache_dir), "flipper_irdb", "x", "*", "*", "ACs", "*")):
            known.add(Brands.key(os.path.basename(d).replace("_", " ")))
        for path in sorted(glob.glob(os.path.join(cache_dir, "*.ir"))):
            name = os.path.basename(path)
            sigs = read_signals(open(path, encoding="utf-8", errors="replace").read())
            groups = collections.OrderedDict()
            for s in sigs:
                if not s.get("model"):
                    stats.count("flipper_fw_signals_without_model")
                    continue
                groups.setdefault(s["model"], []).append(s)
            for model, ss in groups.items():
                first, full = _brand_from_model(model, known)
                if not first or first.lower() in ("unknown", "generic", "test"):
                    stats.count("flipper_fw_groups_unattributed")
                    continue
                rest = full[len(first):].strip(" -_")
                yield from make_tables(sid, "%s#%s" % (name, model), first, [rest] if rest else [], ss, stats, "GPL-3.0 repository")
