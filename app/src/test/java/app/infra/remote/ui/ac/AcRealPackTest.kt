package app.infra.remote.ui.ac

import app.infra.remote.R
import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.lib.ac.AcLibrary
import app.infra.remote.data.TempUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.random.Random

/**
 * Walks every code set of the real `ac.pack` through the AC screens' logic:
 *  - stateful: [AcChecks] invariants after every transition of a random walk (a command always
 *    exists, no dead controls), from the new-remote defaults and from the library default state;
 *    display strings of consecutive temperatures differ in both units;
 *  - simple: the preset layout builds and every button is placed exactly once.
 * Writes statistics and oddities to `build/ac-walk.txt`.
 */
class AcRealPackTest {

    private val pack = File("src/main/assets/irdb/ac.pack")

    private fun lib(): AcLibrary {
        val buf = RandomAccessFile(pack, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        return AcLibrary(buf)
    }

    @Test
    fun everyCodeSetWalksCleanly() {
        assumeTrue("real pack present", pack.isFile)
        val lib = lib()
        val failures = ArrayList<String>()
        val notes = StringBuilder()
        var stateful = 0
        var simple = 0
        var sectioned = 0
        var longest = 0
        var maxRows = 0
        var slowest = 0L
        var slowestRef = ""
        val openTimes = ArrayList<Long>()
        // Rough edge 1: options that exist in the mode but not at the current temperature.
        var optStates = 0L
        var optEnabled = 0L
        var optOtherTempOnly = 0L
        var statesMostlyOtherTemp = 0L
        val otherTempSets = HashSet<String>()
        val otherTempExamples = ArrayList<String>()
        var dashModes = 0
        var deadFanModes = 0
        var aliasedSteps = 0
        val aliasExamples = ArrayList<String>()
        val oddTokens = HashMap<String, MutableSet<String>>()
        var failedSends = 0
        val verticalAsSwing = HashMap<String, MutableSet<String>>()
        val seen = HashSet<String>()
        for (b in lib.brands(DeviceCategory.AC)) for (cs in lib.codesets(DeviceCategory.AC, b.id)) {
            if (!seen.add(cs.ref)) continue
            when (val d = lib.load(DeviceCategory.AC, cs.ref)) {
                is AcRemote -> {
                    stateful++
                    try {
                        // What the screen does on the main thread when the remote opens.
                        val o0 = System.nanoTime()
                        val om = AcModel(d)
                        om.view(om.restore(d.defaultState))
                        openTimes += System.nanoTime() - o0
                        val t0 = System.nanoTime()
                        val m = AcModel(d)
                        for (mode in d.modes) {
                            val s = m.restore(d.defaultState.copy(mode = mode))
                            val v = m.view(s)
                            if (s.state.mode == mode && !v.tempMatters) dashModes++
                            if (s.state.mode == mode && d.fans.size > 1 && v.selectedFan == null) deadFanModes++
                        }
                        val ns = System.nanoTime() - t0
                        if (ns > slowest) { slowest = ns; slowestRef = cs.ref }
                        val rnd = Random(cs.ref.hashCode())
                        AcChecks.walk(m, m.initial(), 300, rnd, cs.ref)
                        AcChecks.walk(m, m.restore(d.defaultState), 150, rnd, "${cs.ref} default")
                        failedSends += AcChecks.failureWalk(m, m.restore(d.defaultState.copy(power = true)), 120, rnd, "${cs.ref} failures")
                        // QA p2: the lists where "vertical" reads "Swing" (no horizontal axis next to it).
                        if (m.swingKind == SwingKind.SEGMENTS && d.swings.any { it == "vertical" && AcLabels.swingRes(it, d.swings) == R.string.ac_swing_moving }) {
                            verticalAsSwing.getOrPut(d.swings.joinToString(" | ")) { HashSet() } += cs.ref
                        }
                        // Display strings: consecutive temperatures that a user can step through differ.
                        for (unit in TempUnit.entries) {
                            val shown = m.temps.map { AcUnits.display(it, d.fahrenheit, d.temperatureStep, unit).text }
                            if (shown.toSet().size != shown.size) failures += "${cs.ref}: duplicate display strings in $unit: $shown"
                        }
                        // Steps that skip a temperature because two temperatures share a frame (data aliasing).
                        for (mode in d.modes) {
                            var s = m.restore(d.defaultState.copy(mode = mode, temperature = d.minTemperature))
                            if (!m.view(s).tempMatters) continue
                            var guard = 0
                            while (guard++ < 200) {
                                val next = m.stepTarget(s, true) ?: break
                                val gap = next.temperature - s.state.temperature
                                if (gap > d.temperatureStep + 0.01f) {
                                    val skipped = (s.state.temperature + d.temperatureStep)
                                    if (m.isValid(s.state.copy(temperature = skipped))) {
                                        aliasedSteps++
                                        if (aliasExamples.size < 12) aliasExamples += "${cs.ref} ${mode.id} ${s.state.temperature}->${next.temperature} (fan ${s.state.fan})"
                                    }
                                }
                                s = m.step(s, true)
                            }
                        }
                        for (mode in d.modes) for (t in m.temps) {
                            val st = m.restore(d.defaultState.copy(mode = mode, temperature = t))
                            if (st.state.mode != mode || st.state.temperature != t) continue
                            val v = m.view(st)
                            val opts = v.fans.filter { it.enabled && it.token != st.state.fan }.map { AcAxis.FAN to it.token } +
                                v.swings.filter { it.enabled && it.token != st.state.swing }.map { AcAxis.SWING to it.token }
                            if (opts.isEmpty()) continue
                            optStates++
                            optEnabled += opts.size
                            val other = opts.count { (axis, tok) -> !m.existsAtTemperature(st, axis, tok) }
                            optOtherTempOnly += other
                            if (other * 2 > opts.size) statesMostlyOtherTemp++
                            if (other > 0 && otherTempSets.add(cs.ref) && otherTempExamples.size < 8) {
                                otherTempExamples += "${cs.ref} ${mode.id} $t: ${opts.filter { (a, k) -> !m.existsAtTemperature(st, a, k) }.map { it.second }}"
                            }
                        }
                        for (f in d.fans) if (AcLabels.fanRes(f) == null && !AcLabels.isLevel(f)) oddTokens.getOrPut("fan:$f") { HashSet() } += cs.ref
                        for (w in d.swings) if (AcLabels.swingRes(w) == null && w !in setOf("top", "middle", "bottom", "high", "low") && !AcLabels.isLevel(w)) {
                            oddTokens.getOrPut("swing:$w") { HashSet() } += cs.ref
                        }
                    } catch (e: AssertionError) {
                        failures += e.message ?: e.toString()
                    } catch (e: RuntimeException) {
                        failures += "${cs.ref}: ${e::class.simpleName}: ${e.message}"
                    }
                }
                is ButtonRemote -> {
                    simple++
                    val l = AcPresets.layout(d)
                    val placed = l.presets.map { it.button } + listOfNotNull(l.power, l.tempUp, l.tempDown)
                    if (placed.size != d.buttons.size || placed.toSet().size != placed.size) failures += "${cs.ref}: simple layout lost or duplicated a button"
                    val grouped = AcPresets.sections(l).flatMap { it.presets }.map { it.button }
                    if (grouped.size != l.presets.size || grouped.toSet() != l.presets.map { it.button }.toSet()) {
                        failures += "${cs.ref}: preset sections lost or duplicated a preset"
                    }
                    if (l.presets.size > AcPresets.GROUP_ABOVE) {
                        val secs = AcPresets.sections(l)
                        longest = maxOf(longest, l.presets.size)
                        sectioned++
                        maxRows = maxOf(maxRows, secs.sumOf { (it.presets.size + (if (it.temperatures) 3 else 1)) / (if (it.temperatures) 4 else 2) })
                    }
                }
            }
        }
        notes.append("stateful=$stateful simple=$simple failures=${failures.size}\n")
        notes.append("simple sets grouped into sections (> ${AcPresets.GROUP_ABOVE} presets): $sectioned, longest $longest presets, at most $maxRows key rows (4 per temperature row)\n")
        notes.append("views of every mode: slowest ${slowest / 1_000_000} ms ($slowestRef)\n")
        openTimes.sort()
        notes.append("open (model + restore + view, JVM): p50 ${openTimes[openTimes.size / 2] / 1000} us, p99 ${openTimes[openTimes.size * 99 / 100] / 1000} us, max ${openTimes.last() / 1000} us\n")
        notes.append("modes without temperature (dash): $dashModes; modes where the fan does not matter: $deadFanModes\n")
        notes.append("options existing only at other temperatures: $optOtherTempOnly of $optEnabled enabled options " +
            "(${"%.2f".format(100.0 * optOtherTempOnly / maxOf(1, optEnabled))}%) in ${otherTempSets.size} code sets; " +
            "states where they are the majority: $statesMostlyOtherTemp of $optStates\n")
        otherTempExamples.forEach { notes.append("  $it\n") }
        notes.append("steps skipping a valid temperature because it repeats the previous frame: $aliasedSteps\n")
        aliasExamples.forEach { notes.append("  $it\n") }
        notes.append("failed sends walked (each goes back to a state the unit received, or the one shown before): $failedSends\n")
        notes.append("swing segment lists where \"vertical\" reads \"Swing\" (single on/off chips keep \"Up-down\"): ${verticalAsSwing.size}\n")
        verticalAsSwing.entries.sortedByDescending { it.value.size }.forEach { notes.append("  ${it.key}: ${it.value.size} (${it.value.take(3).joinToString()})\n") }
        notes.append("\nunknown tokens (shown capitalised):\n")
        oddTokens.entries.sortedByDescending { it.value.size }.forEach { notes.append("  ${it.key}: ${it.value.size} (${it.value.take(3).joinToString()})\n") }
        notes.append("\nfailures:\n").append(failures.take(80).joinToString("\n"))
        File("build/ac-walk.txt").writeText(notes.toString())
        assertTrue("${failures.size} failures, first: ${failures.take(5)}", failures.isEmpty())
    }

    @Test
    fun majorBrandsHaveUsableStatefulRemotes() {
        assumeTrue(pack.isFile)
        val lib = lib()
        for (brand in listOf("daikin", "gree", "midea", "mitsubishi-electric", "lg", "samsung", "panasonic")) {
            val sets = lib.codesets(DeviceCategory.AC, brand)
            val first = sets.firstOrNull { it.stateful } ?: continue
            val d = lib.load(DeviceCategory.AC, first.ref) as AcRemote
            val m = AcModel(d)
            val s = m.initial()
            assertTrue("$brand ${first.ref}", m.isValid(s.state))
            assertTrue("$brand cool", AcMode.COOL in d.modes)
        }
    }
}
