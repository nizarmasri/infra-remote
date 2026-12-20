package app.infra.remote.ui.add

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import app.infra.ir.Encoders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalMatchTest {

    private val enc = Encoders.default

    private fun nec(d: Long, f: Long, s: Long? = null) =
        ProtocolCommand("NEC1", buildMap { put("D", d); put("F", f); if (s != null) put("S", s) })

    /** [c] rendered and stored as a raw capture, every duration scaled by [scale]. */
    private fun raw(c: IrCommand, scale: Double = 1.0, carrier: Int? = null, press: Int = 0, times: Int = 1): RawCommand {
        val t = enc.encode(c, press)
        val one = t.first.map { (it * scale).toInt() }
        return RawCommand(carrier ?: t.carrierHz, IntArray(one.size * times) { one[it % one.size] })
    }

    @Test
    fun durationAndCarrierTolerance() {
        assertTrue(SignalMatch.close(560, 680)) // 120 µs: within 150 µs
        assertTrue(SignalMatch.close(4500, 5300)) // 800 µs: within 20 %
        assertFalse(SignalMatch.close(560, 1690)) // NEC 0 vs 1 bit
        assertTrue(SignalMatch.sameCarrier(38000, 36000))
        assertFalse(SignalMatch.sameCarrier(38000, 56000))
        assertFalse(SignalMatch.sameCarrier(0, 38000))
    }

    @Test
    fun framesDropTheFinalGapRepeatsAndMarkers() {
        val frame = intArrayOf(2400, 600, 1200, 600, 600, 25000)
        val one = intArrayOf(2400, 600, 1200, 600, 600)
        assertEquals(listOf(one.toList()), SignalMatch.frames(frame).map { it.toList() })
        val thrice = frame + frame + frame.copyOf().also { it[5] = 90000 } // last gap differs: ignored
        assertEquals(listOf(one.toList()), SignalMatch.frames(thrice).map { it.toList() })
        val withMarker = frame + intArrayOf(9000, 2250, 560, 96000) // a short repeat marker
        assertEquals(listOf(one.toList()), SignalMatch.frames(withMarker).map { it.toList() })
        val twoFrames = frame + intArrayOf(2400, 600, 600, 600, 600, 600, 600, 600, 1200, 25000)
        assertEquals(2, SignalMatch.frames(twoFrames).size)
    }

    @Test
    fun aSingleCapturedFrameMatchesTheEncodersFramePlusRepeats() {
        val ids = RenderedSignalIds(enc)
        val p = nec(4, 8)
        val t = enc.encode(p)
        val firstGap = (1 until t.first.size step 2).first { t.first[it] >= SignalMatch.FRAME_GAP_US }
        val single = RawCommand(t.carrierHz, t.first.copyOf(firstGap + 1)) // one frame as a capture holds it
        assertEquals(ids(p), ids(single))
        // NECx1 and NECx2 differ only in how a held key repeats: the same first frame.
        val x1 = ProtocolCommand("NECx1", mapOf("D" to 14L, "F" to 11L, "S" to 14L))
        val x2 = ProtocolCommand("NECx2", mapOf("D" to 14L, "F" to 11L, "S" to 14L))
        assertEquals(ids(x1), ids(x2))
    }

    @Test
    fun multiFrameSignalsCompareEveryFrame() {
        val ids = RenderedSignalIds(enc)
        val header = intArrayOf(3500, 1700, 450, 1300, 450, 400, 450, 400, 450, 1300, 450, 30000)
        fun state(bit: Int) = RawCommand(38000, header + intArrayOf(3500, 1700, 450, 400, 450, if (bit == 1) 1300 else 400, 450, 1300, 450, 400, 450, 30000))
        assertNotEquals(ids(state(0)), ids(state(1))) // same header frame, different state frame
        assertEquals(ids(state(1)), ids(state(1)))
    }

    @Test
    fun rawCaptureMatchesProtocolParameters() {
        val ids = RenderedSignalIds(enc)
        val p = nec(4, 8)
        assertEquals(ids(p), ids(raw(p)))
        assertEquals(ids(p), ids(raw(p, scale = 1.08))) // slightly different timings
        assertEquals(ids(p), ids(raw(p, carrier = 36000)))
        assertEquals(ids(p), ids(raw(p, times = 3))) // the same frame captured three times
        assertNotEquals(ids(p), ids(nec(4, 9)))
        assertNotEquals(ids(p), ids(raw(p, carrier = 56000)))
    }

    @Test
    fun aliasesAndDefaultedParametersAreTheSameSignal() {
        val ids = RenderedSignalIds(enc)
        val p = nec(4, 8)
        assertEquals(ids(p), ids(ProtocolCommand("NEC", mapOf("D" to 4L, "F" to 8L))))
        assertEquals(ids(p), ids(nec(4, 8, s = 255L - 4L))) // NEC1's default subdevice, spelled out
        assertNotEquals(ids(p), ids(nec(4, 8, s = 7L)))
    }

    @Test
    fun eitherToggleStateMatches() {
        val ids = RenderedSignalIds(enc)
        val rc5 = ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 12L))
        assertEquals(ids(rc5), ids(raw(rc5, press = 1)))
        assertEquals(ids(rc5), ids(raw(rc5, press = 0)))
    }

    @Test
    fun unencodableCommandsGetTheirOwnIds() {
        val ids = RenderedSignalIds(enc)
        val bad1 = ProtocolCommand("NoSuchProtocol", mapOf("F" to 1L))
        val bad2 = ProtocolCommand("NoSuchProtocol", mapOf("F" to 2L))
        assertNotEquals(ids(bad1), ids(bad2))
        assertEquals(ids(bad1), ids(bad1))
    }

    @Test
    fun theSessionCountsAndSkipsByRenderedSignal() {
        val ids = RenderedSignalIds(enc)
        val power = nec(4, 8)
        val t = enc.encode(power)
        val gap = (1 until t.first.size step 2).first { t.first[it] >= SignalMatch.FRAME_GAP_US }
        val captured = RawCommand(t.carrierHz, t.first.copyOf(gap + 1).map { (it * 1.05).toInt() }.toIntArray())
        fun remote(p: IrCommand) = ButtonRemote(listOf(RemoteButton(Keys.POWER, "Power", p), RemoteButton(Keys.VOL_UP, "Vol +", nec(4, 2)), RemoteButton(Keys.VOL_DOWN, "Vol −", nec(4, 3))))
        val probes = listOf(remote(power), remote(captured), remote(nec(4, 9))).map { Probes.of(it, DeviceCategory.TV, ids = ids) }
        val s = PairingSession(probes.size)
        probes.forEachIndexed { i, p -> s.resolve(i, p) }
        assertEquals(2, (s.view as PairingView.Power).total) // protocol + capture of the same signal count once
        s.answerNo()
        assertEquals(2, (s.view as PairingView.Power).index) // the capture is skipped with its twin
    }

    @Test
    fun repeatsWithShortGapsCollapseInsideAFrame() {
        val sub = intArrayOf(2400, 600, 1200, 600, 600, 600, 1200, 600, 600)
        val tripled = sub + 8000 + sub + 8000 + sub // gaps below FRAME_GAP_US: one frame
        assertEquals(listOf(sub.toList()), SignalMatch.frames(tripled + 30000).map { it.toList() })
        val equalBits = IntArray(11) { 889 } // a run of equal durations never collapses
        assertEquals(11, SignalMatch.collapse(equalBits).size)
    }

    /** An AC whose power key is a separate frame (the coordinator's case): pairing must use powerCommand. */
    private class SeparatePowerAc : AcRemote {
        override val fahrenheit = false
        override val minTemperature = 16f
        override val maxTemperature = 30f
        override val temperatureStep = 1f
        override val modes = listOf(AcMode.COOL)
        override val fans = listOf("auto")
        override val swings = emptyList<String>()
        override val defaultState = AcState(false, AcMode.COOL, 24f, "auto", "")
        override fun commandFor(state: AcState): IrCommand =
            ProtocolCommand("NEC1", mapOf("D" to 1L, "F" to (state.temperature.toLong() + if (state.power) 100 else 0)))
        override fun powerCommand(on: Boolean, state: AcState): IrCommand =
            ProtocolCommand("NEC1", mapOf("D" to 2L, "F" to if (on) 1L else 0L))
        override fun nearestValid(state: AcState) = state.copy(temperature = state.temperature.coerceIn(minTemperature, maxTemperature))
    }

    @Test
    fun statefulAcProbesUsePowerCommand() {
        val ac = SeparatePowerAc()
        val ids = RenderedSignalIds(enc)
        val p = Probes.of(ac, DeviceCategory.AC, ids = ids)!!
        val on = ac.powerCommand(true, ac.defaultState.copy(power = true))
        assertEquals(on, p.test)
        assertEquals(ac.powerCommand(false, ac.defaultState.copy(power = true)), p.off)
        assertEquals(ids(on), p.signal)
        // Temperature keys keep commandFor.
        assertEquals(listOf(ac.commandFor(ac.defaultState.copy(power = true, temperature = 23f)), ac.commandFor(ac.defaultState.copy(power = true, temperature = 25f))), p.confirm.map { it.command })
    }

    @Test
    fun keysThatDifferOnlySlightlyStayApart() {
        val ids = RenderedSignalIds(enc)
        // RECS80: the second half of F=19's frame equals its first half; that is not a repeat.
        assertNotEquals(ids(ProtocolCommand("RECS80", mapOf("D" to 3L, "F" to 19L))), ids(ProtocolCommand("RECS80", mapOf("D" to 3L, "F" to 51L))))
        // XMP: nibble values are 137 µs apart; two parameter sets are compared tightly.
        val a = ProtocolCommand("XMP-1", mapOf("D" to 12L, "S" to 3L, "F" to 20L))
        val b = ProtocolCommand("XMP-1", mapOf("D" to 12L, "S" to 3L, "F" to 21L))
        assertNotEquals(ids(a), ids(b))
    }

    @Test
    fun capturesOfFineStepProtocolsKeepNeighbouringCodesApart() {
        val ids = RenderedSignalIds(enc)
        val a = ProtocolCommand("XMP-1", mapOf("D" to 12L, "S" to 3L, "F" to 20L))
        val b = ProtocolCommand("XMP-1", mapOf("D" to 12L, "S" to 3L, "F" to 21L))
        assertNotEquals(ids(raw(a)), ids(raw(b))) // two captures, one nibble step apart
        assertNotEquals(ids(a), ids(raw(b)))
        assertEquals(ids(a), ids(raw(a, scale = 1.07))) // a capture running 7 % slow is still the same key
        // Receiver jitter: ±80 µs on every duration still matches.
        val t = enc.encode(nec(4, 8))
        val jittered = RawCommand(t.carrierHz, IntArray(t.first.size) { t.first[it] + if (it % 3 == 0) 80 else -60 })
        assertEquals(ids(nec(4, 8)), ids(jittered))
        // A source whose spaces are all 150 µs shorter (receiver skew) is still the same signal.
        val skewed = RawCommand(t.carrierHz, IntArray(t.first.size) { if (it % 2 == 1) t.first[it] - 150 else t.first[it] + 40 })
        assertEquals(ids(nec(4, 8)), ids(skewed))
    }

    /** A table whose default sits at the top of its range: only the − direction exists. */
    private class EdgeAc : AcRemote {
        override val fahrenheit = false
        override val minTemperature = 18f
        override val maxTemperature = 24f
        override val temperatureStep = 1f
        override val modes = listOf(AcMode.COOL)
        override val fans = listOf("auto")
        override val swings = emptyList<String>()
        override val defaultState = AcState(false, AcMode.COOL, 24f, "auto", "")
        override fun commandFor(state: AcState): IrCommand =
            ProtocolCommand("NEC1", mapOf("D" to 1L, "F" to (state.temperature.toLong() + if (state.power) 100 else 0)))
        override fun nearestValid(state: AcState) = state.copy(temperature = state.temperature.coerceIn(minTemperature, maxTemperature))
    }

    @Test
    fun aStatefulAcAtTheEdgeOfItsRangeStillGetsAConfirmStep() {
        val p = Probes.of(EdgeAc(), DeviceCategory.AC)!!
        assertEquals(listOf(Keys.TEMP_DOWN), p.confirm.map { it.key })
        assertTrue(p.hasConfirm)
        assertEquals(AcState(true, AcMode.COOL, 24f, "auto", ""), p.onState)
    }

    @Test
    fun aCaptureOfOneXmpCodeDoesNotMatchTheNextCodesParameters() {
        // The review's case: a capture identical to XMP{D=1,S=2,F=30} against the parameters of F=31 (and 45/46).
        for (proto in listOf("XMP", "XMP-1")) for (f in listOf(30L, 45L)) {
            val ids = RenderedSignalIds(enc)
            val a = ProtocolCommand(proto, mapOf("D" to 1L, "S" to 2L, "F" to f))
            val b = ProtocolCommand(proto, mapOf("D" to 1L, "S" to 2L, "F" to f + 1))
            assertNotEquals("$proto F=$f", ids(raw(a)), ids(b))
            assertEquals("$proto F=$f", ids(raw(a)), ids(a))
        }
    }
}

