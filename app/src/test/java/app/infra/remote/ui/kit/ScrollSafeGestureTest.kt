package app.infra.remote.ui.kit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.startCoroutine
import kotlin.coroutines.suspendCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Pointer-level tests of [trackScrollSafeGesture] (review 3, R3-K1 / R3-K2): real
 * [PointerInputChange] events through the real loop, with a scripted [AwaitPointerEventScope] and
 * a fake clock. Each script is what Compose delivers to a key inside a scrolling container.
 */
class ScrollSafeGestureTest {

    private class Recorder(override val hold: Hold = Hold.None) : KeyAction {
        val log = ArrayList<String>()
        override fun onDown() { log += "down" }
        override fun onStep() { log += "step" }
        override fun onUp(cancelled: Boolean) { log += if (cancelled) "up-cancelled" else "up" }
        override fun onDisabledPress() { log += "disabled" }
    }

    /** One scripted event: at [t] ms after the DOWN, pointer at [y], [pressed], [consumed] by someone else. */
    private data class Ev(val t: Long, val y: Float, val pressed: Boolean, val consumed: Boolean = false)

    private class Script(private val events: ArrayDeque<Ev>, private val hangAtEnd: Boolean) : AwaitPointerEventScope {
        var clock = 0L
        /** Set while waiting at the end of a [hangAtEnd] script; resume it with an exception to cancel. */
        var hung: Continuation<PointerEvent>? = null
        private var last = Ev(0, 0f, true)
        override val size = IntSize(160, 160)
        override val density = 2.625f
        override val fontScale = 1f
        override val viewConfiguration = object : ViewConfiguration {
            override val longPressTimeoutMillis = 400L
            override val doubleTapTimeoutMillis = 300L
            override val doubleTapMinTimeMillis = 40L
            override val touchSlop = 21f
        }
        override val currentEvent: PointerEvent get() = PointerEvent(emptyList())

        override suspend fun awaitPointerEvent(pass: PointerEventPass): PointerEvent {
            val e = events.removeFirstOrNull()
                ?: if (hangAtEnd) return suspendCoroutine { hung = it } else error("script ran out")
            clock = maxOf(clock, e.t)
            val change = PointerInputChange(
                id = PointerId(1), uptimeMillis = e.t, position = Offset(80f, 80f + e.y), pressed = e.pressed,
                previousUptimeMillis = last.t, previousPosition = Offset(80f, 80f + last.y), previousPressed = last.pressed,
                isInitiallyConsumed = e.consumed,
            )
            last = e
            return PointerEvent(listOf(change))
        }

        override suspend fun <T> withTimeoutOrNull(timeMillis: Long, block: suspend AwaitPointerEventScope.() -> T): T? {
            val next = events.firstOrNull()
            if (next != null && next.t <= clock + timeMillis) return block()
            if (next == null && hangAtEnd) { clock += timeMillis; return null }
            clock += timeMillis
            return null
        }

        override suspend fun <T> withTimeout(timeMillis: Long, block: suspend AwaitPointerEventScope.() -> T): T = block()
    }

    private fun down(consumed: Boolean) = PointerInputChange(
        id = PointerId(1), uptimeMillis = 0L, position = Offset(80f, 80f), pressed = true,
        previousUptimeMillis = 0L, previousPosition = Offset(80f, 80f), previousPressed = false,
        isInitiallyConsumed = consumed,
    )

    /** A dispatcher that never runs what is sent to it: the gesture's stepper/watcher stay parked. */
    private object Parked : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
    }

    /**
     * Starts [block] as a restricted coroutine on [s], as Compose's pointerInput does (empty context).
     * The script never truly suspends except at its end, so this runs synchronously.
     */
    private fun start(s: Script, block: suspend AwaitPointerEventScope.() -> Unit) {
        block.startCoroutine(s, Continuation(EmptyCoroutineContext) { r -> r.exceptionOrNull()?.takeIf { it !is CancellationException }?.let { throw it } })
    }

    /** Runs one gesture; returns the action log and whether the key was left drawn pressed. */
    private fun run(action: KeyAction, downConsumed: Boolean, vararg events: Ev): Boolean {
        var pressed = false
        val s = Script(ArrayDeque(events.toList()), hangAtEnd = false)
        val job = Job()
        val scope = CoroutineScope(job + Parked)
        start(s) { trackScrollSafeGesture(action, down(downConsumed), scope, { pressed = it }, { false }, now = { s.clock }) }
        job.cancel()
        return pressed
    }

    @Test
    fun aTouchThatStopsAFlingSendsNothing() {
        // The scrollable consumed the DOWN in the Initial pass (it was flinging); the UP is not consumed.
        val a = Recorder()
        val pressed = run(a, downConsumed = true, Ev(90, 0f, pressed = false))
        assertEquals(emptyList<String>(), a.log)
        assertFalse(pressed)
    }

    @Test
    fun holdingStillAfterStoppingAFlingNeverStartsAHold() {
        val a = Recorder(Hold.Repeat)
        val pressed = run(a, downConsumed = true, Ev(900, 0f, pressed = false))
        assertEquals(emptyList<String>(), a.log)
        assertFalse(pressed)
    }

    @Test
    fun aDisabledKeyStoppingAFlingGivesNoRejectEither() {
        val disabled = object : KeyAction {
            val log = ArrayList<String>()
            override val enabled = false
            override fun onDown() { log += "down" }
            override fun onDisabledPress() { log += "disabled" }
        }
        run(disabled, downConsumed = true, Ev(80, 0f, pressed = false))
        assertEquals(emptyList<String>(), disabled.log)
        // Not consumed: the same release is a press on a disabled key (the REJECT haptic), as before.
        run(disabled, downConsumed = false, Ev(80, 0f, pressed = false))
        assertEquals(listOf("disabled"), disabled.log)
    }

    @Test
    fun aConsumedReleaseSendsNothing() {
        val a = Recorder()
        val pressed = run(a, downConsumed = false, Ev(80, 0f, pressed = false, consumed = true))
        assertEquals(emptyList<String>(), a.log)
        assertFalse(pressed)
    }

    @Test
    fun aPlainTapSendsOnce() {
        val a = Recorder()
        val pressed = run(a, downConsumed = false, Ev(30, 2f, pressed = true), Ev(110, 2f, pressed = false))
        assertEquals(listOf("down", "up"), a.log)
        assertFalse(pressed)
    }

    /** QA regression N1: `input motionevent DOWN x y` then `UP x y-300`, no MOVE between. */
    @Test
    fun aReleaseFarFromTheDownWithNoMoveSendsNothing() {
        val a = Recorder()
        val pressed = run(a, downConsumed = false, Ev(120, -300f, pressed = false))
        assertEquals(emptyList<String>(), a.log)
        assertFalse(pressed)
        val b = Recorder(Hold.Repeat)
        run(b, downConsumed = false, Ev(60, 1f, pressed = true), Ev(150, 40f, pressed = false))
        assertEquals(emptyList<String>(), b.log)
    }

    @Test
    fun aReleaseWithinTheSlopIsStillATap() {
        val a = Recorder()
        run(a, downConsumed = false, Ev(100, 15f, pressed = false))
        assertEquals(listOf("down", "up"), a.log)
    }

    @Test
    fun clickModeReleaseRule() {
        assertFalse(releasedFar(Offset(0f, 15f), 21f))
        assertEquals(true, releasedFar(Offset(0f, -300f), 21f))
    }

    /** The root guard: only a far UP with no MOVE before it is dropped; real drags keep their release. */
    @Test
    fun rootGuardDropsOnlyJumpedReleases() {
        assertEquals(true, jumpedRelease(moved = false, d = Offset(0f, -300f), slop = 21f))
        assertFalse(jumpedRelease(moved = true, d = Offset(0f, -300f), slop = 21f))
        assertFalse(jumpedRelease(moved = false, d = Offset(3f, 4f), slop = 21f))
    }

    @Test
    fun aDragThatBecomesAScrollSendsNothing() {
        val a = Recorder(Hold.Repeat)
        val pressed = run(
            a, downConsumed = false,
            Ev(20, -6f, pressed = true), Ev(50, -30f, pressed = true), Ev(80, -60f, pressed = true, consumed = true),
            Ev(700, -300f, pressed = false),
        )
        assertEquals(emptyList<String>(), a.log)
        assertFalse(pressed)
    }

    @Test
    fun holdingStillStartsTheRepeatAndLiftingEndsIt() {
        val a = Recorder(Hold.Repeat)
        val pressed = run(a, downConsumed = false, Ev(450, 1f, pressed = true), Ev(460, 1f, pressed = false))
        assertEquals(listOf("down", "up"), a.log)
        assertFalse(pressed)
    }

    @Test
    fun cancellationWhileDecidingLeavesTheKeyUnpressed() {
        // R3-K2: pointerInput restarts (the action changed) after the pressed tone showed, before a decision.
        var pressed = false
        val action = Recorder()
        val s = Script(ArrayDeque(listOf(Ev(100, 1f, pressed = true))), hangAtEnd = true)
        start(s) { trackScrollSafeGesture(action, down(false), CoroutineScope(Job() + Parked), { pressed = it }, { false }, now = { s.clock }) }
        assertEquals(true, pressed) // the pressed tone showed after 64 ms; now waiting for a decision
        s.hung!!.resumeWithException(CancellationException("pointerInput restarted")) // what Compose does
        assertEquals(emptyList<String>(), action.log)
        assertFalse(pressed)
    }
}
