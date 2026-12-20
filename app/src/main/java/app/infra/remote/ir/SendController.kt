package app.infra.remote.ir

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infra.core.IrCommand
import app.infra.core.IrEncoder
import app.infra.core.IrSender
import app.infra.core.IrTransmitter
import app.infra.ir.DefaultIrSender
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * The one place that decides which [IrSender] the app uses: `:ir`'s engine with its default
 * (conservative) config on every Android version: long patterns are split at their gaps into
 * ≤ 450 ms / 1000-entry calls, each call's trailing gap is trimmed and paced by the engine; at most
 * 4 requests wait behind the one in flight; any new press or tap ends a hold. The API level does not
 * tell whether the HAL reports a rejected long call (phones updated to 13+ keep their HIDL HAL, where
 * it fails silently), so no generous budget (review 3, R3-IR4). The carrier is the one the engine
 * resolved; the transmitter sends it unchanged.
 */
object SenderFactory {
    fun create(encoder: IrEncoder, transmitter: IrTransmitter): IrSender = DefaultIrSender(encoder, transmitter)
}

/**
 * Ends key gestures in progress when the app loses the user (QA m1: a held key kept repeating behind
 * Recents, the notification shade and after screen-off). [epoch] changes on every
 * [SendController.onHostHidden]; key gestures (`ui/kit/Press.kt`) watch it and finish as if the
 * finger had lifted, so UI-driven repeats (the AC temperature rocker) stop too. Main thread only.
 */
object HoldGuard {
    @Volatile
    var epoch = 0
        private set

    /**
     * Set by the activity to `PowerManager.isInteractive`; key gestures check it every 100ms while
     * held. A power-button press ends a hold at once, where onPause trails it by up to seconds.
     */
    @Volatile
    var interactive: (() -> Boolean)? = null

    /** True while a held key may keep going. */
    fun holding(since: Int): Boolean = epoch == since && interactive?.invoke() != false

    internal fun endAll() {
        epoch++
    }
}

sealed interface SendEvent {
    /** A key was pressed on a phone without an IR blaster (snack_no_ir). */
    data object NoEmitter : SendEvent

    /** The emitter rejected a transmission (snack_send_failed). */
    data class Failed(val error: Throwable) : SendEvent
}

/**
 * The single send facade every screen uses (never call [IrSender] directly, never set its
 * listener). It owns the sender's listener and turns it into main-thread Compose state for the
 * transmit LED ([ledActive], [ledBlinks]) and into [events] for snackbars. It also tracks which key
 * owns the current press, so a stale release (second finger, cancel, a sheet opening) can never stop
 * a newer press.
 *
 * Main thread only (the sender itself returns immediately and works on its own thread).
 */
class SendController(
    private val sender: IrSender,
    private val transmitter: IrTransmitter,
) {
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** True while the emitter is busy (drives the LED; see `ui/kit/NamePill.kt`). */
    var ledActive by mutableStateOf(false)
        private set

    /** Incremented by [blink] (e.g. a newly saved remote blinks once as a quiet "ready"). */
    var ledBlinks by mutableIntStateOf(0)
        private set

    private val _events = MutableSharedFlow<SendEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SendEvent> = _events

    private var holder: Any? = null
    private var lastNoEmitter = 0L

    init {
        sender.listener = object : IrSender.Listener {
            override fun onActiveChanged(active: Boolean) {
                main.post { ledActive = active }
            }

            override fun onError(command: IrCommand, error: Throwable) {
                main.post { _events.tryEmit(SendEvent.Failed(error)) }
            }
        }
    }

    /** False on phones without an IR blaster: keys then give REJECT + snack_no_ir instead of sending. */
    val canSend: Boolean get() = transmitter.hasEmitter

    /**
     * A repeating key went down. [owner] identifies the key (any object, compared by identity).
     * Returns false (and emits [SendEvent.NoEmitter]) when there is no emitter.
     */
    fun press(owner: Any, command: IrCommand): Boolean {
        if (!checkEmitter()) return false
        releaseCurrent()
        holder = owner
        sender.press(command)
        return true
    }

    /** True while [owner] holds the current press (no other key took it since). */
    fun owns(owner: Any): Boolean = holder === owner

    /** Releases the press only if [owner] still owns it. */
    fun release(owner: Any) {
        if (holder === owner) {
            holder = null
            sender.release()
        }
    }

    /** Sends [command] exactly once. Returns false when there is no emitter. */
    fun tap(command: IrCommand): Boolean {
        if (!checkEmitter()) return false
        releaseCurrent()
        sender.tap(command)
        return true
    }

    /** Stops any held key (called when sheets open or the remote switches). */
    fun releaseAll() = releaseCurrent()

    /**
     * The app is no longer in front of the user: window focus lost (Recents, notification shade, a
     * system dialog), paused, stopped or screen off. Stops the sender's hold and ends every key
     * gesture in progress, whatever screen it is on (QA m1). MainActivity calls this.
     */
    fun onHostHidden() {
        releaseCurrent()
        HoldGuard.endAll()
    }

    /** Blinks the transmit LED once without sending anything. */
    fun blink() {
        ledBlinks++
    }

    /** Emits [SendEvent.NoEmitter] (rate-limited) so the root shows snack_no_ir. */
    fun reportNoEmitter() {
        val now = SystemClock.uptimeMillis()
        if (now - lastNoEmitter > 600) {
            lastNoEmitter = now
            _events.tryEmit(SendEvent.NoEmitter)
        }
    }

    private fun checkEmitter(): Boolean {
        if (transmitter.hasEmitter) return true
        reportNoEmitter()
        return false
    }

    private fun releaseCurrent() {
        if (holder != null) {
            holder = null
            sender.release()
        }
    }
}
