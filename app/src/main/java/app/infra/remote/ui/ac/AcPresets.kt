package app.infra.remote.ui.ac

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.infra.core.ButtonRemote
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.remote.R

/** A label from the copy deck ([res]) or a cleaned source label ([text], also the English fallback). */
data class AcLabel(@StringRes val res: Int?, val text: String)

/**
 * One preset key of a fixed-button AC. [label] is the full text ("Cool 18°": TalkBack and "Last sent"); [face], when
 * set, is the shorter text drawn on the key inside a titled section ("18°" under "Cool").
 */
data class AcPreset(val button: RemoteButton, val label: AcLabel, @DrawableRes val glyph: Int?, val face: String? = null)

/**
 * A titled group of presets (long sets only, see [AcPresets.sections]). [title] null = the untitled first group
 * (power, modes and the other common keys); [titleSuffix] is appended to the title ("Cool · fan 1").
 * [temperatures] = every key face is a temperature, so the keys can be compact (more per row).
 */
data class AcPresetSection(
    @StringRes val title: Int?,
    val titleSuffix: String?,
    val presets: List<AcPreset>,
    val temperatures: Boolean,
)

/**
 * How a fixed-button AC is drawn (DESIGN.md 5.10, adapted to the real library).
 *
 * @param power the bottom signal key: POWER_OFF ("Turn off") if present, else POWER (a toggle, "Power").
 * @param tempDown with [tempUp]: both present → a TEMP rocker beside a round power key, like the stateful
 *   remote's bottom row; otherwise they are ordinary presets.
 * @param presets every other button, in code-set order.
 */
data class AcSimpleLayout(
    val power: RemoteButton?,
    val powerIsOff: Boolean,
    val tempUp: RemoteButton?,
    val tempDown: RemoteButton?,
    val presets: List<AcPreset>,
) {
    val hasRocker: Boolean get() = tempUp != null && tempDown != null

    /** True if at least one preset has a glyph (then glyph-less ones keep the text column aligned). */
    val anyGlyph: Boolean get() = presets.any { it.glyph != null }
}

object AcPresets {

    fun layout(def: ButtonRemote): AcSimpleLayout {
        val off = def[Keys.POWER_OFF]
        val toggle = def[Keys.POWER]
        val power = off ?: toggle
        val up = def[Keys.TEMP_UP]
        val down = def[Keys.TEMP_DOWN]
        val rocker = up != null && down != null
        val presets = def.buttons.filter { b ->
            b !== power && !(rocker && (b === up || b === down))
        }.map { b -> AcPreset(b, label(b), glyph(b)) }
        return AcSimpleLayout(power, off != null, if (rocker) up else null, if (rocker) down else null, presets)
    }

    /** Sets with more presets than this are grouped into titled sections; shorter ones keep the plain grid (5.10). */
    const val GROUP_ABOVE = 12

    private val modeTemp = Regex("^(cool|heat|dry|fan|auto)\\s+(\\d{1,2}(?:[.,]5)?)\\s*°?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val tempOnly = Regex("^(\\d{1,2}(?:[.,]5)?)\\s*°\\s*[CcFf]?$")
    private val fanSpeed = Regex(
        "^(?:fan|speed)\\s*(low|lo|medium|med|mid|middle|high|hi|max|min|auto|quiet|silent|turbo|mid high|mid low|" +
            "medium high|medium low|\\d)(?:\\s*speed)?$",
        RegexOption.IGNORE_CASE,
    )
    private val commonKeys = setOf(
        Keys.POWER, Keys.POWER_ON, Keys.POWER_OFF, Keys.AC_COOL, Keys.AC_HEAT, Keys.AC_DRY, Keys.AC_FAN, Keys.AC_AUTO,
        Keys.FAN_SPEED, Keys.FAN_SPEED_UP, Keys.FAN_SPEED_DOWN, Keys.SWING, Keys.TEMP_UP, Keys.TEMP_DOWN,
    )
    private val commonWords = setOf("mode", "fan mode", "auto mode", "power on", "on", "off", "power")
    private val modeTitles = mapOf(
        "cool" to R.string.ac_mode_cool, "heat" to R.string.ac_mode_heat, "dry" to R.string.ac_mode_dry,
        "fan" to R.string.acs_preset_fan, "auto" to R.string.ac_mode_auto,
    )

    /**
     * The preset grid of a long set (more than [GROUP_ABOVE] presets: 30-48 undifferentiated keys are a wall) as
     * titled sections, in this order: the untitled common keys (power, modes, fan speed, swing, in code-set order);
     * one section per mode for "<Mode> <n>° [suffix]" presets (Cool, Heat, Dry, Fan only, Auto; sorted by temperature;
     * compact keys showing "18°", no glyph: the title names the mode; a suffix shared by 3+ presets gets its own
     * section, "Cool · fan 1", rarer ones such as "Cool 16° turbo" go to Other);
     * Temperature ("16°"…); Fan (labelled speeds, "Fan low" shows "Low"); Swing (labelled positions); Other.
     * Short sets: one untitled section with every preset, unchanged.
     */
    fun sections(layout: AcSimpleLayout): List<AcPresetSection> {
        val all = layout.presets
        if (all.size <= GROUP_ABOVE) return listOf(AcPresetSection(null, null, all, temperatures = false))
        class ModeTemp(val temp: Float, val number: String, val suffix: String, val preset: AcPreset)
        val common = ArrayList<AcPreset>()
        val byMode = LinkedHashMap<String, MutableList<ModeTemp>>()
        val temps = ArrayList<Pair<Float, AcPreset>>()
        val fans = ArrayList<AcPreset>()
        val swings = ArrayList<AcPreset>()
        val other = ArrayList<AcPreset>()
        for (p in all) {
            val text = p.label.text
            val lower = text.lowercase()
            val mt = modeTemp.matchEntire(text)
            val temp = mt?.groupValues?.get(2)?.replace(',', '.')?.toFloatOrNull()
            val to = tempOnly.matchEntire(text)
            val fs = fanSpeed.matchEntire(text)
            when {
                p.button.key in commonKeys || lower in commonWords || p.label.res in modeLabels -> common += p
                mt != null && temp != null && (temp in 10f..35f || temp in 50f..95f) ->
                    byMode.getOrPut(mt.groupValues[1].lowercase()) { ArrayList() } +=
                        ModeTemp(temp, mt.groupValues[2], mt.groupValues[3].trim(), p)
                to != null -> temps += to.groupValues[1].replace(',', '.').toFloat() to p.copy(face = text)
                fs != null -> fans += p.copy(face = AcLabels.sentence(fs.groupValues[1]))
                lower.startsWith("fan ") && !lower.startsWith("fan only") && !lower.startsWith("fan mode") -> fans += p
                p.glyph == R.drawable.ic_swing_vertical || p.glyph == R.drawable.ic_swing_horizontal -> {
                    val rest = if (lower.startsWith("swing ")) text.substring(6).trim() else ""
                    swings += if (rest.isNotEmpty()) p.copy(face = AcLabels.sentence(rest)) else p
                }
                else -> other += p
            }
        }
        val out = ArrayList<AcPresetSection>()
        val stragglers = ArrayList<AcPreset>()
        if (common.isNotEmpty()) out += AcPresetSection(null, null, common, temperatures = false)
        for (mode in listOf("cool", "heat", "dry", "fan", "auto")) {
            val entries = byMode[mode] ?: continue
            val own = entries.groupBy { it.suffix.lowercase() }.filter { (sfx, list) -> sfx.isNotEmpty() && list.size >= 3 }
            // A suffix on fewer than 3 presets ("Cool 16° turbo") goes to Other with its full label, so the mode
            // section stays a compact grid of plain temperatures.
            entries.filter { it.suffix.isNotEmpty() && it.suffix.lowercase() !in own.keys }.forEach { stragglers += it.preset }
            val plain = entries.filter { it.suffix.isEmpty() }.sortedBy { it.temp }
            if (plain.isNotEmpty()) {
                out += AcPresetSection(
                    modeTitles.getValue(mode), null,
                    plain.map { it.preset.copy(face = "${it.number}°", glyph = null) },
                    temperatures = true,
                )
            }
            for ((_, list) in own) {
                out += AcPresetSection(
                    modeTitles.getValue(mode), list.first().suffix,
                    list.sortedBy { it.temp }.map { it.preset.copy(face = "${it.number}°", glyph = null) },
                    temperatures = true,
                )
            }
        }
        if (temps.isNotEmpty()) out += AcPresetSection(R.string.settings_temp, null, temps.sortedBy { it.first }.map { it.second }, true)
        if (fans.isNotEmpty()) out += AcPresetSection(R.string.ac_fan, null, fans, temperatures = false)
        if (swings.isNotEmpty()) out += AcPresetSection(R.string.ac_swing, null, swings, temperatures = false)
        val others = stragglers + other
        if (others.isNotEmpty()) out += AcPresetSection(R.string.more_sec_other, null, others, temperatures = false)
        return out
    }

    private val modeLabels = setOf(
        R.string.ac_mode_cool, R.string.ac_mode_heat, R.string.acs_preset_dry, R.string.acs_preset_fan, R.string.ac_mode_auto,
        R.string.acs_preset_cool_high, R.string.acs_preset_cool_low, R.string.acs_preset_heat_high, R.string.acs_preset_heat_low,
    )

    private val hiLo = Regex("^(cool|heat)[\\s,_-]*(hi|high|lo|low)$", RegexOption.IGNORE_CASE)

    fun label(b: RemoteButton): AcLabel {
        val text = b.label.trim()
        when (b.key) {
            Keys.AC_COOL -> return AcLabel(R.string.ac_mode_cool, "Cool")
            Keys.AC_HEAT -> return AcLabel(R.string.ac_mode_heat, "Heat")
            Keys.AC_DRY -> return AcLabel(R.string.acs_preset_dry, "Dry")
            Keys.AC_FAN -> return AcLabel(R.string.acs_preset_fan, "Fan only")
            Keys.AC_AUTO -> return AcLabel(R.string.ac_mode_auto, "Auto")
            Keys.SWING -> return AcLabel(R.string.ac_swing_one, "Swing")
            Keys.POWER -> return AcLabel(R.string.ac_key_power, "Power")
            Keys.POWER_ON -> return AcLabel(R.string.ac_key_power_on, "Power on")
            Keys.POWER_OFF -> return AcLabel(R.string.acs_off, "Turn off")
            Keys.FAN_SPEED -> return AcLabel(R.string.ac_key_fan_speed, "Fan speed")
            Keys.FAN_SPEED_UP -> return AcLabel(R.string.ac_key_fan_up, "Fan +")
            Keys.FAN_SPEED_DOWN -> return AcLabel(R.string.ac_key_fan_down, "Fan −")
            Keys.TEMP_UP -> return AcLabel(R.string.ac_key_temp_up, "Temp +")
            Keys.TEMP_DOWN -> return AcLabel(R.string.ac_key_temp_down, "Temp −")
            Keys.TIMER -> return AcLabel(R.string.ac_key_timer, "Timer")
            Keys.SLEEP -> return AcLabel(R.string.ac_key_sleep, "Sleep")
            Keys.LIGHT -> return AcLabel(R.string.ac_key_light, "Light")
        }
        hiLo.matchEntire(text)?.let { m ->
            val heat = m.groupValues[1].equals("heat", ignoreCase = true)
            val high = m.groupValues[2].lowercase().startsWith("h")
            return when {
                !heat && high -> AcLabel(R.string.acs_preset_cool_high, "Cool, high")
                !heat -> AcLabel(R.string.acs_preset_cool_low, "Cool, low")
                high -> AcLabel(R.string.acs_preset_heat_high, "Heat, high")
                else -> AcLabel(R.string.acs_preset_heat_low, "Heat, low")
            }
        }
        when (text.lowercase()) {
            "dry", "dh", "dehumidify" -> return AcLabel(R.string.acs_preset_dry, "Dry")
            "fan", "fan only" -> return AcLabel(R.string.acs_preset_fan, "Fan only")
            "cool" -> return AcLabel(R.string.ac_mode_cool, "Cool")
            "heat" -> return AcLabel(R.string.ac_mode_heat, "Heat")
        }
        return AcLabel(null, AcLabels.sentence(text.ifEmpty { Keys.label(b.key) ?: b.key }))
    }

    /**
     * The key's glyph, or null when the label is not understood (a neutral, glyph-less key is better than a wrong
     * glyph). Swing keys get the horizontal glyph only for a side-to-side word ("Swing H on", "Wide swing", "Vane
     * width"), the vertical one for up-down words or a plain "Swing".
     */
    @DrawableRes
    fun glyph(b: RemoteButton): Int? {
        val k = b.key
        val l = b.label.lowercase()
        val words = l.split(' ', '-', '_', '/').filter { it.isNotEmpty() }
        fun has(vararg w: String) = w.any { l.contains(it) }
        val sideways = "h" in words || has("side", "horiz", "left", "right", "wide", "width", "narrow")
        return when {
            k == Keys.POWER || k == Keys.POWER_ON || k == Keys.POWER_OFF || l.startsWith("power") || l == "on" || l == "off" ->
                R.drawable.ic_power
            k == Keys.AC_FAN || l == "fan" || l.startsWith("fan only") || l == "fan mode" -> R.drawable.ic_fan
            k == Keys.FAN_SPEED || k == Keys.FAN_SPEED_UP || k == Keys.FAN_SPEED_DOWN || l.startsWith("fan") ||
                has("speed", "turbo", "powerful") || l in setOf("high", "low", "med", "mid", "quiet") -> R.drawable.ic_fan_speed
            k == Keys.AC_COOL || has("cool", "cold") -> R.drawable.ic_cool
            k == Keys.AC_HEAT || has("heat", "warm") -> R.drawable.ic_heat
            k == Keys.AC_DRY || l.startsWith("dry") || has("dehum", "deumid") || l == "dh" -> R.drawable.ic_dry
            k == Keys.AC_AUTO || l.startsWith("auto") -> R.drawable.ic_auto
            k == Keys.SWING || has("swing", "swg", "vane", "louver", "louvre", "air direction", "blade", "up down", "left right") ||
                (has("wind") && (sideways || has("verti", "up", "down"))) ->
                if (sideways) R.drawable.ic_swing_horizontal else R.drawable.ic_swing_vertical
            k == Keys.TIMER || has("timer") -> R.drawable.ic_timer
            k == Keys.SLEEP || has("sleep", "night") -> R.drawable.ic_sleep
            k == Keys.LIGHT || has("light", "display", "led") -> R.drawable.ic_light
            k == Keys.TEMP_UP -> R.drawable.ic_plus
            k == Keys.TEMP_DOWN -> R.drawable.ic_minus
            else -> null
        }
    }
}
