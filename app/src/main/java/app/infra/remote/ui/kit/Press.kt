package app.infra.remote.ui.kit

import app.infra.remote.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.input.pointer.PointerInputChange
import app.infra.remote.ir.HoldGuard
import app.infra.remote.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How a key behaves while it is held (DESIGN.md 3.7). */
enum class Hold {
    /** Sends once per press (Power, Mute, Input, digits, app keys…). */
    None,

    /** Keeps sending while held, with a tick haptic per step (VOL, CH, arrows, ± rockers, AC temp). */
    Repeat,

    /** Keeps sending while held, without ticks (OK, so long-press OK works). */
    Continuous,
}

/**
 * What a key does. Kit components call these from the pointer (DOWN, not click release), from
 * TalkBack (onClick = down + up) and from the "Hold" accessibility action.
 *
 * For IR keys use the factory `LocalKeyActions.current` (`ui/kit/KeyActions.kt`), which does the
 * emitter check, the haptic and the send in the right order. Implement this interface directly only
 * for non-IR behaviour (for example the AC temperature rocker, which changes state per [onStep]).
 */
@Stable
interface KeyAction {
    val hold: Hold get() = Hold.None

    /** Disabled keys draw dimmed, show no press response and call [onDisabledPress] instead. */
    val enabled: Boolean get() = true

    /** Finger down (or accessibility click). Fire the haptic first, then send. */
    fun onDown()

    /** [Hold.Repeat] only: called 400ms after down, then every 110ms while held. */
    fun onStep() {}

    /** Finger up, moved off the key, or the gesture was cancelled. */
    fun onUp(cancelled: Boolean) {}

    /** A press on a disabled key (AC limits use this for the REJECT haptic). */
    fun onDisabledPress() {}
}

/** Pressed flag shared between a key's pointer handling and its visuals. */
@Stable
class PressState {
    internal val state: MutableState<Boolean> = mutableStateOf(false)
    val pressed: Boolean get() = state.value
}

@Composable
fun rememberPressState(): PressState = remember { PressState() }

/**
 * True inside a scrolling remote body (QA M2). Keys there send on release and a gesture that turns
 * into a scroll never sends ([ScrollSafePress]); repeating keys still repeat once held still for
 * [Motion.repeatDelay]. Provide it around any scrollable container of IR keys.
 */
val LocalScrollSafeKeys = compositionLocalOf { false }

/**
 * The decision for a key gesture inside a scrolling container (pure, unit-tested): nothing is sent
 * while the gesture could still become a scroll.
 * - A move past [slop] first → [Step.CANCEL]: the scroll takes it, nothing is sent, ever.
 * - Release first → one [Step.TAP] (down + up), like a click, unless the release lands past [slop]
 *   from the down: with sparse sampling a drag can arrive as DOWN then a far UP with no MOVE between
 *   (QA regression N1), and that is a scroll, not a tap.
 * - Held still for [holdAfterMs] on a [repeats] key → [Step.START_HOLD]; from then on it is a normal
 *   hold (moves are consumed, the parent cannot scroll).
 * Pressed visuals show after [pressedAfterMs] so a quick fling doesn't flash keys.
 */
internal class ScrollSafePress(
    private val repeats: Boolean,
    private val slop: Float,
    private val holdAfterMs: Long = Motion.repeatDelay,
    private val pressedAfterMs: Long = 64L,
) {
    enum class Step { WAIT, SHOW_PRESSED, START_HOLD, TAP, CANCEL }

    private var pressedShown = false
    private var decided = false

    /** Time from the down to the next [elapsed] decision, or null when only pointer events matter. */
    fun nextDeadline(): Long? = when {
        decided -> null
        !pressedShown -> pressedAfterMs
        repeats -> holdAfterMs
        else -> null
    }

    fun elapsed(ms: Long): Step {
        if (decided) return Step.WAIT
        if (repeats && ms >= holdAfterMs) { decided = true; return Step.START_HOLD }
        if (!pressedShown && ms >= pressedAfterMs) { pressedShown = true; return Step.SHOW_PRESSED }
        return Step.WAIT
    }

    /** Total movement since the down. */
    fun moved(dx: Float, dy: Float): Step {
        if (decided) return Step.WAIT
        if (dx * dx + dy * dy > slop * slop) { decided = true; return Step.CANCEL }
        return Step.WAIT
    }

    /** Release at ([dx], [dy]) from the down. */
    fun released(dx: Float = 0f, dy: Float = 0f): Step {
        if (decided) return Step.WAIT
        decided = true
        return if (dx * dx + dy * dy > slop * slop) Step.CANCEL else Step.TAP
    }

    /** The pointer went away without a release (cancelled, consumed by someone else). */
    fun lost(): Step {
        if (decided) return Step.WAIT
        decided = true
        return Step.CANCEL
    }
}

/**
 * Makes a key: sends on pointer DOWN, repeats per [KeyAction.hold], reports [PressState], exposes
 * Button semantics (TalkBack click = one tap; "Hold" custom action on repeating keys).
 *
 * @param clickMode use normal click semantics instead (fires on release, cancels when the parent
 *   scrolls). Use inside scrolling containers such as the More sheet.
 * @param description TalkBack content description (null if a child provides text).
 */
fun Modifier.keyPress(
    action: KeyAction,
    state: PressState,
    description: String?,
    role: Role = Role.Button,
    clickMode: Boolean = false,
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val holdLabel = stringResource(R.string.cd_hold)
    val semantics = Modifier.semantics(mergeDescendants = true) {
        this.role = role
        if (description != null) contentDescription = description
        if (!action.enabled) disabled()
        onClick {
            if (action.enabled) {
                action.onDown(); action.onUp(false)
            } else {
                action.onDisabledPress()
            }
            true
        }
        if (action.hold != Hold.None && action.enabled) {
            customActions = listOf(
                CustomAccessibilityAction(holdLabel) {
                    scope.launch {
                        action.onDown()
                        // Release unconditionally: if the key leaves composition mid-hold this scope is
                        // cancelled, and without finally the hold would keep sending (review m3).
                        try {
                            val end = System.currentTimeMillis() + 1000
                            if (action.hold == Hold.Repeat) {
                                delay(Motion.repeatDelay)
                                while (System.currentTimeMillis() < end) { action.onStep(); delay(Motion.repeatInterval) }
                            } else {
                                delay(1000)
                            }
                        } finally {
                            action.onUp(false)
                        }
                    }
                    true
                },
            )
        }
    }
    val scrollSafe = LocalScrollSafeKeys.current
    if (clickMode) {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        SideEffect { state.state.value = pressed && action.enabled }
        this.then(semantics).cancelFarRelease().clickable(interactionSource = source, indication = null, onClickLabel = null) {
            if (action.enabled) {
                action.onDown(); action.onUp(false)
            } else {
                action.onDisabledPress()
            }
        }
    } else {
        this.then(semantics).pointerInput(action, scrollSafe) {
            val slop = 16.dp.toPx()
            coroutineScope {
                val gestureScope = this
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val setPressed: (Boolean) -> Unit = { state.state.value = it }
                    val outside: (Offset) -> Boolean = { p -> isOutside(p, size, slop) }
                    if (scrollSafe) {
                        trackScrollSafeGesture(action, down, gestureScope, setPressed, outside)
                    } else if (!down.isConsumed) {
                        // A DOWN another node already consumed (the root input gate during a screen
                        // transition, a stopping fling) is never a key press (review 3, R3-K1/R3-A3).
                        down.consume()
                        trackKeyGesture(action, down.id, gestureScope, setPressed, outside)
                    }
                }
            }
        }
    }
}

/**
 * The shared key gesture after the first DOWN (used by [keyPress] and by the d-pad, whose wedges
 * share one pointer surface): disabled → [KeyAction.onDisabledPress]; else pressed visuals,
 * [KeyAction.onDown], repeat steps for [Hold.Repeat], and [KeyAction.onUp] when the pointer lifts,
 * leaves the key ([outside]) or the gesture is cancelled.
 */
internal suspend fun AwaitPointerEventScope.trackKeyGesture(
    action: KeyAction,
    pointer: PointerId,
    scope: CoroutineScope,
    setPressed: (Boolean) -> Unit,
    outside: (Offset) -> Boolean,
) {
    if (!action.enabled) {
        action.onDisabledPress()
        return
    }
    setPressed(true)
    action.onDown()
    var stepper: Job? = null
    var watcher: Job? = null
    var ended = false
    fun end(cancelled: Boolean) {
        if (ended) return
        ended = true
        stepper?.cancel()
        watcher?.cancel()
        setPressed(false)
        action.onUp(cancelled)
    }
    if (action.hold == Hold.Repeat) {
        stepper = scope.launch {
            delay(Motion.repeatDelay)
            while (true) { action.onStep(); delay(Motion.repeatInterval) }
        }
    }
    // The app lost the user mid-press (Recents, shade, power button): end as if the finger lifted
    // (QA m1). Polled, so screen-off is caught while onPause is still seconds away.
    val epoch = HoldGuard.epoch
    watcher = scope.launch {
        while (HoldGuard.holding(epoch)) delay(HOLD_POLL_MS)
        end(cancelled = true)
    }
    var cancelled = true
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointer } ?: break
            if (!change.pressed) {
                change.consume(); cancelled = false; break
            }
            if (outside(change.position)) break
            change.consume()
        }
    } finally {
        end(cancelled)
    }
}

/**
 * [trackKeyGesture] for keys inside a scrolling container (see [ScrollSafePress]): the DOWN is not
 * consumed and nothing is sent until the gesture is a tap (release) or a hold (still for 400ms on a
 * repeating key). A drag past the touch slop leaves the gesture to the scroll and sends nothing.
 *
 * A DOWN that arrives already consumed belongs to someone else: a scrollable that is still flinging
 * consumes it in the Initial pass to stop the fling (review 3, R3-K1). Such a touch is never a press,
 * however long it is held, and neither is any gesture whose events another node consumed. The
 * pressed visuals are cleared on every exit, including cancellation (R3-K2).
 *
 * @param now the clock of the pointer events' uptimes (injectable for tests).
 */
internal suspend fun AwaitPointerEventScope.trackScrollSafeGesture(
    action: KeyAction,
    down: PointerInputChange,
    scope: CoroutineScope,
    setPressed: (Boolean) -> Unit,
    outside: (Offset) -> Boolean,
    now: () -> Long = SystemClock::uptimeMillis,
) {
    if (down.isConsumed) return // stop-the-fling touch, or claimed by an overlay: never a key
    val press = ScrollSafePress(repeats = action.enabled && action.hold != Hold.None, slop = viewConfiguration.touchSlop)
    val start = down.uptimeMillis
    val epoch = HoldGuard.epoch
    var handedToHold = false
    fun handle(step: ScrollSafePress.Step): Boolean = when (step) {
        ScrollSafePress.Step.WAIT -> false
        ScrollSafePress.Step.SHOW_PRESSED -> { if (action.enabled) setPressed(true); false }
        ScrollSafePress.Step.CANCEL -> { setPressed(false); true }
        ScrollSafePress.Step.TAP -> {
            setPressed(false)
            if (action.enabled) { action.onDown(); action.onUp(false) } else action.onDisabledPress()
            true
        }
        ScrollSafePress.Step.START_HOLD -> true
    }
    try {
        while (true) {
            if (!HoldGuard.holding(epoch)) { handle(press.lost()); return }
            val deadline = press.nextDeadline()
            val event = if (deadline == null) {
                awaitPointerEvent()
            } else {
                val wait = deadline - (now() - start)
                if (wait <= 0) null else withTimeoutOrNull(wait) { awaitPointerEvent() }
            }
            if (!HoldGuard.holding(epoch)) { handle(press.lost()); return }
            if (event == null) {
                val step = press.elapsed(now() - start)
                if (step == ScrollSafePress.Step.START_HOLD) {
                    handedToHold = true
                    trackKeyGesture(action, down.id, scope, setPressed, outside)
                    return
                }
                handle(step)
                continue
            }
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) { handle(press.lost()); return }
            // Someone else took this gesture (a scroll, an overlay): never act on it, not even the release.
            if (change.isConsumed) { handle(press.lost()); return }
            val d = change.position - down.position
            if (!change.pressed) {
                if (handle(press.released(d.x, d.y))) change.consume()
                return
            }
            if (handle(press.moved(d.x, d.y))) return
            val step = press.elapsed(change.uptimeMillis - start)
            if (step == ScrollSafePress.Step.START_HOLD) {
                handedToHold = true
                trackKeyGesture(action, down.id, scope, setPressed, outside)
                return
            }
            handle(step)
        }
    } finally {
        // trackKeyGesture clears its own visuals; everything else ends unpressed (R3-K2).
        if (!handedToHold) setPressed(false)
    }
}

private const val HOLD_POLL_MS = 100L

/**
 * For keys that act on release (click mode): a release past the touch slop from its DOWN is not a
 * tap, even with no MOVE between them (QA regression N1). The UP is consumed in the Initial pass, so
 * `clickable` sees a consumed release and cancels.
 */
internal fun Modifier.cancelFarRelease(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                if (releasedFar(change.position - down.position, viewConfiguration.touchSlop)) change.consume()
                break
            }
        }
    }
}

internal fun releasedFar(d: Offset, slop: Float): Boolean = d.x * d.x + d.y * d.y > slop * slop

/**
 * App-wide (on the root): a pointer that lifts past the touch slop from where it went down, with no
 * MOVE event in between, is not a tap anywhere: its UP is consumed in the Initial pass, so clickables
 * (AC selectors, chips, rows) cancel and keys send nothing (QA regression N1). Real touch screens
 * always report MOVEs while a finger travels; only very sparse sampling or injected events jump. A
 * gesture with MOVEs is untouched, so scrolls and their flings behave as before.
 */
fun Modifier.ignoreJumpedReleases(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = false
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                if (jumpedRelease(moved, change.position - down.position, viewConfiguration.touchSlop)) change.consume()
                break
            }
            if (change.position != change.previousPosition) moved = true
        }
    }
}

internal fun jumpedRelease(moved: Boolean, d: Offset, slop: Float): Boolean = !moved && releasedFar(d, slop)

private fun isOutside(p: Offset, size: IntSize, slop: Float): Boolean =
    p.x < -slop || p.y < -slop || p.x > size.width + slop || p.y > size.height + slop

/**
 * Press visuals of DESIGN.md 3.5: tone snaps to [pressedColor] in 40ms; release fades back in 160ms.
 * Returns the animated colour; read it in a draw lambda (no recomposition per frame).
 */
@Composable
fun animatePressColor(pressed: Boolean, color: Color, pressedColor: Color): State<Color> =
    animateColorAsState(
        targetValue = if (pressed) pressedColor else color,
        animationSpec = if (pressed) tween(Motion.pressIn, easing = Motion.linearOutSlowIn)
        else tween(Motion.release, easing = Motion.fastOutSlowIn),
        label = "pressColor",
    )

/** Scale to [to] in 40ms on press; spring back (damping 0.7, stiffness 1000) on release. */
@Composable
fun animatePressScale(pressed: Boolean, to: Float = 0.94f): State<Float> =
    animateFloatAsState(
        targetValue = if (pressed) to else 1f,
        animationSpec = if (pressed) tween(Motion.pressIn, easing = Motion.linearOutSlowIn)
        else spring(dampingRatio = 0.7f, stiffness = 1000f),
        label = "pressScale",
    )
