package app.infra.remote.ui.ac

import app.infra.core.AcMode
import app.infra.core.AcState
import app.infra.core.DeviceCategory
import app.infra.core.sample.SampleLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AcModelTest {

    private fun model(name: String) = AcModel(AcFixtures.byName.getValue(name) as app.infra.core.AcRemote)

    @Test
    fun newRemoteStartsOffCoolAt24AutoSwingOff() {
        val m = model("gree")
        val s = m.initial()
        assertFalse(s.power)
        assertEquals(AcState(true, AcMode.COOL, 24f, "auto", "off"), s.state)
        assertNotNull(m.command(s))
    }

    @Test
    fun fahrenheitRemoteStartsAt75() {
        val m = model("fahrenheit")
        assertEquals(75f, m.initial().state.temperature)
    }

    @Test
    fun stepsClampPerModeRange() {
        val m = model("daikin")
        var s = m.restore(AcState(true, AcMode.COOL, 31f, "auto", "off"))
        s = m.step(s, true)
        assertEquals(32f, s.state.temperature)
        assertNull("max of cool is 32", m.view(s).up)
        assertEquals(s, m.step(s, true))
        // Heat goes down to 10; cool stops at 18.
        s = m.restore(AcState(true, AcMode.COOL, 18f, "auto", "off"))
        assertNull(m.view(s).down)
        s = m.setMode(s, AcMode.HEAT)
        assertEquals(18f, s.state.temperature)
        repeat(20) { s = m.step(s, false) }
        assertEquals(10f, s.state.temperature)
        assertNull(m.view(s).down)
    }

    @Test
    fun modeWithoutTemperatureDisablesRockerAndKeepsTheIntent() {
        val m = model("gree")
        var s = m.restore(AcState(true, AcMode.COOL, 21f, "high", "off"))
        s = m.setMode(s, AcMode.FAN)
        val v = m.view(s)
        assertFalse(v.tempMatters)
        assertNull(v.up)
        assertNull(v.down)
        assertEquals(s, m.step(s, true))
        s = m.setMode(s, AcMode.COOL)
        assertEquals(21f, s.state.temperature)
        assertEquals("high", s.state.fan)
    }

    @Test
    fun fanModeHasNoTemperatureEvenWhenTheTableCarriesIt() {
        // QA m14: the real Gree table encodes the temperature in Fan mode; the UI must still show a dash.
        val m = AcModel(FakeAc())
        var s = m.togglePower(m.initial())
        s = m.setMode(s, AcMode.FAN)
        val v = m.view(s)
        assertFalse(v.tempMatters)
        assertNull(v.up)
        assertNull(v.down)
        assertEquals(s, m.step(s, true))
        assertEquals(24f, s.state.temperature)
        assertEquals(FakeAc().commandFor(s.state.copy(power = true)), m.command(s))
        s = m.setMode(s, AcMode.COOL)
        assertTrue(m.view(s).tempMatters)
        assertEquals(24f, s.state.temperature)
    }

    @Test
    fun fanThatDoesNotMatterIsDisabledAndRestoredLater() {
        val m = model("gree")
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "high", "off"))
        s = m.setMode(s, AcMode.DRY)
        val v = m.view(s)
        assertNull("dry has no fan choice", v.selectedFan)
        assertTrue(v.fans.none { it.enabled })
        s = m.setMode(s, AcMode.COOL)
        assertEquals("high", s.state.fan)
    }

    @Test
    fun missingCellsAreSkippedNotBouncedBack() {
        val m = model("holes")
        var s = m.restore(AcState(true, AcMode.COOL, 22f, "auto", "off"))
        s = m.step(s, true)
        assertEquals("23 is missing in cool", 24f, s.state.temperature)
        s = m.step(s, false)
        assertEquals(22f, s.state.temperature)
    }

    @Test
    fun fanMissingAtThisTemperatureIsDisabledAndNeverMovesTheTemperature() {
        val m = model("holes")
        var s = m.restore(AcState(true, AcMode.COOL, 29f, "auto", "off"))
        // "high" exists only up to 27: not offered at 29 (the temperature is kept, the option disabled).
        assertFalse(m.view(s).fans.first { it.token == "high" }.enabled)
        s = m.step(s, false); s = m.step(s, false)
        assertEquals(27f, s.state.temperature)
        assertTrue(m.view(s).fans.first { it.token == "high" }.enabled)
        s = m.setFan(s, "high")
        assertEquals("high", s.state.fan)
        assertEquals(27f, s.state.temperature)
        // In heat, turbo has no cell at all: disabled.
        val h = m.setMode(s, AcMode.HEAT)
        assertFalse(m.view(h).fans.first { it.token == "turbo" }.enabled)
    }

    @Test
    fun powerCommandUsesTheRemotesOverride() {
        val m = AcModel(AcFixtures.toggle)
        val on = m.togglePower(m.initial())
        assertEquals(AcFixtures.toggle.powerCommand(true, on.state), m.powerCommand(on))
        assertNotEquals("the state frame differs from the toggle frame", m.command(on), m.powerCommand(on))
        val g = AcModel(AcFixtures.gree)
        val gOn = g.togglePower(g.initial())
        assertEquals(g.command(gOn), g.powerCommand(gOn))
    }

    @Test
    fun stepKeepsFanIntentAcrossAGap() {
        val m = model("holes")
        var s = m.restore(AcState(true, AcMode.COOL, 27f, "high", "off"))
        s = m.step(s, true)
        assertEquals(28f, s.state.temperature)
        assertNotEquals("high is missing above 27", "high", s.state.fan)
        s = m.step(s, false)
        assertEquals(27f, s.state.temperature)
        assertEquals("the intent comes back", "high", s.state.fan)
    }

    @Test
    fun temperatureStepKeepsTheFanAcrossAHoleForThatFan() {
        // Like daikin/sc67eoc4 heat: at 27 only "quiet" exists.
        val m = AcModel(
            FakeAc(
                modes = listOf(AcMode.COOL, AcMode.HEAT), fans = listOf("auto", "quiet", "low", "high"),
                hole = { md, t, f, _ -> md == AcMode.HEAT && t == 27f && f != "quiet" },
            ),
        )
        var s = m.restore(AcState(true, AcMode.HEAT, 26f, "auto", ""))
        s = m.step(s, true)
        assertEquals(28f, s.state.temperature)
        assertEquals("auto", s.state.fan)
        s = m.step(s, false)
        assertEquals(26f, s.state.temperature)
        assertEquals("auto", s.state.fan)
        // Quiet itself steps through 27 normally.
        s = m.setFan(s, "quiet")
        s = m.step(s, true)
        assertEquals(27f, s.state.temperature)
        assertEquals("quiet", s.state.fan)
    }

    @Test
    fun temperatureStepFallsBackOnlyWhenNoSameFanTemperatureIsAhead() {
        // "high" exists only up to 27 in cool: stepping up from 27/high has to change the fan.
        val m = model("holes")
        var s = m.restore(AcState(true, AcMode.COOL, 27f, "high", "off"))
        s = m.step(s, true)
        assertEquals(28f, s.state.temperature)
        assertNotEquals("high", s.state.fan)
    }

    @Test
    fun cellsThatSendTheOffFrameAreNotStates() {
        val bad = FakeAc(offAlias = { md, t, f, _ -> md == AcMode.COOL && t == 25f && f == "auto" })
        val m = AcModel(bad)
        assertFalse(m.isValid(AcState(true, AcMode.COOL, 25f, "auto", "")))
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "auto", ""))
        s = m.step(s, true)
        assertEquals("25/auto is skipped", 26f, s.state.temperature)
        assertEquals("auto", s.state.fan)
        assertNotEquals(bad.commandFor(s.state.copy(power = false)), m.command(s))
    }

    @Test
    fun independentSwingChips() {
        val m = model("gree")
        assertEquals(SwingKind.TOGGLE_VH, m.swingKind)
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "auto", "off"))
        s = m.toggleSwingAxis(s, true)
        assertEquals("vertical", s.state.swing)
        s = m.toggleSwingAxis(s, false)
        assertEquals("both", s.state.swing)
        s = m.toggleSwingAxis(s, true)
        assertEquals("horizontal", s.state.swing)
        val v = m.view(s)
        assertFalse(v.swingV)
        assertTrue(v.swingH)
    }

    @Test
    fun swingClassification() {
        assertEquals(SwingKind.NONE, AcModel.classifySwing(emptyList()))
        assertEquals(SwingKind.NONE, AcModel.classifySwing(listOf("off")))
        assertEquals(SwingKind.TOGGLE_ONE, AcModel.classifySwing(listOf("off", "on")))
        assertEquals(SwingKind.TOGGLE_ONE, AcModel.classifySwing(listOf("off", "vertical")))
        assertEquals(SwingKind.TOGGLE_VH, AcModel.classifySwing(listOf("off", "vertical", "horizontal", "both")))
        assertEquals(SwingKind.TOGGLE_VH, AcModel.classifySwing(listOf("off", "vertical", "horizontal")))
        assertEquals(SwingKind.SEGMENTS, AcModel.classifySwing(listOf("off", "vertical", "horizontal", "swing")))
        assertEquals(SwingKind.SEGMENTS, AcModel.classifySwing(listOf("on", "auto")))
        assertEquals(SwingKind.SEGMENTS, AcModel.classifySwing(listOf("off", "auto", "top", "middle", "bottom")))
    }

    @Test
    fun halfDegreeSteps() {
        val m = model("half")
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "auto", "off"))
        s = m.step(s, true)
        assertEquals(24.5f, s.state.temperature)
    }

    @Test
    fun restoreSnapsStaleValues() {
        val m = model("gree")
        val s = m.restore(AcState(false, AcMode.HEAT, 99f, "ludicrous", "sideways"))
        assertFalse(s.power)
        assertEquals(AcMode.HEAT, s.state.mode)
        assertEquals(30f, s.state.temperature)
        assertTrue(m.isValid(s.state))
    }

    @Test
    fun codecRoundTrip() {
        val st = AcState(true, AcMode.DRY, 22.5f, "quiet", "top")
        assertEquals(st, AcCodec.decode(AcCodec.encode(st)))
        assertNull(AcCodec.decode("2|1|cool|24|auto|off"))
        assertNull(AcCodec.decode("garbage"))
        assertNull(AcCodec.decode(null))
    }

    @Test
    fun reopenedRemoteShowsExactlyWhatItShowed() {
        // R3-AC1: fan Auto exists only with swing off. Choosing it moves the swing to off while the intent keeps "on";
        // re-deriving from the intent alone (v1 data) would reopen as low/on.
        val remote = FakeAc(swings = listOf("off", "on"), hole = { _, _, f, w -> f == "auto" && w == "on" })
        val m = AcModel(remote)
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "low", "on"))
        s = m.setFan(s, "auto")
        assertEquals("auto", s.state.fan)
        assertEquals("off", s.state.swing)
        assertEquals("on", s.intent.swing)
        val text = AcCodec.encode(s)!!
        assertTrue(text.startsWith("2|"))
        val reopened = m.restore(AcCodec.decodeSaved(text))
        assertEquals(s.state, reopened.state)
        assertEquals(s.power, reopened.power)
        assertEquals(s.intent, reopened.intent)
        // Old (v1) saved data still loads, snapped from the intent.
        val old = m.restore(AcCodec.decodeSaved(AcChecks.v1(s.intent)))
        assertTrue(m.isValid(old.state))
        assertEquals(s.intent, old.intent)
        // A saved state the code set no longer has falls back to the intent.
        val gone = m.restore(AcCodec.decodeSaved(AcCodec.encode(s.intent, shown = s.state.copy(fan = "auto", swing = "on"))))
        assertTrue(m.isValid(gone.state))
    }

    @Test
    fun fanModeOffersFansThatExistOnlyAtOtherTemperatures() {
        // R3-AC2: in Fan mode fan Low exists only at 26 and above; entering Fan mode from Cool 20 must still offer it,
        // and choosing it takes the state nearest the stored temperature (the rocker stays off).
        val remote = FakeAc(hole = { md, t, f, _ -> md == AcMode.FAN && f == "low" && t < 26f })
        val m = AcModel(remote)
        var s = m.restore(AcState(true, AcMode.COOL, 20f, "auto", ""))
        s = m.setMode(s, AcMode.FAN)
        val v = m.view(s)
        assertTrue(v.fans.first { it.token == "low" }.enabled)
        s = m.setFan(s, "low")
        assertEquals("low", s.state.fan)
        assertEquals(26f, s.state.temperature)
        assertEquals(20f, s.intent.temperature)
        assertFalse(m.view(s).tempMatters)
        s = m.setMode(s, AcMode.COOL)
        assertEquals(20f, s.state.temperature)
    }

    @Test
    fun invariantsHoldOnEveryFixtureAndTheSample() {
        val remotes = AcFixtures.byName.values.filterIsInstance<app.infra.core.AcRemote>() +
            listOf("smp-daikin-1", "smp-gree-1").map { SampleLibrary().load(DeviceCategory.AC, it) as app.infra.core.AcRemote }
        for ((i, r) in remotes.withIndex()) {
            val m = AcModel(r)
            AcChecks.walk(m, m.initial(), 600, Random(i), "fixture $i")
            AcChecks.walk(m, m.restore(r.defaultState), 300, Random(100 + i), "fixture $i default")
        }
    }
}
