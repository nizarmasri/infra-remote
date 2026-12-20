package app.infra.remote.ui.remote.layout

import app.infra.core.Keys
import app.infra.core.RemoteButton

/**
 * Key labels and TalkBack descriptions (DESIGN.md 8.2), app shortcut catalogue (4.7, section 3
 * swatch table) and label cleaning (8.4). Pure Kotlin: the layout engine sorts and sizes by these, and
 * JVM tests use them. The app is English-only; strings for screens live in res/values/strings.xml.
 */
object KeyText {

    private val labels = mapOf(
        Keys.POWER to "Power", Keys.POWER_ON to "On", Keys.POWER_OFF to "Off",
        Keys.VOL_UP to "Vol +", Keys.VOL_DOWN to "Vol −", Keys.MUTE to "Mute",
        Keys.CH_UP to "Ch +", Keys.CH_DOWN to "Ch −", Keys.CH_PREV to "Last", Keys.CH_LIST to "Channels",
        Keys.FAVORITES to "Favourites",
        Keys.DIGIT_DASH to "−/−−", Keys.ENTER to "Enter",
        Keys.BACK to "Back", Keys.HOME to "Home", Keys.MENU to "Menu", Keys.EXIT to "Exit",
        Keys.INFO to "Info", Keys.GUIDE to "Guide", Keys.OPTIONS to "Options", Keys.SETTINGS to "Settings",
        Keys.INPUT to "Input",
        Keys.PLAY to "Play", Keys.PAUSE to "Pause", Keys.PLAY_PAUSE to "Play/Pause", Keys.STOP to "Stop",
        Keys.REWIND to "Rewind", Keys.FAST_FORWARD to "Forward", Keys.PREVIOUS to "Previous", Keys.NEXT to "Next",
        Keys.RECORD to "Record",
        Keys.SUBTITLE to "Subtitles", Keys.AUDIO to "Audio", Keys.TEXT to "Teletext",
        Keys.ASPECT to "Aspect", Keys.PICTURE_MODE to "Picture", Keys.SOUND_MODE to "Sound",
        Keys.SLEEP to "Sleep", Keys.PIP to "PIP", Keys.APPS to "Apps",
        Keys.NIGHT_MODE to "Night", Keys.FAN_SPEED to "Speed",
    )

    private val descriptions = mapOf(
        Keys.POWER to "Power", Keys.POWER_ON to "Power on", Keys.POWER_OFF to "Power off",
        Keys.VOL_UP to "Volume up", Keys.VOL_DOWN to "Volume down", Keys.MUTE to "Mute",
        Keys.CH_UP to "Channel up", Keys.CH_DOWN to "Channel down", Keys.CH_PREV to "Last channel",
        Keys.CH_LIST to "Channel list", Keys.DIGIT_DASH to "Dash", Keys.ENTER to "Enter",
        Keys.UP to "Up", Keys.DOWN to "Down", Keys.LEFT to "Left", Keys.RIGHT to "Right", Keys.OK to "OK",
        Keys.INPUT_TV to "TV input", Keys.INPUT_AV to "AV input", Keys.INPUT_USB to "USB input",
        Keys.PLAY_PAUSE to "Play or pause", Keys.FAST_FORWARD to "Fast forward",
        Keys.RED to "Red key", Keys.GREEN to "Green key", Keys.YELLOW to "Yellow key", Keys.BLUE to "Blue key",
        Keys.ASPECT to "Aspect ratio", Keys.PICTURE_MODE to "Picture mode", Keys.SOUND_MODE to "Sound mode",
        Keys.SLEEP to "Sleep timer", Keys.PIP to "Picture in picture",
    )

    /** Text shown on a labelled key or in the More sheet. */
    fun label(button: RemoteButton): String {
        val key = button.key
        if (key.isEmpty()) return clean(button.label)
        app(key)?.let { return it.name }
        if (key.startsWith("DIGIT_") && key.length == 7) return key.substring(6)
        return labels[key] ?: Keys.label(key) ?: clean(button.label.ifEmpty { key })
    }

    /** TalkBack description of a key. */
    fun description(button: RemoteButton): String {
        val key = button.key
        if (key.isEmpty()) return clean(button.label)
        app(key)?.let { return "Open ${it.name}" }
        if (Keys.isApp(key)) return "Open ${appInfo(button).name}" // "Open Samsung TV Plus" (QA p7)
        if (key.startsWith("DIGIT_") && key.length == 7) return key.substring(6)
        if (key.startsWith("INPUT_HDMI")) return "HDMI ${key.removePrefix("INPUT_HDMI")}"
        return descriptions[key] ?: label(button)
    }

    // ---------------------------------------------------------------- apps

    enum class Swatch {
        NETFLIX, YOUTUBE, PRIME, DISNEY, HULU, MAX, APPLE_TV, SPOTIFY, PARAMOUNT, PEACOCK,
        RAKUTEN, TWITCH, CRUNCHYROLL, SHAHID, OSN, PLEX,
        // Services in the TV pack with an unmistakable brand colour (a colour dot, never a logo).
        DEEZER, IHEART, PANDORA, REDBOX, AMAZON_MUSIC, DISCOVERY, STAN, KAYO, KINOPOISK, IVI, ESPN,
        SHOWTIME, KODI,
        GENERIC,
    }

    /** @param short label used when app keys sit three (or four) to a row. */
    data class AppInfo(val name: String, val short: String, val swatch: Swatch, val priority: Int)

    private val apps: Map<String, AppInfo> = listOf(
        Triple(Keys.APP_NETFLIX, "Netflix", "Netflix") to Swatch.NETFLIX,
        Triple(Keys.APP_YOUTUBE, "YouTube", "YouTube") to Swatch.YOUTUBE,
        Triple(Keys.APP_PRIME_VIDEO, "Prime Video", "Prime") to Swatch.PRIME,
        Triple(Keys.APP_DISNEY, "Disney+", "Disney+") to Swatch.DISNEY,
        Triple(Keys.APP_MAX, "HBO Max", "Max") to Swatch.MAX,
        Triple(Keys.APP_HULU, "Hulu", "Hulu") to Swatch.HULU,
        Triple(Keys.APP_APPLE_TV, "Apple TV", "Apple TV") to Swatch.APPLE_TV,
        Triple(Keys.APP_SPOTIFY, "Spotify", "Spotify") to Swatch.SPOTIFY,
        Triple(Keys.APP_PARAMOUNT, "Paramount+", "Paramount+") to Swatch.PARAMOUNT,
        Triple(Keys.APP_PEACOCK, "Peacock", "Peacock") to Swatch.PEACOCK,
        Triple(Keys.APP_RAKUTEN, "Rakuten TV", "Rakuten") to Swatch.RAKUTEN,
        Triple("APP_SHAHID", "Shahid", "Shahid") to Swatch.SHAHID,
        Triple("APP_OSN", "OSN+", "OSN+") to Swatch.OSN,
        Triple("APP_CRUNCHYROLL", "Crunchyroll", "Crunchyroll") to Swatch.CRUNCHYROLL,
        Triple("APP_TWITCH", "Twitch", "Twitch") to Swatch.TWITCH,
        Triple(Keys.APP_PLEX, "Plex", "Plex") to Swatch.PLEX,
        Triple(Keys.APP_DEEZER, "Deezer", "Deezer") to Swatch.DEEZER,
        Triple(Keys.APP_IHEARTRADIO, "iHeartRadio", "iHeartRadio") to Swatch.IHEART,
        Triple(Keys.APP_PANDORA, "Pandora", "Pandora") to Swatch.PANDORA,
        Triple(Keys.APP_REDBOX, "Redbox", "Redbox") to Swatch.REDBOX,
        Triple(Keys.APP_AMAZON_MUSIC, "Amazon Music", "Amazon") to Swatch.AMAZON_MUSIC,
        Triple(Keys.APP_DISCOVERY_PLUS, "Discovery+", "Discovery+") to Swatch.DISCOVERY,
        Triple(Keys.APP_STAN, "Stan", "Stan") to Swatch.STAN,
        Triple(Keys.APP_KAYO, "Kayo", "Kayo") to Swatch.KAYO,
        Triple(Keys.APP_KINOPOISK, "Kinopoisk", "Kinopoisk") to Swatch.KINOPOISK,
        Triple(Keys.APP_IVI, "ivi", "ivi") to Swatch.IVI,
        Triple("APP_ESPN", "ESPN", "ESPN") to Swatch.ESPN,
        Triple("APP_SHOWTIME", "Showtime", "Showtime") to Swatch.SHOWTIME,
        Triple("APP_KODI", "Kodi", "Kodi") to Swatch.KODI,
    ).mapIndexed { i, (t, s) -> t.first to AppInfo(t.second, t.third, s, i) }.toMap() +
        mapOf("APP_OSN_PLUS" to AppInfo("OSN+", "OSN+", Swatch.OSN, 12))

    /** Short labels for listed apps that have no swatch of their own (generic swatch). */
    private val shortNames = mapOf(
        Keys.APP_SAMSUNG_TV_PLUS to "TV Plus", Keys.APP_YOUTUBE_MUSIC to "YT Music", Keys.APP_ROKU_CHANNEL to "Roku",
        // Full names too wide for a 12sp pill three across; the full name shows two across and in More.
        Keys.APP_LG_CHANNELS to "LG Chan.", Keys.APP_TCL_CHANNEL to "TCL Chan.", Keys.APP_COUPANG_PLAY to "Coupang",

    )

    /** App ids found in the real packs that core [Keys] does not list: proper names (+ short faces). */
    private val extraNames = mapOf(
        "APP_FREEVIEW" to "Freeview", "APP_VIX" to "ViX", "APP_SHOWMAX" to "Showmax",
    )
    private val extraShort = emptyMap<String, String>()

    /** Every app id with a deliberate name (for tests). */
    val namedAppIds: Set<String> get() = apps.keys + shortNames.keys + extraNames.keys

    /** Known app shortcut, or null (unknown APP_* ids use [appInfo] with a generic swatch). */
    fun app(key: String): AppInfo? = apps[key]

    /** Info for any APP_* button: catalogue entry, or its cleaned label with the generic swatch. */
    fun appInfo(button: RemoteButton): AppInfo = apps[button.key] ?: run {
        val name = Keys.label(button.key) ?: extraNames[button.key]
            ?: clean(button.label.ifEmpty { button.key.removePrefix("APP_") })
        AppInfo(name, shortNames[button.key] ?: extraShort[button.key] ?: name, Swatch.GENERIC, Int.MAX_VALUE)
    }

    // ---------------------------------------------------------------- cleaning (DESIGN.md 8.4)

    /** Upper-case words (8.4, extended by design QA H1). Matched per word, case-insensitively. */
    private val acronyms = setOf(
        "TV", "HDMI", "USB", "AV", "PIP", "DVD", "EPG", "CEC", "ARC", "HDR", "3D", "4K", "8K", "AUX", "BT", "PC",
        "VGA", "DVI", "OSD", "VCR", "STB", "DTV", "ATV", "AD", "LG", "RGB", "HD", "UHD", "SD", "CD", "FM", "DVR",
        "PVR", "VOD", "MHL", "MTS", "SAP", "CC", "OK", "LED", "AI", "DAB", "TTX", "NFC", "ID",
        "AM", "SAT", "EQ", "DTS", "THX", "RDS", "DSP", "SRS", "MP3", "PBC", "MD", "VTR", "CATV",
    )

    /** Frequent truncations in the packs, by lower-cased label (design QA H1.5). */
    private val expansions = mapOf(
        "media p" to "Media player", "autoprg" to "Auto tune", "auto prg" to "Auto tune",
        "t.opt" to "Time options", "t opt" to "Time options", "tv/rad" to "TV / Radio", "tv/radio" to "TV / Radio",
        "anynet" to "Anynet+", "anynet+" to "Anynet+", "e-manual" to "E-manual", "e manual" to "E-manual",
        "emanual" to "E-manual", "p.mode" to "Picture mode", "s.mode" to "Sound mode", "p mode" to "Picture mode",
        "s mode" to "Sound mode", "fav" to "Favourites", "favs" to "Favourites",
    )

    private val whitespace = Regex("\\s+")
    private val word = Regex("[A-Za-z0-9]+")
    private val letterDigit = Regex("(?<=[A-Za-z])(?=\\d)")
    private val digitLetters = Regex("(?<=\\d)(?=[A-Za-z]{2,})")
    private val acronymDigit = Regex("\\b(HDMI|AV|USB|DVI|PC|VGA|Component|COMPONENT)(\\d)\\b")
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Cleans a label from a code set into the app's voice: raw names ("KEY_HDMI2", "SOUND_MODE") are
     * split and cased; every label gets the acronym pass ("Av mode" → "AV mode", "Lg" → "LG") and
     * sentence case ("Live Menu" → "Live menu"); words with interior capitals ("YouTube") are kept; a
     * few frequent truncations are expanded ("Media p" → "Media player"). Max 20 characters, then an
     * ellipsis. Cached (labels are cleaned once per process).
     */
    fun clean(raw: String): String = cache.getOrPut(raw) { cleanNow(raw) }

    // A lone "v" / "^" right after a word is a typed arrow: "TV CH ^", "CH v (scan v)".
    private val typedArrow = Regex("(?<=[A-Za-z0-9.])\\s+([v^])(?=$|[\\s)\\],;:])")
    private val lastWord = Regex("([A-Za-z]+)\\W*$")
    private val dnWord = Regex("(?i)(?<=\\s)dn\\b")

    /**
     * Typed arrows read as words, once (review 3, R3-L2): "Center v" → "Center down", "CH v (scan v)"
     * → "CH down (scan down)", but "Down v" → "Down" and "Up ^" → "Up". After a symbol ("< v") it is
     * left alone.
     */
    private fun typedArrows(s: String): String {
        if (!typedArrow.containsMatchIn(s)) return s
        return typedArrow.replace(s) { m ->
            val down = m.groupValues[1] == "v"
            val before = lastWord.find(s.substring(0, m.range.first))?.groupValues?.get(1)?.lowercase()
            when {
                down && (before == "down" || before == "dn") -> ""
                !down && before == "up" -> ""
                else -> if (down) " down" else " up"
            }
        }
    }

    /** Longest cleaned label; longer ones end in "…" (20 fits "Function level down", "CH down (scan down)"). */
    private const val MAX_LEN = 20

    private fun cleanNow(raw: String): String {
        var s = raw.trim().replace(whitespace, " ")
        if (s.isEmpty()) return s
        expansions[s.lowercase()]?.let { return it }
        s = typedArrows(s).replace(dnWord, "down") // "Temperature dn" pairs with "… up" (design QA N8)
        val looksRaw = s.contains('_') || (s.any { it.isLetter() } && s.none { it.isLowerCase() } && s.length > 3)
        if (looksRaw) {
            for (p in listOf("KEY_", "BTN_", "IR_")) if (s.uppercase().startsWith(p)) s = s.substring(p.length)
            s = s.replace('_', ' ').replace('-', ' ')
            s = s.replace(letterDigit, " ").replace(digitLetters, " ").replace(whitespace, " ").trim()
            expansions[s.lowercase()]?.let { return it }
        } else {
            s = s.replace(acronymDigit) { "${it.groupValues[1]} ${it.groupValues[2]}" }
        }
        s = sentenceCase(s, keepShortCaps = !looksRaw).replace("3 D", "3D").replace("4 K", "4K")
        return if (s.length > MAX_LEN) s.take(MAX_LEN - 1).trimEnd() + "…" else s
    }

    /**
     * First word capitalised, the rest lower case; acronyms upper case; "YouTube"-style words kept.
     * [keepShortCaps]: in labels typed by a person, an all-caps token of 2–3 letters is an acronym
     * nobody listed ("PBC", "1CD"), so it stays.
     */
    private fun sentenceCase(s: String, keepShortCaps: Boolean): String {
        var first = true
        return s.replace(word) { m ->
            val w = m.value
            val up = w.uppercase()
            val letters = w.count { it.isLetter() }
            val cased = when {
                up in acronyms -> up
                w.length == 1 && w[0].isLetter() -> up // "A/B/C", "Mode A"
                keepShortCaps && letters in 2..3 && w == up -> w
                keepShortCaps && letters > 0 && w.any { it.isDigit() } && w == up -> w // "T1", "720P"
                w.drop(1).any { it.isUpperCase() } && w.any { it.isLowerCase() } -> w
                else -> w.lowercase()
            }
            val out = if (first && cased == w.lowercase()) cased.replaceFirstChar { it.uppercase() } else cased
            first = false
            out
        }
    }
}
