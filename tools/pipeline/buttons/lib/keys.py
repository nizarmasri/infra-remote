"""Function name -> canonical Keys id mapping, and custom-label cleaning.

The canonical vocabulary is read from core/.../Keys.kt (ids, labels, display order). Mapping is by
exact match on a normalised form of the name ("VOL+", "Vol_up", "volume up" -> "vol +", "vol up",
"volume up"), with a few category-scoped and source-scoped entries. Anything not matched becomes a
custom key with a cleaned label. Never add an alias here unless it is unambiguous: a wrong POWER or
VOL_UP is worse than a custom key.
"""
from __future__ import annotations

import re

from .common import KEYS_KT

# ------------------------------------------------------------------ Keys.kt


def load_keys_kt(path=KEYS_KT):
    """Returns (ordered list of ids, {id: label}) parsed from Keys.kt."""
    with open(path, encoding="utf-8") as f:
        src = f.read()
    consts = dict(re.findall(r'const val (\w+)\s*=\s*"([A-Z0-9_]+)"', src))
    order, labels = [], {}
    for const, label in re.findall(r'Info\((\w+),\s*"((?:[^"\\]|\\.)*)"\s*,\s*Group\.\w+\)', src):
        kid = consts.get(const)
        if kid and kid not in labels:
            order.append(kid)
            labels[kid] = label
    return order, labels


KEY_ORDER, KEY_LABELS = load_keys_kt()
LISTED = set(KEY_ORDER)
KEY_INDEX = {k: i for i, k in enumerate(KEY_ORDER)}

# ------------------------------------------------------------------ normalisation


def norm(name: str) -> str:
    s = name.strip().lower()
    s = s.replace("\u2013", "-").replace("\u2014", "-").replace("\u00a0", " ")
    s = re.sub(r"^(?:key|btn|button|kb)[ _](?=\S)", "", s)
    s = s.replace("&", " and ")
    s = re.sub(r"[_\\\t]+", " ", s)
    s = re.sub(r"(?<=[a-z])\.(?=[a-z])", " ", s)          # p.mode -> p mode
    if not re.fullmatch(r"[.\s]+", s):
        s = re.sub(r"\.(?=\s|$)", "", s)                   # "vol." -> "vol"
    s = re.sub(r"(?<=[a-z0-9\)])([+\-])(?=\s|$)", r" \1", s)   # vol+ -> vol +
    s = re.sub(r"^([+\-])(?=[a-z])", r"\1 ", s)                 # +vol -> + vol
    s = re.sub(r"\s+", " ", s).strip()
    s = re.sub(r"\s*\((?:0x)?[0-9a-f]{1,4}h?\)$", "", s)       # "power off (3b)" -> "power off"
    return s


def _variants(s):
    yield s
    v = re.sub(r"(?<=[a-z])-(?=[a-z])", " ", s)          # pre-ch -> pre ch
    if v != s:
        yield v
    v2 = s.replace(" ", "")
    if v2 != s and len(v2) > 2:
        yield v2


# ------------------------------------------------------------------ alias tables
# key -> aliases (normalised on load). Global unless listed in CATEGORY_ALIASES.

ALIASES = {
    "POWER": "power|pwr|power toggle|power on/off|power onoff|on/off|on off|onoff|on-off|standby|stand by|"
             "power standby|standby/on|on/standby|standby on/off|power on off|toggle power|power key|operate|"
             "power button|power/standby|standby/power|pwr toggle|power (toggle)|on / off|"
             "power on / off|power on/standby|i/o|power standby/on|power on-off",
    "POWER_ON": "power on|on|pwr on|discrete on|power on assert|poweron|power on discrete|on power|"
                "discrete power on|power on only",
    "POWER_OFF": "power off|off|pwr off|poweroff|discrete off|power off assert|power off discrete|off power|"
                 "discrete power off|power off only",
    "VOL_UP": "vol +|volume +|vol up|volume up|v +|vol plus|volume plus|vol ^|volume ^|volup|+ vol|"
              "vol >|vol up arrow|vol increase|volume increase|vup|v up|volume up arrow|volume raise|vol inc|"
              "volumeup|vol+ |vol higher",
    "VOL_DOWN": "vol -|volume -|vol down|volume down|vol dn|volume dn|v -|vol minus|volume minus|vol v|volume v|"
                "vol dwn|voldown|voldn|- vol|vol <|vol decrease|volume decrease|vdown|v down|v dn|vol dec|"
                "volumedown|vol lower",
    "MUTE": "mute|muting|mute toggle|mute on/off|mute all toggle|audio mute|sound mute|mute all|mute sound|"
            "mute/unmute|mute on off",
    "CH_UP": "ch +|channel +|ch up|channel up|chan up|chan +|ch ^|channel ^|prog +|program +|p +|pr +|"
             "next channel|channel next|chup|prog up|program up|pr up|p up|ch >|"
             "channel increase|ch inc|ch plus|channel plus|prg +|pgm +|ch/p +|p/ch +|ch/page +|"
             "ch up arrow|channel up arrow|channelup|ch.+",
    "CH_DOWN": "ch -|channel -|ch down|channel down|ch dn|chan down|chan dn|program dn|prog dn|chan -|ch v|channel v|prog -|program -|p -|"
               "pr -|chdown|prog down|program down|pr down|p down|ch <|channel decrease|"
               "ch dec|ch minus|channel minus|prg -|pgm -|ch/p -|p/ch -|ch/page -|ch down arrow|"
               "channel down arrow|ch dwn|channeldown",
    "CH_PREV": "last|last ch|last channel|prev ch|pre ch|previous channel|recall|ch recall|jump|flashback|"
               "flash back|ch return|q view|quick view|prech|prevch|pre-ch|ch rtn|channel return|"
               "return channel|last chan|swap ch|alternate channel|alt ch|ch back|channel back",
    "CH_LIST": "ch list|channel list|chlist|channels|channel guide list",
    "FAVORITES": "fav|favorite|favorites|favourite|favourites|fav ch|favorite channel|favourite channel|"
                 "fav channel|fav list|favorite list|favorites list|my favorites",
    "DIGIT_DASH": "-/--|- / --|--|dash|-/--/---|digit dash|100+|+100|+ 100|100 +|dot|- dash|dash -|-/ --|"
                  "dot/dash|.|-",
    "UP": "up|cursor up|arrow up|up arrow|nav up|menu up|dpad up|d-pad up|curser up|cur up|c up|cursor ^|"
          "navigate up|direction up|up key|pad up|joystick up|cursor - up|cursor-up|arrowup|cursorup|menu ^",
    "DOWN": "down|cursor down|arrow down|down arrow|nav down|menu down|dpad down|d-pad down|curser down|cur down|cur dn|"
            "c down|cursor v|navigate down|direction down|down key|pad down|joystick down|cursor - down|"
            "cursor-down|cursor dn|arrowdown|cursordown|dn|dwn|menu v",
    "LEFT": "left|cursor left|arrow left|left arrow|nav left|menu left|dpad left|d-pad left|curser left|"
            "cur left|c left|cursor <|navigate left|direction left|left key|pad left|joystick left|cursor - left|"
            "cursor-left|cursor lf|cursor lt|arrowleft|cursorleft|menu <",
    "RIGHT": "right|cursor right|arrow right|right arrow|nav right|menu right|dpad right|d-pad right|"
             "curser right|cur right|c right|cursor >|navigate right|direction right|right key|pad right|"
             "joystick right|cursor - right|cursor-right|cursor rt|arrowright|cursorright|menu >",
    "OK": "ok|select|sel|enter/ok|ok/enter|cursor enter|cursor select|cursor ok|center|centre|confirm|ok select|"
          "select enter|enter ok|ok/select|select/ok|okay|ok key|cursor center|nav ok|dpad center|d-pad center|"
          "menu select|menu enter|menu ok|ok button|ok/sel|enter/select|select/enter|cursor - enter|"
          "cursor - select|cursor - ok",
    "BACK": "back|return|ret|back/return|return/back|go back|back key|rtn|previous menu|menu back|back/exit|"
            "exit/back",
    "HOME": "home|smart hub|smarthub|smart|home menu|home screen|smart home",
    "MENU": "menu|main menu|tv menu|menu key|mainmenu",
    "EXIT": "exit|esc|escape|quit|exit menu|menu exit",
    "INFO": "info|display|disp|information|osd|on screen|info/display|display/info|info +|i +|"
            "on screen display|onscreen|info/osd|osd/info|display/osd",
    "GUIDE": "guide|epg|tv guide|prog guide|program guide|e guide|eguide|guide/epg|epg/guide",
    "OPTIONS": "options|option|tools|tool|q menu|quick menu|action menu|q-menu|qmenu|tools menu|"
               "more options|option menu|options menu",
    "SETTINGS": "settings|setting|setup|set up|config|configuration|set-up|settings menu|setup menu",
    "SEARCH": "search|find|search key",
    "VOICE": "voice|mic|microphone|assistant|google assistant|alexa|voice search|voice control|"
             "mic/voice|voice/mic",
    "INPUT": "input|source|src|sources|inputs|input source|input select|source select|tv/av|av/tv|input/source|"
             "source/input|signal source|input mode|source input|input sel|select input|select source|"
             "input switch|source switch",
    "INPUT_TV": "tv|input tv|tv mode|tv in",
    "INPUT_AV": "av|input av|a/v|av input|av in",
    "INPUT_COMPONENT": "component|comp|ypbpr|input component|component input|y pb pr|ypbpr input",
    "INPUT_PC": "pc|vga|computer|input pc|pc input|rgb/pc|pc/rgb|input vga|vga input|computer input|pc in",
    "INPUT_USB": "usb|input usb|usb input|usb in",
    "INPUT_BLUETOOTH": "bluetooth|bt|input bluetooth|bt input|bluetooth input|bt in|b/t",
    "INPUT_OPTICAL": "optical|input optical|optical input|toslink|digital optical|opt in|optical in",
    "INPUT_AUX": "aux|input aux|aux input|aux in|line in|line input|auxiliary|aux/line|line/aux",
    "PLAY": "play|play >|>|play>|play arrow|playback|play \u25ba|\u25ba",
    "PAUSE": "pause|pause ||||||pause/still|pause still|pause/step",
    "PLAY_PAUSE": "play/pause|play pause|playpause|pause/play|play/pa|play pa|play/pause toggle|play / pause|"
                  "play-pause|pause play|p/p|play||",
    "STOP": "stop|stop []|stop \u25a0|\u25a0|[]",
    "REWIND": "rewind|rew|rew <<|<<|rwd|fast ba|backward|backwards|fast backward|fast rewind|rewind <<|"
              "search <<|scan <<|scan rev|search rev|fast reverse|rwnd|rew<<|fast back|fbwd|frew",
    "FAST_FORWARD": "fast forward|ff|ffwd|fwd|forward|fast fo|fast fwd|fastforward|ff >>|>>|fast forward >>|"
                    "search >>|scan >>|foward|ff>>|fast foward|scan fwd|search fwd|fast fw|forward >>|fwd >>",
    "PREVIOUS": "previous|prev|skip <<|skip back|skip -|skip backward|skip backwards||<<|prev track|"
                "previous track|track -|chapter -|skip rev|skipback|skip prev|skip previous|track back|"
                "previous chapter|prev chapter||<|track <<|skip reverse",
    "NEXT": "next|skip >>|skip fwd|skip forward|skip +|>>||next track|track +|chapter +|skipfwd|skip next|"
            "track forward|next chapter|>||track >>|skip ahead|skipforward",
    "RECORD": "record|rec|rec/otr|record/otr",
    "EJECT": "eject|open/close|open close|open|eject cd|open/close tray|close/open|ejectcd|"
             "eject/open|disc eject|open-close|openclose",
    "RED": "red|red key|f red|red button",
    "GREEN": "green|green key|f green|green button",
    "YELLOW": "yellow|yellow key|f yellow|yellow button",
    "BLUE": "blue|blue key|f blue|blue button",
    "APPS": "apps|app|my apps|smart apps|applications|app list|all apps|apps list|my app",
    "APP_NETFLIX": "netflix|netflix key|net flix|netflix button",
    "APP_YOUTUBE": "youtube|you tube|youtube key",
    "APP_PRIME_VIDEO": "prime video|prime|amazon|amazon prime|amazon video|amazon prime video|"
                       "primevideo|amazonprime|amazon instant video",
    "APP_DISNEY": "disney|disney+|disney +|disney plus|disneyplus",
    "APP_HULU": "hulu|hulu plus",
    "APP_MAX": "hbo|hbo max|hbomax|hbo go|hbo now",
    "APP_APPLE_TV": "apple tv|appletv|apple tv+|apple tv +",
    "APP_SPOTIFY": "spotify",
    "APP_RAKUTEN": "rakuten|rakuten tv|wuaki|wuaki tv|rakutentv",
    "APP_VUDU": "vudu|fandangonow|fandango at home",
    "APP_PARAMOUNT": "paramount|paramount+|paramount +|paramount plus|cbs all access",
    "APP_PEACOCK": "peacock",
    "APP_SLING": "sling|sling tv",
    "APP_TUBI": "tubi|tubi tv",
    "APP_PLUTO": "pluto|pluto tv|plutotv",
    "APP_GOOGLE_PLAY": "google play|play store|googleplay|google play movies",
    "APP_YOUTUBE_MUSIC": "youtube music|yt music",
    "APP_SAMSUNG_TV_PLUS": "samsung tv plus|samsung tv+",
    "APP_ROKU_CHANNEL": "roku channel|the roku channel",
    "APP_PLEX": "plex",
    "APP_BROWSER": "browser|web browser|www",
    "SUBTITLE": "subtitle|subtitles|sub|subt|ad/subt|cc|caption|captions|closed caption|closed captions|"
                "sub title|sttl|subtitle on/off|cc/subtitle|subtitle/cc|sub-title|subtitles on/off|stl|cc/sub",
    "AUDIO": "mts|sap|mts/sap|sap/mts|lang|language|audio lang|audio language|i/ii|dual i/ii|audio select|"
             "audio track|multi audio|mts/stereo|stereo/sap",
    "TEXT": "text|teletext|ttx|txt|tv/text|text/tv|fastext|teletext on/off|text on/off|tele text",
    "ASPECT": "aspect|aspect ratio|ratio|p size|picture size|pic size|screen size|wide|wide mode|format|"
              "screen format|16:9|zoom/aspect|aspect/zoom|pic format|picture format|screen mode",
    "PICTURE_MODE": "picture mode|pic mode|p mode|picture preset|image mode|picture setting|pmode|"
                    "picture/mode|video mode",
    "SOUND_MODE": "sound mode|s mode|smode|sound effect|sound setting|audio mode|sound preset|sound/mode",
    "SLEEP": "sleep|sleep timer|sleeptimer|sleep/timer",
    "PIP": "pip|pip on/off|p in p|picture in picture|pip on off|pip/pop",
    "FREEZE": "freeze|freeze frame|freeze/hold|freeze/still",
    "BRIGHTNESS_UP": "brightness +|bright +|brightness up|bright up|brighter|brighten|brightness plus|"
                     "brightnessup",
    "BRIGHTNESS_DOWN": "brightness -|bright -|brightness down|bright down|bright dn|brightness dn|darker|"
                       "brightness minus|brightnessdown|darken",
    "KEYSTONE_UP": "keystone +|keystone up|key stone +|keystone v +|v keystone +|keystone ^|"
                   "keystone plus|key stone up|v-keystone +",
    "KEYSTONE_DOWN": "keystone -|keystone down|key stone -|keystone v -|v keystone -|keystone v|"
                     "keystone minus|key stone down|v-keystone -",
    "ZOOM_IN": "zoom +|zoom in|zoom up|d zoom +|digital zoom +|zoomin|zoom plus",
    "ZOOM_OUT": "zoom -|zoom out|zoom down|d zoom -|digital zoom -|zoomout|zoom minus",
    "FOCUS_IN": "focus +|focus in|focus up|focus near|focus plus",
    "FOCUS_OUT": "focus -|focus out|focus down|focus far|focus minus",
    "BLANK": "blank|av mute|a/v mute|a v mute|hide|no show|blank screen|picture mute|pic mute|shutter|"
             "mute picture|video mute|black screen|av-mute|avmute|pic off",
    "AUTO_ADJUST": "auto adjust|auto sync|auto set|auto setup|auto pc|auto image|auto position|auto-adjust|"
                   "autoadjust|auto adj",
    "BASS_UP": "bass +|bass up|bassup|bass plus",
    "BASS_DOWN": "bass -|bass down|bass dn|bassdown|bass minus",
    "TREBLE_UP": "treble +|treble up|treb up|treb +|trebleup|treble plus",
    "TREBLE_DOWN": "treble -|treble down|treb dn|treb down|treb -|trebledown|treble dn|treble minus",
    "SURROUND": "surround|surr|surround mode|surround on/off|virtual surround",
    "NIGHT_MODE": "night|night mode|midnight|midnight mode|nightmode|night on/off",
    "SHUFFLE": "shuffle|random|random play|shuffle play",
    "REPEAT": "repeat|repeat all|repeat mode|rpt",
    "OSCILLATE": "oscillate|oscillation|osc|swing|rotate|rotation|oscilate|oscillating|osc on/off|"
                 "oscillate on/off|swing/rotate|rotate/swing|swing on/off|rotation on/off|oscil",
    "FAN_SPEED_UP": "speed +|speed up|fan up|fan +|faster|speed plus|wind +|fan speed +|fan speed up|"
                    "speedup|wind up|speed higher",
    "FAN_SPEED_DOWN": "speed -|speed down|speed dn|fan down|fan -|slower|speed minus|wind -|fan speed -|"
                      "fan speed down|speeddown|wind down|speed lower",
    "TEMP_UP": "temp +|temp up|temperature +|temperature up|warmer|tempup",
    "TEMP_DOWN": "temp -|temp down|temperature -|temperature down|cooler|tempdown",
}

# Entries valid only in some categories (cat -> {alias: key}); "" forces a custom key there.
CATEGORY_ALIASES = {
    "tv": {
        "zoom": "ASPECT", "size": "ASPECT", "picture": "PICTURE_MODE", "pic": "PICTURE_MODE",
        "sound": "SOUND_MODE", "still": "FREEZE", "list": "CH_LIST", "tv input": "INPUT", "tv/video": "INPUT",
        "video/tv": "INPUT", "audio": "AUDIO", "screen": "ASPECT", "open": "", "eject": "", "prev": "",
    },
    "box": {"audio": "AUDIO", "list": "", "still": "PAUSE"},
    "projector": {"auto": "AUTO_ADJUST", "still": "FREEZE", "rgb": "INPUT_PC", "picture": "PICTURE_MODE",
                  "computer 1": "INPUT_PC", "pc 1": "INPUT_PC", "keystone": "", "zoom": ""},
    "audio": {"opt": "INPUT_OPTICAL", "line": "INPUT_AUX", "analog": "INPUT_AUX", "analogue": "INPUT_AUX",
              "sound": "SOUND_MODE", "audio mode": "", "display": "", "disp": "", "info": "INFO",
              "dimmer": "", "wide": "", "wide mode": "", "format": "", "ratio": ""},
    "fan": {"mode": "FAN_MODE", "timer": "TIMER", "light": "LIGHT", "lamp": "LIGHT", "led": "LIGHT",
            "lights": "LIGHT", "speed": "FAN_SPEED", "fan speed": "FAN_SPEED", "wind speed": "FAN_SPEED",
            "speed cycle": "FAN_SPEED", "wind mode": "FAN_MODE", "fan mode": "FAN_MODE", "wind type": "FAN_MODE",
            "timer +": "TIMER", "timer set": "TIMER", "light on/off": "LIGHT", "speed select": "FAN_SPEED",
            "fan speed select": "FAN_SPEED", "speed/fan": "FAN_SPEED", "swing": "OSCILLATE",
            "display": "", "info": "", "sleep": "", "tv": "", "av": "", "on": "POWER_ON", "off": "POWER_OFF",
            "heat up": "TEMP_UP", "heat +": "TEMP_UP", "heat down": "TEMP_DOWN", "heat -": "TEMP_DOWN",
            "wide": "", "wide mode": "", "narrow": "", "format": "", "ratio": "", "zoom": ""},
}

# Fan words that mean something else on media devices: playback speed, picture rotation, tone.
for _c in ("tv", "box", "projector", "audio"):
    CATEGORY_ALIASES[_c].update({a: "" for a in (
        "speed up", "speed down", "speed +", "speed -", "speedup", "speeddown", "rotate", "rotation",
        "warmer", "cooler", "swing", "oscillate")})
CATEGORY_ALIASES["fan"].update({"-": "", "+": ""})

# Source-scoped entries: Flipper-IRDB's naming scheme uses Ch_next / Ch_prev for channel up / down.
SOURCE_ALIASES = {
    "flipper_irdb": {"ch prev": "CH_DOWN", "ch next": "CH_UP", "chprev": "CH_DOWN", "chnext": "CH_UP"},
    "flipper_irdb_legacy": {"ch prev": "CH_DOWN", "ch next": "CH_UP", "chprev": "CH_DOWN", "chnext": "CH_UP"},
    "flipper_universal": {"ch prev": "CH_DOWN", "ch next": "CH_UP", "chprev": "CH_DOWN", "chnext": "CH_UP"},
    # IRext's fixed key vocabulary
    "irext": {"set": "SETTINGS", "shake": "OSCILLATE", "wind speed": "FAN_SPEED", "wind type": "FAN_MODE",
              "fanspeed +": "FAN_SPEED_UP", "fanspeed -": "FAN_SPEED_DOWN", "zoom up": "ZOOM_IN",
              "zoom down": "ZOOM_OUT", "zoom in": "ZOOM_IN", "zoom out": "ZOOM_OUT", "anion": "", "ion": "",
              "automatic": "", "force": "", "plus": "", "minus": "", "night": "", "diffusion": "",
              "cool": "", "favorite": "", "timer +": "", "timer -": ""},
}

# Names that mean OK on some remotes and numeric ENTER on others; resolved per code set.
CONTEXT_ENTER = {"enter", "ent", "enter key", "key enter"}

# LIRC / Linux input names (irdb rows imported from LIRC keep them: KEY_VOLUMEUP...).
LIRC = {
    "power": "POWER", "volumeup": "VOL_UP", "volumedown": "VOL_DOWN", "mute": "MUTE",
    "channelup": "CH_UP", "channeldown": "CH_DOWN", "up": "UP", "down": "DOWN", "left": "LEFT", "right": "RIGHT",
    "ok": "OK", "select": "OK", "enter": "enter", "menu": "MENU", "exit": "EXIT", "back": "BACK", "info": "INFO",
    "epg": "GUIDE", "red": "RED", "green": "GREEN", "yellow": "YELLOW", "blue": "BLUE", "play": "PLAY",
    "pause": "PAUSE", "playpause": "PLAY_PAUSE", "stop": "STOP", "rewind": "REWIND", "fastforward": "FAST_FORWARD",
    "forward": "FAST_FORWARD", "next": "NEXT", "previous": "PREVIOUS", "record": "RECORD", "eject": "EJECT",
    "ejectcd": "EJECT", "ejectclosecd": "EJECT", "open": "EJECT", "sleep": "SLEEP", "subtitle": "SUBTITLE",
    "audio": "AUDIO", "text": "TEXT", "setup": "SETTINGS", "tv": "INPUT_TV", "favorites": "FAVORITES",
    "last": "CH_PREV", "home": "HOME", "search": "SEARCH", "list": "CH_LIST", "option": "OPTIONS",
    "language": "AUDIO", "pc": "INPUT_PC", "aux": "INPUT_AUX", "zoomin": "ZOOM_IN",
    "zoomout": "ZOOM_OUT", "brightnessup": "BRIGHTNESS_UP", "brightnessdown": "BRIGHTNESS_DOWN",
    "bassup": "BASS_UP", "bassdown": "BASS_DOWN", "trebleup": "TREBLE_UP", "trebledown": "TREBLE_DOWN",
    "shuffle": "SHUFFLE", "bluetooth": "INPUT_BLUETOOTH", "usb": "INPUT_USB", "voicecommand": "VOICE",
    "netflix": "APP_NETFLIX", "poweron": "POWER_ON", "poweroff": "POWER_OFF", "esc": "EXIT", "guide": "GUIDE",
    "settings": "SETTINGS", "media_repeat": "REPEAT", "display": "INFO", "dot": "DIGIT_DASH",
    "subtitles": "SUBTITLE", "teletext": "TEXT", "options": "OPTIONS", "favorite": "FAVORITES",
}
for _d in range(10):
    LIRC[str(_d)] = f"DIGIT_{_d}"
    LIRC[f"numeric_{_d}"] = f"DIGIT_{_d}"
    LIRC[f"kp{_d}"] = f"DIGIT_{_d}"

_WORD_DIGITS = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine"]

# Apps that are not listed in Keys.kt get APP_<NAME> ids with these labels.
EXTRA_APPS = {
    "crunchyroll": ("APP_CRUNCHYROLL", "Crunchyroll"),
    "iplayer": ("APP_IPLAYER", "BBC iPlayer"), "bbc iplayer": ("APP_IPLAYER", "BBC iPlayer"),
    "freeview": ("APP_FREEVIEW", "Freeview"), "freeview play": ("APP_FREEVIEW", "Freeview"),
    "showmax": ("APP_SHOWMAX", "Showmax"), "dazn": ("APP_DAZN", "DAZN"), "britbox": ("APP_BRITBOX", "BritBox"),
    "now tv": ("APP_NOW", "NOW"), "fpt play": ("APP_FPT_PLAY", "FPT Play"), "globoplay": ("APP_GLOBOPLAY", "Globoplay"),
    "hotstar": ("APP_HOTSTAR", "Hotstar"), "disney hotstar": ("APP_HOTSTAR", "Hotstar"),
    "jiocinema": ("APP_JIOCINEMA", "JioCinema"), "zee5": ("APP_ZEE5", "ZEE5"),
    "sonyliv": ("APP_SONYLIV", "Sony LIV"), "sony liv": ("APP_SONYLIV", "Sony LIV"),
    "kodi": ("APP_KODI", "Kodi"), "twitch": ("APP_TWITCH", "Twitch"), "deezer": ("APP_DEEZER", "Deezer"),
    "apple music": ("APP_APPLE_MUSIC", "Apple Music"), "amazon music": ("APP_AMAZON_MUSIC", "Amazon Music"),
    "megogo": ("APP_MEGOGO", "MEGOGO"), "ivi": ("APP_IVI", "ivi"), "okko": ("APP_OKKO", "Okko"),
    "kinopoisk": ("APP_KINOPOISK", "Kinopoisk"), "iqiyi": ("APP_IQIYI", "iQIYI"),
    "espn": ("APP_ESPN", "ESPN"), "showtime": ("APP_SHOWTIME", "Showtime"), "starz": ("APP_STARZ", "Starz"),
    "stan": ("APP_STAN", "Stan"), "kayo": ("APP_KAYO", "Kayo"), "binge": ("APP_BINGE", "Binge"),
    "mubi": ("APP_MUBI", "MUBI"), "viaplay": ("APP_VIAPLAY", "Viaplay"), "zattoo": ("APP_ZATTOO", "Zattoo"),
    "joyn": ("APP_JOYN", "Joyn"), "canal+": ("APP_CANAL_PLUS", "Canal+"), "canal +": ("APP_CANAL_PLUS", "Canal+"),
    "videoland": ("APP_VIDEOLAND", "Videoland"), "vix": ("APP_VIX", "ViX"),
    "facebook": ("APP_FACEBOOK", "Facebook"), "tiktok": ("APP_TIKTOK", "TikTok"),
    "pandora": ("APP_PANDORA", "Pandora"), "iheartradio": ("APP_IHEARTRADIO", "iHeartRadio"),
    "freevee": ("APP_FREEVEE", "Freevee"), "my5": ("APP_MY5", "My5"), "itvx": ("APP_ITVX", "ITVX"),
    "sling": ("APP_SLING", None),
    # round-2 app keys (ids listed in Keys.kt; labels must equal the Keys.kt labels)
    "iheart": ("APP_IHEARTRADIO", "iHeartRadio"), "heart radio": ("APP_IHEARTRADIO", "iHeartRadio"),
    "lg channels": ("APP_LG_CHANNELS", "LG Channels"), "tcl channel": ("APP_TCL_CHANNEL", "TCL Channel"),
    "crackle": ("APP_CRACKLE", "Crackle"), "redbox": ("APP_REDBOX", "Redbox"),
    "xumo": ("APP_XUMO", "Xumo"), "xumo play": ("APP_XUMO", "Xumo"),
    "watchfree": ("APP_WATCHFREE", "WatchFree+"), "watch free": ("APP_WATCHFREE", "WatchFree+"),
    "watchfree +": ("APP_WATCHFREE", "WatchFree+"), "watch free +": ("APP_WATCHFREE", "WatchFree+"),
    "m-go": ("APP_M_GO", "M-GO"), "mgo": ("APP_M_GO", "M-GO"),
    "abc iview": ("APP_ABC_IVIEW", "ABC iview"), "iview": ("APP_ABC_IVIEW", "ABC iview"),
    "vidaa": ("APP_VIDAA", "VIDAA"), "vidaa tv": ("APP_VIDAA", "VIDAA"),
    "discovery +": ("APP_DISCOVERY_PLUS", "Discovery+"), "discovery+": ("APP_DISCOVERY_PLUS", "Discovery+"),
    "discovery plus": ("APP_DISCOVERY_PLUS", "Discovery+"),
    "coupang play": ("APP_COUPANG_PLAY", "Coupang Play"), "wavve": ("APP_WAVVE", "Wavve"),
    "watcha": ("APP_WATCHA", "Watcha"), "tver": ("APP_TVER", "TVer"), "u-next": ("APP_UNEXT", "U-NEXT"),
    "unext": ("APP_UNEXT", "U-NEXT"), "nhk +": ("APP_NHK_PLUS", "NHK+"), "nhk plus": ("APP_NHK_PLUS", "NHK+"),
    "vk video": ("APP_VK_VIDEO", "VK Video"), "vtvgo": ("APP_VTVGO", "VTVgo"), "vtv go": ("APP_VTVGO", "VTVgo"),
    "tv360": ("APP_TV360", "TV360"), "wetv": ("APP_WETV", "WeTV"), "lg shop": ("APP_LG_SHOP", "LG Shop"),
}

# ------------------------------------------------------------------ build lookup

_GLOBAL = {}
for _k, _al in ALIASES.items():
    for _a in _al.split("|"):
        if _a.strip():
            _GLOBAL.setdefault(_a.strip(), _k)
            _GLOBAL.setdefault(norm(_a), _k)
for _i, _w in enumerate(_WORD_DIGITS):
    _GLOBAL.setdefault(_w, f"DIGIT_{_i}")
# "inputselect", "screenmode": the same aliases written without spaces (long ones only, to avoid collisions)
for _a, _k in list(_GLOBAL.items()):
    _c = _a.replace(" ", "")
    if _c != _a and len(_c) >= 6 and re.search(r"[a-z]{3}", _c):
        _GLOBAL.setdefault(_c, _k)
_CAT = {c: {norm(a): k for a, k in d.items()} | d for c, d in CATEGORY_ALIASES.items()}
_SRC = {s: {norm(a): k for a, k in d.items()} | d for s, d in SOURCE_ALIASES.items()}

_DIGIT_RE = re.compile(r"^(?:digit|num|number|numeric|no|n|key|btn|button|#|nr|kp|number key)? ?-? ?([0-9])$")
_HDMI_RE = re.compile(r"^(?:input |source |in |select )?hdmi ?-? ?([1-4])(?: input| in)?$")


# Hidden service / factory-mode keys: never offered to users (they can reset or misconfigure a TV).
SERVICE_RE = re.compile(
    r"^(?:factory|factory mode|factory reset|service|service mode|svc|ir set|ir unset|in ?start|in ?stop|"
    r"in-start|in-stop|p-check|check-s|adj|adjust|tilt|demo|demo mode|store mode|hotel|hotel mode|eeprom|"
    r"reset all|align|aging|burn ?in|test pattern|p-only|p only|ez adjust|power only|sirc .*|unknown.*|"
    r"\d*picture reset|0[a-z].*|x key.*|102nd|cyclewindows|kpplus|kpminus|test|test tone|sm|fct|"
    r"mute t[01]|.* assert|.*discrete code.*)$")


def is_service(name: str) -> bool:
    n = norm(name)
    return bool(SERVICE_RE.match(n)) and not n.isdigit()


def map_name(name: str, cat: str, src: str):
    """Returns a canonical key id, "enter" (context-dependent), or "" (custom)."""
    low = name.strip().lower()
    if low.startswith(("key_", "x_key_")):
        k = LIRC.get(low.split("key_", 1)[1])
        if k is not None:
            return k
    s = norm(name)
    sc_src = _SRC.get(src, {})
    sc_cat = _CAT.get(cat, {})
    for v in _variants(s):
        if v in CONTEXT_ENTER:
            return "enter"
        if v in sc_src:
            return sc_src[v]
        if v in sc_cat:
            return sc_cat[v]
        if v in _GLOBAL:
            return _GLOBAL[v]
        if v in EXTRA_APPS:
            return EXTRA_APPS[v][0]
    m = _DIGIT_RE.match(s)
    if m:
        return f"DIGIT_{m.group(1)}"
    m = _HDMI_RE.match(s)
    if m:
        return f"INPUT_HDMI{m.group(1)}"
    return ""


def app_label(key):
    for k, label in EXTRA_APPS.values():
        if k == key and label:
            return label
    return None


# ------------------------------------------------------------------ custom labels

_ACRONYMS = {"tv", "dvd", "cd", "usb", "hdmi", "av", "pc", "vcr", "epg", "pip", "3d", "am", "fm", "dsp", "eq",
             "srs", "led", "lcd", "hd", "sd", "4k", "dvr", "pvr", "bd", "md", "dab", "rds", "ok", "vga", "dvi",
             "sat", "cbl", "stb", "ttx", "cc", "osd", "pop", "hdr", "arc", "mp3", "iptv", "lan", "dlna", "uhd",
             "dts", "thx", "nfc", "rgb", "ir", "id", "hdd", "ac", "dc", "uv", "aux", "vod", "ad", "pbc", "lp",
             "sp", "ep", "slp", "ch", "ab", "a-b", "pip", "spdif", "ypbpr", "dvb", "atv", "dtv", "vhs"}
_FIXED = {"e-manual": "E-manual", "ipod": "iPod", "wifi": "Wi-Fi", "a-b": "A-B", "bt": "Bluetooth",
          "iplayer": "iPlayer"}
_EXPAND = {"vol": "Volume", "fav": "Favorites", "prog": "Program", "pgm": "Program", "disp": "Display",
           "pic": "Picture", "snd": "Sound", "func": "Function", "mem": "Memory", "temp": "Temperature",
           "bri": "Brightness", "brt": "Brightness", "spd": "Speed", "osc": "Oscillate", "chan": "Channel"}


# LIRC / Linux input names that have no canonical key but deserve a readable label
LIRC_LABELS = {"10channelsup": "+10", "10channelsdown": "-10", "again": "Again", "kpplus": "+", "kpminus": "-",
               "numeric_pound": "#", "numeric_star": "*", "pageup": "Page up", "pagedown": "Page down",
               "nextsong": "Next song", "previoussong": "Previous song", "cyclewindows": "Swap",
               "zoom": "Zoom", "screen": "Screen", "mode": "Mode", "angle": "Angle", "title": "Title",
               "time": "Time", "clear": "Clear", "slow": "Slow", "tuner": "Tuner", "radio": "Radio",
               "video": "Video", "cd": "CD", "dvd": "DVD", "tape": "Tape", "sat": "SAT", "vcr": "VCR",
               "pvr": "PVR", "dvr": "DVR", "help": "Help", "edit": "Edit", "language": "Language"}


_CAMEL_KEEP = {"YouTube", "PlayStation", "DivX", "SkyQ", "TiVo", "SmartCast", "SmartHub", "FreeView", "BluRay",
               "AirPlay", "PowerDvd", "QuickView", "HomeLink", "MediaPlayer", "PictureMode"}


def clean_label(name: str) -> str:
    s = name.strip()
    low = s.lower()
    if low.startswith(("key_", "x_key_")):
        lab = LIRC_LABELS.get(low.split("key_", 1)[1])
        if lab:
            return lab
    s = re.sub(r"^(?:x_)?(?:key|btn|button)_", "", s, flags=re.I)
    s = re.sub(r"^\?+", "", s)                                  # mojibake: "?down"
    s = re.sub(r"^\((?:tv|stb|dvd|vcr|aux|sat|cbl)\)\s*", "", s, flags=re.I)   # "(tv) input"
    s = s.replace("_", " ")
    # CamelCase words ("TopMenu", "PageUp", "ChDn") -> words, except brand-like spellings
    s = " ".join(w if w in _CAMEL_KEEP or not re.fullmatch(r"[A-Z][a-z]+(?:[A-Z][a-z]+)+", w)
                 else re.sub(r"(?<=[a-z])([A-Z])", lambda m: " " + m.group(1).lower(), w) for w in s.split(" "))
    s = re.sub(r"\s+", " ", s).strip(" -:;,")
    if not s:
        return ""
    # 2-3 letter parts around "/" are acronyms: "Cd/dvd" -> "CD/DVD", "Tv/vcr" -> "TV/VCR"
    s = re.sub(r"\b[A-Za-z]{2,3}(?:/[A-Za-z]{2,3})+\b", lambda m: m.group(0).upper(), s)
    words = s.split(" ")
    out = []
    for i, w in enumerate(words):
        lw = w.lower()
        if lw in _FIXED:
            out.append(_FIXED[lw])
        elif lw in _EXPAND and len(words) <= 3:
            out.append(_EXPAND[lw] if i == 0 else _EXPAND[lw].lower())
        elif lw in _ACRONYMS:
            out.append(lw.upper() if w.islower() or w.isupper() or w.istitle() else w)
        elif "/" in w and w.isupper() and all(1 < len(x) <= 3 for x in w.split("/")):
            out.append(w)                                           # CD/DVD, TV/VCR
        elif any(ch.isdigit() for ch in w) and len(w) > 1:
            out.append(w.upper() if w.islower() and len(w) <= 4 else w)
        elif w.isupper() or w.islower():
            out.append(lw.capitalize() if i == 0 else lw)
        else:
            out.append(w)  # mixed case: keep as written (e.g. "SmartCast")
    s = " ".join(out)
    if s and s[0].islower():
        s = s[0].upper() + s[1:]
    return s[:28].rstrip()


def label_for(key, custom_name=None):
    if key in KEY_LABELS:
        return KEY_LABELS[key]
    if key.startswith("APP_"):
        return app_label(key) or clean_label(key[4:].replace("_", " ").title())
    if key.startswith("INPUT_"):
        m = re.fullmatch(r"INPUT_HDMI(\d+)", key)
        return f"HDMI {m.group(1)}" if m else clean_label(key[6:])
    return clean_label(custom_name or key)


def sort_key(key, label):
    """Contract order: canonical keys in Keys.all order, then other APP_/INPUT_ keys, then custom by label."""
    if key in KEY_INDEX:
        return (0, KEY_INDEX[key], "")
    if key:
        return (1, 0, key)
    return (2, 0, label.lower())
