package app.infra.ir

import app.infra.core.IrCommand
import app.infra.core.IrEncoder
import app.infra.core.IrSender
import app.infra.core.IrTransmission
import app.infra.core.IrTransmitter
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The press / hold engine ([IrSender]) the UI talks to.
 *
 * Threading: one daemon worker thread does all encoding and transmitting; [press], [release], [tap]
 * only update state under a lock and wake the worker, so they return immediately and are safe on the
 * main thread. Encoding, protocol parsing and the emitter queries (`hasEmitter`, `carrierRanges`,
 * read once and cached) run on the worker **outside** that lock. Transmissions never overlap.
 *
 * Policy:
 * - Requests (taps and presses) are served in order. At most [SenderConfig.maxPending] requests wait
 *   behind the one in flight; when a new request arrives and the queue is full, the **oldest pending**
 *   request is dropped (a burst of taps cannot build a long backlog, and the latest input wins).
 * - `press`: sends `first`, then repeats while the key is held. Repeat frames are grouped into short
 *   calls (about [SenderConfig.holdCallTargetUs], at most [SenderConfig.holdCallMaxUs]) paced by the
 *   clock at `t0 + n * period`, so the cadence is exact and a release stops within one call. Without
 *   a repeat part, `first` (a full frame every receiver acts on) is resent only after
 *   [SenderConfig.firstResendDelayUs] from the start of the first send, so an ordinary tap never sends
 *   twice, then every max(its duration, [SenderConfig.resendIntervalUs]).
 *   Any new request (another press or a tap) ends the hold; so does [release]. A press released
 *   before it started still sends `first` once.
 * - Toggle bits (RC5, RC6...): the `press` value given to the encoder comes from a counter kept per
 *   target (canonical protocol + D + S) that advances only when a request is actually sent, so two
 *   consecutive presses to one device always differ, whatever was sent elsewhere or dropped in between.
 *   Repeats of a held key keep the press's value.
 * - Timing: each logical pattern is cut into calls by [CallPlanner] (at most
 *   [SenderConfig.maxCallUs] / [SenderConfig.maxCallEntries] per call, split at the longest OFF gaps,
 *   trailing gaps trimmed; a burst that cannot be split is sent as one call); every call starts at its deadline `patternStart + offset` measured by the
 *   engine's clock, so cut gaps and frame periods are kept even if `transmit()` returns before (or
 *   after) the signal ends. A different request starts no earlier than the end of the previous
 *   pattern plus [SenderConfig.interCommandGapUs].
 * - Carrier: outside every [IrTransmitter.carrierRanges] range it is moved to the nearest supported
 *   value within [SenderConfig.carrierTolerance], otherwise passed through unchanged (see
 *   [Carrier.resolve]); the engine never refuses a carrier, the HAL decides.
 * - Errors (encoding, carrier, no emitter, `transmit()` exceptions) go to [IrSender.Listener.onError];
 *   a failure stops that request (and its hold) but never the worker.
 */
class DefaultIrSender internal constructor(
    private val encoder: IrEncoder,
    private val transmitter: IrTransmitter,
    private val clock: IrClock,
    private val config: SenderConfig,
    startWorker: Boolean,
) : IrSender {

    constructor(
        encoder: IrEncoder,
        transmitter: IrTransmitter,
        clock: IrClock = IrClock.SYSTEM,
        config: SenderConfig = SenderConfig(),
    ) : this(encoder, transmitter, clock, config, true)

    @Volatile
    override var listener: IrSender.Listener? = null

    private val lock = ReentrantLock()
    private val wake = lock.newCondition()
    private val engine = SendEngine(config)
    @Volatile private var closed = false
    private var active = false // worker thread only
    @Volatile private var ranges: List<IntRange>? = null
    @Volatile private var emitter: Boolean? = null
    private val worker: Thread? = if (startWorker) Thread(::workerLoop, "InfraIrSender").apply {
        isDaemon = true
        priority = Thread.NORM_PRIORITY + 1
        start()
    } else null

    override fun press(command: IrCommand) = submit { engine.press(command) }

    override fun release() = submit { engine.release() }

    override fun tap(command: IrCommand) = submit { engine.tap(command) }

    override fun close() {
        if (closed) return
        lock.withLock {
            closed = true
            engine.clear()
            wake.signalAll()
        }
        val w = worker
        if (w != null && w !== Thread.currentThread()) {
            w.interrupt()
            w.join(500)
        }
    }

    private inline fun submit(crossinline change: () -> Unit) {
        if (closed) return
        lock.withLock {
            change()
            wake.signalAll()
        }
    }

    // ------------------------------------------------------------------ worker

    private fun workerLoop() {
        // Prime the emitter queries (Binder calls on a phone) before the first key press needs them.
        try {
            emitterInfo()
        } catch (_: Throwable) {
        }
        while (!closed) {
            try {
                step(threaded = true)
            } catch (_: InterruptedException) {
                // close() interrupts; the loop condition decides.
            } catch (t: Throwable) {
                // Never let anything kill the worker.
            }
        }
    }

    /**
     * Emitter presence and carrier ranges, queried once (on the worker, never under the lock). A query
     * that throws is not cached: the request fails with that error and the next one asks again.
     */
    private fun emitterInfo(): Pair<Boolean, List<IntRange>> {
        val e = emitter ?: transmitter.hasEmitter.also { emitter = it }
        val r = ranges ?: transmitter.carrierRanges.also { ranges = it }
        return e to r
    }

    /** One worker iteration. Returns false when the engine is idle (manual mode only). */
    private fun step(threaded: Boolean, manualLimitNs: Long = 0, advance: (Long) -> Unit = {}): Boolean {
        var action: SendEngine.Action
        lock.lock()
        try {
            action = engine.next(clock.nanoTime())
            if (threaded) {
                when (action) {
                    is SendEngine.Action.Wait -> {
                        val left = action.untilNs - clock.nanoTime()
                        if (left > 0 && !closed) wake.awaitNanos(left)
                        return true
                    }
                    SendEngine.Action.Idle -> if (!active && !closed) {
                        wake.await()
                        return true
                    }
                    else -> {}
                }
            }
        } finally {
            lock.unlock()
        }
        if (action is SendEngine.Action.Start) {
            // Encode, parse and query the emitter without holding the lock the UI thread needs.
            val r = action.request
            val error = try {
                val (hasEmitter, carrierRanges) = emitterInfo()
                engine.prepare(r, encoder, hasEmitter, carrierRanges)
                null
            } catch (t: Throwable) {
                t
            }
            action = lock.withLock { if (error == null) engine.commit(r, clock.nanoTime()) else engine.abandon(r, error) }
        }
        when (action) {
            SendEngine.Action.Idle -> {
                setActive(false)
                return false
            }
            is SendEngine.Action.Wait -> { // manual mode only
                if (action.untilNs > manualLimitNs) {
                    advance(manualLimitNs)
                    return false
                }
                advance(action.untilNs)
            }
            is SendEngine.Action.Fail -> report(action.command, action.error)
            is SendEngine.Action.Send -> {
                setActive(true)
                execute(action, threaded, advance)
            }
            is SendEngine.Action.Start -> {} // handled above
        }
        return true
    }

    private fun execute(send: SendEngine.Action.Send, threaded: Boolean, advance: (Long) -> Unit) {
        for (call in send.calls) {
            if (closed) return
            waitUntil(send.startNs + call.offsetUs * 1000, threaded, advance)
            try {
                transmitter.transmit(send.carrierHz, call.pattern)
            } catch (t: Throwable) {
                // Never retried: the call may have been (partly) emitted before the failure.
                if (t is InterruptedException) Thread.currentThread().interrupt()
                fail(send, t)
                return
            }
        }
    }

    private fun waitUntil(deadlineNs: Long, threaded: Boolean, advance: (Long) -> Unit) {
        if (threaded) sleepUntil(deadlineNs) else if (deadlineNs > clock.nanoTime()) advance(deadlineNs)
    }

    private fun fail(send: SendEngine.Action.Send, t: Throwable) {
        lock.withLock { engine.failed(send.request) }
        report(send.request.command, t)
    }

    private fun sleepUntil(deadlineNs: Long) {
        while (!closed) {
            val left = deadlineNs - clock.nanoTime()
            if (left <= 0) return
            if (left > 2_000_000) {
                Thread.sleep((left - 1_000_000) / 1_000_000)
            } else {
                java.util.concurrent.locks.LockSupport.parkNanos(left)
            }
        }
    }

    private fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        try {
            listener?.onActiveChanged(value)
        } catch (_: Throwable) {
        }
    }

    private fun report(command: IrCommand, error: Throwable) {
        try {
            listener?.onError(command, error)
        } catch (_: Throwable) {
        }
    }

    /**
     * Test hook: runs the engine on the calling thread with a fake clock until it is idle or the next
     * wait would end after [untilNs]. [advance] moves the fake clock forward to a given time; the
     * fake transmitter is expected to advance it while "transmitting".
     */
    internal fun pump(untilNs: Long, advance: (Long) -> Unit) {
        check(worker == null) { "pump() is for senders created without a worker" }
        while (!closed && step(threaded = false, manualLimitNs = untilNs, advance = advance)) {
            // keep going
        }
    }
}

/**
 * The engine's state machine, free of threads and real time: [next] says what to do at a given
 * instant. Guarded by [DefaultIrSender]'s lock, except [prepare], which only touches the request
 * being started and runs outside the lock.
 */
internal class SendEngine(private val config: SenderConfig) {

    class Request(val command: IrCommand, val hold: Boolean) {
        var released = !hold
        /** Toggle index given to the encoder; chosen when the request starts. */
        var press = 0
        var toggleKey = ""
        var tx: IrTransmission? = null
        var carrierHz = 0
        var firstCalls: List<Call> = emptyList()
        var repeatCalls: List<Call>? = null
        var repeatPeriodNs = 0L
    }

    sealed interface Action {
        object Idle : Action
        class Wait(val untilNs: Long) : Action
        /** The worker must [prepare] this request (outside the lock), then [commit] or [abandon] it. */
        class Start(val request: Request) : Action
        class Fail(val command: IrCommand, val error: Throwable) : Action
        class Send(val request: Request, val carrierHz: Int, val calls: List<Call>, val startNs: Long) : Action
    }

    private val pending = ArrayDeque<Request>()
    private var current: Request? = null
    private var starting: Request? = null
    private var lastPress: Request? = null
    private var nextRepeatNs = 0L
    private var busyUntilNs = Long.MIN_VALUE

    /** Toggle counters per target, advanced when a request is actually sent. */
    private val toggles = object : LinkedHashMap<String, Int>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 256
    }

    fun press(command: IrCommand) {
        lastPress?.released = true
        val r = Request(command, hold = true)
        enqueue(r)
        lastPress = r
    }

    fun release() {
        lastPress?.released = true
        lastPress = null
    }

    fun tap(command: IrCommand) {
        lastPress?.released = true
        lastPress = null
        enqueue(Request(command, hold = false))
    }

    fun clear() {
        pending.clear()
        current = null
        starting = null
        lastPress = null
    }

    /** A transmit call of [r] failed: stop repeating it. */
    fun failed(r: Request) {
        r.released = true
    }

    private fun enqueue(r: Request) {
        while (pending.size >= config.maxPending) pending.removeFirst()
        pending.addLast(r)
    }

    fun next(now: Long): Action {
        current?.let { cur ->
            if (cur.hold && !cur.released && pending.isEmpty()) {
                if (now < nextRepeatNs) return Action.Wait(nextRepeatNs)
                // Pace at t0 + n * period; resynchronise if we fell more than a period behind.
                val start = if (now - nextRepeatNs > cur.repeatPeriodNs) now else nextRepeatNs
                nextRepeatNs = start + cur.repeatPeriodNs
                busyUntilNs = nextRepeatNs
                return Action.Send(cur, cur.carrierHz, cur.repeatCalls!!, start)
            }
            current = null
        }
        if (starting != null) return Action.Idle // cannot happen with a single worker
        val head = pending.firstOrNull() ?: return Action.Idle
        val earliest = if (busyUntilNs == Long.MIN_VALUE) now else busyUntilNs + config.interCommandGapUs * 1000L
        if (now < earliest) return Action.Wait(earliest)
        pending.removeFirst()
        head.toggleKey = toggleKey(head.command)
        head.press = toggles[head.toggleKey] ?: 0
        starting = head
        return Action.Start(head)
    }

    /** Encodes [r] and plans its calls. Pure with respect to the engine: safe outside the lock. */
    fun prepare(r: Request, encoder: IrEncoder, hasEmitter: Boolean, carrierRanges: List<IntRange>) {
        if (!hasEmitter) throw UnsupportedOperationException("this phone has no IR emitter")
        val tx = encoder.encode(r.command, r.press)
        r.tx = tx
        r.carrierHz = Carrier.resolve(tx.carrierHz, carrierRanges, config.carrierTolerance)
        r.firstCalls = CallPlanner.plan(tx.first, config)
        if (r.hold) {
            val base = tx.repeat ?: tx.first
            val baseUs = base.sumOf { it.toLong() }
            if (tx.repeat != null) {
                var k = maxOf(1L, config.holdCallTargetUs / baseUs).toInt()
                while (k > 1 && k * baseUs > config.holdCallMaxUs) k--
                val chunk = IntArray(base.size * k)
                for (i in 0 until k) base.copyInto(chunk, i * base.size)
                r.repeatCalls = CallPlanner.plan(chunk, config)
                r.repeatPeriodNs = k * baseUs * 1000
            } else {
                r.repeatCalls = r.firstCalls
                r.repeatPeriodNs = maxOf(baseUs, config.resendIntervalUs.toLong()) * 1000
            }
        }
    }

    /** [r] was prepared: it becomes the request in flight. */
    fun commit(r: Request, now: Long): Action {
        if (starting !== r) return Action.Idle // cleared by close() meanwhile
        starting = null
        toggles[r.toggleKey] = r.press + 1
        val tx = r.tx!!
        val firstUs = tx.first.sumOf { it.toLong() }
        current = r
        busyUntilNs = now + firstUs * 1000
        nextRepeatNs = if (tx.repeat != null) busyUntilNs
        else now + maxOf(firstUs, config.firstResendDelayUs.toLong()) * 1000
        return Action.Send(r, r.carrierHz, r.firstCalls, now)
    }

    /** Preparing [r] failed: report it; the toggle counter does not advance. */
    fun abandon(r: Request, error: Throwable): Action {
        if (starting === r) starting = null
        r.released = true
        return Action.Fail(r.command, error)
    }

    private fun toggleKey(c: IrCommand): String = when (c) {
        is ProtocolCommand -> "${Protocols.canonicalName(c.protocol) ?: c.protocol}|${c.params["D"]}|${c.params["S"]}"
        is RawCommand -> "raw"
    }
}
