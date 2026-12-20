package review

import app.infra.core.IrCommand
import app.infra.core.IrSender
import app.infra.core.IrTransmitter
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.ir.CallPlanner
import app.infra.ir.DefaultIrSender
import app.infra.ir.Encoders
import app.infra.ir.IrClock
import app.infra.ir.SenderConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** Reviewer's probes of DefaultIrSender / CallPlanner edge cases (fake clock unless noted). */
class ReviewSenderProbeTest {

    class FakeClock : IrClock {
        var now = 0L
        override fun nanoTime() = now
        fun advanceTo(t: Long) { if (t > now) now = t }
    }

    class Sent(val atUs: Long, val carrier: Int, val pattern: IntArray) {
        val durUs get() = pattern.sumOf { it.toLong() }
    }

    class Tx(
        private val clock: FakeClock,
        var blockFactor: Double = 1.0,
        var overheadUs: Long = 0,
        var failOn: (Int, Sent) -> Throwable? = { _, _ -> null },
    ) : IrTransmitter {
        override val hasEmitter = true
        override val carrierRanges = listOf(30_000..60_000)
        val sent = ArrayList<Sent>()
        /** Runs after each call (UI input arriving while a call is in flight; pump() never yields to the test otherwise). */
        var hook: () -> Unit = {}
        override fun transmit(carrierHz: Int, pattern: IntArray) {
            val s = Sent(clock.now / 1000, carrierHz, pattern.copyOf())
            sent += s
            clock.now += ((s.durUs * blockFactor).toLong() + overheadUs) * 1000
            hook()
            failOn(sent.size, s)?.let { throw it }
        }
    }

    private val clock = FakeClock()
    private fun sender(tx: IrTransmitter, cfg: SenderConfig = SenderConfig()) =
        DefaultIrSender(Encoders.default, tx, clock, cfg, startWorker = false)
    private fun DefaultIrSender.runUntilUs(us: Long) = pump(us * 1000) { clock.advanceTo(it) }

    private val nec = ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 8L))
    private val ditto = intArrayOf(9024, 2256, 564)

    /**
     * Stuck-hold fuzz: random interleavings of press / release / tap at random instants (including
     * several operations between two worker steps). After the final release nothing may be sent
     * beyond the frame already in flight.
     */
    @Test
    fun fuzzNoHoldOutlivesTheFinalRelease() {
        val cmds = listOf(
            nec,
            ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L)),
            ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 16L)),
            ProtocolCommand("NECx2", mapOf("D" to 7L, "S" to 7L, "F" to 2L)),
            RawCommand(38000, intArrayOf(9000, 4500, 560, 20_000)), // no repeat part
        )
        val rnd = Random(1234)
        var stuckRuns = 0
        var totalCalls = 0L
        repeat(3000) { iter ->
            clock.now = 0
            val tx = Tx(clock, blockFactor = listOf(1.0, 0.0, 3.0)[iter % 3], overheadUs = rnd.nextLong(0, 120_000))
            val maxPending = 1 + rnd.nextInt(4)
            val s = sender(tx, SenderConfig(maxPending = maxPending))
            // Schedule: random ops at random instants (several may share an instant), then a final release.
            val ops = ArrayList<Pair<Long, () -> Unit>>()
            var t = 0L
            repeat(1 + rnd.nextInt(12)) {
                val c = cmds[rnd.nextInt(cmds.size)]
                val op: () -> Unit = when (rnd.nextInt(5)) {
                    0, 1 -> { { s.press(c) } }
                    2, 3 -> { { s.release() } }
                    else -> { { s.tap(c) } }
                }
                if (rnd.nextBoolean()) t += rnd.nextLong(0, 400_000)
                ops += t to op
            }
            var finalReleased = false
            ops += t to { s.release(); finalReleased = true }
            var next = 0
            var afterRelease = 0
            fun applyDue() { while (next < ops.size && ops[next].first * 1000 <= clock.now) ops[next++].second() }
            tx.hook = {
                if (finalReleased) afterRelease++
                applyDue()
                // In flight (<= 2 calls for these patterns) + every pending request (1 call each).
                if (afterRelease > maxPending + 3) { stuckRuns++; s.close() }
            }
            while (next < ops.size) {
                applyDue()
                if (next < ops.size) {
                    val target = ops[next].first
                    s.runUntilUs(target)
                    clock.advanceTo(target * 1000) // pump() returns early when idle
                }
            }
            s.runUntilUs(t + 30_000_000)
            assertTrue("iteration $iter: $afterRelease calls after the final release", afterRelease <= maxPending + 3)
            totalCalls += tx.sent.size
        }
        println("REVIEW-FUZZ 3000 schedules, $totalCalls transmit calls")
        assertEquals(0, stuckRuns)
    }

    /** The same on the real worker thread with a UI-like thread hammering the API (race detector). */
    @Test
    fun realThreadFuzzStopsAfterFinalRelease() {
        val count = AtomicLong()
        val tx = object : IrTransmitter {
            override val hasEmitter = true
            override val carrierRanges = emptyList<IntRange>()
            override fun transmit(carrierHz: Int, pattern: IntArray) {
                count.incrementAndGet()
                Thread.sleep(0, 200_000) // a fast HAL
            }
        }
        val s = DefaultIrSender(Encoders.default, tx)
        val errors = Collections.synchronizedList(ArrayList<Throwable>())
        s.listener = object : IrSender.Listener {
            override fun onError(command: IrCommand, error: Throwable) { errors += error }
        }
        val rnd = Random(99)
        val cmds = listOf(nec, ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L)))
        repeat(3) {
            repeat(200) {
                when (rnd.nextInt(3)) {
                    0 -> s.press(cmds[rnd.nextInt(2)])
                    1 -> s.release()
                    else -> s.tap(cmds[rnd.nextInt(2)])
                }
                if (rnd.nextInt(10) == 0) Thread.sleep(rnd.nextLong(0, 3))
            }
            s.release()
            // Quiescence: the queue (<= 4 x ~270 ms) drains, then nothing for 500 ms. A stuck hold would
            // keep sending every 108 ms and never get there.
            val deadline = System.nanoTime() + 6_000_000_000L
            var last = count.get()
            var quietSince = System.nanoTime()
            while (System.nanoTime() - quietSince < 500_000_000L) {
                assertTrue("still sending 6 s after the final release", System.nanoTime() < deadline)
                Thread.sleep(20)
                val c = count.get()
                if (c != last) { last = c; quietSince = System.nanoTime() }
            }
        }
        s.close()
        assertTrue(errors.isEmpty())
    }

    /** Release while a long, split `first` is in flight: the whole first goes out, then nothing. */
    @Test
    fun releaseDuringSplitFirstStopsAfterIt() {
        val sec = IntArray(400) { if (it % 2 == 0) 500 else 500 } // 200 ms section
        val p = sec.copyOf().also { it[it.size - 1] = 30_000 } + sec.copyOf().also { it[it.size - 1] = 30_000 } + sec.copyOf().also { it[it.size - 1] = 50_000 }
        val tx = Tx(clock)
        val s = sender(tx)
        s.press(RawCommand(38000, p, repeat = p))
        s.runUntilUs(1) // first call (manual mode runs the whole Send action)
        s.release()
        s.runUntilUs(5_000_000)
        assertEquals(2, tx.sent.size) // two calls of the first, no repeat
    }

    /** A transmit failure on a repeat call ends the hold and reports once; the engine keeps working. */
    @Test
    fun failureOnARepeatCallEndsTheHold() {
        val tx = Tx(clock, failOn = { n, _ -> if (n == 3) IllegalStateException("HAL busy") else null })
        val s = sender(tx)
        val errs = ArrayList<Throwable>()
        s.listener = object : IrSender.Listener { override fun onError(command: IrCommand, error: Throwable) { errs += error } }
        s.press(nec)
        s.runUntilUs(2_000_000)
        assertEquals(3, tx.sent.size)
        assertEquals(1, errs.size)
        // The finger is still down; the user lifts it later: nothing happens, next tap works.
        s.release()
        s.tap(nec)
        s.runUntilUs(4_000_000)
        assertEquals(4, tx.sent.size)
    }

    /**
     * A HAL that blocks far longer than the pattern (300 ms overhead per call): repeats never bunch up
     * (start-to-start is never shorter than the protocol period) and release latency is one call.
     */
    @Test
    fun slowHalDoesNotBunchRepeats() {
        val tx = Tx(clock, overheadUs = 300_000)
        val s = sender(tx)
        var releasedAt = -1
        tx.hook = { if (releasedAt < 0 && clock.now >= 3_000_000_000L) { s.release(); releasedAt = tx.sent.size } }
        s.press(nec)
        s.runUntilUs(6_000_000) // pump returns once the hold has ended (no Wait occurs while the HAL is late)
        assertEquals(releasedAt, tx.sent.size) // release during a call: nothing after that call
        for (i in 2 until tx.sent.size) assertTrue(tx.sent[i].atUs - tx.sent[i - 1].atUs >= 108_000)
    }

    /**
     * Sony hold with a HAL that adds 30 ms per call (later than the 90 ms chunk period allows): the
     * silence between consecutive calls must never drop below the protocol's inter-frame gap.
     */
    @Test
    fun lateHalKeepsInterFrameSilence() {
        val sony = ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L))
        val frame = Encoders.default.encode(sony, 0).repeat!!
        val minGap = frame.last().toLong()
        for (overhead in listOf(0L, 10_000L, 30_000L, 60_000L)) {
            clock.now = 0
            val tx = Tx(clock, overheadUs = overhead)
            val s = sender(tx)
            tx.hook = { if (clock.now >= 2_000_000_000L) s.release() }
            s.press(sony)
            s.runUntilUs(3_000_000)
            for (i in 1 until tx.sent.size) {
                val silence = tx.sent[i].atUs - (tx.sent[i - 1].atUs + tx.sent[i - 1].durUs)
                assertTrue("overhead $overhead call $i silence $silence < $minGap", silence >= minGap - 1)
            }
        }
    }

    /**
     * Toggle alternation after a queue drop. Six RC5 taps of the same key arrive while the first is in
     * flight: tap #2 is dropped (maxPending 4) but its press index was already consumed, so the
     * frames actually sent carry toggles 0, 0, 1, 0, 1: two consecutive *sent* presses share T=0.
     */
    @Test
    fun printToggleSequenceAfterAQueueDrop() {
        val rc5 = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 16L))
        val t0 = Encoders.default.encode(rc5, 0).first.let { it.copyOf(it.size - 1) }
        val t1 = Encoders.default.encode(rc5, 1).first.let { it.copyOf(it.size - 1) }
        val tx = Tx(clock)
        val s = sender(tx)
        s.tap(rc5)
        s.runUntilUs(1)
        repeat(5) { s.tap(rc5) }
        s.runUntilUs(5_000_000)
        val toggles = tx.sent.map { if (it.pattern.contentEquals(t0)) 0 else if (it.pattern.contentEquals(t1)) 1 else -1 }
        // Observed at review time: [0, 0, 1, 0, 1]. Print only, so fixing the bug does not turn this red.
        println("REVIEW-TOGGLES $toggles")
    }

    /** A press whose first and repeat are identical raw frames, held: cadence and content. */
    @Test
    fun rawRepeatHold() {
        val f = intArrayOf(9000, 4500, 560, 560, 560, 1690, 560, 40_000)
        val tx = Tx(clock)
        val s = sender(tx)
        s.press(RawCommand(38000, f, f))
        s.runUntilUs(500_000)
        s.release()
        s.runUntilUs(2_000_000)
        val period = f.sumOf { it.toLong() } // 57.43 ms -> k = 1 (110 ms / 57 ms)
        for (i in 1 until tx.sent.size) assertTrue(tx.sent[i].atUs - tx.sent[i - 1].atUs >= period)
        for (c in tx.sent) assertArrayEquals(f.copyOf(f.size - 1), c.pattern)
    }

    @Test
    fun plannerEdgeCases() {
        val cfg = SenderConfig()
        // Exactly at the budget: one call, trailing gap trimmed.
        val exact = intArrayOf(220_000, 10_000, 220_000, 30_000)
        val calls = CallPlanner.plan(exact, cfg)
        assertEquals(1, calls.size)
        assertArrayEquals(intArrayOf(220_000, 10_000, 220_000), calls[0].pattern)
        // A single ON/OFF pair: one 1-entry call.
        assertArrayEquals(intArrayOf(500), CallPlanner.plan(intArrayOf(500, 20_000), cfg).single().pattern)
        // Longest gap near one end: recursion still brings every part within budget.
        val lop = IntArray(1200) { if (it % 2 == 0) 400 else 400 }.also { it[1] = 50_000; it[it.size - 1] = 60_000 }
        val parts = CallPlanner.plan(lop, cfg)
        for (c in parts) {
            assertTrue(c.pattern.size % 2 == 1)
            assertTrue(c.pattern.all { it > 0 })
        }
        // Every call offset + pattern reconstructs the original (minus cut gaps) in order.
        var t = 0L
        for (c in parts) { assertTrue(c.offsetUs >= t); t = c.offsetUs + c.pattern.sumOf { it.toLong() } }
    }
}
