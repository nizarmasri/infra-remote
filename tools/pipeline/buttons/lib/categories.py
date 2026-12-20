"""Source device-type names -> DeviceCategory ids (tv, box, projector, audio, fan) plus a subtype used in
code set titles. Returns None for what does not belong in the button library (ACs go to the AC
engineer; lights, cameras, toys... are dropped)."""
from __future__ import annotations

import re

FLIPPER = {
    "TVs": ("tv", "TV"), "Monitors": ("tv", "Monitor"),
    "Cable_Boxes": ("box", "Box"), "Streaming_Devices": ("box", "Streamer"), "Blu-Ray": ("box", "Player"),
    "DVD_Players": ("box", "Player"), "VCR": ("box", "VCR"), "DVB-T": ("box", "Box"), "TV_Tuner": ("box", "Box"),
    "Consoles": ("box", "Console"), "Laserdisc": ("box", "Player"),
    "Projectors": ("projector", "Projector"),
    "SoundBars": ("audio", "Soundbar"), "Audio_and_Video_Receivers": ("audio", "Receiver"),
    "Speakers": ("audio", "Speaker"), "CD_Players": ("audio", "CD"), "MiniDisc": ("audio", "Audio"),
    "Fans": ("fan", "Fan"), "Air_Purifiers": ("fan", "Purifier"), "Heaters": ("fan", "Heater"),
}

# Ordered (regex, category, subtype) rules for free-text device types (irdb folders, IRext names...).
_RULES = [
    (r"air ?con|^ac$|aircon|climate|split", None, None),
    (r"screen|lift|drapery|curtain|light|lamp|dimmer|switcher|switch|matrix|router|relay|controller|"
     r"control system|camera|cam\b|camcorder|microscope|mouse|keyboard|scaler|line (doubler|quadrupler|multiplier)|"
     r"video processor|signal generator|programmer|ir to|ir receiver|hackpack|walkingpad|toy|robot|vacuum|"
     r"humidifier|dehumid|clock|\bcar\b|head unit|computer|pc\b|kvm|gate|garage|door|window|bidet|massage|"
     r"aquarium|fireplace|elektro|dipper|moonlight|strobe|dmx|rgb", None, None),
    (r"rear projection|projection tv|dlp tv|lcd tv|led tv|plasma|hdtv$|^hdtv all|^tv|tv$|\btv\b(?!.*(sat|tuner|box|receiver|dvr|radio))|television|^lcd$|^led$|^display|monitor(?!.*audio)|^hd$",
     "tv", "TV"),
    (r"projector|beamer|^ld projector|projection", "projector", "Projector"),
    (r"dvd|blu-?ray|bluray|\bbd\b|hd dvd|laser ?disc|^ld$|vcr|vhs|d-vhs|s-vhs|video ?recorder|"
     r"digital recorder|hard drive recorder|dvd recorder", "box", "Player"),
    (r"cable|satel|^sat|sat$|\bsat\b|dss|dvr|pvr|stb|set ?top|tivo|dvb|decoder|iptv|ip box|"
     r"digital cable|hdtv tuner|hdtv receiver|receiver (hd|sd)|dish|directv|converter|thinbox|"
     r"tv tuner|tuner card|freeview", "box", "Box"),
    (r"apple tv|media (player|center|centre|server|manager|adapter|pc)|streaming|game console|console|"
     r"xbox|playstation|ps3|multimedia player|net ?box|android box|roku|fire ?tv|chromecast", "box", "Streamer"),
    (r"sound ?bar|soundbar|sound projector|speaker|subwoofer|boombox", "audio", "Soundbar"),
    (r"receiver|amplifier|\bamp\b|pre-?amp|preamplifier|processor|surround|theater|theatre|av |a/v|"
     r"\bdsp\b|zone", "audio", "Receiver"),
    (r"\bcd\b|cd-r|sacd|jukebox|tape|cassette|deck|minidisc|mini-disc|\bmd\b|\bdat\b|mp3|ipod|music|"
     r"radio|tuner|hi-?fi|stereo|audio|mini system|lifestyle|karaoke|phono|turntable|sirius|"
     r"digital audio|music system|music center|music server|classic music", "audio", "Audio"),
    (r"\bfan\b|fans|air purifier|purifier|heater", "fan", "Fan"),
]
_COMPILED = [(re.compile(p, re.I), c, s) for p, c, s in _RULES]


IREXT = {"irext:tv": ("tv", "TV"), "irext:netbox": ("box", "Streamer"), "irext:iptv": ("box", "Box"),
         "irext:dvd": ("box", "Player"), "irext:fan": ("fan", "Fan"), "irext:projector": ("projector", "Projector"),
         "irext:stereo": ("audio", "Audio"), "irext:aircleaner": ("fan", "Purifier"), "irext:dyson": ("fan", "Fan")}


def from_text(dtype: str):
    """Free-text device type -> (category, subtype), None to drop, or "unknown" to classify by keys."""
    if dtype.startswith("irext:"):
        return IREXT.get(dtype)
    if dtype.startswith("smartir:"):
        return {"smartir:tv": ("tv", "TV"), "smartir:audio": ("audio", "Audio"), "smartir:fan": ("fan", "Fan"),
                "smartir:projector": ("projector", "Projector"), "smartir:box": ("box", "Box")}[dtype]
    t = dtype.replace("_", " ").strip().lower()
    if not t or t.startswith("unknown") or t in ("remote", "remote control", "system remote", "system", "tv sat receiver"):
        return "unknown"
    for rx, cat, sub in _COMPILED:
        if rx.search(t):
            return (cat, sub) if cat else None
    return "unknown"


def from_flipper(folder: str):
    return FLIPPER.get(folder)


_TRANSPORT = {"PLAY", "STOP", "PAUSE", "REWIND", "FAST_FORWARD", "RECORD", "EJECT", "PLAY_PAUSE", "NEXT", "PREVIOUS"}
_AUDIO_WORDS = re.compile(r"\b(tuner|cd|phono|tape|band|fm|am|preset|bass|treble|surround|dsp|dimmer|loudness|"
                          r"speaker|balance|tone|direct|stereo|mono|dolby|dts|thx|zone|sub ?woofer|input ?cd)\b", re.I)


def from_keys(keys: set, names: list):
    """Classifies a code set of unknown type by its key signature; None when ambiguous."""
    digits = sum(1 for d in range(10) if f"DIGIT_{d}" in keys)
    ch = "CH_UP" in keys or "CH_DOWN" in keys
    vol = "VOL_UP" in keys or "VOL_DOWN" in keys
    transport = len(keys & _TRANSPORT)
    audio_hits = sum(1 for n in names if _AUDIO_WORDS.search(n.replace("_", " ")))
    tvish = len(keys & {"INPUT", "TEXT", "ASPECT", "PICTURE_MODE", "SLEEP", "PIP", "INPUT_TV", "SUBTITLE"})
    if transport >= 3:
        if "EJECT" in keys or (not ch and digits < 5):
            return ("box", "Player")
        if "GUIDE" in keys and ch:
            return ("box", "Box")
        return None
    if ch and vol and digits >= 8:
        if "GUIDE" in keys and "INPUT" not in keys and tvish == 0:
            return ("box", "Box")
        if audio_hits >= 3:
            return None
        return ("tv", "TV")
    if audio_hits >= 3 and digits < 8 and not ch:
        return ("audio", "Audio")
    return None
