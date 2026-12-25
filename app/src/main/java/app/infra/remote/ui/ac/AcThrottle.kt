package app.infra.remote.ui.ac

import app.infra.core.IrCommand
import app.infra.core.RawCommand

/** Schedules [task] after [delayMs]; the returned handle cancels it. Injectable for tests. */
fun interface AcScheduler {
    fun schedule(delayMs: Long, task: () -> Unit): () -> Unit
}

/**
 * AC transmission coalescing (DESIGN.md 3.7): leading + trailing throttle.
 *
 * - [change]: the first change after a quiet period is sent at once (leading edge). Changes that
 *   arrive while the window is closed only replace the pending frame; it is sent when the window
 *   opens (trailing edge), so the final state is always sent and at most one frame goes out per
 *   window. The window after a send is `max(350 ms, that frame's duration)`: long AC frames (up to
 *   ~550 ms) never queue up behind each other in the sender.
 * - A trailing frame identical to the last one sent is dropped (a tap that went 24 → 25 → 24 inside
 *   the window sends 25 then 24; a single tap never sends twice).
 * - [immediate] (power) sends now and drops any pending frame, so a stale "on" state can never
 *   follow an "off".
 * - [flush] sends the pending frame now (remote switched or screen left inside the window).
 */
class AcThrottle(
    private val clock: () -> Long,
    private val scheduler: AcScheduler,
    private val send: (IrCommand) -> Unit,
    private val windowMs: Long = WINDOW_MS,
) {
    /** Called after every transmit with the frame and the clock (for [AcSends]' record of what was sent). */
    internal var onTransmit: ((IrCommand, Long) -> Unit)? = null

    internal fun now(): Long = clock()

    private var nextAllowed = Long.MIN_VALUE
    private var lastSent: IrCommand? = null
    private var pending: IrCommand? = null
    private var cancelTimer: (() -> Unit)? = null

    /** True while a trailing frame waits. */
    val hasPending: Boolean get() = pending != null

    fun change(command: IrCommand) {
        val now = clock()
        if (cancelTimer == null && now >= nextAllowed) {
            pending = null
            if (command != lastSent) transmit(command, now)
            return
        }
        pending = command
        if (cancelTimer == null) arm(nextAllowed - now)
    }

    fun immediate(command: IrCommand) {
        cancel()
        transmit(command, clock())
    }

    fun flush() {
        cancelTimer?.invoke()
        cancelTimer = null
        val p = pending ?: return
        pending = null
        if (p != lastSent) transmit(p, clock())
    }

    /** Drops the pending frame without sending it. */
    fun cancel() {
        cancelTimer?.invoke()
        cancelTimer = null
        pending = null
    }

    /** After a failed send: drops the pending frame and forgets the last frame, so the same frame can go out again. */
    fun reset() {
        cancel()
        lastSent = null
    }

    private fun arm(delay: Long) {
        cancelTimer = scheduler.schedule(delay.coerceAtLeast(0L)) { fire() }
    }

    private fun fire() {
        cancelTimer = null
        val p = pending ?: return
        pending = null
        if (p != lastSent) transmit(p, clock())
    }

    private fun transmit(command: IrCommand, now: Long) {
        send(command)
        lastSent = command
        nextAllowed = now + maxOf(windowMs, durationMs(command))
        onTransmit?.invoke(command, now)
    }

    /** How long after its hand-over a frame's failure would have been reported. */
    internal fun settleMs(command: IrCommand): Long = maxOf(windowMs, durationMs(command)) + SETTLE_MARGIN_MS

    companion object {
        const val WINDOW_MS = 350L

        /** Beyond a frame's window: the sender's thread hop and the posted failure (QA p15). */
        const val SETTLE_MARGIN_MS = 250L

        /** Total duration of a raw pattern in ms (0 for protocol commands, which are short). */
        fun durationMs(command: IrCommand): Long =
            if (command is RawCommand) (command.first.sumOf { it.toLong() } + 999) / 1000 else 0L
    }
}

/**
 * Which frame each AC change sends (pure; [AcSession] wires it to the SendController):
 * - a power-key press always sends now, with the remote's power command ([AcModel.powerCommand]:
 *   some remotes send a separate, often toggling, power frame), never de-duplicated (a toggle frame
 *   is identical every time by design) and dropping any pending frame;
 * - every other change sends the state frame ([AcModel.command]), coalesced, and only while on.
 *
 * Remotes that send the swing as a frame of its own ([AcModel.separateSwing], LG) need more than the state frame:
 * - a change sends what the unit is missing ([unit]: the last snapshot transmitted): the swing frame when only the
 *   swing differs, the state frame when only the state does, both as one command ([AcModel.join]) when a swing and
 *   another change were coalesced, and nothing (the pending frame is dropped) when the screen is back at what the
 *   unit has;
 * - switching on sends the state frame and then the swing frame, unless the swing is the resting one and was not
 *   changed since the unit last got one (a unit may forget its swing while off; a swing chosen while off was only
 *   a preview).
 *
 * It also keeps [AcSentLog], what the unit is known to have received, for a failed send ([failed], QA p15)
 * and for the app being covered ([hidden], QA m1). The throttle only ever transmits the newest frame it was
 * handed, so that frame's snapshot is the one a transmit carries.
 */
class AcSends(private val model: AcModel, private val throttle: AcThrottle) {
    private val log = AcSentLog()

    /** Snapshot of the newest frame handed to the throttle. */
    private var handed: AcSnapshot? = null

    /**
     * What the unit has as far as this session knows: the snapshot of the last frame transmitted, else the one shown
     * before the first change here (the saved state, last sent in an earlier session).
     */
    private var unit: AcSnapshot? = null

    init {
        throttle.onTransmit = { cmd, now ->
            handed?.let {
                unit = it
                log.transmitted(it, now, now + throttle.settleMs(cmd))
            }
        }
    }

    /** [before]: the snapshot shown before the press (the fallback while nothing was ever sent). */
    fun power(after: AcSnapshot, before: AcSnapshot? = null) {
        if (unit == null) unit = before
        var cmd = model.powerCommand(after) ?: return
        if (after.power) {
            val swing = after.state.swing
            if (swing != model.restingSwing || swing != unit?.state?.swing) model.swingCommand(after)?.let { cmd = AcModel.join(cmd, it) }
        }
        before?.let { log.beforeSending(it) }
        handed = after
        throttle.immediate(cmd)
    }

    /** Returns false when the unit is off (nothing is sent; the change is a preview). */
    fun change(after: AcSnapshot, before: AcSnapshot? = null): Boolean {
        if (unit == null) unit = before
        if (!after.power) return false
        val state = model.command(after) ?: return true
        val cmd = if (model.separateSwing) missing(after, state) else state
        if (cmd == null) {
            // Back at what the unit has (a swing or step taken back inside the window): nothing is owed.
            throttle.cancel()
            handed = unit
            return true
        }
        before?.let { log.beforeSending(it) }
        handed = after
        throttle.change(cmd)
        return true
    }

    /** What takes the unit from [unit] to [after] on a separate-swing remote ([state] = its state frame); null = nothing. */
    private fun missing(after: AcSnapshot, state: IrCommand): IrCommand? {
        val base = unit ?: return state
        val stateDiffers = !base.power || state != model.command(base)
        val swing = if (after.state.swing != base.state.swing) model.swingCommand(after) else null
        return when {
            swing == null -> state.takeIf { stateDiffers }
            stateDiffers -> AcModel.join(state, swing)
            else -> swing
        }
    }

    /**
     * The emitter rejected a frame. Drops any pending frame (and forgets the last one, so the same frame can be
     * sent again) and returns where the screen goes back to: the last snapshot the unit received, else the one
     * shown before the first change sent here; null when there is nothing to go back to.
     */
    fun failed(): AcSnapshot? {
        throttle.reset()
        val target = log.failed(throttle.now())
        handed = target
        unit = target
        return target
    }

    /**
     * The app lost the user (QA m1): a frame still waiting is dropped, never sent behind the cover. Returns the
     * snapshot of the last frame handed over (what the unit has, so what the screen shows), or null when nothing was
     * waiting.
     */
    fun hidden(): AcSnapshot? {
        if (!throttle.hasPending) return null
        throttle.cancel()
        val shown = log.latest
        handed = shown
        return shown
    }

    fun flush() = throttle.flush()
}

/**
 * What the unit is known to have received (QA p15), pure. The sender reports failures, never successes: a frame
 * counts as received once its settle time has passed (its window plus a margin, by which a failure would have been
 * reported). A failure drops every frame not yet settled, the newest always, since a failure cannot be attributed
 * more precisely; frames still unsettled are unknown, not received.
 */
class AcSentLog {
    private var received: AcSnapshot? = null
    private val inFlight = ArrayDeque<Pair<AcSnapshot, Long>>()
    private var fallback: AcSnapshot? = null

    /** The snapshot of the newest frame handed over (what the unit is getting), else the last received, else the fallback. */
    val latest: AcSnapshot? get() = inFlight.lastOrNull()?.first ?: received ?: fallback

    /** Before a change that transmits; the first one while nothing was ever sent is the fallback. */
    fun beforeSending(shown: AcSnapshot) {
        if (received == null && inFlight.isEmpty() && fallback == null) fallback = shown
    }

    fun transmitted(s: AcSnapshot, now: Long, settledAt: Long) {
        settle(now, keepNewest = false)
        inFlight.addLast(s to settledAt)
    }

    fun failed(now: Long): AcSnapshot? {
        settle(now, keepNewest = true)
        inFlight.clear()
        val target = received ?: fallback
        fallback = null
        return target
    }

    private fun settle(now: Long, keepNewest: Boolean) {
        while (inFlight.size > (if (keepNewest) 1 else 0) && inFlight.first().second <= now) received = inFlight.removeFirst().first
    }
}
