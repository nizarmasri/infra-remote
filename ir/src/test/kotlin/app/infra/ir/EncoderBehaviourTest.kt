package app.infra.ir

import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.ir.TestUtil.total
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class EncoderBehaviourTest {
    private val enc = Encoders.default

    private fun iae(block: () -> Unit): String {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return e.message ?: ""
        }
        fail("expected IllegalArgumentException")
        throw AssertionError()
    }

    @Test
    fun parameterValidation() {
        assertTrue(iae { enc.encode(ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 256L))) }.contains("F=256 out of range 0..255"))
        assertTrue(iae { enc.encode(ProtocolCommand("NEC1", mapOf("D" to -1L, "F" to 2L))) }.contains("out of range"))
        assertTrue(iae { enc.encode(ProtocolCommand("NEC1", mapOf("D" to 4L))) }.contains("parameter F is required"))
        assertTrue(iae { enc.encode(ProtocolCommand("48-NEC1", mapOf("D" to 4L, "F" to 1L))) }.contains("parameter E is required"))
        assertTrue(iae { enc.encode(ProtocolCommand("Kaseikyo", mapOf("D" to 1L, "S" to 2L, "F" to 3L, "E" to 1L))) }.contains("required"))
        assertTrue(iae { enc.encode(ProtocolCommand("Barco", mapOf("D" to 1L, "F" to 1L))) }.contains("unsupported protocol"))
        assertTrue(iae { enc.encode(ProtocolCommand("Zenith", mapOf("D" to 4L, "S" to 0L, "F" to 1L))) }.contains("D=4 out of range 5..8"))
        // Undeclared parameters are ignored (an irdb subdevice on RC5, a stored T).
        val a = enc.encode(ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 12L)))
        val b = enc.encode(ProtocolCommand("RC5", mapOf("D" to 0L, "S" to 99L, "F" to 12L)))
        assertArrayEquals(a.first, b.first)
    }

    @Test
    fun namesAreExactMatchOnly() {
        for (bad in listOf("nec2", "Nec1", "NEC1 ", "Samsung32", "SIRC", "RC5X", "NECext", "rc5", "Tivo unit=10", "NEC1-y4")) {
            assertFalse(bad, enc.canEncode(ProtocolCommand(bad, mapOf("D" to 1L, "F" to 1L))))
        }
        for (good in listOf("NEC", "nec", "nec1", "denon", "Denon{1}", "Sharp{2}", "JVC{2}", "DirecTV", "GI Cable", "RC6-6-32", "Pace")) {
            assertTrue(good, enc.canEncode(ProtocolCommand(good, mapOf("D" to 1L, "F" to 1L))))
            assertTrue(good, Protocols.canonicalName(good) in Protocols.canonical)
        }
        assertTrue(enc.canEncode(RawCommand(38000, intArrayOf(100, 100))))
        assertEquals(Protocols.accepted, enc.protocols)
    }

    @Test
    fun toggleFlipsPerPressAndOnlyForToggleProtocols() {
        val rnd = Random(3)
        for (name in Protocols.canonical) {
            val params = TestUtil.randomParams(name, rnd)
            val p0 = enc.encode(ProtocolCommand(name, params), 0)
            val p1 = enc.encode(ProtocolCommand(name, params), 1)
            val p2 = enc.encode(ProtocolCommand(name, params), 2)
            val toggles = Protocols.parameters(name)!!.any { it.toggle }
            assertArrayEquals("$name press 0 vs 2", p0.first, p2.first)
            assertEquals("$name toggle", toggles, !p0.first.contentEquals(p1.first))
            // While held, the repeat keeps the press's toggle: the repeat differs between presses too.
            if (toggles && p0.repeat != null) assertFalse(name, p0.repeat!!.contentEquals(p1.repeat!!))
        }
    }

    @Test
    fun framePeriodsAndCarriers() {
        val nec = enc.encode(ProtocolCommand("NEC2", mapOf("D" to 1L, "F" to 2L)))
        assertEquals(108_000L, nec.repeat!!.total())
        assertEquals(216_000L, nec.first.total())
        val sony = enc.encode(ProtocolCommand("Sony20", mapOf("D" to 1L, "S" to 2L, "F" to 3L)))
        assertEquals(45_000L, sony.repeat!!.total())
        assertEquals(40000, sony.carrierHz)
        val rc6 = enc.encode(ProtocolCommand("RC6", mapOf("D" to 1L, "F" to 2L)))
        assertEquals(107_000L, rc6.repeat!!.total())
        assertEquals(36000, rc6.carrierHz)
        val jvc = enc.encode(ProtocolCommand("JVC", mapOf("D" to 3L, "F" to 23L)))
        assertEquals(59_080L, jvc.first.total())
        assertEquals(46_420L, jvc.repeat!!.total())
        assertEquals(37900, jvc.carrierHz)
        // Ending protocols: start + command + end in first, no repeat part.
        val bp = enc.encode(ProtocolCommand("Blaupunkt", mapOf("D" to 1L, "F" to 2L)))
        assertNull(bp.repeat)
        assertEquals(58000, enc.encode(ProtocolCommand("RCA", mapOf("D" to 1L, "F" to 2L))).carrierHz)
    }

    @Test
    fun rawPatternsAreCleaned() {
        // Zero durations merge their neighbours; a leading zero-length ON drops the leading OFF.
        assertArrayEquals(intArrayOf(1000, 600, 500, 20_000), IrpEncoder.cleanRawPattern(intArrayOf(500, 0, 500, 600, 500)))
        assertArrayEquals(intArrayOf(500, 600), IrpEncoder.cleanRawPattern(intArrayOf(0, 300, 500, 600)))
        // Odd length: trailing gap = longest gap clamped to 20..100 ms.
        assertArrayEquals(intArrayOf(9000, 45_000, 560, 45_000), IrpEncoder.cleanRawPattern(intArrayOf(9000, 45_000, 560)))
        assertArrayEquals(intArrayOf(9000, 150_000, 560, 100_000), IrpEncoder.cleanRawPattern(intArrayOf(9000, 150_000, 560)))
        assertTrue(iae { IrpEncoder.cleanRawPattern(intArrayOf(100, -5, 100, 100)) }.contains("negative"))
        assertTrue(iae { IrpEncoder.cleanRawPattern(IntArray(40) { 50_000 }) }.contains("limit"))
        val t = enc.encode(RawCommand(38000, intArrayOf(9000, 4500, 560), intArrayOf(9000, 2250, 560, 0)))
        assertEquals(38000, t.carrierHz)
        assertArrayEquals(intArrayOf(9000, 4500, 560, 20_000), t.first)
        assertArrayEquals(intArrayOf(9000, 2250, 560, 20_000), t.repeat)
        assertTrue(iae { enc.encode(RawCommand(0, intArrayOf(100, 100))) }.contains("carrier"))
        assertTrue(iae { enc.encode(RawCommand(38000, intArrayOf(0, 0))) }.contains("empty"))
    }

    @Test
    fun encoderIsThreadSafe() {
        val names = Protocols.canonical.toList()
        val expected = names.associateWith { n -> enc.encode(ProtocolCommand(n, TestUtil.randomParams(n, Random(n.hashCode()))), 1).first }
        val pool = Executors.newFixedThreadPool(8)
        val futures = (0 until 8).map {
            pool.submit<Boolean> {
                names.shuffled().all { n -> enc.encode(ProtocolCommand(n, TestUtil.randomParams(n, Random(n.hashCode()))), 1).first.contentEquals(expected[n]) }
            }
        }
        assertTrue(futures.all { it.get(30, TimeUnit.SECONDS) })
        pool.shutdown()
    }

    @Test
    fun encodingIsFast() {
        val cmds = listOf("NEC1", "RC5", "Sony12", "Panasonic", "RC6", "NECx2").map { ProtocolCommand(it, TestUtil.randomParams(it, Random(1))) }
        repeat(200) { cmds.forEach { enc.encode(it, 0) } }
        val t0 = System.nanoTime()
        repeat(2000) { cmds.forEach { enc.encode(it, it.hashCode()) } }
        val us = (System.nanoTime() - t0) / 1000.0 / (2000 * cmds.size)
        println("encode: ${"%.1f".format(us)} us per command")
        assertTrue("encode takes $us us", us < 500)
    }

    @Test
    fun prewarmParsesTheGivenProtocolsAndIgnoresUnknownNames() {
        assertEquals(3, Encoders.prewarm(listOf("nec", "RC6-6-20", "Kaseikyo", "NoSuchProtocol")))
        for (c in listOf("NEC1", "RC6-6-20", "Kaseikyo")) assertTrue(c, Protocols.isCompiled(c))
        val cmds = listOf(ProtocolCommand("Zenith", mapOf("D" to 1L, "F" to 2L, "S" to 5L)), RawCommand(38000, intArrayOf(500, 500)))
        assertEquals(1, Encoders.prewarmCommands(cmds))
        assertTrue(Protocols.isCompiled("Zenith"))
    }
}
