package app.infra.remote.ui.ac

import androidx.annotation.StringRes
import app.infra.core.AcMode
import app.infra.core.AcState
import app.infra.remote.R
import app.infra.remote.data.TempUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A temperature as the readout shows it: [whole] digits (with a leading "−" if negative), an
 * optional ".5" ([half]). [spoken] is the TalkBack form ("24.5").
 */
data class AcTemp(val whole: String, val half: Boolean) {
    val text: String get() = if (half) "$whole.5" else whole
    val spoken: String get() = text.replace('−', '-')
}

/**
 * Units (DESIGN.md 8.3, 4.11). The remote steps and clamps in its native grid; the display converts.
 * Precision: whole degrees when one native step is at least one display degree, else half degrees,
 * so consecutive native temperatures never render the same:
 *  - native = display unit: as is (".5" for 0.5 steps);
 *  - °C native shown in °F: `round(c × 9 / 5 + 32)` (step 1 °C = 1.8 °F); for 0.5 °C tables the
 *    step is 0.9 °F, so those round to the nearest half degree instead (24.5 °C → "76", 17.5 °C → "63.5");
 *  - °F native shown in °C: nearest half degree (1 °F = 0.56 °C); 2 °F steps (1.1 °C) whole degrees.
 */
object AcUnits {

    fun display(native: Float, nativeFahrenheit: Boolean, step: Float, unit: TempUnit): AcTemp {
        val toF = unit == TempUnit.FAHRENHEIT
        val value = when {
            nativeFahrenheit == toF -> native
            toF -> native * 9f / 5f + 32f
            else -> (native - 32f) * 5f / 9f
        }
        val displayStep = when {
            nativeFahrenheit == toF -> step
            toF -> step * 9f / 5f
            else -> step * 5f / 9f
        }
        return if (displayStep >= 0.999f) whole(value.roundToInt()) else half(value)
    }

    private fun whole(v: Int): AcTemp = AcTemp(if (v < 0) "−${-v}" else "$v", false)

    private fun half(v: Float): AcTemp {
        val h = (v * 2f).roundToInt() // half degrees
        val neg = h < 0
        val a = abs(h)
        val w = a / 2
        return AcTemp((if (neg) "−" else "") + w, a % 2 == 1)
    }
}

/** Labels of AC tokens (copy deck 8.1): known tokens get their string, unknown ones are capitalised. */
object AcLabels {

    @StringRes
    fun fanRes(token: String): Int? = when (token.lowercase()) {
        "auto" -> R.string.ac_fan_auto
        "low", "lo" -> R.string.ac_fan_low
        "mid", "medium", "med" -> R.string.ac_fan_mid
        "high", "hi" -> R.string.ac_fan_high
        "quiet", "silent" -> R.string.ac_fan_quiet
        "turbo" -> R.string.ac_fan_turbo
        else -> null
    }

    /**
     * Label of one option of a swing list. "on" is the moving option ("Swing", design QA D11) unless the list is an
     * on/off family with compound siblings ("on eco", "off eco" on daikin/sc67eoc4), where it stays "On"; so is
     * "vertical" when the list has no horizontal axis (QA p2).
     */
    @StringRes
    fun swingRes(token: String, all: List<String>): Int? {
        val lower = all.map { it.lowercase() }
        if (token.lowercase() == "on" && lower.any { it.startsWith("on ") || it.startsWith("off ") }) {
            return R.string.cd_on
        }
        // In a positional list without a horizontal axis, "vertical" is the moving option, like "on" elsewhere
        // (QA p2: Mitsubishi Electric "Auto · Up-down · Top…" now reads "Auto · Swing · Top…").
        if (token.lowercase() == "vertical" && lower.none { it == "horizontal" || it == "both" || it == "on" || it == "swing" }) {
            return R.string.ac_swing_moving
        }
        return swingRes(token)
    }

    @StringRes
    fun swingRes(token: String): Int? = when (token.lowercase()) {
        "vertical" -> R.string.ac_swing_v
        "horizontal" -> R.string.ac_swing_h
        "swing" -> R.string.ac_swing_one
        "auto" -> R.string.ac_fan_auto
        "off" -> R.string.cd_off
        // Design QA D11: positions never reuse the fan words High/Low; "on" is the moving option.
        "on" -> R.string.ac_swing_moving
        "top" -> R.string.ac_swing_pos_top
        "high", "upper" -> R.string.ac_swing_pos_upper
        "middle", "mid" -> R.string.ac_swing_pos_middle
        "low", "lower" -> R.string.ac_swing_pos_lower
        "bottom" -> R.string.ac_swing_pos_bottom
        "mid high", "medium high", "upper middle" -> R.string.ac_swing_upper_middle
        "mid low", "medium low", "lower middle" -> R.string.ac_swing_lower_middle
        else -> null
    }

    @StringRes
    fun modeRes(mode: AcMode): Int = when (mode) {
        AcMode.COOL -> R.string.ac_mode_cool
        AcMode.HEAT -> R.string.ac_mode_heat
        AcMode.DRY -> R.string.ac_mode_dry
        AcMode.FAN -> R.string.ac_mode_fan
        AcMode.AUTO -> R.string.ac_mode_auto
    }

    @StringRes
    fun stateRes(mode: AcMode?): Int = when (mode) {
        null -> R.string.ac_state_off
        AcMode.COOL -> R.string.ac_state_cool
        AcMode.HEAT -> R.string.ac_state_heat
        AcMode.DRY -> R.string.ac_state_dry
        AcMode.FAN -> R.string.ac_state_fan
        AcMode.AUTO -> R.string.ac_state_auto
    }

    fun modeGlyph(mode: AcMode?): Int = when (mode) {
        null -> R.drawable.ic_power
        AcMode.COOL -> R.drawable.ic_cool
        AcMode.HEAT -> R.drawable.ic_heat
        AcMode.DRY -> R.drawable.ic_dry
        AcMode.FAN -> R.drawable.ic_fan
        AcMode.AUTO -> R.drawable.ic_auto
    }

    /** Unknown tokens and raw labels are shown in sentence case ([sentence]). */
    fun capitalise(token: String): String = sentence(token)

    /**
     * Sentence case for raw data: "fan_low" → "Fan low", "Swing V Pos1" → "Swing V pos1", "COOL HIGH" → "Cool high",
     * "hda" → "Hda". Short all-caps words (1-3 letters: "V", "AC", "LED", "22°C") keep their case unless the whole
     * label is shouted.
     */
    fun sentence(raw: String): String {
        val t = raw.replace('_', ' ').trim().replace(spaces, " ")
        if (t.isEmpty()) return raw
        val letters = t.filter { it.isLetter() }
        val shouting = letters.length > 3 && letters.none { it.isLowerCase() }
        return t.split(' ').mapIndexed { i, w ->
            val l = w.filter { it.isLetter() }
            val acronym = !shouting && l.length in 1..3 && l.none { it.isLowerCase() }
            val word = if (acronym) w else w.lowercase()
            if (i == 0) word.replaceFirstChar { it.uppercaseChar() } else word
        }.joinToString(" ")
    }

    private val spaces = Regex("\\s+")

    /** Numbered fan levels ("1".."9") show as the number (ac_fan_level). */
    fun isLevel(token: String): Boolean = token.length in 1..2 && token.all { it.isDigit() }
}

/**
 * Temperatures inside fixed-button labels ("16°", "Cool 22°", "Temp heat 18c", "68 degrees", "Cool 21 high") shown in
 * the user's unit (QA m15). A number counts as a temperature only with a degree sign / unit word, or right after a mode
 * word, and only in a plausible range: 10-35 for °C, 50-95 for °F; with a bare "°" the range decides (16-32 °C,
 * 59-90 °F). Recognised values are written "N°" in [unit] (°C → °F whole degrees, °F → °C nearest half degree, so
 * neighbouring presets stay distinct); everything else is left alone.
 */
object AcTempText {
    private const val N = "(?<![\\w.,])(\\d{1,3}(?:[.,]5)?)"
    // The space after "°" belongs to the label unless a unit letter follows it (R3-AC3: "Cool 21° high").
    private val degree = Regex("$N\\s*[°º](?:\\s*([CcFf])(?![a-zA-Z]))?")
    private val celsius = Regex("$N\\s*(?:c|celsius|celcius)(?![a-zA-Z])", RegexOption.IGNORE_CASE)
    private val fahrenheit = Regex("$N\\s*(?:f|fahrenheit|farenheit)(?![a-zA-Z])", RegexOption.IGNORE_CASE)
    private val degrees = Regex("$N\\s*degrees?(?![a-zA-Z])", RegexOption.IGNORE_CASE)
    private val afterMode = Regex("(?<![\\w])((?:cool|heat|dry|fan|auto|temp)\\s+)(\\d{2})(?![\\w.,°º])", RegexOption.IGNORE_CASE)

    fun inUnit(text: String, unit: TempUnit): String {
        if (text.none { it.isDigit() }) return text
        var t = text
        t = degree.replace(t) { m -> render(m.groupValues[1], m.groupValues[2].lowercase().ifEmpty { null }, unit) ?: m.value }
        t = celsius.replace(t) { m -> render(m.groupValues[1], "c", unit) ?: m.value }
        t = fahrenheit.replace(t) { m -> render(m.groupValues[1], "f", unit) ?: m.value }
        t = degrees.replace(t) { m -> render(m.groupValues[1], null, unit) ?: m.value }
        t = afterMode.replace(t) { m -> render(m.groupValues[2], null, unit)?.let { m.groupValues[1] + it } ?: m.value }
        return t
    }

    /** "N°" in [unit], or null if [number] is not a plausible temperature in [given] (null = infer from the range). */
    private fun render(number: String, given: String?, unit: TempUnit): String? {
        val v = number.replace(',', '.').toFloatOrNull() ?: return null
        val fahrenheit = when (given) {
            "c" -> if (v in 10f..35f) false else return null
            "f" -> if (v in 50f..95f) true else return null
            else -> when (v) {
                in 16f..32f -> false
                in 59f..90f -> true
                else -> return null
            }
        }
        val out = when {
            fahrenheit == (unit == TempUnit.FAHRENHEIT) -> v
            unit == TempUnit.FAHRENHEIT -> (v * 9f / 5f + 32f).roundToInt().toFloat()
            else -> ((v - 32f) * 5f / 9f * 2f).roundToInt() / 2f
        }
        val whole = out.roundToInt()
        return if (abs(out - whole) < 0.01f) "$whole°" else "${out.toInt()}.5°"
    }
}

/** A saved AC screen: the user's [intent] (its `power` = the power) and the effective state last [shown] (v2 only). */
data class AcSaved(val intent: AcState, val shown: AcState?)

/**
 * Persisted per-remote AC state (`SavedRemote.ui["ac"]`).
 * - v2 (written now): `2|<0/1 power>|<intent mode>|<temp>|<fan>|<swing>|<shown mode>|<temp>|<fan>|<swing>`: the intent
 *   plus the effective state the screen showed, which [AcModel.restore] brings back exactly when it is still valid
 *   (R3-AC1).
 * - v1 (older installs, still read): `1|<0/1>|<mode>|<temp>|<fan>|<swing>`, the intent only.
 * Unknown versions or malformed values decode to null (the screen then starts from the defaults).
 */
object AcCodec {
    private const val SEP = '|'

    /** v2 for a screen snapshot. */
    fun encode(s: AcSnapshot): String? = encode(s.intent.copy(power = s.power), s.state)

    /** v2 for an intent (with power) and, if known, the state shown; without [shown] the intent is used for both. */
    fun encode(intent: AcState, shown: AcState? = null): String? {
        val st = shown ?: intent
        if (listOf(intent.fan, intent.swing, st.fan, st.swing).any { SEP in it }) return null
        return listOf(
            "2", if (intent.power) "1" else "0",
            intent.mode.id, intent.temperature.toString(), intent.fan, intent.swing,
            st.mode.id, st.temperature.toString(), st.fan, st.swing,
        ).joinToString(SEP.toString())
    }

    /** The intent with power (v1 or v2), or null. */
    fun decode(text: String?): AcState? = decodeSaved(text)?.intent

    fun decodeSaved(text: String?): AcSaved? {
        if (text.isNullOrEmpty()) return null
        val p = text.split(SEP)
        val power = p.getOrNull(1) == "1"
        return when {
            p.size == 6 && p[0] == "1" -> state(p, 2, power)?.let { AcSaved(it, null) }
            p.size == 10 && p[0] == "2" -> state(p, 2, power)?.let { AcSaved(it, state(p, 6, true)) }
            else -> null
        }
    }

    private fun state(p: List<String>, at: Int, power: Boolean): AcState? {
        val mode = AcMode.fromId(p[at]) ?: return null
        val temp = p[at + 1].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        return AcState(power = power, mode = mode, temperature = temp, fan = p[at + 2], swing = p[at + 3])
    }
}
