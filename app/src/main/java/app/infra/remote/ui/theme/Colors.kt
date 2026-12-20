package app.infra.remote.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colour roles from `design/mockups/tokens.css` (the source of truth; DESIGN.md Appendix A is stale).
 * CSS `--c-key-pressed` = [keyPressed], and so on. Read through [Infra.colors].
 */
@Immutable
data class InfraColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val key: Color,
    val keyPressed: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val inkDim: Color,
    val ledOff: Color,
    val signal: Color,
    val signalPressed: Color,
    val signalInk: Color,
    val onSignal: Color,
    val selected: Color,
    val onSelected: Color,
    val scrim: Color,
    val keyRed: Color,
    val keyGreen: Color,
    val keyYellow: Color,
    val keyBlue: Color,
    /** App shortcut swatches, see [AppSwatch]. */
    val apps: AppSwatchColors,
)

@Immutable
data class AppSwatchColors(
    val netflix: Color, val youtube: Color, val prime: Color, val disney: Color, val hulu: Color,
    val max: Color, val appleTv: Color, val spotify: Color, val paramount: Color, val peacock: Color,
    val rakuten: Color, val twitch: Color, val crunchyroll: Color, val shahid: Color, val osn: Color,
    val plex: Color,
    val deezer: Color, val iheart: Color, val pandora: Color, val redbox: Color, val amazonMusic: Color,
    val discovery: Color, val stan: Color, val kayo: Color, val kinopoisk: Color, val ivi: Color,
    val espn: Color, val showtime: Color, val kodi: Color,
    val generic: Color,
)

val InfraDark = InfraColors(
    dark = true,
    bg = Color(0xFF0B0B0C), surface = Color(0xFF161618), key = Color(0xFF222225),
    keyPressed = Color(0xFF34343A), line = Color(0xFF2A2A2E),
    ink = Color(0xFFF3F2EE), ink2 = Color(0xFFB8B8BD), ink3 = Color(0xFF8A8A90), inkDim = Color(0xFF6B6B71),
    ledOff = Color(0xFF3A3A40),
    signal = Color(0xFFFF4D1F), signalPressed = Color(0xFFE8431A), signalInk = Color(0xFFFF5C33),
    onSignal = Color(0xFF1A0A04),
    selected = Color(0xFFF3F2EE), onSelected = Color(0xFF0B0B0C),
    scrim = Color(0f, 0f, 0f, 0.62f),
    keyRed = Color(0xFFF2555A), keyGreen = Color(0xFF3DBB78), keyYellow = Color(0xFFF2C230), keyBlue = Color(0xFF4A86FF),
    apps = AppSwatchColors(
        netflix = Color(0xFFE50914), youtube = Color(0xFFFF0033), prime = Color(0xFF1A98FF),
        disney = Color(0xFF3F7BFF), hulu = Color(0xFF1CE783), max = Color(0xFF5468FF),
        appleTv = Color(0xFFF3F2EE), spotify = Color(0xFF1ED760), paramount = Color(0xFF2F7BFF),
        peacock = Color(0xFFF3F2EE), rakuten = Color(0xFFFF2E2E), twitch = Color(0xFFA970FF),
        crunchyroll = Color(0xFFF47521), shahid = Color(0xFF19D3A3), osn = Color(0xFFB6A0FF),
        plex = Color(0xFFEBAF00),
        deezer = Color(0xFFA238FF), iheart = Color(0xFFFF2D55), pandora = Color(0xFF3D7BFF), redbox = Color(0xFFFF2B3A),
        amazonMusic = Color(0xFF25D1DA), discovery = Color(0xFF3A8DFF), stan = Color(0xFF2F8CFF), kayo = Color(0xFF2EE59D),
        kinopoisk = Color(0xFFFF6A1A), ivi = Color(0xFFFF2E63), espn = Color(0xFFFF2A2A), showtime = Color(0xFFFF3B30),
        kodi = Color(0xFF26B7EA),
        generic = Color(0xFF6B6B71),
    ),
)

val InfraLight = InfraColors(
    dark = false,
    bg = Color(0xFFF4F3EF), surface = Color(0xFFFFFFFF), key = Color(0xFFE3E2DD),
    keyPressed = Color(0xFFD1D0CA), line = Color(0xFFDEDDD7),
    ink = Color(0xFF131313), ink2 = Color(0xFF47474C), ink3 = Color(0xFF636368), inkDim = Color(0xFF8A8A8F),
    ledOff = Color(0xFFB9B8B1), // design QA L7 (tokens.css #CBCAC4 read as a speck),
    signal = Color(0xFFF64619), signalPressed = Color(0xFFDE3F15), signalInk = Color(0xFFC4310A),
    onSignal = Color(0xFF1A0A04),
    selected = Color(0xFF131313), onSelected = Color(0xFFF4F3EF),
    scrim = Color(20 / 255f, 20 / 255f, 18 / 255f, 0.42f),
    keyRed = Color(0xFFE5383F), keyGreen = Color(0xFF1F9D5B), keyYellow = Color(0xFFE0A800), keyBlue = Color(0xFF2F6FF0),
    apps = AppSwatchColors(
        netflix = Color(0xFFE50914), youtube = Color(0xFFFF0033), prime = Color(0xFF0F79D0),
        disney = Color(0xFF0050D0), hulu = Color(0xFF078A49), max = Color(0xFF002BE7),
        appleTv = Color(0xFF131313), spotify = Color(0xFF0B8A3C), paramount = Color(0xFF0057E5),
        peacock = Color(0xFF131313), rakuten = Color(0xFFBF0000), twitch = Color(0xFF7B3FE4),
        crunchyroll = Color(0xFFC25000), shahid = Color(0xFF068A69), osn = Color(0xFF6B4FD8),
        plex = Color(0xFF9A7100),
        deezer = Color(0xFF7A1FD6), iheart = Color(0xFFC6002B), pandora = Color(0xFF224CD9), redbox = Color(0xFFC10024),
        amazonMusic = Color(0xFF0A7F86), discovery = Color(0xFF1557A8), stan = Color(0xFF0062D1), kayo = Color(0xFF00875A),
        kinopoisk = Color(0xFFC24E00), ivi = Color(0xFFC20033), espn = Color(0xFFB00808), showtime = Color(0xFFB10000),
        kodi = Color(0xFF117FA6),
        generic = Color(0xFF8A8A8F),
    ),
)

internal val LocalInfraColors = staticCompositionLocalOf { InfraDark }
