package app.infra.core

/**
 * The canonical key vocabulary shared by the data importers (which map messy source names such as
 * "VOL+", "Volume Up", "vol_up" onto these ids) and the UI (which lays out known ids and puts
 * everything else under "More").
 *
 * Conventions:
 *  - ids are UPPER_SNAKE_CASE strings;
 *  - any id starting with `APP_` is a streaming/app shortcut. Apps not listed here use
 *    `APP_<NAME>` (e.g. `APP_CRUNCHYROLL`) with the app's name as the button label;
 *  - any id starting with `INPUT_` selects a specific input;
 *  - a key with no canonical meaning has an empty id ("") and only a label.
 */
object Keys {
    // Power
    const val POWER = "POWER"                 // toggle
    const val POWER_ON = "POWER_ON"           // discrete on
    const val POWER_OFF = "POWER_OFF"         // discrete off

    // Volume
    const val VOL_UP = "VOL_UP"
    const val VOL_DOWN = "VOL_DOWN"
    const val MUTE = "MUTE"

    // Channel
    const val CH_UP = "CH_UP"
    const val CH_DOWN = "CH_DOWN"
    const val CH_PREV = "CH_PREV"             // last / recall / jump
    const val CH_LIST = "CH_LIST"
    const val FAVORITES = "FAVORITES"

    // Digits
    const val DIGIT_0 = "DIGIT_0"
    const val DIGIT_1 = "DIGIT_1"
    const val DIGIT_2 = "DIGIT_2"
    const val DIGIT_3 = "DIGIT_3"
    const val DIGIT_4 = "DIGIT_4"
    const val DIGIT_5 = "DIGIT_5"
    const val DIGIT_6 = "DIGIT_6"
    const val DIGIT_7 = "DIGIT_7"
    const val DIGIT_8 = "DIGIT_8"
    const val DIGIT_9 = "DIGIT_9"
    const val DIGIT_DASH = "DIGIT_DASH"       // "-", "-/--", ".", "100+"
    const val ENTER = "ENTER"                 // numeric enter (not the D-pad OK)

    // Navigation
    const val UP = "UP"
    const val DOWN = "DOWN"
    const val LEFT = "LEFT"
    const val RIGHT = "RIGHT"
    const val OK = "OK"                       // D-pad centre / select / enter
    const val BACK = "BACK"                   // back / return
    const val HOME = "HOME"                   // home / smart hub
    const val MENU = "MENU"
    const val EXIT = "EXIT"
    const val INFO = "INFO"                   // info / display
    const val GUIDE = "GUIDE"                 // EPG
    const val OPTIONS = "OPTIONS"             // options / tools / quick menu
    const val SETTINGS = "SETTINGS"
    const val SEARCH = "SEARCH"
    const val VOICE = "VOICE"

    // Inputs
    const val INPUT = "INPUT"                 // cycle source / input
    const val INPUT_TV = "INPUT_TV"
    const val INPUT_HDMI1 = "INPUT_HDMI1"
    const val INPUT_HDMI2 = "INPUT_HDMI2"
    const val INPUT_HDMI3 = "INPUT_HDMI3"
    const val INPUT_HDMI4 = "INPUT_HDMI4"
    const val INPUT_HDMI5 = "INPUT_HDMI5"
    const val INPUT_AV = "INPUT_AV"
    const val INPUT_COMPONENT = "INPUT_COMPONENT"
    const val INPUT_PC = "INPUT_PC"
    const val INPUT_USB = "INPUT_USB"
    const val INPUT_BLUETOOTH = "INPUT_BLUETOOTH"
    const val INPUT_OPTICAL = "INPUT_OPTICAL"
    const val INPUT_AUX = "INPUT_AUX"

    // Playback
    const val PLAY = "PLAY"
    const val PAUSE = "PAUSE"
    const val PLAY_PAUSE = "PLAY_PAUSE"
    const val STOP = "STOP"
    const val REWIND = "REWIND"
    const val FAST_FORWARD = "FAST_FORWARD"
    const val PREVIOUS = "PREVIOUS"
    const val NEXT = "NEXT"
    const val RECORD = "RECORD"
    const val EJECT = "EJECT"

    // Colour keys
    const val RED = "RED"
    const val GREEN = "GREEN"
    const val YELLOW = "YELLOW"
    const val BLUE = "BLUE"

    // App shortcuts (see the APP_ convention above)
    const val APPS = "APPS"                   // generic app launcher / smart hub apps page
    const val APP_NETFLIX = "APP_NETFLIX"
    const val APP_YOUTUBE = "APP_YOUTUBE"
    const val APP_PRIME_VIDEO = "APP_PRIME_VIDEO"
    const val APP_DISNEY = "APP_DISNEY"
    const val APP_HULU = "APP_HULU"
    const val APP_MAX = "APP_MAX"             // HBO / HBO Max / Max
    const val APP_APPLE_TV = "APP_APPLE_TV"
    const val APP_SPOTIFY = "APP_SPOTIFY"
    const val APP_RAKUTEN = "APP_RAKUTEN"
    const val APP_VUDU = "APP_VUDU"
    const val APP_PARAMOUNT = "APP_PARAMOUNT"
    const val APP_PEACOCK = "APP_PEACOCK"
    const val APP_SLING = "APP_SLING"
    const val APP_TUBI = "APP_TUBI"
    const val APP_PLUTO = "APP_PLUTO"
    const val APP_GOOGLE_PLAY = "APP_GOOGLE_PLAY"
    const val APP_YOUTUBE_MUSIC = "APP_YOUTUBE_MUSIC"
    const val APP_SAMSUNG_TV_PLUS = "APP_SAMSUNG_TV_PLUS"
    const val APP_ROKU_CHANNEL = "APP_ROKU_CHANNEL"
    const val APP_PLEX = "APP_PLEX"
    const val APP_BROWSER = "APP_BROWSER"
    const val APP_ABC_IVIEW = "APP_ABC_IVIEW"
    const val APP_AMAZON_MUSIC = "APP_AMAZON_MUSIC"
    const val APP_BINGE = "APP_BINGE"
    const val APP_CRACKLE = "APP_CRACKLE"
    const val APP_DEEZER = "APP_DEEZER"
    const val APP_DISCOVERY_PLUS = "APP_DISCOVERY_PLUS"
    const val APP_FPT_PLAY = "APP_FPT_PLAY"
    const val APP_GLOBOPLAY = "APP_GLOBOPLAY"
    const val APP_HOTSTAR = "APP_HOTSTAR"
    const val APP_IHEARTRADIO = "APP_IHEARTRADIO"
    const val APP_IQIYI = "APP_IQIYI"
    const val APP_IVI = "APP_IVI"
    const val APP_KAYO = "APP_KAYO"
    const val APP_KINOPOISK = "APP_KINOPOISK"
    const val APP_LG_SHOP = "APP_LG_SHOP"
    const val APP_M_GO = "APP_M_GO"
    const val APP_MEGOGO = "APP_MEGOGO"
    const val APP_NHK_PLUS = "APP_NHK_PLUS"
    const val APP_OKKO = "APP_OKKO"
    const val APP_PANDORA = "APP_PANDORA"
    const val APP_PREMIER = "APP_PREMIER"
    const val APP_REDBOX = "APP_REDBOX"
    const val APP_SHAHID = "APP_SHAHID"
    const val APP_SONYLIV = "APP_SONYLIV"
    const val APP_STAN = "APP_STAN"
    const val APP_STARZ = "APP_STARZ"
    const val APP_START = "APP_START"
    const val APP_TOD = "APP_TOD"
    const val APP_TV360 = "APP_TV360"
    const val APP_TVER = "APP_TVER"
    const val APP_UNEXT = "APP_UNEXT"
    const val APP_VIDAA = "APP_VIDAA"
    const val APP_VK_VIDEO = "APP_VK_VIDEO"
    const val APP_VTVGO = "APP_VTVGO"
    const val APP_WATCHA = "APP_WATCHA"
    const val APP_WATCHFREE = "APP_WATCHFREE"
    const val APP_WAVVE = "APP_WAVVE"
    const val APP_WETV = "APP_WETV"
    const val APP_WINK = "APP_WINK"
    const val APP_XUMO = "APP_XUMO"
    const val APP_ZEE5 = "APP_ZEE5"
    const val APP_LG_CHANNELS = "APP_LG_CHANNELS"
    const val APP_TCL_CHANNEL = "APP_TCL_CHANNEL"
    const val APP_COUPANG_PLAY = "APP_COUPANG_PLAY"

    // Picture, sound and misc TV functions
    const val SUBTITLE = "SUBTITLE"           // subtitles / closed captions
    const val AUDIO = "AUDIO"                 // audio language / MTS / SAP
    const val TEXT = "TEXT"                   // teletext
    const val ASPECT = "ASPECT"               // aspect / zoom / picture size
    const val PICTURE_MODE = "PICTURE_MODE"
    const val SOUND_MODE = "SOUND_MODE"
    const val SLEEP = "SLEEP"                 // sleep timer
    const val PIP = "PIP"
    const val FREEZE = "FREEZE"
    const val BRIGHTNESS_UP = "BRIGHTNESS_UP"
    const val BRIGHTNESS_DOWN = "BRIGHTNESS_DOWN"

    // Projector
    const val KEYSTONE_UP = "KEYSTONE_UP"
    const val KEYSTONE_DOWN = "KEYSTONE_DOWN"
    const val ZOOM_IN = "ZOOM_IN"
    const val ZOOM_OUT = "ZOOM_OUT"
    const val FOCUS_IN = "FOCUS_IN"
    const val FOCUS_OUT = "FOCUS_OUT"
    const val BLANK = "BLANK"                 // AV mute / blank screen
    const val AUTO_ADJUST = "AUTO_ADJUST"

    // Audio
    const val BASS_UP = "BASS_UP"
    const val BASS_DOWN = "BASS_DOWN"
    const val TREBLE_UP = "TREBLE_UP"
    const val TREBLE_DOWN = "TREBLE_DOWN"
    const val SURROUND = "SURROUND"
    const val NIGHT_MODE = "NIGHT_MODE"
    const val SHUFFLE = "SHUFFLE"
    const val REPEAT = "REPEAT"

    // Fan
    const val FAN_SPEED = "FAN_SPEED"         // cycle speed
    const val FAN_SPEED_UP = "FAN_SPEED_UP"
    const val FAN_SPEED_DOWN = "FAN_SPEED_DOWN"
    const val OSCILLATE = "OSCILLATE"         // swing / rotate
    const val TIMER = "TIMER"
    const val FAN_MODE = "FAN_MODE"           // natural / sleep / mode cycle
    const val LIGHT = "LIGHT"

    // Simple (non-stateful) air conditioner keys, used when only fixed captures exist
    const val AC_COOL = "AC_COOL"
    const val AC_HEAT = "AC_HEAT"
    const val AC_DRY = "AC_DRY"
    const val AC_FAN = "AC_FAN"
    const val AC_AUTO = "AC_AUTO"
    const val TEMP_UP = "TEMP_UP"
    const val TEMP_DOWN = "TEMP_DOWN"
    const val SWING = "SWING"

    enum class Group {
        POWER, VOLUME, CHANNEL, DIGITS, NAVIGATION, INPUT, PLAYBACK, COLOR, APP,
        PICTURE_SOUND, PROJECTOR, AUDIO, FAN, AC, OTHER,
    }

    class Info(val id: String, val label: String, val group: Group)

    /** Every listed key in a sensible display order. */
    val all: List<Info> = listOf(
        Info(POWER, "Power", Group.POWER),
        Info(POWER_ON, "Power on", Group.POWER),
        Info(POWER_OFF, "Power off", Group.POWER),

        Info(VOL_UP, "Volume up", Group.VOLUME),
        Info(VOL_DOWN, "Volume down", Group.VOLUME),
        Info(MUTE, "Mute", Group.VOLUME),

        Info(CH_UP, "Channel up", Group.CHANNEL),
        Info(CH_DOWN, "Channel down", Group.CHANNEL),
        Info(CH_PREV, "Previous channel", Group.CHANNEL),
        Info(CH_LIST, "Channel list", Group.CHANNEL),
        Info(FAVORITES, "Favorites", Group.CHANNEL),

        Info(DIGIT_1, "1", Group.DIGITS),
        Info(DIGIT_2, "2", Group.DIGITS),
        Info(DIGIT_3, "3", Group.DIGITS),
        Info(DIGIT_4, "4", Group.DIGITS),
        Info(DIGIT_5, "5", Group.DIGITS),
        Info(DIGIT_6, "6", Group.DIGITS),
        Info(DIGIT_7, "7", Group.DIGITS),
        Info(DIGIT_8, "8", Group.DIGITS),
        Info(DIGIT_9, "9", Group.DIGITS),
        Info(DIGIT_0, "0", Group.DIGITS),
        Info(DIGIT_DASH, "-", Group.DIGITS),
        Info(ENTER, "Enter", Group.DIGITS),

        Info(UP, "Up", Group.NAVIGATION),
        Info(DOWN, "Down", Group.NAVIGATION),
        Info(LEFT, "Left", Group.NAVIGATION),
        Info(RIGHT, "Right", Group.NAVIGATION),
        Info(OK, "OK", Group.NAVIGATION),
        Info(BACK, "Back", Group.NAVIGATION),
        Info(HOME, "Home", Group.NAVIGATION),
        Info(MENU, "Menu", Group.NAVIGATION),
        Info(EXIT, "Exit", Group.NAVIGATION),
        Info(INFO, "Info", Group.NAVIGATION),
        Info(GUIDE, "Guide", Group.NAVIGATION),
        Info(OPTIONS, "Options", Group.NAVIGATION),
        Info(SETTINGS, "Settings", Group.NAVIGATION),
        Info(SEARCH, "Search", Group.NAVIGATION),
        Info(VOICE, "Voice", Group.NAVIGATION),

        Info(INPUT, "Input", Group.INPUT),
        Info(INPUT_TV, "TV", Group.INPUT),
        Info(INPUT_HDMI1, "HDMI 1", Group.INPUT),
        Info(INPUT_HDMI2, "HDMI 2", Group.INPUT),
        Info(INPUT_HDMI3, "HDMI 3", Group.INPUT),
        Info(INPUT_HDMI4, "HDMI 4", Group.INPUT),
        Info(INPUT_HDMI5, "HDMI 5", Group.INPUT),
        Info(INPUT_AV, "AV", Group.INPUT),
        Info(INPUT_COMPONENT, "Component", Group.INPUT),
        Info(INPUT_PC, "PC", Group.INPUT),
        Info(INPUT_USB, "USB", Group.INPUT),
        Info(INPUT_BLUETOOTH, "Bluetooth", Group.INPUT),
        Info(INPUT_OPTICAL, "Optical", Group.INPUT),
        Info(INPUT_AUX, "AUX", Group.INPUT),

        Info(PLAY, "Play", Group.PLAYBACK),
        Info(PAUSE, "Pause", Group.PLAYBACK),
        Info(PLAY_PAUSE, "Play/Pause", Group.PLAYBACK),
        Info(STOP, "Stop", Group.PLAYBACK),
        Info(REWIND, "Rewind", Group.PLAYBACK),
        Info(FAST_FORWARD, "Fast forward", Group.PLAYBACK),
        Info(PREVIOUS, "Previous", Group.PLAYBACK),
        Info(NEXT, "Next", Group.PLAYBACK),
        Info(RECORD, "Record", Group.PLAYBACK),
        Info(EJECT, "Eject", Group.PLAYBACK),

        Info(RED, "Red", Group.COLOR),
        Info(GREEN, "Green", Group.COLOR),
        Info(YELLOW, "Yellow", Group.COLOR),
        Info(BLUE, "Blue", Group.COLOR),

        Info(APP_NETFLIX, "Netflix", Group.APP),
        Info(APP_YOUTUBE, "YouTube", Group.APP),
        Info(APP_PRIME_VIDEO, "Prime Video", Group.APP),
        Info(APP_DISNEY, "Disney+", Group.APP),
        Info(APP_HULU, "Hulu", Group.APP),
        Info(APP_MAX, "Max", Group.APP),
        Info(APP_APPLE_TV, "Apple TV", Group.APP),
        Info(APP_SPOTIFY, "Spotify", Group.APP),
        Info(APP_RAKUTEN, "Rakuten TV", Group.APP),
        Info(APP_VUDU, "Vudu", Group.APP),
        Info(APP_PARAMOUNT, "Paramount+", Group.APP),
        Info(APP_PEACOCK, "Peacock", Group.APP),
        Info(APP_SLING, "Sling", Group.APP),
        Info(APP_TUBI, "Tubi", Group.APP),
        Info(APP_PLUTO, "Pluto TV", Group.APP),
        Info(APP_GOOGLE_PLAY, "Google Play", Group.APP),
        Info(APP_YOUTUBE_MUSIC, "YouTube Music", Group.APP),
        Info(APP_SAMSUNG_TV_PLUS, "Samsung TV Plus", Group.APP),
        Info(APP_ROKU_CHANNEL, "Roku Channel", Group.APP),
        Info(APP_PLEX, "Plex", Group.APP),
        Info(APP_BROWSER, "Browser", Group.APP),
        Info(APP_ABC_IVIEW, "ABC iview", Group.APP),
        Info(APP_AMAZON_MUSIC, "Amazon Music", Group.APP),
        Info(APP_BINGE, "Binge", Group.APP),
        Info(APP_CRACKLE, "Crackle", Group.APP),
        Info(APP_DEEZER, "Deezer", Group.APP),
        Info(APP_DISCOVERY_PLUS, "Discovery+", Group.APP),
        Info(APP_FPT_PLAY, "FPT Play", Group.APP),
        Info(APP_GLOBOPLAY, "Globoplay", Group.APP),
        Info(APP_HOTSTAR, "Hotstar", Group.APP),
        Info(APP_IHEARTRADIO, "iHeartRadio", Group.APP),
        Info(APP_IQIYI, "iQIYI", Group.APP),
        Info(APP_IVI, "ivi", Group.APP),
        Info(APP_KAYO, "Kayo", Group.APP),
        Info(APP_KINOPOISK, "Kinopoisk", Group.APP),
        Info(APP_LG_SHOP, "LG Shop", Group.APP),
        Info(APP_M_GO, "M-GO", Group.APP),
        Info(APP_MEGOGO, "MEGOGO", Group.APP),
        Info(APP_NHK_PLUS, "NHK+", Group.APP),
        Info(APP_OKKO, "Okko", Group.APP),
        Info(APP_PANDORA, "Pandora", Group.APP),
        Info(APP_PREMIER, "Premier", Group.APP),
        Info(APP_REDBOX, "Redbox", Group.APP),
        Info(APP_SHAHID, "Shahid", Group.APP),
        Info(APP_SONYLIV, "Sony LIV", Group.APP),
        Info(APP_STAN, "Stan", Group.APP),
        Info(APP_STARZ, "Starz", Group.APP),
        Info(APP_START, "START", Group.APP),
        Info(APP_TOD, "TOD", Group.APP),
        Info(APP_TV360, "TV360", Group.APP),
        Info(APP_TVER, "TVer", Group.APP),
        Info(APP_UNEXT, "U-NEXT", Group.APP),
        Info(APP_VIDAA, "VIDAA", Group.APP),
        Info(APP_VK_VIDEO, "VK Video", Group.APP),
        Info(APP_VTVGO, "VTVgo", Group.APP),
        Info(APP_WATCHA, "Watcha", Group.APP),
        Info(APP_WATCHFREE, "WatchFree+", Group.APP),
        Info(APP_WAVVE, "Wavve", Group.APP),
        Info(APP_WETV, "WeTV", Group.APP),
        Info(APP_WINK, "Wink", Group.APP),
        Info(APP_XUMO, "Xumo", Group.APP),
        Info(APP_ZEE5, "ZEE5", Group.APP),
        Info(APP_LG_CHANNELS, "LG Channels", Group.APP),
        Info(APP_TCL_CHANNEL, "TCL Channel", Group.APP),
        Info(APP_COUPANG_PLAY, "Coupang Play", Group.APP),
        Info(APPS, "Apps", Group.APP),

        Info(SUBTITLE, "Subtitles", Group.PICTURE_SOUND),
        Info(AUDIO, "Audio", Group.PICTURE_SOUND),
        Info(TEXT, "Teletext", Group.PICTURE_SOUND),
        Info(ASPECT, "Aspect", Group.PICTURE_SOUND),
        Info(PICTURE_MODE, "Picture mode", Group.PICTURE_SOUND),
        Info(SOUND_MODE, "Sound mode", Group.PICTURE_SOUND),
        Info(SLEEP, "Sleep timer", Group.PICTURE_SOUND),
        Info(PIP, "PIP", Group.PICTURE_SOUND),
        Info(FREEZE, "Freeze", Group.PICTURE_SOUND),
        Info(BRIGHTNESS_UP, "Brightness up", Group.PICTURE_SOUND),
        Info(BRIGHTNESS_DOWN, "Brightness down", Group.PICTURE_SOUND),

        Info(KEYSTONE_UP, "Keystone up", Group.PROJECTOR),
        Info(KEYSTONE_DOWN, "Keystone down", Group.PROJECTOR),
        Info(ZOOM_IN, "Zoom in", Group.PROJECTOR),
        Info(ZOOM_OUT, "Zoom out", Group.PROJECTOR),
        Info(FOCUS_IN, "Focus +", Group.PROJECTOR),
        Info(FOCUS_OUT, "Focus -", Group.PROJECTOR),
        Info(BLANK, "Blank", Group.PROJECTOR),
        Info(AUTO_ADJUST, "Auto adjust", Group.PROJECTOR),

        Info(BASS_UP, "Bass up", Group.AUDIO),
        Info(BASS_DOWN, "Bass down", Group.AUDIO),
        Info(TREBLE_UP, "Treble up", Group.AUDIO),
        Info(TREBLE_DOWN, "Treble down", Group.AUDIO),
        Info(SURROUND, "Surround", Group.AUDIO),
        Info(NIGHT_MODE, "Night mode", Group.AUDIO),
        Info(SHUFFLE, "Shuffle", Group.AUDIO),
        Info(REPEAT, "Repeat", Group.AUDIO),

        Info(FAN_SPEED, "Speed", Group.FAN),
        Info(FAN_SPEED_UP, "Speed up", Group.FAN),
        Info(FAN_SPEED_DOWN, "Speed down", Group.FAN),
        Info(OSCILLATE, "Oscillate", Group.FAN),
        Info(TIMER, "Timer", Group.FAN),
        Info(FAN_MODE, "Mode", Group.FAN),
        Info(LIGHT, "Light", Group.FAN),

        Info(AC_COOL, "Cool", Group.AC),
        Info(AC_HEAT, "Heat", Group.AC),
        Info(AC_DRY, "Dry", Group.AC),
        Info(AC_FAN, "Fan", Group.AC),
        Info(AC_AUTO, "Auto", Group.AC),
        Info(TEMP_UP, "Temperature up", Group.AC),
        Info(TEMP_DOWN, "Temperature down", Group.AC),
        Info(SWING, "Swing", Group.AC),
    )

    private val byId: Map<String, Info> = all.associateBy { it.id }

    /** Metadata for a listed key, or null for custom and unlisted `APP_`/`INPUT_` ids. */
    fun info(id: String): Info? = byId[id]

    fun isApp(id: String): Boolean = id.startsWith("APP_")

    fun isInput(id: String): Boolean = id == INPUT || id.startsWith("INPUT_")

    /** Group of any id, including unlisted `APP_`/`INPUT_` ids. */
    fun group(id: String): Group = byId[id]?.group ?: when {
        isApp(id) -> Group.APP
        isInput(id) -> Group.INPUT
        else -> Group.OTHER
    }

    /** Default English label for a canonical id, or null if the id is not listed. */
    fun label(id: String): String? = byId[id]?.label
}
