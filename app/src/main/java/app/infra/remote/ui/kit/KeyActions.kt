package app.infra.remote.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.ir.SendController

/**
 * Builds [KeyAction]s that send IR through the [SendController] with the right haptics:
 * emitter check (REJECT + snack_no_ir when missing) → VIRTUAL_KEY haptic → press/tap; repeat ticks
 * per step; release + VIRTUAL_KEY_RELEASE on up. Get it with `LocalKeyActions.current`, and keep the
 * returned action stable with [rememberKeyAction] (the action object identifies the press owner).
 */
@Stable
class KeyActions(private val send: SendController, private val haptics: Haptics) {

    /** An action for [command] with the given [hold] behaviour. */
    fun of(command: IrCommand, hold: Hold): KeyAction = IrAction(command, hold)

    /** An action for a library button; its hold behaviour comes from [holdFor]. */
    fun of(button: RemoteButton): KeyAction = IrAction(button.command, holdFor(button.key))

    /** Sends once (taps, presets, pairing tests). */
    fun tap(command: IrCommand): KeyAction = IrAction(command, Hold.None)

    private inner class IrAction(private val command: IrCommand, override val hold: Hold) : KeyAction {
        override fun onDown() {
            if (!send.canSend) {
                haptics.reject()
                send.reportNoEmitter()
                return
            }
            haptics.keyDown()
            if (hold == Hold.None) send.tap(command) else send.press(this, command)
        }

        override fun onStep() {
            // No ticks once another key (second finger, a tap) has taken the press.
            if (send.canSend && send.owns(this)) haptics.repeatTick()
        }

        override fun onUp(cancelled: Boolean) {
            if (!send.canSend) return
            if (hold != Hold.None) send.release(this)
            haptics.keyUp()
        }
    }

    companion object {
        private val repeating = setOf(
            Keys.VOL_UP, Keys.VOL_DOWN, Keys.CH_UP, Keys.CH_DOWN,
            Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT,
            Keys.BASS_UP, Keys.BASS_DOWN, Keys.TREBLE_UP, Keys.TREBLE_DOWN,
            Keys.FAN_SPEED_UP, Keys.FAN_SPEED_DOWN, Keys.ZOOM_IN, Keys.ZOOM_OUT,
            Keys.FOCUS_IN, Keys.FOCUS_OUT, Keys.KEYSTONE_UP, Keys.KEYSTONE_DOWN,
            Keys.BRIGHTNESS_UP, Keys.BRIGHTNESS_DOWN, Keys.TEMP_UP, Keys.TEMP_DOWN,
        )

        /** DESIGN.md 3.7: VOL/CH/arrows/± pairs repeat with ticks; OK keeps sending; all else once. */
        fun holdFor(key: String): Hold = when (key) {
            in repeating -> Hold.Repeat
            Keys.OK -> Hold.Continuous
            else -> Hold.None
        }
    }
}

val LocalKeyActions = staticCompositionLocalOf<KeyActions> { error("KeyActions not provided") }

/** Remembers the action for a library [button] (stable across recompositions). */
@Composable
fun rememberKeyAction(button: RemoteButton): KeyAction {
    val actions = LocalKeyActions.current
    return remember(button, actions) { actions.of(button) }
}

/** Remembers an action for [command] with an explicit [hold]. */
@Composable
fun rememberKeyAction(command: IrCommand, hold: Hold): KeyAction {
    val actions = LocalKeyActions.current
    return remember(command, hold, actions) { actions.of(command, hold) }
}
