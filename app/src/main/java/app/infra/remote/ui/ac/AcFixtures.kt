package app.infra.remote.ui.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A configurable fake stateful AC that reproduces the irregular shapes of the real library
 * (TableAcRemote semantics): per-mode temperature ranges, "don't care" axes (a mode whose frames
 * ignore temperature / fan / swing), and missing cells ([hole]). Frames are fake but well formed
 * and differ per distinct state. Harness and JVM tests only.
 */
class FakeAc(
    override val fahrenheit: Boolean = false,
    override val minTemperature: Float = 16f,
    override val maxTemperature: Float = 30f,
    override val temperatureStep: Float = 1f,
    override val modes: List<AcMode> = AcMode.entries,
    override val fans: List<String> = listOf("auto", "low", "mid", "high"),
    override val swings: List<String> = emptyList(),
    private val noTemp: Set<AcMode> = emptySet(),
    private val noFan: Set<AcMode> = emptySet(),
    private val noSwing: Set<AcMode> = emptySet(),
    private val ranges: Map<AcMode, ClosedFloatingPointRange<Float>> = emptyMap(),
    private val hole: (AcMode, Float, String, String) -> Boolean = { _, _, _, _ -> false },
    /** Toggle-style remote: the power key always sends this frame (both directions). */
    private val powerToggle: IrCommand? = null,
    /** Data-bug reproduction: these "on" cells send the off frame. */
    private val offAlias: (AcMode, Float, String, String) -> Boolean = { _, _, _, _ -> false },
    /** LG-style: the swing is a frame of its own ([swingCommand]) and no state frame depends on it. */
    private val separateSwing: Boolean = false,
    /** Stateless keys (LG-style swing key that only toggles the louvre on the unit). */
    override val keys: List<RemoteButton> = emptyList(),
) : AcRemote {

    override fun swingCommand(swing: String): IrCommand? =
        if (separateSwing && swing in swings) frame(700_000 + swings.indexOf(swing)) else null

    override fun powerCommand(on: Boolean, state: AcState): IrCommand? = powerToggle ?: commandFor(state.copy(power = on))

    private fun range(m: AcMode) = ranges[m] ?: (minTemperature..maxTemperature)

    private fun onGrid(t: Float): Boolean {
        val k = (t - minTemperature) / temperatureStep
        return abs(k - k.roundToInt()) < 0.01f
    }

    override fun commandFor(state: AcState): IrCommand? {
        if (!state.power) return frame(1)
        val m = state.mode
        if (m !in modes) return null
        val tempFree = m in noTemp
        if (!tempFree && (state.temperature !in range(m) || !onGrid(state.temperature))) return null
        val fanFree = m in noFan || fans.isEmpty()
        if (!fanFree && state.fan !in fans) return null
        if (fans.isEmpty() && state.fan != "" && state.fan !in fans) return null
        val swingFree = m in noSwing || swings.isEmpty() || separateSwing
        if (!swingFree && state.swing !in swings) return null
        if (swings.isEmpty() && state.swing != "") return null
        val t = if (tempFree) 0f else state.temperature
        val f = if (fanFree) "" else state.fan
        val s = if (swingFree) "" else state.swing
        if (hole(m, t, f, s)) return null
        if (offAlias(m, t, f, s)) return frame(1)
        val seed = (m.ordinal + 1) * 1_000_003 + (t * 2).roundToInt() * 7919 + (fans.indexOf(f) + 1) * 131 + (swings.indexOf(s) + 1) * 17
        return frame(seed)
    }

    override fun nearestValid(state: AcState): AcState {
        val m = if (state.mode in modes) state.mode else modes.first()
        val r = range(m)
        val fan = if (fans.isEmpty()) "" else if (state.fan in fans) state.fan else (if ("auto" in fans) "auto" else fans.first())
        val swing = if (swings.isEmpty()) "" else if (state.swing in swings) state.swing else (if ("off" in swings) "off" else swings.first())
        val t0 = snap(state.temperature.coerceIn(r.start, r.endInclusive))
        val base = AcState(state.power, m, t0, fan, swing)
        if (commandFor(base.copy(power = true)) != null) return base
        // Scan temperatures by distance, then fans, for an existing cell.
        val temps = generateSequence(minTemperature) { it + temperatureStep }.takeWhile { it <= maxTemperature + 0.001f }.toList()
            .sortedBy { abs(it - t0) }
        for (t in temps) for (f in (listOf(fan) + fans)) {
            val c = AcState(state.power, m, t, f, swing)
            if (commandFor(c.copy(power = true)) != null) return c
        }
        return defaultState
    }

    private fun snap(t: Float): Float = minTemperature + ((t - minTemperature) / temperatureStep).roundToInt() * temperatureStep

    override val defaultState: AcState by lazy {
        val m = if (AcMode.COOL in modes) AcMode.COOL else modes.first()
        val fan = if (fans.isEmpty()) "" else if ("auto" in fans) "auto" else fans.first()
        val swing = if (swings.isEmpty()) "" else if ("off" in swings) "off" else swings.first()
        val want = snap((if (fahrenheit) 75f else 24f).coerceIn(range(m).start, range(m).endInclusive))
        val temps = generateSequence(minTemperature) { it + temperatureStep }.takeWhile { it <= maxTemperature + 0.001f }.toList()
            .sortedBy { abs(it - want) }
        temps.firstNotNullOfOrNull { t ->
            fans.ifEmpty { listOf("") }.sortedBy { if (it == fan) 0 else 1 }.firstNotNullOfOrNull { f ->
                AcState(true, m, t, f, swing).takeIf { commandFor(it) != null }
            }
        } ?: AcState(true, m, want, fan, swing)
    }

    companion object {
        /** A well-formed 38 kHz frame whose 48-bit payload depends on [seed]. */
        fun frame(seed: Int): RawCommand {
            val bits = 48
            val p = IntArray(2 + bits * 2 + 2)
            p[0] = 9000; p[1] = 4500
            var x = seed.toLong() * 2654435761L xor 0x5DEECE66DL
            for (i in 0 until bits) {
                p[2 + i * 2] = 560
                p[3 + i * 2] = if ((x shr (i % 31)) and 1L == 1L) 1690 else 560
                if (i % 31 == 30) x = x * 6364136223846793005L + 1442695040888963407L
            }
            p[p.size - 2] = 560; p[p.size - 1] = 40000
            return RawCommand(38000, p)
        }
    }
}

/** Harness fixtures for the AC screens (names for `--es ac <name>`). */
object AcFixtures {

    private val all = AcMode.entries

    /** The mockup's Gree-style unit: 5 modes, 4 fans, up-down + side-to-side swing; fan mode has no temperature, dry no fan. */
    val gree: AcRemote by lazy {
        FakeAc(
            swings = listOf("off", "vertical", "horizontal", "both"),
            noTemp = setOf(AcMode.FAN), noFan = setOf(AcMode.DRY),
        )
    }

    /** Daikin-like: 5 fans incl. quiet, single on/off swing, per-mode ranges, auto + fan without temperature. */
    val daikin: AcRemote by lazy {
        FakeAc(
            minTemperature = 10f, maxTemperature = 32f,
            fans = listOf("auto", "quiet", "low", "mid", "high"),
            swings = listOf("off", "on"),
            noTemp = setOf(AcMode.AUTO, AcMode.FAN), noFan = setOf(AcMode.DRY),
            ranges = mapOf(AcMode.COOL to 18f..32f, AcMode.HEAT to 10f..30f, AcMode.DRY to 18f..30f),
        )
    }

    /** Long lists: 8 fans (two rows of 4), 7 positional swings (two rows of 4). */
    val long: AcRemote by lazy {
        FakeAc(
            modes = listOf(AcMode.COOL, AcMode.HEAT, AcMode.DRY, AcMode.FAN),
            fans = listOf("auto", "quiet", "1", "2", "3", "4", "5", "turbo"),
            swings = listOf("off", "auto", "top", "high", "middle", "low", "bottom"),
            noTemp = setOf(AcMode.FAN), noFan = setOf(AcMode.DRY),
        )
    }

    /** More than 10 fan options: one horizontally scrolling row of chips. */
    val huge: AcRemote by lazy {
        FakeAc(
            modes = listOf(AcMode.COOL, AcMode.HEAT),
            fans = listOf("auto", "quiet", "1", "2", "3", "4", "5", "6", "7", "8", "9", "turbo"),
            swings = listOf("off", "on"),
        )
    }

    /** Fahrenheit-native: 61-86 °F, 3 fans, a single up-down swing. */
    val fahrenheit: AcRemote by lazy {
        FakeAc(
            fahrenheit = true, minTemperature = 61f, maxTemperature = 86f,
            modes = listOf(AcMode.COOL, AcMode.HEAT, AcMode.FAN, AcMode.AUTO),
            fans = listOf("low", "mid", "high"), swings = listOf("off", "vertical"),
            noTemp = setOf(AcMode.FAN, AcMode.AUTO),
        )
    }

    /** Half-degree steps (16-30 °C by 0.5). */
    val half: AcRemote by lazy {
        FakeAc(
            temperatureStep = 0.5f, modes = listOf(AcMode.COOL, AcMode.HEAT, AcMode.DRY, AcMode.FAN),
            swings = listOf("off", "on"), noTemp = setOf(AcMode.FAN),
        )
    }

    /** Toggle-style power key (a separate frame that is identical in both directions). */
    val toggle: AcRemote by lazy { FakeAc(swings = listOf("off", "on"), powerToggle = FakeAc.frame(424242)) }

    /** LG AC 1-like: five speeds, and the swing sent as a frame of its own (Off, Swing, six vane heights). */
    val lgSwing: AcRemote by lazy {
        FakeAc(
            minTemperature = 18f, fans = listOf("auto", "1", "2", "3", "4", "5"),
            swings = listOf("off", "on", "top", "high", "mid high", "middle", "low", "bottom"), separateSwing = true,
            noTemp = setOf(AcMode.FAN),
        )
    }

    /** LG AC 2-like: no swing in the state, a stateless swing key instead. */
    val lgKey: AcRemote by lazy {
        FakeAc(minTemperature = 18f, noTemp = setOf(AcMode.FAN), keys = listOf(RemoteButton(Keys.SWING, "Swing", FakeAc.frame(710_000))))
    }

    /** No fan, no swing, two modes: the layout closes up. */
    val bare: AcRemote by lazy {
        FakeAc(modes = listOf(AcMode.COOL, AcMode.HEAT), fans = emptyList(), swings = emptyList())
    }

    /** Missing cells: high fan absent above 27, turbo only at 16-20, heat 16-26, positional swing of 5. */
    val holes: AcRemote by lazy {
        FakeAc(
            modes = listOf(AcMode.COOL, AcMode.HEAT, AcMode.DRY),
            fans = listOf("auto", "low", "mid", "high", "turbo"),
            swings = listOf("off", "auto", "1", "2", "3"),
            noFan = setOf(AcMode.DRY),
            ranges = mapOf(AcMode.HEAT to 16f..26f),
            hole = { m, t, f, _ -> (f == "high" && t > 27f) || (f == "turbo" && (t > 20f || m != AcMode.COOL)) || (m == AcMode.COOL && t == 23f) },
        )
    }

    private var n = 0
    private fun b(key: String, label: String = Keys.label(key) ?: key) = RemoteButton(key, label, FakeAc.frame(9000 + n++))
    private fun c(label: String) = b("", label)

    /** The mockup's fixed-button unit ("Office AC"). */
    val simple: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                b(Keys.POWER_OFF), c("Cool high"), c("Cool low"), c("Heat high"), c("Heat low"), b(Keys.AC_DRY), b(Keys.AC_FAN),
            ),
        )
    }

    /** A typical real fixed-button set: power toggle, TEMP ±, mode, speed, swing, timers. */
    val simpleRich: ButtonRemote by lazy {
        ButtonRemote(
            listOf(
                b(Keys.POWER), b(Keys.TEMP_UP), b(Keys.TEMP_DOWN), c("Mode"), b(Keys.FAN_SPEED), b(Keys.SWING),
                b(Keys.TIMER), b(Keys.SLEEP), c("Eco"), c("Turbo"),
            ),
        )
    }

    /** A long fixed-button set (Samsung-like, one button per temperature): the page scrolls. */
    val simpleLong: ButtonRemote by lazy {
        ButtonRemote(
            buildList {
                add(b(Keys.POWER_ON)); add(b(Keys.POWER_OFF)); add(b(Keys.AC_AUTO)); add(b(Keys.AC_COOL)); add(b(Keys.AC_DRY))
                add(c("Fan auto")); add(c("Fan 1")); add(c("Fan 2")); add(c("Fan 3"))
                for (t in 16..30) add(c("$t°"))
            },
        )
    }

    val byName: Map<String, RemoteDefinition> by lazy {
        mapOf(
            "gree" to gree, "daikin" to daikin, "long" to long, "huge" to huge, "fahrenheit" to fahrenheit,
            "half" to half, "bare" to bare, "holes" to holes, "toggle" to toggle, "lgswing" to lgSwing, "lgkey" to lgKey,
            "simple" to simple, "simplerich" to simpleRich, "simplelong" to simpleLong,
        )
    }
}
