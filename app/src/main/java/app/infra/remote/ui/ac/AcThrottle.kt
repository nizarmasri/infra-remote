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
    }

    companion object {
        const val WINDOW_MS = 350L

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
 */
class AcSends(private val model: AcModel, private val throttle: AcThrottle) {

    fun power(after: AcSnapshot) {
        model.powerCommand(after)?.let { throttle.immediate(it) }
    }

    /** Returns false when the unit is off (nothing is sent; the change is a preview). */
    fun change(after: AcSnapshot): Boolean {
        if (!after.power) return false
        model.command(after)?.let { throttle.change(it) }
        return true
    }

    fun flush() = throttle.flush()
}
