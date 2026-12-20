package app.infra.ir

import app.infra.core.IrCommand
import app.infra.core.IrSender
import app.infra.core.IrTransmitter
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** [DefaultIrSender] driven deterministically by a fake clock and a fake transmitter. */
class SenderTest {

    class FakeClock : IrClock {
        var now = 0L
        override fun nanoTime() = now
        fun advanceTo(t: Long) { if (t > now) now = t }
    }

    class Sent(val atUs: Long, val carrier: Int, val pattern: IntArray) {
        val durUs get() = pattern.sumOf { it.toLong() }
        override fun toString() = "@${atUs}us ${pattern.size} entries ${durUs}us"
    }

    /** Records calls; "blocks" for [blockFactor] x the pattern's duration plus [overheadUs]. */
    class FakeTransmitter(
        private val clock: FakeClock,
        override val carrierRanges: List<IntRange> = emptyList(),
        override val hasEmitter: Boolean = true,
        var blockFactor: Double = 1.0,
        var overheadUs: Long = 0,
        var failOn: (Sent) -> Throwable? = { null },
    ) : IrTransmitter {
        val sent = ArrayList<Sent>()
        override fun transmit(carrierHz: Int, pattern: IntArray) {
            val s = Sent(clock.now / 1000, carrierHz, pattern.copyOf())
            sent += s
            clock.now += ((s.durUs * blockFactor).toLong() + overheadUs) * 1000
            failOn(s)?.let { throw it }
        }
    }

    class Recorder : IrSender.Listener {
        val events = ArrayList<String>()
        val errors = ArrayList<Pair<IrCommand, Throwable>>()
        override fun onActiveChanged(active: Boolean) { events += "active=$active" }
        override fun onError(command: IrCommand, error: Throwable) { errors += command to error; events += "error" }
    }

    private val clock = FakeClock()
    private fun sender(tx: IrTransmitter, cfg: SenderConfig = SenderConfig()) =
        DefaultIrSender(Encoders.default, tx, clock, cfg, startWorker = false)
    private fun DefaultIrSender.runUntil(ms: Long) = pump(ms * 1_000_000) { clock.advanceTo(it) }
    private fun at(ms: Long) = clock.advanceTo(ms * 1_000_000)

    private val nec = ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 8L))
    private val necTx = Encoders.default.encode(nec, 0)
    private val ditto = intArrayOf(9024, 2256, 564)

    @Test
    fun tapSendsFirstOnceWithTrailingGapTrimmed() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(nec)
        s.runUntil(2000)
        assertEquals(1, tx.sent.size)
        assertEquals(0L, tx.sent[0].atUs)
        assertEquals(38400, tx.sent[0].carrier)
        assertArrayEquals(necTx.first.copyOf(necTx.first.size - 1), tx.sent[0].pattern)
        assertEquals(1, tx.sent[0].pattern.size % 2) // ends on ON
        assertEquals(listOf("active=true", "active=false"), rec.events)
    }

    @Test
    fun holdRepeatsDittosAtTheFramePeriodAndStopsOnRelease() {
        for (blockFactor in listOf(1.0, 0.1)) { // HAL blocking for the signal, or returning early
            clock.now = 0
            val tx = FakeTransmitter(clock, blockFactor = blockFactor)
            val s = sender(tx)
            s.press(nec)
            s.runUntil(1000)
            s.release()
            s.runUntil(3000)
            val times = tx.sent.map { it.atUs }
            // first = frame + ditto (216 ms), then one ditto per 108 ms call.
            assertEquals(0L, times[0])
            for (i in 1 until times.size) assertEquals("blockFactor $blockFactor", 216_000L + (i - 1) * 108_000L, times[i])
            assertTrue(times.last() <= 1_000_000)
            assertEquals(9, times.size) // 0, 216, 324, ... 972 ms
            for (i in 1 until tx.sent.size) assertArrayEquals(ditto, tx.sent[i].pattern)
        }
    }

    @Test
    fun releasedBeforeStartStillSendsFirstOnce() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        s.press(nec)
        s.release()
        s.runUntil(2000)
        assertEquals(1, tx.sent.size)
    }

    @Test
    fun secondPressImplicitlyReleasesTheFirst() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val vol = ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 2L))
        s.press(nec)
        s.runUntil(300) // first (0) + ditto at 216
        s.press(vol)
        s.runUntil(700)
        s.release()
        s.runUntil(2000)
        val firstOfVol = Encoders.default.encode(vol, 1).first
        val idx = tx.sent.indexOfFirst { it.pattern.contentEquals(firstOfVol.copyOf(firstOfVol.size - 1)) }
        assertTrue(idx > 0)
        // No ditto of the first key after the second press started; the gap respects the guard.
        val prev = tx.sent[idx - 1]
        assertTrue(tx.sent[idx].atUs >= prev.atUs + 108_000 + 50_000)
        assertTrue(tx.sent.drop(idx + 1).all { it.pattern.contentEquals(ditto) })
    }

    @Test
    fun tapsAreServedInOrderWithABoundedQueueDroppingTheOldestPending() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val cmds = (1..6).map { ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to it.toLong())) }
        s.tap(cmds[0])
        s.runUntil(1) // tap 1 in flight (manual mode: it has been sent, the clock is at 216 ms)
        for (c in cmds.drop(1)) s.tap(c)
        s.runUntil(5000)
        val fs = tx.sent.map { sent -> cmds.indexOfFirst { Encoders.default.encode(it, 0).first.let { p -> p.copyOf(p.size - 1) }.contentEquals(sent.pattern) } }
        assertEquals(listOf(0, 2, 3, 4, 5), fs) // tap 2 dropped: maxPending = 4
        for (i in 1 until tx.sent.size) assertEquals(tx.sent[i - 1].atUs + 216_000 + 50_000, tx.sent[i].atUs)
    }

    @Test
    fun toggleAdvancesPerPressNotPerRepeat() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val rc5 = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 16L))
        s.press(rc5)
        s.runUntil(800)
        s.release()
        s.runUntil(1500)
        val held = tx.sent.toList()
        assertTrue(held.size >= 4)
        val frame = Encoders.default.encode(rc5, 0).repeat!!
        for (h in held.drop(1)) assertArrayEquals(frame.copyOf(frame.size - 1), h.pattern)
        s.tap(rc5)
        s.runUntil(3000)
        val next = tx.sent.last().pattern
        val toggled = Encoders.default.encode(rc5, 1).first
        assertArrayEquals(toggled.copyOf(toggled.size - 1), next)
        assertFalse(next.contentEquals(held[0].pattern))
    }

    @Test
    fun transmitErrorsAreReportedAndDoNotStopTheWorker() {
        var fail = true
        val tx = FakeTransmitter(clock, failOn = { if (fail) IllegalStateException("HAL") else null })
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.press(nec)
        s.runUntil(1000) // the first call fails: the hold stops, no repeats
        assertEquals(1, tx.sent.size)
        assertEquals(1, rec.errors.size)
        assertTrue(rec.errors[0].second is IllegalStateException)
        fail = false
        s.release()
        s.tap(nec)
        s.runUntil(3000)
        assertEquals(2, tx.sent.size)
        // A listener that throws does not break anything either.
        s.listener = object : IrSender.Listener {
            override fun onActiveChanged(active: Boolean) = throw RuntimeException("listener bug")
        }
        s.tap(nec)
        s.runUntil(5000)
        assertEquals(3, tx.sent.size)
    }

    @Test
    fun encodingErrorsAreReported() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(ProtocolCommand("NoSuchProtocol", mapOf("D" to 1L)))
        s.tap(ProtocolCommand("NEC1", mapOf("D" to 1L, "F" to 999L)))
        s.tap(nec)
        s.runUntil(2000)
        assertEquals(2, rec.errors.size)
        assertTrue(rec.errors.all { it.second is IllegalArgumentException })
        assertEquals(1, tx.sent.size)
    }

    @Test
    fun noEmitterIsAnError() {
        val tx = FakeTransmitter(clock, hasEmitter = false)
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(nec)
        s.runUntil(1000)
        assertEquals(0, tx.sent.size)
        assertTrue(rec.errors.single().second is UnsupportedOperationException)
    }

    @Test
    fun carrierIsSnappedWithinToleranceOrPassedThroughToTheHal() {
        val tx = FakeTransmitter(clock, carrierRanges = listOf(30000..30000, 36000..36000, 38000..38000, 40000..40000, 56000..56000))
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(nec) // 38400 -> 38000
        s.tap(ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 21L))) // 40000 in range
        s.tap(ProtocolCommand("RCA", mapOf("D" to 1L, "F" to 2L))) // 58000 -> 56000 (3.4%)
        s.runUntil(5000)
        assertEquals(listOf(38000, 40000, 56000), tx.sent.map { it.carrier })
        assertTrue(rec.errors.isEmpty())
        assertEquals(455000, Carrier.resolve(455000, listOf(30000..60000), 0.15))
        assertEquals(60000, Carrier.resolve(65000, listOf(30000..60000), 0.15))
        assertEquals(38400, Carrier.resolve(38400, listOf(30000..60000), 0.15))
        assertEquals(38400, Carrier.resolve(38400, emptyList(), 0.15))
        // The engine never refuses a carrier: a HAL that does throws, and that is what gets reported.
        val far = FakeTransmitter(clock, carrierRanges = listOf(30000..40000), failOn = { sent ->
            if (sent.carrier !in 30000..40000) IllegalArgumentException("Couldn't send: carrier ${sent.carrier}") else null
        })
        val s2 = sender(far)
        val rec2 = Recorder().also { s2.listener = it }
        s2.tap(RawCommand(455000, intArrayOf(100, 100)))
        s2.runUntil(clock.now / 1_000_000 + 3000)
        assertEquals(455000, far.sent.single().carrier)
        assertTrue(rec2.errors.single().second is IllegalArgumentException)
    }

    /** An AC-like frame: three 300 ms sections separated by 25 ms and 35 ms gaps (965 ms in total). */
    private fun acSections(vararg sections: Int, gaps: IntArray, burstUnit: Int = 500): IntArray {
        val out = ArrayList<Int>()
        sections.forEachIndexed { i, ms ->
            val n = ms * 1000 / (2 * burstUnit)
            repeat(n) { out += burstUnit; out += burstUnit }
            out[out.size - 1] = if (i < gaps.size) gaps[i] else 50_000 // section gap / lead-out
        }
        return out.toIntArray()
    }

    @Test
    fun longPatternsAreSplitAtTheirLongestGapsAndPacedByTheClock() {
        // Three 200 ms sections with 30 ms gaps: 660 ms, cut once at a gap into calls within 480 ms.
        val p = acSections(200, 200, 200, gaps = intArrayOf(30_000, 30_000))
        for ((factor, overhead) in listOf(1.0 to 0L, 0.0 to 0L, 1.0 to 5_000L)) {
            clock.now = 0
            val tx = FakeTransmitter(clock, blockFactor = factor, overheadUs = overhead)
            val s = sender(tx)
            s.tap(RawCommand(38000, p))
            s.runUntil(5000)
            assertEquals(2, tx.sent.size)
            for (c in tx.sent) {
                assertEquals(1, c.pattern.size % 2) // each call ends on ON
                assertTrue(c.durUs <= 480_000)
            }
            // The second call starts exactly at its offset in the logical pattern: the 30 ms gap survives.
            val offset = tx.sent[0].pattern.sumOf { it.toLong() } + 30_000
            assertEquals("factor $factor overhead $overhead", offset, tx.sent[1].atUs - tx.sent[0].atUs)
            // Nothing lost: the calls plus the cut gaps rebuild the pattern (minus its final gap).
            assertArrayEquals(p.copyOf(p.size - 1), tx.sent[0].pattern + intArrayOf(30_000) + tx.sent[1].pattern)
        }
    }

    @Test
    fun recursiveSplitPrefersTheLongestGap() {
        val p = acSections(300, 300, 300, gaps = intArrayOf(25_000, 35_000))
        val calls = CallPlanner.plan(p, SenderConfig())
        assertEquals(3, calls.size)
        val s1 = calls[0].pattern.sumOf { it.toLong() }
        assertEquals(s1 + 25_000, calls[1].offsetUs)
        assertEquals(calls[1].offsetUs + calls[1].pattern.sumOf { it.toLong() } + 35_000, calls[2].offsetUs)
        // 3-section 600 ms frame (180 ms sections, 30 ms gaps): one cut, at the first longest gap.
        val p6 = acSections(180, 180, 180, gaps = intArrayOf(30_000, 30_000))
        assertEquals(2, CallPlanner.plan(p6, SenderConfig()).size)
        // Within the budget: one call.
        assertEquals(1, CallPlanner.plan(acSections(100, 100, gaps = intArrayOf(30_000)), SenderConfig()).size)
    }

    @Test
    fun aContinuousBurstOverTheBudgetIsSentWhole() {
        val p = acSections(520, gaps = intArrayOf()) // 520 ms of 500 us pulses, no gap >= 10 ms
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        s.tap(RawCommand(38000, p))
        s.runUntil(5000)
        assertEquals(1, tx.sent.size)
        assertArrayEquals(p.copyOf(p.size - 1), tx.sent[0].pattern)
    }

    @Test
    fun entryBudgetSplits() {
        val p = acSections(150, 150, gaps = intArrayOf(20_000), burstUnit = 150) // 1000 + 1000 entries, 320 ms
        val calls = CallPlanner.plan(p, SenderConfig())
        assertEquals(2, calls.size)
        assertTrue(calls.all { it.pattern.size <= 1000 })
        assertEquals(1, CallPlanner.plan(p, SenderConfig(maxCallEntries = 5000)).size)
        assertEquals(2, CallPlanner.plan(p, SenderConfig(maxCallEntries = 5000, maxCallUs = 200_000)).size)
    }

    @Test
    fun heldShortFramesAreGroupedIntoShortCalls() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val sony = ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L))
        s.press(sony)
        s.runUntil(1000)
        s.release()
        s.runUntil(2000)
        // first = 3 frames (135 ms); then 2 frames (90 ms) per call, paced every 90 ms.
        assertEquals(0L, tx.sent[0].atUs)
        for (i in 1 until tx.sent.size) {
            assertEquals(135_000L + (i - 1) * 90_000L, tx.sent[i].atUs)
            assertTrue(tx.sent[i].durUs <= 220_000)
        }
    }

    // ---------------------------------------------------------------- M3: full-frame resends

    @Test
    fun aTapLengthPressOfAFrameWithoutRepeatSendsItOnce() {
        // A simple AC's TEMP+ capture: one 90 ms frame, no repeat part. Ordinary taps (finger down
        // 130-399 ms) must send it exactly once: the AC acts on every full frame.
        val frame = acSections(60, gaps = intArrayOf()).also { it[it.size - 1] = 30_000 } // 60 ms + 30 ms
        for (liftMs in listOf(130L, 150L, 250L, 399L)) {
            clock.now = 0
            val tx = FakeTransmitter(clock)
            val s = sender(tx)
            s.press(RawCommand(38000, frame))
            s.runUntil(liftMs)
            s.release()
            s.runUntil(3000)
            assertEquals("lifted at $liftMs ms", 1, tx.sent.size)
        }
        // A protocol with a real repeat part keeps its own timing: NEC1 held 300 ms sends frame + ditto, then a ditto.
        clock.now = 0
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        s.press(nec)
        s.runUntil(300)
        s.release()
        s.runUntil(3000)
        assertEquals(listOf(0L, 216_000L), tx.sent.map { it.atUs })
        assertArrayEquals(ditto, tx.sent[1].pattern)
    }

    @Test
    fun heldCommandWithoutRepeatWaitsTheHoldDelayThenResendsAtARelaxedCadence() {
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        s.press(RawCommand(38000, intArrayOf(9000, 4500, 560, 20_000))) // 34 ms, no repeat part
        s.runUntil(1000)
        s.release()
        s.runUntil(2000)
        assertEquals(listOf(0L, 400_000L, 550_000L, 700_000L, 850_000L, 1_000_000L), tx.sent.map { it.atUs })
        // A frame longer than the cadence is resent back to back (start-to-start = its duration).
        clock.now = 0
        val long = acSections(180, gaps = intArrayOf()).also { it[it.size - 1] = 20_000 } // 199.5 ms
        val d = long.sumOf { it.toLong() }
        val tx2 = FakeTransmitter(clock)
        val s2 = sender(tx2, SenderConfig(firstResendDelayUs = 300_000, resendIntervalUs = 120_000))
        s2.press(RawCommand(38000, long))
        s2.runUntil(900)
        s2.release()
        s2.runUntil(2000)
        assertEquals(listOf(0L, 300_000L, 300_000L + d, 300_000L + 2 * d, 300_000L + 3 * d), tx2.sent.map { it.atUs })
    }

    // ---------------------------------------------------------------- m1: toggle per target

    private fun rc5Toggle(cmd: ProtocolCommand, sent: Sent): Int {
        for (t in 0..1) {
            val f = Encoders.default.encode(cmd, t).first
            if (f.copyOf(f.size - 1).contentEquals(sent.pattern)) return t
        }
        return -1
    }

    @Test
    fun toggleAlternatesPerSentPressEvenWhenTheQueueDropsOne() {
        // The reviewer's reproduction: six taps of one RC5 key, five arriving while the first is in
        // flight; one is dropped (maxPending 4). The frames actually sent must alternate.
        val rc5 = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 16L))
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        s.tap(rc5)
        s.runUntil(1)
        repeat(5) { s.tap(rc5) }
        s.runUntil(5000)
        assertEquals(listOf(0, 1, 0, 1, 0), tx.sent.map { rc5Toggle(rc5, it) })
    }

    @Test
    fun toggleIsKeptPerTargetDevice() {
        val tvVol = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 16L))
        val tvMute = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 13L))
        val amp = ProtocolCommand("RC5", mapOf("D" to 16L, "F" to 16L))
        val dvd = ProtocolCommand("RC6", mapOf("D" to 4L, "F" to 12L))
        val tx = FakeTransmitter(clock)
        val s = sender(tx)
        val order = listOf(tvVol, amp, dvd, nec, tvMute, amp, tvVol)
        for (c in order) {
            s.tap(c)
            s.runUntil(clock.now / 1_000_000 + 2000)
        }
        assertEquals(order.size, tx.sent.size)
        // TV: 0, 1, 0 (VOL+ / MUTE / VOL+ share the device); amplifier: 0, 1; nothing else interferes.
        assertEquals(listOf(0, 1, 0), listOf(0, 4, 6).map { rc5Toggle(order[it], tx.sent[it]) })
        assertEquals(listOf(0, 1), listOf(1, 5).map { rc5Toggle(order[it], tx.sent[it]) })
        // A request that fails before sending (here: encoding, F out of range) does not use a toggle value.
        val tx2 = FakeTransmitter(clock)
        val s2 = sender(tx2)
        val rec2 = Recorder().also { s2.listener = it }
        s2.tap(ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 200L)))
        s2.tap(tvVol)
        s2.tap(tvVol)
        s2.runUntil(clock.now / 1_000_000 + 3000)
        assertEquals(1, rec2.errors.size)
        assertEquals(listOf(0, 1), tx2.sent.map { rc5Toggle(tvVol, it) })
    }

    // ---------------------------------------------------------------- M2 fallback: short gaps only

    /** [frames] copies of a ~20 ms frame (23 entries) separated by [gapUs]: a held-key capture. */
    private fun repeatedFrameCapture(frames: Int, gapUs: Int, headerGapUs: Int = 0): IntArray {
        val frame = ArrayList<Int>()
        if (headerGapUs > 0) { frame += 1300; frame += headerGapUs }
        while (frame.size < 22) { frame += 1250; frame += if (frame.size % 4 == 1) 400 else 1250 }
        frame += 1250
        frame += gapUs
        return IntArray(frames * frame.size) { frame[it % frame.size] }
    }

    @Test
    fun overBudgetPatternsWithOnlyShortGapsAreSplitAtTheirInterFrameGaps() {
        val cfg = SenderConfig()
        // Lasko POWER (839 ms): 31 bursts with 7 ms gaps; Honeywell OSCILLATE: 20 bursts with 4.9 ms
        // gaps; and frames with a 4.5 ms header space separated by 9.3 ms gaps.
        for ((p, gap) in listOf(
            repeatedFrameCapture(31, 7_000) to 7_000,
            repeatedFrameCapture(20, 4_900) to 4_900,
            repeatedFrameCapture(31, 9_300, headerGapUs = 4_500) to 9_300,
        )) {
            assertTrue(p.sumOf { it.toLong() } > 490_000) // beyond wholeFrameMaxUs: no 10 ms gap, so cut at the short gaps
            val calls = CallPlanner.plan(p, cfg)
            assertTrue(calls.size >= 2)
            var t = 0L
            for ((i, c) in calls.withIndex()) {
                assertTrue("call ${c.pattern.sumOf { it.toLong() }} us", c.pattern.sumOf { it.toLong() } <= 480_000)
                assertEquals(1, c.pattern.size % 2)
                if (i > 0) assertEquals("cut only at inter-frame gaps", gap.toLong(), c.offsetUs - t)
                t = c.offsetUs + c.pattern.sumOf { it.toLong() }
            }
            // Calls plus cut gaps rebuild the pattern.
            val rebuilt = ArrayList<Int>()
            calls.forEachIndexed { i, c -> if (i > 0) rebuilt += gap; rebuilt.addAll(c.pattern.toList()) }
            assertArrayEquals(p.copyOf(p.size - 1), rebuilt.toIntArray())
        }
        // Sent through the engine, the cut gaps are kept by the clock.
        val p = repeatedFrameCapture(31, 7_000)
        val tx = FakeTransmitter(clock)
        sender(tx).apply { tap(RawCommand(38000, p)); runUntil(5000) }
        assertTrue(tx.sent.size >= 2 && tx.sent.all { it.durUs <= 480_000 })
        for (i in 1 until tx.sent.size) assertEquals(7_000L, tx.sent[i].atUs - (tx.sent[i - 1].atUs + tx.sent[i - 1].durUs))
        // Gaps below the floor (2 ms) are never cut: such a burst is sent whole; the floor is configurable.
        val dense = repeatedFrameCapture(31, 2_000)
        assertEquals(1, CallPlanner.plan(dense, cfg).size)
        assertTrue(CallPlanner.plan(dense, SenderConfig(fallbackSplitGapUs = 1_500)).size >= 2)
    }

    /** The real worker thread with the system clock. */
    @Test
    fun realThreadReturnsImmediatelyAndSendsPromptly() {
        val calls = Collections.synchronizedList(ArrayList<Long>())
        val latch = CountDownLatch(3)
        val slow = object : IrTransmitter {
            override val hasEmitter = true
            override val carrierRanges = emptyList<IntRange>()
            override fun transmit(carrierHz: Int, pattern: IntArray) {
                calls += System.nanoTime()
                Thread.sleep(pattern.sumOf { it.toLong() } / 1000)
                latch.countDown()
            }
        }
        val s = DefaultIrSender(Encoders.default, slow)
        val errors = Collections.synchronizedList(ArrayList<Throwable>())
        s.listener = object : IrSender.Listener {
            override fun onError(command: IrCommand, error: Throwable) { errors += error }
        }
        val t0 = System.nanoTime()
        s.tap(nec)
        val tapReturned = System.nanoTime()
        s.tap(nec)
        s.tap(nec)
        assertTrue("tap blocked for ${(tapReturned - t0) / 1000} us", tapReturned - t0 < 20_000_000)
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertTrue("first transmit after ${(calls[0] - t0) / 1000} us", calls[0] - t0 < 50_000_000)
        // Back-to-back taps never overlap and keep the guard gap.
        assertTrue(calls[1] - calls[0] >= (216_000 + 50_000 - 2_000) * 1000L)
        s.close()
        s.tap(nec) // ignored after close
        Thread.sleep(50)
        assertEquals(3, calls.size)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun realThreadHoldAndRelease() {
        val calls = Collections.synchronizedList(ArrayList<Long>())
        val tx = object : IrTransmitter {
            override val hasEmitter = true
            override val carrierRanges = listOf(30000..60000)
            override fun transmit(carrierHz: Int, pattern: IntArray) { calls += System.nanoTime() }
        }
        val s = DefaultIrSender(Encoders.default, tx)
        s.press(nec)
        Thread.sleep(600)
        s.release()
        Thread.sleep(300)
        val n = calls.size
        Thread.sleep(300)
        assertEquals(n, calls.size) // nothing after release
        assertTrue("got $n calls", n in 4..7) // 0, 216, 324, 432, 540 ms (+ one in flight)
        s.close()
    }

    // ---------------------------------------------------------------- 480 ms budget, whole frames

    @Test
    fun threeFrameGreeStatesFitTheBudgetAndGoOutAsOneCall() {
        assertEquals(480_000, SenderConfig().maxCallUs)
        assertEquals(1000, SenderConfig().maxCallEntries)
        // Three ~125 ms frames 38.9 ms apart: 453 ms of signal (trailing gap excluded).
        val gree = acSections(126, 126, 126, gaps = intArrayOf(38_900, 38_900))
        val signal = gree.sumOf { it.toLong() } - gree.last()
        assertTrue("$signal", signal in 452_000..455_000)
        assertEquals(1, CallPlanner.plan(gree, SenderConfig()).size)
        val tx = FakeTransmitter(clock)
        sender(tx).apply { tap(RawCommand(38000, gree)); runUntil(3000) }
        assertEquals(1, tx.sent.size)
        assertArrayEquals(gree.copyOf(gree.size - 1), tx.sent[0].pattern)
        // The same layout at 484 ms is over the budget and has 38.9 ms inter-frame gaps: split there.
        val longer = acSections(136, 136, 136, gaps = intArrayOf(38_900, 38_900))
        assertTrue((longer.sumOf { it.toLong() } - longer.last()) in 482_000..486_000)
        val calls = CallPlanner.plan(longer, SenderConfig())
        assertEquals(2, calls.size)
        assertEquals(calls[0].pattern.sumOf { it.toLong() } + 38_900, calls[1].offsetUs)
        assertTrue(calls.all { c -> c.pattern.sumOf { it.toLong() } <= 480_000 })
    }

    /** A Mitsubishi-Heavy-like single frame: 5.9 ms header mark, 7.5 ms space, data with 1.5 and 3.5 ms spaces. */
    private fun singleFrame(targetUs: Int): IntArray {
        val out = arrayListOf(5938, 7500)
        var i = 0
        while (out.sum() < targetUs - 457) { out += 457; out += if (i++ % 4 == 3) 3_500 else 1_523 }
        out += 457
        out += 40_000
        return out.toIntArray()
    }

    @Test
    fun aFrameWithoutA10msGapIsSentWholeUpTo490msInsteadOfCutAtItsDataSpaces() {
        val frame = singleFrame(484_000)
        val signal = frame.sumOf { it.toLong() } - frame.last()
        assertTrue("$signal", signal in 482_000..486_000)
        assertEquals(1, CallPlanner.plan(frame, SenderConfig()).size)
        val tx = FakeTransmitter(clock)
        sender(tx).apply { tap(RawCommand(38000, frame)); runUntil(3000) }
        assertEquals(1, tx.sent.size)
        assertEquals(signal, tx.sent[0].durUs)
        // wholeFrameMaxUs = 0 restores the old behaviour: cut at the 7.5 ms header space and 3.5 ms data spaces.
        assertTrue(CallPlanner.plan(frame, SenderConfig(wholeFrameMaxUs = 0)).size >= 2)
        // Longer than 490 ms: cut at its longest short gaps (here the 7.5 ms header space), every call <= 490 ms.
        val tooLong = singleFrame(495_000)
        val parts = CallPlanner.plan(tooLong, SenderConfig())
        assertTrue(parts.size >= 2)
        assertTrue(parts.all { c -> c.pattern.sumOf { it.toLong() } <= 490_000 })
    }

    // ---------------------------------------------------------------- carrier policy

    @Test
    fun singleValueCarrierListsSnapToTheNearestListedValueOrPassThrough() {
        val poco = listOf(30000..30000, 33000..33000, 36000..36000, 38000..38000, 40000..40000, 56000..56000)
        for ((hz, want) in listOf(
            38400 to 38000, 36700 to 36000, 57600 to 56000, 40244 to 40000, 35000 to 36000, 33000 to 33000,
            26000 to 30000, // 13.3 % below 30 kHz: inside 30 kHz's 15 % window
            47000 to 47000, // outside 40 kHz's (34-46 kHz) and 56 kHz's (47.6-64.4 kHz) windows: passed through
            47800 to 56000, // nearer to 40 kHz, but only 56 kHz's window contains it: both neighbours are checked
            455000 to 455000, 20000 to 20000, 70000 to 70000, // far outside: passed through, the HAL decides
        )) assertEquals("$hz Hz", want, Carrier.resolve(hz, poco, 0.15))
        // Ties go to the lower value; no ranges reported: passed through.
        assertEquals(36000, Carrier.resolve(37000, poco, 0.15))
        assertEquals(47000, Carrier.resolve(47000, emptyList(), 0.15))
        // Through the sender: NEC1 (38.4 kHz) at 38 kHz, a 47 kHz raw capture unchanged, no error.
        val tx = FakeTransmitter(clock, carrierRanges = poco)
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(nec)
        s.tap(RawCommand(47000, intArrayOf(500, 500, 500, 20_000)))
        s.runUntil(3000)
        assertEquals(listOf(38000, 47000), tx.sent.map { it.carrier })
        assertTrue(rec.errors.isEmpty())
    }

    // ---------------------------------------------------------------- m5: no slow work under the lock

    @Test
    fun pressAndReleaseDoNotWaitForEncodingOrEmitterQueries() {
        val inEncode = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        val slowEncoder = object : app.infra.core.IrEncoder by Encoders.default {
            override fun encode(command: IrCommand, press: Int): app.infra.core.IrTransmission {
                inEncode.countDown()
                letGo.await(5, TimeUnit.SECONDS) // a cold IRP parse or a slow Binder call
                return Encoders.default.encode(command, press)
            }
        }
        val rangeQueries = java.util.concurrent.atomic.AtomicInteger()
        val queryThreads = Collections.synchronizedSet(HashSet<Thread>())
        val calls = Collections.synchronizedList(ArrayList<Long>())
        val tx = object : IrTransmitter {
            override val hasEmitter = true
            override val carrierRanges: List<IntRange>
                get() { rangeQueries.incrementAndGet(); queryThreads += Thread.currentThread(); Thread.sleep(50); return listOf(30_000..60_000) }
            override fun transmit(carrierHz: Int, pattern: IntArray) { calls += System.nanoTime() }
        }
        val s = DefaultIrSender(slowEncoder, tx)
        try {
            s.tap(nec)
            assertTrue(inEncode.await(5, TimeUnit.SECONDS))
            // The worker is stuck encoding: the UI thread's calls must still return at once.
            val t0 = System.nanoTime()
            s.press(nec)
            s.release()
            s.tap(nec)
            val took = System.nanoTime() - t0
            assertTrue("UI calls blocked for ${took / 1000} us", took < 20_000_000)
            letGo.countDown()
            val deadline = System.nanoTime() + 5_000_000_000L
            while (calls.size < 3 && System.nanoTime() < deadline) Thread.sleep(10)
            assertEquals(3, calls.size)
            assertEquals("carrier ranges queried once", 1, rangeQueries.get())
            assertFalse("queried on the caller's thread", Thread.currentThread() in queryThreads)
        } finally {
            letGo.countDown()
            s.close()
        }
    }
}
