package app.infra.lib.ac

import app.infra.core.AcMode
import app.infra.core.AcState
import app.infra.core.RawCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Semantics of irregular tables, on a hand-built remote (independent of the bundled data). */
class TableAcRemoteTest {

    private val fans = listOf("auto", "low", "high")
    private val temps2 = IntArray(15) { 32 + 2 * it } // 16..30 C

    /**
     * COOL: fan x temperature, but (high, 30) missing. FAN: fan only (no temperature).
     * DRY: temperature only (no fan choice). Frame i is [1000 + i, 500].
     */
    private val remote: TableAcRemote = build(-1)

    private fun build(powerOn: Int): TableAcRemote = run {
        val frames = ArrayList<ByteArray>()
        val alphabet = IntArray(200) { if (it < 199) 1000 + it else 500 }
        fun frame(): Int {
            val i = frames.size
            frames += byteArrayOf(i.toByte(), 199.toByte())
            return i + 1
        }
        val off = frame() - 1
        val cool = IntArray(fans.size * temps2.size) { idx ->
            val fi = idx / temps2.size
            val ti = idx % temps2.size
            if (fi == 2 && ti == temps2.size - 1) 0 else frame()
        }
        val fan = IntArray(fans.size) { frame() }
        val dry = IntArray(temps2.size) { frame() }
        TableAcRemote(
            carrierHz = 38_000, alphabet = alphabet, frames = frames.toTypedArray(), fahrenheit = false,
            step2 = 2, temps2 = temps2, modes = listOf(AcMode.COOL, AcMode.DRY, AcMode.FAN), fans = fans,
            swings = emptyList(), offFrame = off, axes = intArrayOf(1 or 4, 4, 1),
            grids = arrayOf(cool, dry, fan), powerOnFrame = powerOn,
        )
    }

    @Test
    fun powerCommand() {
        val s = AcState(true, AcMode.COOL, 24f, "low", "")
        // no separate power frame: the state frame itself
        assertEquals(remote.commandFor(s), remote.powerCommand(true, s))
        assertEquals(remote.commandFor(s.copy(power = false)), remote.powerCommand(false, s))
        // separate power-on frame (here frame 0, the off frame, like a toggling power key)
        val toggle = build(0)
        val on = toggle.powerCommand(true, s) as RawCommand
        assertEquals(listOf(1000, TableAcRemote.POWER_ON_DELAY_US, 1024, 500), on.first.toList())
        assertEquals(toggle.commandFor(s.copy(power = false)), toggle.powerCommand(false, s))
        assertNull(toggle.powerCommand(true, s.copy(temperature = 30f, fan = "high")))
    }

    private fun id(s: AcState): Int = ((remote.commandFor(s) as RawCommand).first[0]) - 1000

    @Test
    fun basics() {
        assertEquals(AcState(true, AcMode.COOL, 24f, "auto", ""), remote.defaultState)
        assertEquals(16f, remote.minTemperature)
        assertEquals(30f, remote.maxTemperature)
        assertEquals(1f, remote.temperatureStep)
        assertEquals(0, id(remote.defaultState.copy(power = false)))
        assertEquals(15 * 3 - 1 + 15 + 3, remote.stateCount)
        val c = remote.commandFor(AcState(true, AcMode.COOL, 24f, "low", "")) as RawCommand
        assertEquals(38_000, c.carrierHz)
        assertEquals(listOf(1000 + 1 + 15 + 8, 500), c.first.toList())
    }

    @Test
    fun missingCellSnapsKeepingTemperature() {
        val s = AcState(true, AcMode.COOL, 30f, "high", "")
        assertNull(remote.commandFor(s))
        assertEquals(AcState(true, AcMode.COOL, 30f, "low", ""), remote.nearestValid(s))
    }

    @Test
    fun temperatureIsDontCareInFanMode() {
        val a = AcState(true, AcMode.FAN, 17f, "high", "")
        val b = a.copy(temperature = 29f)
        assertNotNull(remote.commandFor(a))
        assertEquals(id(a), id(b))
        assertEquals(a, remote.nearestValid(a))
        assertEquals(30f, remote.nearestValid(a.copy(temperature = 40f)).temperature)
        assertEquals(16f, remote.nearestValid(a.copy(temperature = Float.NaN)).temperature)
    }

    @Test
    fun fanIsDontCareInDryMode() {
        val a = AcState(true, AcMode.DRY, 20f, "high", "")
        assertEquals(id(a), id(a.copy(fan = "auto")))
        assertEquals(a, remote.nearestValid(a))
        assertEquals("auto", remote.nearestValid(a.copy(fan = "bogus")).fan)
    }

    @Test
    fun snapping() {
        // unknown mode -> default mode, temperature snapped, unknown fan -> default fan
        assertEquals(AcState(false, AcMode.COOL, 30f, "auto", ""),
            remote.nearestValid(AcState(false, AcMode.HEAT, 31.4f, "turbo", "x")))
        assertEquals(22f, remote.nearestValid(AcState(true, AcMode.COOL, 21.6f, "low", "")).temperature)
        assertNull(remote.commandFor(AcState(true, AcMode.COOL, 21.5f, "low", "")))
        assertNull(remote.commandFor(AcState(true, AcMode.HEAT, 21f, "low", "")))
        assertNull(remote.commandFor(AcState(true, AcMode.COOL, 21f, "mid", "")))
        for (s in remote.allStates()) assertEquals(s, remote.nearestValid(s))
        assertEquals(30f, remote.nearestValid(AcState(true, AcMode.COOL, Float.POSITIVE_INFINITY, "low", "")).temperature)
        assertEquals(16f, remote.nearestValid(AcState(true, AcMode.COOL, Float.NEGATIVE_INFINITY, "low", "")).temperature)
    }
}
