package app.infra.remote.ui.remote

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.remote.R
import app.infra.remote.ui.remote.layout.KeyText
import app.infra.remote.ui.theme.Infra

/** Canonical key → glyph (DESIGN.md 3.4), device glyphs, app swatch colours. */
object Glyphs {

    private val byKey: Map<String, Int> = mapOf(
        Keys.POWER to R.drawable.ic_power, Keys.POWER_ON to R.drawable.ic_power, Keys.POWER_OFF to R.drawable.ic_power,
        Keys.VOL_UP to R.drawable.ic_vol_up, Keys.VOL_DOWN to R.drawable.ic_vol_down, Keys.MUTE to R.drawable.ic_mute,
        Keys.CH_UP to R.drawable.ic_channel_up, Keys.CH_DOWN to R.drawable.ic_channel_down,
        Keys.CH_PREV to R.drawable.ic_channel_prev, Keys.CH_LIST to R.drawable.ic_channel_list,
        Keys.UP to R.drawable.ic_chevron_up, Keys.DOWN to R.drawable.ic_chevron_down,
        Keys.LEFT to R.drawable.ic_chevron_left, Keys.RIGHT to R.drawable.ic_chevron_right,
        Keys.BACK to R.drawable.ic_back, Keys.HOME to R.drawable.ic_home, Keys.MENU to R.drawable.ic_menu,
        Keys.INPUT to R.drawable.ic_input, Keys.PLAY to R.drawable.ic_play, Keys.PAUSE to R.drawable.ic_pause,
        Keys.PLAY_PAUSE to R.drawable.ic_play_pause, Keys.STOP to R.drawable.ic_stop, Keys.RECORD to R.drawable.ic_record,
        Keys.REWIND to R.drawable.ic_rewind, Keys.FAST_FORWARD to R.drawable.ic_fast_forward,
        Keys.PREVIOUS to R.drawable.ic_previous, Keys.NEXT to R.drawable.ic_next,
        Keys.INFO to R.drawable.ic_info, Keys.GUIDE to R.drawable.ic_guide, Keys.EXIT to R.drawable.ic_exit,
        Keys.SUBTITLE to R.drawable.ic_subtitle, Keys.AUDIO to R.drawable.ic_audio, Keys.TEXT to R.drawable.ic_text,
        Keys.ASPECT to R.drawable.ic_aspect, Keys.PICTURE_MODE to R.drawable.ic_picture_mode,
        Keys.SOUND_MODE to R.drawable.ic_sound_mode, Keys.SLEEP to R.drawable.ic_sleep, Keys.PIP to R.drawable.ic_pip,
        Keys.OPTIONS to R.drawable.ic_options, Keys.SETTINGS to R.drawable.ic_settings, Keys.APPS to R.drawable.ic_apps,
        Keys.ENTER to R.drawable.ic_enter, Keys.TIMER to R.drawable.ic_timer, Keys.FAN_SPEED to R.drawable.ic_fan_speed,
        Keys.LIGHT to R.drawable.ic_light, Keys.ZOOM_IN to R.drawable.ic_zoom, Keys.ZOOM_OUT to R.drawable.ic_zoom,
        Keys.OSCILLATE to R.drawable.ic_swing_horizontal, Keys.SWING to R.drawable.ic_swing_vertical,
        Keys.AC_COOL to R.drawable.ic_cool, Keys.AC_HEAT to R.drawable.ic_heat, Keys.AC_DRY to R.drawable.ic_dry,
        Keys.AC_FAN to R.drawable.ic_fan, Keys.AC_AUTO to R.drawable.ic_auto,
    )

    /** Glyph for a canonical key, or null for text-only labelled keys. */
    @DrawableRes
    fun forKey(key: String): Int? = byKey[key]

    /** Glyph for a round key that must show something (e.g. a single rocker half): ± fallback. */
    @DrawableRes
    fun forRoundKey(key: String): Int = byKey[key] ?: when {
        key.endsWith("_UP") || key.endsWith("_IN") -> R.drawable.ic_plus
        key.endsWith("_DOWN") || key.endsWith("_OUT") -> R.drawable.ic_minus
        else -> R.drawable.ic_more
    }

    @DrawableRes
    fun device(category: DeviceCategory): Int = when (category) {
        DeviceCategory.TV -> R.drawable.ic_device_tv
        DeviceCategory.AC -> R.drawable.ic_device_ac
        DeviceCategory.MEDIA_BOX -> R.drawable.ic_device_box
        DeviceCategory.PROJECTOR -> R.drawable.ic_device_projector
        DeviceCategory.AUDIO -> R.drawable.ic_device_soundbar
        DeviceCategory.FAN -> R.drawable.ic_device_fan
    }

    /** Swatch colour of an app shortcut in the current theme. */
    @Composable
    @ReadOnlyComposable
    fun swatch(s: KeyText.Swatch): Color {
        val a = Infra.colors.apps
        return when (s) {
            KeyText.Swatch.NETFLIX -> a.netflix
            KeyText.Swatch.YOUTUBE -> a.youtube
            KeyText.Swatch.PRIME -> a.prime
            KeyText.Swatch.DISNEY -> a.disney
            KeyText.Swatch.HULU -> a.hulu
            KeyText.Swatch.MAX -> a.max
            KeyText.Swatch.APPLE_TV -> a.appleTv
            KeyText.Swatch.SPOTIFY -> a.spotify
            KeyText.Swatch.PARAMOUNT -> a.paramount
            KeyText.Swatch.PEACOCK -> a.peacock
            KeyText.Swatch.RAKUTEN -> a.rakuten
            KeyText.Swatch.TWITCH -> a.twitch
            KeyText.Swatch.CRUNCHYROLL -> a.crunchyroll
            KeyText.Swatch.SHAHID -> a.shahid
            KeyText.Swatch.OSN -> a.osn
            KeyText.Swatch.PLEX -> a.plex
            KeyText.Swatch.DEEZER -> a.deezer
            KeyText.Swatch.IHEART -> a.iheart
            KeyText.Swatch.PANDORA -> a.pandora
            KeyText.Swatch.REDBOX -> a.redbox
            KeyText.Swatch.AMAZON_MUSIC -> a.amazonMusic
            KeyText.Swatch.DISCOVERY -> a.discovery
            KeyText.Swatch.STAN -> a.stan
            KeyText.Swatch.KAYO -> a.kayo
            KeyText.Swatch.KINOPOISK -> a.kinopoisk
            KeyText.Swatch.IVI -> a.ivi
            KeyText.Swatch.ESPN -> a.espn
            KeyText.Swatch.SHOWTIME -> a.showtime
            KeyText.Swatch.KODI -> a.kodi
            KeyText.Swatch.GENERIC -> a.generic
        }
    }
}

/** Short / long / inline type names of the copy deck (type_*_short etc.). */
object TypeNames {
    fun short(c: DeviceCategory): Int = when (c) {
        DeviceCategory.TV -> R.string.type_tv_short
        DeviceCategory.AC -> R.string.type_ac_short
        DeviceCategory.MEDIA_BOX -> R.string.type_box_short
        DeviceCategory.AUDIO -> R.string.type_soundbar_short
        DeviceCategory.PROJECTOR -> R.string.type_projector_short
        DeviceCategory.FAN -> R.string.type_fan_short
    }

    fun long(c: DeviceCategory): Int = when (c) {
        DeviceCategory.TV -> R.string.type_tv
        DeviceCategory.AC -> R.string.type_ac
        DeviceCategory.MEDIA_BOX -> R.string.type_box
        DeviceCategory.AUDIO -> R.string.type_soundbar
        DeviceCategory.PROJECTOR -> R.string.type_projector
        DeviceCategory.FAN -> R.string.type_fan
    }

    fun inline(c: DeviceCategory): Int = when (c) {
        DeviceCategory.TV -> R.string.type_tv_inline
        DeviceCategory.AC -> R.string.type_ac_inline
        DeviceCategory.MEDIA_BOX -> R.string.type_box_inline
        DeviceCategory.AUDIO -> R.string.type_soundbar_inline
        DeviceCategory.PROJECTOR -> R.string.type_projector_inline
        DeviceCategory.FAN -> R.string.type_fan_inline
    }
}
