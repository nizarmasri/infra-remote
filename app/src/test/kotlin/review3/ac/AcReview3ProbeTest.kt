package review3.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.lib.ac.AcLibrary
import app.infra.remote.data.TempUnit
import app.infra.remote.ui.ac.AcCodec
import app.infra.remote.ui.ac.AcModel
import app.infra.remote.ui.ac.AcPresets
import app.infra.remote.ui.ac.AcSnapshot
import app.infra.remote.ui.ac.AcTempText
import app.infra.remote.ui.ac.SwingKind
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.random.Random

/**
 * review3 reproductions for the AC screens (docs/review/fix-round-review.md), now regression tests (fixed 01:30 by the
 * AC engineer: R3-AC1 codec v2 + exact restore, R3-AC2 Fan-mode options at any temperature, R3-AC3 spacing after "°").
 * Details go to stdout as REVIEW3 lines.
 */
class AcReview3ProbeTest {

    private val pack = File("src/main/assets/irdb/ac.pack")

    private fun lib(): AcLibrary {
        val buf = RandomAccessFile(pack, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        return AcLibrary(buf)
    }

    private inline fun eachSet(f: (String, Any?) -> Unit) {
        val lib = lib()
        val seen = HashSet<String>()
        for (b in lib.brands(DeviceCategory.AC)) for (cs in lib.codesets(DeviceCategory.AC, b.id)) {
            if (!seen.add(cs.ref)) continue
            f(cs.ref, runCatching { lib.load(DeviceCategory.AC, cs.ref) }.getOrNull())
        }
    }

    /**
     * AcSession saves the intent (+ power) on every change and a newly opened screen restores it with
     * `AcModel.restore` (remote switched, Settings and back, process death). Using only enabled controls, the
     * reopened state should be the one that was shown (and sent). Observed: 63 of 469,600 actions in 31 sets, all
     * after a fan choice, reopen with a different fan (60 with a different frame), e.g. daikin/srtyl5v2 shows
     * cool 31 auto/off, reopens cool 31 quiet/on; the next change transmits quiet/on.
     */
    @Test
    fun aRemoteReopensInTheStateItShowed() {
        assumeTrue(pack.isFile)
        var actions = 0
        var diverged = 0
        val byAction = HashMap<String, Int>()
        val examples = ArrayList<String>()
        eachSet { ref, d ->
            if (d !is AcRemote) return@eachSet
            val m = AcModel(d)
            val rnd = Random(ref.hashCode())
            var s = m.togglePower(m.initial())
            repeat(400) {
                val v = m.view(s)
                val (name, next) = when (rnd.nextInt(10)) {
                    0, 1 -> v.modes.filter { it.second && it.first != s.state.mode }
                        .let { if (it.isEmpty()) "none" to s else "mode" to m.setMode(s, it.random(rnd).first) }
                    2, 3 -> v.fans.filter { it.enabled && it.token != s.state.fan }
                        .let { if (it.isEmpty()) "none" to s else "fan" to m.setFan(s, it.random(rnd).token) }
                    4 -> when (v.swingKind) {
                        SwingKind.SEGMENTS -> v.swings.filter { it.enabled && it.token != s.state.swing }
                            .let { if (it.isEmpty()) "none" to s else "swing" to m.setSwing(s, it.random(rnd).token) }
                        SwingKind.TOGGLE_VH -> {
                            val vert = rnd.nextBoolean()
                            if ((vert && v.swingVEnabled) || (!vert && v.swingHEnabled)) "swingVH" to m.toggleSwingAxis(s, vert) else "none" to s
                        }
                        SwingKind.TOGGLE_ONE -> if (m.swingOneEnabled(v)) {
                            "swing1" to m.setSwing(s, if (s.state.swing == m.swingOnToken) "off" else m.swingOnToken!!)
                        } else "none" to s
                        SwingKind.NONE -> "none" to s
                    }
                    5, 6, 7 -> if (v.up != null) "up" to m.step(s, true) else "none" to s
                    else -> if (v.down != null) "down" to m.step(s, false) else "none" to s
                }
                if (name == "none") return@repeat
                s = next
                actions++
                // What AcSession saves on every change (codec v2: intent + power + the state shown) and a reopened screen reads.
                val r: AcSnapshot = m.restore(AcCodec.decodeSaved(AcCodec.encode(s)))
                if (r.state != s.state || r.power != s.power) {
                    diverged++
                    byAction[name] = (byAction[name] ?: 0) + 1
                    if (examples.size < 12) {
                        examples += "$ref after $name: shown=${s.state.mode.id} ${s.state.temperature} ${s.state.fan}/${s.state.swing} " +
                            "intent=${s.intent.fan}/${s.intent.swing} -> reopened=${r.state.mode.id} ${r.state.temperature} ${r.state.fan}/${r.state.swing} " +
                            "sameFrame=${m.command(r) == m.command(s)}"
                    }
                    s = r
                }
            }
        }
        println("REVIEW3 AC-1 actions=$actions diverged=$diverged byAction=$byAction")
        examples.forEach { println("REVIEW3 AC-1 example: $it") }
        assertEquals("reopened states that differ from the one shown", 0, diverged)
    }

    /**
     * Fan mode hides the temperature and disables the rocker (QA m14, 00:00), but fan/swing options are still offered
     * only where they exist at that hidden temperature. Counted: Fan-mode states where an option exists in Fan mode at
     * another temperature, and the frame varies with the temperature (so before m14 the rocker was enabled and the
     * user could step to it), yet the option is disabled: now unreachable without leaving Fan mode.
     */
    @Test
    fun fanModeOffersTheFansItHas() {
        assumeTrue(pack.isFile)
        var states = 0
        var dead = 0
        val sets = HashSet<String>()
        val examples = ArrayList<String>()
        eachSet { ref, d ->
            if (d !is AcRemote || AcMode.FAN !in d.modes) return@eachSet
            val m = AcModel(d)
            for (t in m.temps) {
                val s = m.setMode(m.restore(d.defaultState.copy(power = true, mode = AcMode.COOL, temperature = t)), AcMode.FAN)
                if (s.state.mode != AcMode.FAN) continue
                states++
                val v = m.view(s)
                val cur = d.commandFor(s.state)
                val tempVaried = m.temps.any { tt ->
                    val c = runCatching { d.commandFor(s.state.copy(temperature = tt)) }.getOrNull()
                    c != null && c != cur
                }
                if (!tempVaried) continue
                fun elsewhere(st: (Float) -> AcState) = m.temps.any { tt -> m.isValid(st(tt)) }
                val fans = v.fans.filter { !it.enabled && it.token != s.state.fan }.map { it.token }
                    .filter { f -> elsewhere { tt -> s.state.copy(temperature = tt, fan = f) } }
                val swings = v.swings.filter { !it.enabled && it.token != s.state.swing }.map { it.token }
                    .filter { w -> elsewhere { tt -> s.state.copy(temperature = tt, swing = w) } }
                if (fans.isEmpty() && swings.isEmpty()) continue
                dead++
                sets += ref
                if (examples.size < 8) examples += "$ref Fan mode, hidden ${s.state.temperature}: fans $fans swings $swings disabled, exist at other temperatures"
            }
        }
        println("REVIEW3 AC-2 fanModeStates=$states statesWithUnreachableOptions=$dead sets=${sets.size}")
        examples.forEach { println("REVIEW3 AC-2 example: $it") }
        assertEquals("Fan-mode states with options only reachable through the hidden temperature", 0, dead)
    }

    /**
     * `AcTempText.inUnit` swallows the space after "°" (the `\s*` after the degree sign is part of the replaced
     * match), in both units, even when nothing is converted: "Cool 21° high" -> "Cool 21°high". Real pack: 48
     * preset labels in 7 of 174 fixed-button sets; the same text goes to "Last sent" and TalkBack.
     */
    @Test
    fun presetLabelsKeepTheirSpacing() {
        assertEquals("Cool 21° high", AcTempText.inUnit("Cool 21° high", TempUnit.CELSIUS))
        assertEquals("Cool 70° high", AcTempText.inUnit("Cool 21° high", TempUnit.FAHRENHEIT))
        if (!pack.isFile) return
        var altered = 0
        eachSet { _, d ->
            if (d !is ButtonRemote) return@eachSet
            for (p in AcPresets.layout(d).presets.filter { it.label.res == null }) {
                val t = p.label.text
                val c = AcTempText.inUnit(t, TempUnit.CELSIUS)
                if (c != t && c.replace(" ", "") == t.replace(" ", "")) altered++
            }
        }
        println("REVIEW3 AC-3 altered=$altered")
        assertEquals(0, altered)
    }
}
