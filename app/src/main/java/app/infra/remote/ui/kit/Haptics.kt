package app.infra.remote.ui.kit

import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.infra.remote.BuildConfig
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Haptics per DESIGN.md 3.6, through `View.performHapticFeedback` with API fallbacks. Every call is a
 * no-op when the in-app "Vibrate on press" setting is off; the system touch-feedback setting is
 * honoured by the platform. Get it with `LocalHaptics.current` (provided by the app root).
 */
@Stable
class Haptics(private val view: View, private val enabled: () -> Boolean) {

    private var lastRepeatTick = 0L

    private fun perform(constant: Int) {
        if (!enabled()) return
        view.performHapticFeedback(constant)
        if (BuildConfig.HARNESS) Log.d("InfraHaptics", "haptic $constant")
    }

    /** Any IR key pressed (down): power, d-pad, rockers, app keys, digits, presets. */
    fun keyDown() = perform(HapticFeedbackConstants.VIRTUAL_KEY)

    /** Any IR key released. */
    fun keyUp() {
        if (Build.VERSION.SDK_INT >= 27) perform(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
    }

    /** Each hold-to-repeat step; rate-limited to one per 110ms. */
    fun repeatTick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastRepeatTick < 105) return
        lastRepeatTick = now
        perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Selection in segmented controls, AC mode/fan/swing, room chips, brand index letters, drag swaps. */
    fun segmentTick() =
        perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    /** Toggle switched on or off. */
    fun toggle(on: Boolean) = perform(
        when {
            Build.VERSION.SDK_INT >= 34 && on -> HapticFeedbackConstants.TOGGLE_ON
            Build.VERSION.SDK_INT >= 34 -> HapticFeedbackConstants.TOGGLE_OFF
            else -> HapticFeedbackConstants.CLOCK_TICK
        },
    )

    /** Refused action: AC limit, no more remotes to try, key pressed without an IR blaster. */
    fun reject() =
        perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    /** Pairing "Yes" / "All worked", remote saved. */
    fun confirm() =
        perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)

    fun dragStart() =
        perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.DRAG_START else HapticFeedbackConstants.LONG_PRESS)

    fun dragEnd() {
        if (Build.VERSION.SDK_INT >= 30) perform(HapticFeedbackConstants.GESTURE_END)
    }

    /** Remote switched from the sheet. */
    fun clockTick() = perform(HapticFeedbackConstants.CLOCK_TICK)
}

val LocalHaptics = staticCompositionLocalOf<Haptics> { error("Haptics not provided") }

/** Creates the [Haptics] for the current view. Used once by the app root. */
@Composable
fun rememberHaptics(enabled: () -> Boolean): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view, enabled) }
}
