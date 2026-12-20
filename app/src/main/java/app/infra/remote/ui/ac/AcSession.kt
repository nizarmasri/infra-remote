package app.infra.remote.ui.ac

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infra.core.AcMode
import app.infra.remote.BuildConfig
import app.infra.remote.data.RemoteStore
import app.infra.remote.ir.SendController
import app.infra.remote.ui.kit.Haptics
import app.infra.remote.ui.kit.Hold
import app.infra.remote.ui.kit.KeyAction

/**
 * The live AC remote of one saved remote (main thread). Owns the [AcModel] snapshot, coalesced sending
 * ([AcSends] / [AcThrottle] over [SendController.tap]), haptics and persistence (`store.setUi(id, "ac", …)`
 * on every change; [dispose] flushes a pending frame). Created once per remote id by the body.
 *
 * Rules (DESIGN.md 3.7, 5.9): every change updates the UI at once; power sends immediately and drops
 * any pending frame; other changes are coalesced (leading + trailing, ≥ 350 ms apart). While off,
 * changes preview only (nothing is sent) and the "Changes apply…" hint appears; power on sends the
 * full state. Nothing is sent when the remote opens.
 */
@Stable
class AcSession(
    val model: AcModel,
    private val remoteId: String,
    initial: AcSnapshot,
    private val store: RemoteStore,
    private val send: SendController,
    private val haptics: Haptics,
    clock: () -> Long = SystemClock::uptimeMillis,
    scheduler: AcScheduler = mainScheduler,
) {
    var view: AcView by mutableStateOf(model.view(initial))
        private set

    /** True after a change while the unit is off (the 4.11 hint). Session only. */
    var offHint: Boolean by mutableStateOf(false)
        private set

    /** Direction of the last temperature change (digit roll). */
    var lastUp: Boolean by mutableStateOf(true)
        private set

    private val throttle = AcThrottle(clock, scheduler, send = { cmd ->
        if (BuildConfig.HARNESS) Log.d(TAG, "send ${AcThrottle.durationMs(cmd)}ms")
        send.tap(cmd)
    })
    private val sends = AcSends(model, throttle)

    private val snapshot: AcSnapshot get() = view.snapshot

    // ------------------------------------------------------------------ actions

    /** Power key: toggles and transmits immediately (off frame, or the full state with power on). */
    fun power() {
        if (!send.canSend) {
            haptics.reject()
            send.reportNoEmitter()
            return
        }
        val next = model.togglePower(snapshot)
        publish(next)
        if (next.power) offHint = false
        if (BuildConfig.HARNESS) Log.d(TAG, "power ${if (next.power) "on" else "off"} ${next.state.mode.id} ${next.state.temperature} ${next.state.fan} ${next.state.swing}")
        sends.power(next)
        saveNow()
    }

    fun mode(mode: AcMode) {
        selectionHaptic()
        change(model.setMode(snapshot, mode))
    }

    fun fan(token: String) {
        selectionHaptic()
        change(model.setFan(snapshot, token))
    }

    fun swing(token: String) {
        selectionHaptic()
        change(model.setSwing(snapshot, token))
    }

    /** Independent vertical / horizontal swing chips. */
    fun toggleSwingAxis(vertical: Boolean) {
        val next = model.toggleSwingAxis(snapshot, vertical)
        val on = if (vertical) next.state.swing in setOf("vertical", "both") else next.state.swing in setOf("horizontal", "both")
        toggleHaptic(on)
        change(next)
    }

    /** Single on/off swing chip. */
    fun toggleSwingOne() {
        val on = model.swingOnToken ?: return
        val target = if (snapshot.state.swing == on) "off" else on
        toggleHaptic(target == on)
        change(model.setSwing(snapshot, target))
    }

    /** A temperature step. Returns false at a limit (nothing changed). */
    fun step(up: Boolean): Boolean {
        val next = model.step(snapshot, up)
        if (next == snapshot) return false
        change(next)
        return true
    }

    fun rejected() = haptics.reject()

    /** Sends a pending frame now and saves (remote switched, screen left). */
    fun dispose() {
        sends.flush()
        saveNow()
    }

    // ------------------------------------------------------------------ internals

    private fun change(next: AcSnapshot) {
        if (next == snapshot) return
        val before = snapshot.state.temperature
        publish(next)
        if (next.state.temperature != before) lastUp = next.state.temperature > before
        if (next.power && BuildConfig.HARNESS) {
            Log.d(TAG, "change ${next.state.mode.id} ${next.state.temperature} ${next.state.fan} ${next.state.swing}")
        }
        if (!sends.change(next)) offHint = true
        // Saved at once (the store is memory-first, writes happen in the background), so what is restored
        // after process death is always the last state shown.
        saveNow()
    }

    private fun publish(next: AcSnapshot) {
        view = model.view(next)
    }

    private fun selectionHaptic() {
        if (send.canSend) haptics.segmentTick() else haptics.reject()
    }

    private fun toggleHaptic(on: Boolean) {
        if (send.canSend) haptics.toggle(on) else haptics.reject()
    }

    private fun saveNow() {
        val s = snapshot
        AcCodec.encode(s)?.let { store.setUi(remoteId, UI_KEY, it) }
    }

    /** The rocker halves: Hold.Repeat, one step per press and per repeat tick (state change, coalesced send). */
    inner class TempAction(private val up: Boolean) : KeyAction {
        override val hold: Hold get() = Hold.Repeat
        override val enabled: Boolean get() = if (up) view.up != null else view.down != null

        override fun onDown() {
            if (send.canSend) haptics.keyDown() else haptics.reject()
            step(up)
        }

        override fun onStep() {
            if (step(up) && send.canSend) haptics.repeatTick()
        }

        override fun onUp(cancelled: Boolean) {
            if (send.canSend) haptics.keyUp()
        }

        override fun onDisabledPress() = haptics.reject()
    }

    /** The power key (a toggle that transmits on DOWN, like every IR key). */
    inner class PowerAction : KeyAction {
        private var downSent = false

        override fun onDown() {
            downSent = send.canSend
            if (downSent) haptics.keyDown()
            power()
        }

        override fun onUp(cancelled: Boolean) {
            if (downSent) haptics.keyUp()
        }
    }

    val plus = TempAction(true)
    val minus = TempAction(false)
    val powerAction = PowerAction()

    companion object {
        const val UI_KEY = "ac"
        private const val TAG = "InfraAc"

        private val handler by lazy { Handler(Looper.getMainLooper()) }

        val mainScheduler = AcScheduler { delay, task ->
            val r = Runnable { task() }
            handler.postDelayed(r, delay)
            ({ handler.removeCallbacks(r) })
        }
    }
}
