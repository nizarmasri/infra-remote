package review3

import app.infra.core.RawCommand
import app.infra.ir.Carrier
import app.infra.ir.DefaultIrSender
import app.infra.ir.Encoders
import app.infra.ir.SenderConfig
import app.infra.ir.SenderTest.FakeClock
import app.infra.ir.SenderTest.FakeTransmitter
import app.infra.ir.SenderTest.Recorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review 3 probes for the call budget and the carrier rule (docs/review/fix-round-review.md). The adaptive
 * budget they first targeted was removed (protocol engineer, 2026-12-20); R3-IR1 and R3-IR3 now assert the
 * fixed behaviour, and R3-IR2 (the permanent switch to the conservative budget) no longer applies.
 */
class Review3SenderProbeTest {
    private val clock = FakeClock()
    private fun sender(tx: FakeTransmitter, cfg: SenderConfig = SenderConfig()) =
        DefaultIrSender(Encoders.default, tx, clock, cfg, startWorker = false)
    private fun DefaultIrSender.runUntil(ms: Long) = pump(ms * 1_000_000) { clock.advanceTo(it) }

    /** Three 180 ms bursts with 30 ms gaps: 600 ms, over the 480 ms call budget. */
    private fun longFrame(): IntArray {
        val out = ArrayList<Int>()
        for (s in 0 until 3) {
            repeat(180) { out += 560; out += 440 } // 180 ms of 1 ms cells
            out[out.size - 1] = if (s < 2) 30_000 else 50_000
        }
        return out.toIntArray()
    }

    /**
     * R3-IR1: a call that the HAL emits and then reports as failed (timeout, driver error after the write,
     * a vendor HAL that throws late) must never be sent again. The sender has no retry path: the failure is
     * reported once and the frame is emitted at most once. (Adapted from the adaptive-budget probe: the
     * 600 ms frame is now split into calls within the call budget, so the failure is injected on its first call.)
     */
    @Test
    fun aLongCallThatFailsAfterEmittingIsSentTwice() {
        var failed = false
        val tx = FakeTransmitter(clock, failOn = { _ ->
            if (!failed) { failed = true; IllegalStateException("HAL timeout after write") } else null
        })
        val s = sender(tx)
        val rec = Recorder().also { s.listener = it }
        s.tap(RawCommand(38000, longFrame()))
        s.runUntil(5000)
        val emittedUs = tx.sent.sumOf { it.durUs }
        println("R3-IR1 calls=${tx.sent} emitted=${emittedUs}us errors=${rec.errors.size}")
        // One 600 ms command should be emitted once.
        assertEquals("frame emitted more than once", true, emittedUs < 700_000)
        assertEquals("the failed call is not retried", 1, tx.sent.size)
        assertEquals(1, rec.errors.size)
    }

    /** R3-IR3: the :ir carrier rule against the POCO's reported list (30/33/36/38/40/56 kHz). */
    @Test
    fun carrierSweepAgainstThePocoList() {
        val poco = listOf(30_000..30_000, 33_000..33_000, 36_000..36_000, 38_000..38_000, 40_000..40_000, 56_000..56_000)
        val passedThrough = ArrayList<Int>()
        var worst = 0.0
        var worstHz = 0
        var worstTo = 0
        for (hz in 20_000..70_000 step 100) {
            val r = Carrier.resolve(hz, poco, 0.15)
            if (r == hz && poco.none { hz in it }) passedThrough += hz else {
                val shift = Math.abs(r - hz).toDouble() / hz
                if (shift > worst) { worst = shift; worstHz = hz; worstTo = r }
                // A snapped carrier is within 15 % of the value it was snapped to.
                assertTrue("$hz -> $r", poco.any { r in it } && Math.abs(r - hz) <= r * 0.15)
            }
        }
        val bands = ArrayList<String>()
        var start = -1
        var prev = -1
        for (hz in passedThrough) {
            if (start < 0) start = hz else if (hz != prev + 100) { bands += "$start..$prev"; start = hz }
            prev = hz
        }
        if (start >= 0) bands += "$start..$prev"
        println("R3-IR3 passed-through bands (Hz): $bands; worst snap ${"%.1f".format(worst * 100)}% ($worstHz -> $worstTo)")
        for (hz in listOf(45_000, 46_000, 46_500, 47_000, 47_600, 48_000, 48_100, 49_000)) {
            println("R3-IR3 $hz -> ${Carrier.resolve(hz, poco, 0.15)}")
        }
        // The engine refuses no carrier: 47 kHz (outside every listed value's window) goes to the HAL as is,
        // and 46.1-48.0 kHz is either snapped to a value whose window contains it or passed through.
        assertEquals(47_000, Carrier.resolve(47_000, poco, 0.15))
        for (hz in 46_100..48_000 step 100) {
            val r = Carrier.resolve(hz, poco, 0.15)
            assertTrue("$hz -> $r", r == hz || Math.abs(r - hz) <= r * 0.15)
        }
    }
}
