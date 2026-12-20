"""Stage `normalize`: canonical brands, AcMode ids, fan/swing tokens, sorted temperatures,
Fahrenheit detection and frame validation / repair. Input: intermediate tables (INTERMEDIATE.md).
Output: normalised tables with `cells` = [mode, fan, swing, temp|None, frame]."""
import collections
import os
import re
import unicodedata

from .util import PIPE, load_json

TRAIL_GAP = 40000        # us: final OFF that completes every pattern
MAX_INTERNAL_GAP = 100000
MAX_TOTAL_US = 1_900_000
MAX_ENTRIES = 1600
MIN_DURATION = 170       # shorter pulses are capture glitches (no AC protocol uses < 300 us)


class Brands:
    def __init__(self):
        d = load_json(os.path.join(PIPE, "brands.json"))
        self.by_slug = {}
        self.alias = {}
        self.families = d.get("families", {})
        self.overrides = d.get("overrides", {})
        for slug, name, pop, aliases in d["brands"]:
            self.by_slug[slug] = {"slug": slug, "name": name, "popularity": pop}
            for a in [slug, name] + aliases:
                self.alias[self.key(a)] = slug

    @staticmethod
    def key(s):
        s = unicodedata.normalize("NFKD", s)
        s = "".join(c for c in s if not unicodedata.combining(c))
        return re.sub(r"[^0-9a-z\u3400-\u9fff]", "", s.lower())

    @staticmethod
    def slugify(s):
        s = unicodedata.normalize("NFKD", s)
        s = "".join(c for c in s if not unicodedata.combining(c))
        return re.sub(r"[^0-9a-z]+", "-", s.lower()).strip("-")

    def resolve(self, manufacturer):
        """-> list of (slug, name, popularity) for a manufacturer string (may name several)."""
        m = re.sub(r"\(.*?\)", "", manufacturer or "").strip()
        if not m:
            return []
        k = self.key(m)
        if k in self.alias:
            return [self.by_slug[self.alias[k]]]
        parts = [p.strip() for p in re.split(r"\s*[/,;]\s*", m) if p.strip()]
        if len(parts) > 1:
            out = []
            for p in parts:
                for b in self.resolve(p):
                    if b not in out:
                        out.append(b)
            return out
        # first word match ("Midea Mission" -> Midea) for known brands only
        first = self.key(m.split()[0]) if m.split() else ""
        if first in self.alias and len(first) >= 3:
            return [self.by_slug[self.alias[first]]]
        name = m if not m.isupper() or len(m) <= 4 else m.title()
        slug = self.slugify(name)
        if not slug:
            return []
        return [{"slug": slug, "name": name, "popularity": 0}]


# ---------------------------------------------------------------------------------------------
# Modes, fans, swings

MODE_MAP = {
    "cool": "cool", "cooling": "cool", "cold": "cool",
    "heat": "heat", "heating": "heat", "hot": "heat",
    "dry": "dry", "dh": "dry", "dehumidify": "dry", "dehumidification": "dry", "humidity": "dry",
    "fan": "fan", "fanonly": "fan", "fan_only": "fan", "wind": "fan", "ventilation": "fan", "blow": "fan",
    "auto": "auto", "heatcool": "auto", "heat_cool": "auto", "automatic": "auto", "ai": "auto",
}
MODE_ORDER = ["cool", "heat", "dry", "fan", "auto"]
# preference when several source modes map to the same id (lower = preferred)
MODE_PREF = {"heat_cool": 0, "auto": 1}

FAN_TOKEN = {
    "auto": "auto", "automatic": "auto", "autofan": "auto",
    "quiet": "quiet", "silent": "quiet", "silence": "quiet", "mute": "quiet", "night": "quiet", "sleep": "quiet",
    "ultralow": "quiet", "soft": "quiet",
    "low": "low", "min": "low", "lowest": "low", "l1": "low", "lo": "low",
    "mid": "mid", "medium": "mid", "med": "mid", "middle": "mid", "normal": "mid",
    "high": "high", "max": "high", "maximum": "high", "highest": "high", "hi": "high",
    "turbo": "turbo", "powerful": "turbo", "hipower": "turbo", "hi_power": "turbo", "strong": "turbo",
    "superhigh": "turbo", "super high": "turbo", "jet": "turbo", "boost": "turbo",
}
# rank of speed words, used when a file has more tiers than low/mid/high
SPEED_RANK = {
    "ultralow": 0, "lowest": 1, "min": 1, "low": 2, "lowmedium": 3, "mediumlow": 3, "lowmid": 3,
    "mid": 4, "medium": 4, "med": 4, "middle": 4, "normal": 4, "mediumhigh": 5, "midhigh": 5,
    "high": 6, "highest": 7, "max": 7, "maximum": 7, "superhigh": 8,
}
FAN_ORDER = ["auto", "quiet", "low", "mid", "high", "turbo"]
CONTRACT_FANS = set(FAN_ORDER) | {str(i) for i in range(1, 10)}
CONTRACT_SWINGS = {"off", "on", "auto", "vertical", "horizontal", "both", "top", "middle", "bottom"} | \
    {str(i) for i in range(1, 10)}
_TOKENS = None


def tokens_config():
    global _TOKENS
    if _TOKENS is None:
        _TOKENS = load_json(os.path.join(PIPE, "tokens.json"))
    return _TOKENS


def token_allowed(axis, tok):
    """axis: 'fans' or 'swings'. True for contract tokens and reviewed extras (tokens.json)."""
    if tok == "":
        return True
    base = CONTRACT_FANS if axis == "fans" else CONTRACT_SWINGS
    return tok in base or tok in tokens_config()[axis]["allowed"]

SWING_TOKEN = {
    "off": "off", "stop": "off", "static": "off", "fixed": "off", "swingoff": "off", "stopswing": "off",
    "none": "off", "updownoff": "off", "nos": "off", "noswing": "off", "": "off", "fix": "off",
    "on": "on", "swing": "on", "swingon": "on", "updown": "vertical",
    "auto": "auto", "3dauto": "auto",
    "vertical": "vertical", "vswing": "vertical", "verticalswing": "vertical",
    "horizontal": "horizontal", "hswing": "horizontal", "horizontalswing": "horizontal",
    "both": "both", "full": "both",
    "top": "top", "up": "top", "highest": "top",
    "middle": "middle", "mid": "middle", "center": "middle", "centre": "middle", "medium": "middle",
    "bottom": "bottom", "down": "bottom", "lowest": "bottom",
}
SWING_ORDER = ["off", "on", "auto", "vertical", "horizontal", "both", "top", "high", "mid high", "middle",
               "mid low", "low", "bottom", "top fixed", "middle fixed", "bottom fixed", "half up", "half down",
               "left swing", "right swing"]


def _k(s):
    return re.sub(r"[^0-9a-z]", "", str(s).lower())


def map_fans(raw_fans):
    """raw names (in source order) -> dict raw->token, list of tokens in display order."""
    names = [f for f in raw_fans if str(f).strip() != ""]
    keys = {f: _k(f) for f in names}
    m = {}
    levels = []
    for f in names:
        k = keys[f]
        mm = re.fullmatch(r"(?:level|speed|l|s|fan)?(\d{1,2})", k)
        if mm:
            levels.append((int(mm.group(1)), f))
    special = {f for f in names if FAN_TOKEN.get(keys[f]) in ("auto", "quiet", "turbo")}
    speed = [f for f in names if f not in special and keys[f] in SPEED_RANK]
    speed_tokens = {FAN_TOKEN.get(keys[f]) for f in speed}
    many_tiers = len(speed) > len(speed_tokens) or any(keys[f] not in FAN_TOKEN for f in speed)
    if levels and len(levels) >= 2:
        nums = sorted(n for n, _ in levels)
        if nums[-1] > 9:  # percentages (20, 40, ...): renumber
            for i, (n, f) in enumerate(sorted(levels)):
                m[f] = str(i + 1)
        else:
            for n, f in levels:
                m[f] = str(n)
    if many_tiers:
        for i, f in enumerate(sorted(speed, key=lambda f: SPEED_RANK[keys[f]])):
            m[f] = str(i + 1)
    used = set(m.values())
    for f in names:
        if f in m:
            continue
        tok = FAN_TOKEN.get(keys[f])
        if tok is None or tok in used:
            tok = re.sub(r"\s+", " ", str(f).strip().lower())
            if tok in used:
                tok = tok + "-" + str(len(used))
        m[f] = tok
        used.add(tok)
    fix = tokens_config()["fans"]["map"]
    m = {f: fix.get(tok, tok) for f, tok in m.items()}

    def order(tok):
        if tok in FAN_ORDER:
            return (0 if tok == "auto" else 1, FAN_ORDER.index(tok), 0)
        if tok.isdigit():
            return (2, int(tok), 0)
        return (3, 0, names.index(next(f for f in names if m[f] == tok)))
    tokens = sorted(set(m.values()) - {""}, key=order)
    # turbo after numbers
    if "turbo" in tokens and any(t.isdigit() for t in tokens):
        tokens.remove("turbo")
        tokens.append("turbo")
    return m, tokens


def map_swings(raw_swings):
    names = [s for s in raw_swings if str(s).strip() != ""]
    keys = {s: _k(s) for s in names}
    m = {}
    used = set()
    pos = [s for s in names if re.fullmatch(r"(?:position|pos|p)(\d)", keys[s])]
    for s in pos:
        m[s] = re.fullmatch(r"(?:position|pos|p)(\d)", keys[s]).group(1)
        used.add(m[s])
    has_h = any(SWING_TOKEN.get(keys[s]) == "horizontal" for s in names)
    for s in names:
        if s in m:
            continue
        k = keys[s]
        tok = SWING_TOKEN.get(k)
        if k in ("high", "low"):
            tok = k
        if tok == "on" and has_h:
            tok = "vertical"
        if tok is None or tok in used:
            tok = re.sub(r"[_\s]+", " ", str(s).strip().lower())
            if tok in used:
                tok = tok + "-" + str(len(used))
        m[s] = tok
        used.add(tok)
    fix = tokens_config()["swings"]["map"]
    m = {s: fix.get(tok, tok) for s, tok in m.items()}
    vals = set(m.values())
    if "on" in vals and "auto" in vals and not vals & {"vertical", "horizontal", "both"}:
        # "swing" next to "auto" (automatic vane): the vane swings up and down
        m = {s: ("vertical" if tok == "on" else tok) for s, tok in m.items()}

    def order(tok):
        if tok in SWING_ORDER:
            return (0, SWING_ORDER.index(tok), 0)
        if tok.isdigit():
            return (1, int(tok), 0)
        return (2, 0, names.index(next(x for x in names if m[x] == tok)))
    return m, sorted(set(m.values()) - {""}, key=order)


# ---------------------------------------------------------------------------------------------
# Labels of simple (fixed-button) ACs

_MODE_WORDS = {"cool": "Cool", "cold": "Cool", "heat": "Heat", "dry": "Dry", "fan": "Fan", "fan only": "Fan only",
               "auto": "Auto", "super cool": "Super cool", "super heat": "Super heat", "temp": "", "temp heat": "Heat",
               "temp cool": "Cool", "": ""}
_TEMP_RE = re.compile(r"^(?P<on>on |off )?(?P<mode>super cool|super heat|temp heat|temp cool|fan only|cool|cold|heat|"
                      r"dry|fan|auto|temp)?\s*(?P<n>\d{2}(?:\.5)?)\s*(?P<unit>°\s*[cf]?|º|c\b|f\b|celsius|celcius|"
                      r"degrees?|deg)?(?P<rest>(?:\s+.*)?)$", re.I)
_ACRONYMS = {"LED", "UVC", "UV", "AC", "3D", "FP", "OK", "ECO2"}
_WORDS = {"horiz": "horizontal", "verti": "vertical", "swg": "swing", "tmp": "temp", "hi": "high", "lo": "low",
          "med": "medium", "temp.": "temp"}


def _celsius(n, unit, mode):
    """Celsius value of a preset temperature, or None if the number is not a plausible AC setpoint."""
    unit = (unit or "").lower()
    if "f" in unit or (n >= 50 and (unit or mode)):
        if not 50 <= n <= 95:
            return None
        c = round((n - 32) * 5 / 9 * 2) / 2  # 0.5 steps: every whole Fahrenheit value stays distinct
    else:
        if not 16 <= n <= 32 or (not unit and not mode and n % 1):
            return None
        c = n
    return ("%g" % c)


def plain_label(label):
    """Short, plain label for a custom key of a simple AC (see tokens.json 'labels' for exact rewrites)."""
    s = re.sub(r"\s+", " ", str(label)).strip()
    if not s:
        return s
    exact = tokens_config().get("labels", {})
    if s.lower() in exact:
        return exact[s.lower()]
    s = re.sub(r"^mode: ?", "", s, flags=re.I)
    # temperature presets: "<Mode> <n>°[ rest]" in Celsius
    m = _TEMP_RE.match(s)
    if m and (m.group("mode") or m.group("unit") or m.group("on") or m.group("rest")):
        mode = _MODE_WORDS.get((m.group("mode") or "").lower(), "")
        c = _celsius(float(m.group("n")), m.group("unit"), mode)
        rest = m.group("rest").strip()
        if c is not None and not re.match(r"^(h|hr|hrs|hours?|min|%|percent)\b", rest, re.I):
            rest = re.sub(r"(?<=[a-z])(?=\d)", " ", rest.lower())
            rest = " ".join(_WORDS.get(w, w) for w in rest.split(" "))
            head = ((m.group("on") or "").strip().capitalize() + " " + mode.lower()).strip() if m.group("on") else mode
            out = ("%s %s°" % (head, c)).strip() + (" " + rest if rest else "")
            return out[:1].upper() + out[1:]
    # swing keys: vertical is the default axis, horizontal must say so (the app picks the glyph from it)
    m = re.match(r"^swing\s*([vh])\b\s*(.*)$", s, re.I)
    if m:
        rest = m.group(2).strip().lower()
        rest = re.sub(r"^pos\s*(\d)$", r"position \1", rest)
        out = ("Swing " if m.group(1).lower() == "v" else "Horizontal swing ") + rest
        return out.strip()
    m = re.match(r"^capacity\s*(\d+)\s*%?$", s, re.I)
    if m:
        return "Capacity %s%%" % m.group(1)
    m = re.match(r"^(\d+)\s*(?:percent|%)$", s, re.I)
    if m:
        return "%s%%" % m.group(1)
    m = re.match(r"^fan\s*(\d)\s*speed$", s, re.I)
    if m:
        return "Fan speed %s" % m.group(1)
    words = []
    for w in s.split(" "):
        if w.isupper() and len(w) > 1 and w not in _ACRONYMS:
            w = w.lower()
        words.append(_WORDS.get(w.lower(), w) if w.lower() in _WORDS else w)
    # sentence case: "Fan Auto" -> "Fan auto", "Off Timer" -> "Off timer" (acronyms stay)
    words = [w if i == 0 or not (w.isalpha() and w[:1].isupper() and w[1:].islower()) else w.lower()
             for i, w in enumerate(words)]
    s = " ".join(words)
    s = re.sub(r"(?<=[a-z]{3})(?=\d$)", " ", s)  # "Fan only1" -> "Fan only 1", "Speed1" -> "Speed 1"
    return s[:1].upper() + s[1:]


# ---------------------------------------------------------------------------------------------
# Frames

class FrameError(ValueError):
    pass


def repair_frame(frame, stats=None):
    """Validate and repair one capture. Returns a new list (even length, ends with TRAIL_GAP)."""
    f = [int(abs(x)) for x in frame if x]
    if len(f) < 8:
        raise FrameError("too short (%d entries)" % len(f))
    # leading junk: a lone glitch pulse before the real frame
    while len(f) >= 4 and f[0] < MIN_DURATION:
        f = f[2:]
        if stats:
            stats.count("glitches_merged")
    # a tiny pulse merges with its neighbours (mark-glitch-mark -> one mark, space-spike-space ->
    # one space); repeated until stable
    repaired = 0
    while True:
        g = [f[0]]
        i = 1
        changed = False
        while i < len(f):
            if f[i] < MIN_DURATION and i + 1 < len(f):
                g[-1] += f[i] + f[i + 1]
                if stats:
                    stats.count("glitch_marks_merged" if i % 2 == 0 else "glitch_spaces_merged")
                i += 2
                changed = True
                repaired += 1
            else:
                g.append(f[i])
                i += 1
        f = g
        if not changed:
            break
    # trailing tiny pulse
    if len(f) % 2 == 0 and f[-2] < MIN_DURATION:
        f = f[:-2]  # the space before it becomes the trailing gap
        repaired += 1
    elif len(f) % 2 == 1 and f[-1] < MIN_DURATION:
        f = f[:-1]
        repaired += 1
    if stats and repaired:
        stats.count("glitches_merged", repaired)
    if len(f) < 8 or min(f[:-1]) < MIN_DURATION:
        raise FrameError("unrepairable glitch")
    if len(f) % 2 == 1:
        f.append(TRAIL_GAP)
    else:
        f[-1] = TRAIL_GAP if f[-1] >= 5000 else max(f[-1], TRAIL_GAP)
    # cap long internal gaps (multiple presses in one capture)
    for i in range(1, len(f) - 1, 2):
        if f[i] > MAX_INTERNAL_GAP:
            f[i] = MAX_INTERNAL_GAP
    if len(f) > MAX_ENTRIES:
        raise FrameError("too many entries (%d)" % len(f))
    total = sum(f)
    if total > MAX_TOTAL_US:
        raise FrameError("too long (%d us)" % total)
    if max(f[0::2]) > 50000:
        raise FrameError("implausible mark (%d us)" % max(f[0::2]))
    return f


def normalize_table(t, brands, stats):
    """Intermediate table -> normalised table dict, or None (dropped, reason logged)."""
    src, ref = t.get("source", "?"), t.get("sourceRef", "?")
    tid = "%s:%s" % (src, ref)
    bl = brands.resolve(t.get("manufacturer", ""))
    if tid in brands.overrides:
        bl = [brands.by_slug[s] for s in brands.overrides[tid]]
        stats.note(src, ref, "brand override: %s" % brands.overrides[tid])
    if (not bl or all(b["slug"] not in brands.by_slug for b in bl)) and t.get("aliases"):
        # e.g. IRext gives Chinese names as aliases: use them when the main name is unknown
        for a in t["aliases"]:
            ab = brands.resolve(str(a))
            if ab and all(b["slug"] in brands.by_slug for b in ab):
                bl = ab
                break
    if not bl:
        stats.drop(src, ref, "no manufacturer")
        return None
    carrier = int(t.get("carrierHz") or 38000)
    if not 30000 <= carrier <= 60000:
        stats.drop(src, ref, "implausible carrier %d" % carrier)
        return None
    out = {
        "id": tid, "source": src, "sourceRef": ref, "license": t.get("license", ""),
        "brands": [b["slug"] for b in bl], "brandInfo": bl,
        "manufacturer": t.get("manufacturer", ""),
        "models": list(dict.fromkeys(m for m in t.get("models", []) if m)),
        "carrierHz": carrier, "kind": t.get("kind", "table"),
        "quality": t.get("quality"),
    }
    if out["kind"] == "buttons":
        buttons = []
        for b in t.get("buttons", []):
            try:
                fr = repair_frame(b["frame"], stats)
            except FrameError as e:
                stats.count("frames_dropped")
                stats.frame_drop(src, ref, b.get("label") or b.get("key"), str(e))
                continue
            buttons.append([b.get("key", ""), b.get("label", ""), fr])
        if not buttons:
            stats.drop(src, ref, "no valid buttons")
            return None
        # plain, consistent labels for custom keys (a rewrite that would make two keys look alike is skipped)
        new = [plain_label(b[1]) if not b[0] else b[1] for b in buttons]
        counts = collections.Counter(x.lower() for x in new)
        for b, n in zip(buttons, new):
            if n != b[1] and counts[n.lower()] == 1:
                stats.count("labels_rewritten")
                stats.extra.setdefault("label_map", []).append([b[1], n])
                b[1] = n
        out["buttons"] = buttons
        return out

    # --- stateful table
    raw_states = t.get("states", [])
    raw_modes = list(dict.fromkeys([s["mode"] for s in raw_states]))
    mode_of = {}
    chosen = {}
    for rm in raw_modes:
        mid = MODE_MAP.get(str(rm).lower().replace(" ", "_")) or MODE_MAP.get(_k(rm))
        if mid is None:
            stats.count("modes_unmapped")
            stats.note(src, ref, "mode %r not mappable: dropped" % rm)
            continue
        pref = MODE_PREF.get(str(rm).lower(), 5)
        if mid in chosen and chosen[mid][1] <= pref:
            stats.note(src, ref, "mode %r duplicates %r: dropped" % (rm, chosen[mid][0]))
            continue
        if mid in chosen:
            stats.note(src, ref, "mode %r duplicates %r: dropped" % (chosen[mid][0], rm))
            del mode_of[chosen[mid][0]]
        chosen[mid] = (rm, pref)
        mode_of[rm] = mid
    # fan names that smuggle a swing setting ("Auto + Swing")
    split = {}
    for s in raw_states:
        fn = str(s.get("fan", ""))
        if "+" in fn and "swing" in fn.lower() and not s.get("swing"):
            a, b = fn.split("+", 1)
            split[fn] = (a.strip(), b.strip())
    raw_fans = list(dict.fromkeys([split.get(s["fan"], (s["fan"],))[0] for s in raw_states if s.get("fan", "") != ""]))
    raw_swings = list(dict.fromkeys(
        [split[s["fan"]][1] if s.get("fan") in split else s.get("swing", "") for s in raw_states]))
    raw_swings = [x for x in raw_swings if x != ""]
    fan_map, fans = map_fans(raw_fans)
    swing_map, swings = map_swings(raw_swings)
    text = ("%s %s" % (t.get("notes", ""), t.get("validation", ""))).lower()
    # generator verdicts: quality <= 60 = toggle / key-code / prefix-only; "quality capped" = wrong
    # repeat count or gap against a capture
    # (captured sources are never capped: their source quality only orders them within a tier)
    out["capped"] = t.get("evidence", "captured") != "captured" and bool(
        (t.get("quality") or 100) <= 60 or "quality capped" in text)

    unit = (t.get("temperatureUnit") or "C").upper()[:1]
    temps = sorted({float(s["temp"]) for s in raw_states if s.get("temp") is not None})
    fahrenheit = unit == "F" or (temps and temps[-1] > 45)
    if temps and fahrenheit and temps[0] < 40:
        stats.drop(src, ref, "temperature unit inconsistent")
        return None
    if temps:
        lo, hi = (50, 95) if fahrenheit else (8, 35)
        bad = [x for x in temps if not lo <= x <= hi]
        if bad:
            stats.note(src, ref, "temperatures out of range dropped: %s" % bad)
            temps = [x for x in temps if lo <= x <= hi]
    cells = {}
    len_repaired = set()
    for s in raw_states:
        mid = mode_of.get(s["mode"])
        if mid is None:
            continue
        fn = s.get("fan", "")
        sw = s.get("swing", "")
        if fn in split:
            fn, sw = split[fn]
        fan = fan_map.get(fn, "") if fn != "" else ""
        swing = swing_map.get(sw, "") if sw != "" else ""
        temp = s.get("temp")
        if temp is not None:
            temp = float(temp)
            if temp not in temps:
                continue
            temp = round(temp * 2) / 2
        try:
            fr = repair_frame(s["frame"], stats)
        except FrameError as e:
            stats.count("frames_dropped")
            stats.frame_drop(src, ref, "%s/%s/%s/%s" % (s["mode"], fn, sw, temp), str(e))
            continue
        key = (mid, fan, swing, temp)
        raw_len = len(s["frame"]) + (len(s["frame"]) % 2)
        if len(fr) != raw_len:
            len_repaired.add(key)
        if key in cells:
            stats.count("duplicate_cells")
            continue
        cells[key] = fr
    if not cells:
        stats.drop(src, ref, "no valid state frames")
        return None
    # modes that have both temperature cells and temperature-less cells: keep the temperature ones
    with_t = {k[0] for k in cells if k[3] is not None}
    for k in [k for k in cells if k[3] is None and k[0] in with_t]:
        del cells[k]
        stats.count("templess_cells_dropped")
    # same for fan and swing: within one mode an axis is either chosen or "don't care" ("")
    for axis in (1, 2):
        with_v = {k[0] for k in cells if k[axis] != ""}
        for k in [k for k in cells if k[axis] == "" and k[0] in with_v]:
            del cells[k]
            stats.count("axisless_cells_dropped")
    try:
        off = repair_frame(t["off"], stats)
    except (FrameError, KeyError) as e:
        stats.drop(src, ref, "off frame invalid: %s" % e)
        return None
    on = None
    if t.get("on"):
        try:
            on = repair_frame(t["on"], stats)
            stats.count("power_on_frames")
        except FrameError as e:
            stats.note(src, ref, "power-on frame dropped: %s" % e)
    # an axis with a single value is no choice at all: make it "don't care"
    for axis in (1, 2):
        vals = {k[axis] for k in cells if k[axis] != ""}
        if len(vals) == 1:
            moved = {}
            for k, v in cells.items():
                nk = tuple("" if i == axis else x for i, x in enumerate(k))
                moved.setdefault(nk, v)
            cells = moved
            stats.count("single_value_axes_removed")
    modes = [m for m in MODE_ORDER if any(k[0] == m for k in cells)]
    used_fans = {k[1] for k in cells}
    used_swings = {k[2] for k in cells}
    fans = [f for f in fans if f in used_fans]
    swings = [s for s in swings if s in used_swings]
    for axis, toks in (("fans", fans), ("swings", swings)):
        for tok in toks:
            if not token_allowed(axis, tok):
                stats.extra.setdefault("unknown_tokens", []).append([src, ref, axis, tok])
    if "" in used_fans and fans:
        # some modes have no fan choice: give them the first fan token
        stats.count("fanless_cells_normalised")
    temps = sorted({k[3] for k in cells if k[3] is not None})
    step = None
    if len(temps) >= 2:
        diffs = sorted({round(b - a, 2) for a, b in zip(temps, temps[1:])})
        step = diffs[0]
        if step not in (0.5, 1.0, 2.0):
            step = 1.0 if step > 0.5 else 0.5
    elif t.get("temperatureStep") in (0.5, 1, 1.0):
        step = float(t["temperatureStep"])
    out.update({
        "fahrenheit": bool(fahrenheit), "modes": modes, "fans": fans, "swings": swings,
        "temps": temps, "step": step or 1.0,
        "cells": [[k[0], k[1], k[2], k[3], v] for k, v in sorted(
            cells.items(), key=lambda kv: (MODE_ORDER.index(kv[0][0]),
                                           fans.index(kv[0][1]) if kv[0][1] in fans else -1,
                                           swings.index(kv[0][2]) if kv[0][2] in swings else -1,
                                           -1 if kv[0][3] is None else kv[0][3]))],
        "off": off,
        "on": on,
        "lenRepaired": [list(k) for k in len_repaired if k in cells],
    })
    return out
