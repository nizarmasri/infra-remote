package app.infra.remote.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

enum class ThemeMode { AUTO, DARK, LIGHT }

enum class TempUnit { CELSIUS, FAHRENHEIT }

/**
 * App settings (DESIGN.md 6.15). Values are Compose state: reading them in a composable subscribes to
 * changes. Main thread.
 */
interface Settings {
    var haptics: Boolean
    var theme: ThemeMode
    var tempUnit: TempUnit

    /** The one-time "Tap the name…" caption has done its job (Remotes sheet opened once; design QA D9). */
    var remotesHintSeen: Boolean
        get() = true
        set(_) {}

    /**
     * The install (its last update time) whose library the saved remotes were last renewed from
     * ([SnapshotRefresh]); 0 = never. Not Compose state: read and written by the refresh only.
     */
    var snapshotsRenewedFor: Long
        get() = 0L
        set(_) {}
}

/** [Settings] in SharedPreferences ("settings"). */
class PrefsSettings(context: Context) : Settings {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private var hapticsState by mutableStateOf(prefs.getBoolean(K_HAPTICS, true))
    private var themeState by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString(K_THEME, null) ?: "AUTO") }.getOrDefault(ThemeMode.AUTO),
    )
    private var unitState by mutableStateOf(
        prefs.getString(K_UNIT, null)?.let { runCatching { TempUnit.valueOf(it) }.getOrNull() } ?: defaultUnit(),
    )

    override var haptics: Boolean
        get() = hapticsState
        set(v) { hapticsState = v; prefs.edit().putBoolean(K_HAPTICS, v).apply() }

    override var theme: ThemeMode
        get() = themeState
        set(v) { themeState = v; prefs.edit().putString(K_THEME, v.name).apply() }

    override var tempUnit: TempUnit
        get() = unitState
        set(v) { unitState = v; prefs.edit().putString(K_UNIT, v.name).apply() }

    private var hintSeenState by mutableStateOf(prefs.getBoolean(K_HINT_SEEN, false))

    override var remotesHintSeen: Boolean
        get() = hintSeenState
        set(v) {
            if (v == hintSeenState) return
            hintSeenState = v; prefs.edit().putBoolean(K_HINT_SEEN, v).apply()
        }

    override var snapshotsRenewedFor: Long
        get() = prefs.getLong(K_RENEWED, 0L)
        set(v) { prefs.edit().putLong(K_RENEWED, v).apply() }

    private companion object {
        const val K_RENEWED = "snapshots_renewed_for"
        const val K_HAPTICS = "haptics"
        const val K_THEME = "theme"
        const val K_UNIT = "temp_unit"
        const val K_HINT_SEEN = "remotes_hint_seen"
    }
}

/** In-memory [Settings] (harness, tests). */
class MemorySettings(
    haptics: Boolean = true,
    theme: ThemeMode = ThemeMode.AUTO,
    tempUnit: TempUnit = defaultUnit(),
    remotesHintSeen: Boolean = true, // harness screenshots match the mockups unless asked for the hint
) : Settings {
    override var haptics by mutableStateOf(haptics)
    override var theme by mutableStateOf(theme)
    override var tempUnit by mutableStateOf(tempUnit)
    override var remotesHintSeen by mutableStateOf(remotesHintSeen)
}

/** °F for the US, Liberia and Myanmar; °C elsewhere (DESIGN.md 6.15). */
fun defaultUnit(locale: Locale = Locale.getDefault()): TempUnit =
    if (locale.country in setOf("US", "LR", "MM")) TempUnit.FAHRENHEIT else TempUnit.CELSIUS
