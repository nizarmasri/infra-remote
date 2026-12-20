package app.infra.remote.ui.ac

import app.infra.core.ButtonRemote
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.R
import app.infra.remote.data.TempUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcTextTest {

    private fun d(t: Float, f: Boolean, step: Float, unit: TempUnit) = AcUnits.display(t, f, step, unit).text

    @Test
    fun celsiusNative() {
        assertEquals("24", d(24f, false, 1f, TempUnit.CELSIUS))
        assertEquals("24.5", d(24.5f, false, 0.5f, TempUnit.CELSIUS))
        assertEquals("75", d(24f, false, 1f, TempUnit.FAHRENHEIT)) // 75.2
        assertEquals("61", d(16f, false, 1f, TempUnit.FAHRENHEIT)) // 60.8
        assertEquals("86", d(30f, false, 1f, TempUnit.FAHRENHEIT))
    }

    @Test
    fun halfCelsiusShownInFahrenheitUsesHalfDegrees() {
        assertEquals("63.5", d(17.5f, false, 0.5f, TempUnit.FAHRENHEIT))
        assertEquals("64.5", d(18f, false, 0.5f, TempUnit.FAHRENHEIT))
    }

    @Test
    fun fahrenheitNative() {
        assertEquals("72", d(72f, true, 1f, TempUnit.FAHRENHEIT))
        assertEquals("22", d(72f, true, 1f, TempUnit.CELSIUS)) // 22.2
        assertEquals("23", d(73f, true, 1f, TempUnit.CELSIUS)) // 22.8
        assertEquals("23.5", d(74f, true, 1f, TempUnit.CELSIUS)) // 23.3
        assertEquals("16", d(61f, true, 2f, TempUnit.CELSIUS)) // 16.1, 2 °F steps are whole degrees
    }

    @Test
    fun consecutiveNativeValuesNeverCollide() {
        for ((f, step, range) in listOf(
            Triple(false, 1f, 10..32), Triple(false, 0.5f, 10..32), Triple(true, 1f, 55..95), Triple(true, 2f, 54..96),
        )) for (unit in TempUnit.entries) {
            var prev: String? = null
            var t = range.first.toFloat()
            while (t <= range.last) {
                val s = d(t, f, step, unit)
                assertNotEquals("$t f=$f step=$step $unit", prev, s)
                prev = s
                t += step
            }
        }
    }

    @Test
    fun labels() {
        assertEquals(R.string.ac_fan_auto, AcLabels.fanRes("auto"))
        assertEquals(R.string.ac_fan_mid, AcLabels.fanRes("medium"))
        assertNull(AcLabels.fanRes("breeze"))
        assertTrue(AcLabels.isLevel("3"))
        assertFalse(AcLabels.isLevel("turbo"))
        assertEquals("Fan low", AcLabels.capitalise("fan_low"))
        assertEquals("Up off", AcLabels.capitalise("up off"))
        assertEquals(R.string.ac_swing_v, AcLabels.swingRes("vertical"))
        // Design QA D11: positions never reuse the fan words; "on" is the moving option.
        assertEquals(R.string.ac_swing_pos_upper, AcLabels.swingRes("high"))
        assertEquals(R.string.ac_swing_pos_lower, AcLabels.swingRes("low"))
        assertEquals(R.string.ac_swing_pos_top, AcLabels.swingRes("top"))
        assertEquals(R.string.ac_swing_pos_middle, AcLabels.swingRes("middle"))
        assertEquals(R.string.ac_swing_pos_bottom, AcLabels.swingRes("bottom"))
        assertEquals(R.string.ac_swing_moving, AcLabels.swingRes("on"))
        assertEquals(R.string.ac_swing_moving, AcLabels.swingRes("on", listOf("on", "auto", "top", "high", "middle", "low", "bottom")))
        assertEquals(R.string.cd_on, AcLabels.swingRes("on", listOf("off", "on", "off eco", "on eco")))
        // QA p2: Mitsubishi Electric's moving option is "vertical" next to positions.
        assertEquals(R.string.ac_swing_moving, AcLabels.swingRes("vertical", listOf("auto", "vertical", "top", "high", "middle", "low", "bottom")))
        assertEquals(R.string.ac_swing_v, AcLabels.swingRes("vertical", listOf("off", "vertical", "horizontal", "swing")))
    }

    private fun b(key: String, label: String = Keys.label(key) ?: key) = RemoteButton(key, label, FakeAc.frame(label.hashCode()))

    @Test
    fun shortSetsKeepThePlainGrid() {
        val l = AcPresets.layout(AcFixtures.simple)
        val secs = AcPresets.sections(l)
        assertEquals(1, secs.size)
        assertNull(secs[0].title)
        assertEquals(l.presets, secs[0].presets)
    }

    @Test
    fun longSetsAreGroupedByMode() {
        val labels = listOf("Cool 18°", "Cool 23.5°", "Cool 19°", "Dry 18°", "Fan mode", "Heat 31°", "Heat 15.5°", "Heat 20°",
            "Cool 16° turbo", "Fan low", "Fan 2", "Swing position 1", "Swing H on", "16°", "17°", "Eco on", "Capacity 40%")
        val l = AcPresets.layout(ButtonRemote(listOf(b(Keys.POWER_OFF), b(Keys.POWER_ON)) + labels.map { b("", it) }))
        val secs = AcPresets.sections(l)
        val titles = secs.map { it.title }
        assertEquals(listOf(null, R.string.ac_mode_cool, R.string.ac_mode_heat, R.string.ac_mode_dry, R.string.settings_temp,
            R.string.ac_fan, R.string.ac_swing, R.string.more_sec_other), titles)
        assertEquals(listOf("Power on", "Fan mode"), secs[0].presets.map { it.label.text })
        assertEquals(listOf("18°", "19°", "23.5°"), secs[1].presets.map { it.face })
        assertEquals(listOf("Cool 18°", "Cool 19°", "Cool 23.5°"), secs[1].presets.map { it.label.text })
        assertTrue(secs[1].temperatures)
        assertEquals(listOf("15.5°", "20°", "31°"), secs[2].presets.map { it.face })
        assertTrue(secs[2].temperatures)
        assertEquals(listOf("Low", "2"), secs[5].presets.map { it.face })
        assertEquals(listOf("Position 1", "H on"), secs[6].presets.map { it.face })
        assertEquals(listOf("Cool 16° turbo", "Eco on", "Capacity 40%"), secs[7].presets.map { it.label.text })
        assertNull(secs[7].presets[0].face)
        assertEquals(l.presets.size, secs.sumOf { it.presets.size })
    }

    @Test
    fun aSharedSuffixGetsItsOwnSection() {
        val labels = (16..21).map { "Cool $it° fan 1" } + (16..21).map { "Cool $it° fan 2" } + listOf("Cool 22°", "Dry")
        val secs = AcPresets.sections(AcPresets.layout(ButtonRemote(listOf(b(Keys.POWER_OFF)) + labels.map { b("", it) })))
        assertEquals(listOf(null, null, "fan 1", "fan 2"), secs.map { it.titleSuffix })
        assertEquals(listOf("22°"), secs[1].presets.map { it.face })
        assertEquals((16..21).map { "$it°" }, secs[2].presets.map { it.face })
        assertTrue(secs[2].temperatures)
    }

    @Test
    fun rawLabelsInSentenceCase() {
        assertEquals("Swing V pos1", AcLabels.sentence("Swing V Pos1"))
        assertEquals("Cool high", AcLabels.sentence("COOL HIGH"))
        assertEquals("Hda", AcLabels.sentence("hda"))
        assertEquals("Auto nanoex", AcLabels.sentence("auto nanoex"))
        assertEquals("AC mode", AcLabels.sentence("AC Mode"))
        assertEquals("Swing stop", AcLabels.sentence("SWING Stop"))
        assertEquals("1HR", AcLabels.sentence("1HR"))
        assertEquals(R.string.ac_swing_upper_middle, AcLabels.swingRes("mid high"))
        assertEquals(R.string.ac_swing_lower_middle, AcLabels.swingRes("mid low"))
    }

    @Test
    fun presetTemperaturesFollowTheUnit() {
        val f = TempUnit.FAHRENHEIT
        val c = TempUnit.CELSIUS
        assertEquals("61°", AcTempText.inUnit("16°", f))
        assertEquals("16°", AcTempText.inUnit("16°", c))
        assertEquals("Cool 72°", AcTempText.inUnit("Cool 22°", f))
        // R3-AC3: the text after the degree sign keeps its space, in both units.
        assertEquals("Cool 21° high", AcTempText.inUnit("Cool 21° high", c))
        assertEquals("Cool 70° high", AcTempText.inUnit("Cool 21° high", f))
        assertEquals("Cool 77° slow", AcTempText.inUnit("Cool 25° slow", f))
        assertEquals("Heat 28° fan1", AcTempText.inUnit("Heat 28° fan1", c))
        assertEquals("Cool 21° fan 2", AcTempText.inUnit("Cool 21° fan 2", c))
        assertEquals("70° cool", AcTempText.inUnit("21°C cool", f))
        assertEquals("70° cool", AcTempText.inUnit("21 °C cool", f))
        assertEquals("21° cool", AcTempText.inUnit("70° F cool", c))
        assertEquals("Temp heat 64°", AcTempText.inUnit("Temp heat 18c", f))
        assertEquals("Temp heat 18°", AcTempText.inUnit("Temp heat 18c", c))
        assertEquals("61°", AcTempText.inUnit("16 celcius", f))
        assertEquals("Cool 70° high", AcTempText.inUnit("Cool 21 high", f))
        assertEquals("Cool 61° fan1", AcTempText.inUnit("Cool 16 fan1", f))
        assertEquals("20°", AcTempText.inUnit("68 degrees", c))
        assertEquals("16.5°", AcTempText.inUnit("62°", c))
        assertEquals("62°", AcTempText.inUnit("62°", f))
        assertEquals("64°", AcTempText.inUnit("17.5°", f))
        // Not temperatures: left alone.
        for (t in listOf("Capacity 40", "Swing V pos1", "Fan 1", "Auto 0", "Temp 14", "Sleep 10h", "Power24", "Timer-24h", "40percent", "22 fan 1 on"))
            assertEquals(t, AcTempText.inUnit(t, f))
        // °F presets shown in °C stay distinct.
        val shown = (61..86).map { AcTempText.inUnit("$it°", c) }
        assertEquals(shown.size, shown.toSet().size)
    }

    @Test
    fun presetGlyphsAreNeverWrong() {
        assertEquals(R.drawable.ic_swing_horizontal, AcPresets.glyph(b("", "Swing H On")))
        assertEquals(R.drawable.ic_swing_horizontal, AcPresets.glyph(b("", "Vane width")))
        assertEquals(R.drawable.ic_swing_vertical, AcPresets.glyph(b("", "Swing V Pos1")))
        assertEquals(R.drawable.ic_swing_vertical, AcPresets.glyph(b("", "Swing")))
        assertNull(AcPresets.glyph(b("", "Capacity 40")))
        assertNull(AcPresets.glyph(b("", "Wind max")))
    }

    @Test
    fun simpleLayoutOfTheMockup() {
        val l = AcPresets.layout(AcFixtures.simple)
        assertTrue(l.powerIsOff)
        assertFalse(l.hasRocker)
        assertEquals(
            listOf(R.string.acs_preset_cool_high, R.string.acs_preset_cool_low, R.string.acs_preset_heat_high, R.string.acs_preset_heat_low, R.string.acs_preset_dry, R.string.acs_preset_fan),
            l.presets.map { it.label.res },
        )
        assertEquals(listOf(R.drawable.ic_cool, R.drawable.ic_cool, R.drawable.ic_heat, R.drawable.ic_heat, R.drawable.ic_dry, R.drawable.ic_fan), l.presets.map { it.glyph })
    }

    @Test
    fun simpleLayoutWithToggleAndTempPair() {
        val l = AcPresets.layout(ButtonRemote(listOf(b(Keys.POWER), b(Keys.TEMP_UP), b(Keys.TEMP_DOWN), b("", "Mode"), b(Keys.FAN_SPEED))))
        assertFalse(l.powerIsOff)
        assertTrue(l.hasRocker)
        assertEquals(listOf("Mode", "Fan speed"), l.presets.map { it.label.text })
        assertEquals(listOf(null, R.drawable.ic_fan_speed), l.presets.map { it.glyph })
    }

    @Test
    fun loneTempKeyStaysAPreset() {
        val l = AcPresets.layout(ButtonRemote(listOf(b(Keys.POWER_OFF), b(Keys.TEMP_UP), b("", "Heat 23°"))))
        assertFalse(l.hasRocker)
        assertEquals(listOf("Temp +", "Heat 23°"), l.presets.map { it.label.text })
        assertEquals(listOf(R.drawable.ic_plus, R.drawable.ic_heat), l.presets.map { it.glyph })
    }

    @Test
    fun simpleLastSentGoesBackWhenThePressFails() {
        var now = 0L
        val u = SimpleUndo { now }
        u.recorded("Cool 24") // "Cool 24" was shown, then "Heat 26" pressed
        now += 100
        assertEquals("Cool 24", u.failed()?.value)
        assertEquals("one failure, one undo", null, u.failed())
        // Two quick presses, the second fails: the first may have failed too, so back to before both.
        u.recorded(null); now += 200; u.recorded("Heat 26"); now += 100
        val both = u.failed()
        assertEquals(true, both != null)
        assertEquals(null, both?.value)
        // A press confirmed by time, then a failing one: back to the confirmed one.
        u.recorded(null); now += 1000; u.recorded("Heat 26"); now += 100
        assertEquals("Heat 26", u.failed()?.value)
        // A failure long after the press is not this press's.
        u.recorded("Fan"); now += 5000
        assertEquals(null, u.failed())
    }
}
