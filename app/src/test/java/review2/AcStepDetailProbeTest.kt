package review2

import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.DeviceCategory
import app.infra.lib.ac.AcLibrary
import app.infra.remote.ui.ac.AcModel
import app.infra.remote.ui.ac.AcSnapshot
import app.infra.remote.ui.add.Probes
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Throwaway detail probes for docs/review/flows-and-ac.md (print only). */
class AcStepDetailProbeTest {
    private fun lib(): AcLibrary? {
        val f = listOf(File("src/main/assets/irdb/ac.pack"), File("app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile } ?: return null
        RandomAccessFile(f, "r").use { raf -> return AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
    }

    @Test
    fun printTemperatureStepsThatChangeFanOrSwing() {
        val lib = lib()
        assumeTrue(lib != null)
        lib!!
        var sets = 0
        var affected = 0
        var steps = 0
        var flips = 0
        val eg = ArrayList<String>()
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? AcRemote ?: continue
            sets++
            val m = AcModel(d)
            var hit = false
            // From every mode, default fan/swing, sweep the temperature up from the bottom with the rocker.
            for (mode in d.modes) {
                val start = m.restore(AcState(true, mode, d.minTemperature, if ("auto" in d.fans) "auto" else d.fans.firstOrNull() ?: "", if ("off" in d.swings) "off" else d.swings.firstOrNull() ?: ""))
                if (start.state.mode != mode) continue
                var s: AcSnapshot = start
                val trail = StringBuilder("${s.state.temperature}/${s.state.fan}/${s.state.swing}")
                var changed = 0
                var prevFan = s.state.fan
                repeat(80) {
                    val n = m.step(s, true)
                    if (n == s) return@repeat
                    if (n.state.fan != s.state.fan || n.state.swing != s.state.swing) {
                        steps++; changed++; hit = true
                        if (n.state.fan == prevFan && n.state.fan != s.state.fan) flips++
                    }
                    prevFan = s.state.fan
                    s = n
                    trail.append(" > ${s.state.temperature}/${s.state.fan}/${s.state.swing}")
                }
                if (changed > 0 && eg.size < 6) eg += "$ref ${mode.id}: $trail"
            }
            if (hit) affected++
        }
        println("REVIEW2 rocker sweep: $sets sets; $affected have a temperature step that also changes fan or swing ($steps steps, $flips flip back)")
        eg.forEach { println("REVIEW2   $it") }
    }

    @Test
    fun printSetsWithoutTurnOff() {
        val lib = lib()
        assumeTrue(lib != null)
        lib!!
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? AcRemote ?: continue
            val p = Probes.of(d, DeviceCategory.AC) ?: continue
            if (p.off == null) {
                val base = d.nearestValid(d.defaultState.copy(power = true))
                val off = d.powerCommand(false, base)
                val on = d.powerCommand(true, base)
                val sameAsState = off == d.commandFor(base)
                println("REVIEW2 no Turn off: $ref default=$base off==on:${off == on} off==stateFrame:$sameAsState $d")
            }
        }
    }
}
