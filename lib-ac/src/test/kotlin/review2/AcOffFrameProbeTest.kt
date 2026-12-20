package review2

import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.DeviceCategory
import app.infra.lib.ac.AcLibrary
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Throwaway: off frames that equal a state frame (docs/review/flows-and-ac.md). Print only. */
class AcOffFrameProbeTest {
    @Test
    fun printOffFramesEqualToAStateFrame() {
        val f = listOf(File("../app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
        assumeTrue(f != null)
        val lib = RandomAccessFile(f!!, "r").use { raf -> AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
        var sets = 0
        var hits = 0
        for (b in lib.brands(DeviceCategory.AC)) {
            val infos = lib.codesets(DeviceCategory.AC, b.id)
            for ((rank, info) in infos.withIndex()) {
                val d = lib.load(DeviceCategory.AC, info.ref) as? AcRemote ?: continue
                sets++
                val off = d.commandFor(d.defaultState.copy(power = false))
                @Suppress("UNCHECKED_CAST")
                val states = (d as Any).javaClass.getMethod("allStates").invoke(d) as List<AcState>
                val same = states.filter { d.commandFor(it) == off }
                if (same.isNotEmpty()) {
                    hits++
                    println("REVIEW2 off frame == state frame: ${info.ref} (rank ${rank + 1} of ${infos.size} for ${b.name}, models=${info.models.take(3)}): ${same.size} of ${states.size} states, e.g. ${same.take(3)}")
                }
            }
        }
        println("REVIEW2 off-frame check: $sets stateful sets, $hits whose off frame equals a state frame")
    }
}

class AcSimpleDuplicateProbeTest {
    @Test
    fun printSimpleAcButtonsSharingACommand() {
        val f = listOf(File("../app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
        assumeTrue(f != null)
        val lib = RandomAccessFile(f!!, "r").use { raf -> AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
        var sets = 0
        var withDup = 0
        var offDup = 0
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? app.infra.core.ButtonRemote ?: continue
            sets++
            val groups = d.buttons.groupBy { it.command }.filter { it.value.size > 1 }
            if (groups.isEmpty()) continue
            withDup++
            val offShared = groups.values.any { g -> g.any { it.key == app.infra.core.Keys.POWER_OFF } && g.any { it.key != app.infra.core.Keys.POWER_OFF && it.key != app.infra.core.Keys.POWER } }
            if (offShared) offDup++
            if (withDup <= 8 || offShared) println("REVIEW2 simple AC $ref shared commands: " + groups.values.joinToString(" | ") { g -> g.joinToString("=") { "${it.key.ifEmpty { "custom" }}:${it.label}" } })
        }
        println("REVIEW2 simple ACs: $sets sets, $withDup with buttons sharing one command, $offDup where POWER_OFF shares its command with a non-power key")
    }
}

class AcPowerFrameProbeTest {
    @Test
    fun printSeparatePowerFrameKinds() {
        val f = listOf(File("../app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
        assumeTrue(f != null)
        val lib = RandomAccessFile(f!!, "r").use { raf -> AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
        var separate = 0
        var offIsPowerFrame = 0
        var onlyOnFrame = 0
        val eg = ArrayList<String>()
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? AcRemote ?: continue
            val pf = (d as Any).javaClass.getMethod("powerOnCommand").invoke(d) as app.infra.core.RawCommand? ?: continue
            separate++
            val s = d.defaultState
            val off = d.commandFor(s.copy(power = false)) as app.infra.core.RawCommand
            val on = d.powerCommand(true, s) as app.infra.core.RawCommand
            if (off.first.contentEquals(pf.first)) { offIsPowerFrame++; if (eg.size < 5) eg += ref }
            if (on.first.contentEquals(pf.first)) onlyOnFrame++
        }
        println("REVIEW2 separate power frame: $separate sets; off frame == power frame (a toggle): $offIsPowerFrame ${eg}; powerCommand(true) is the power frame alone (no state): $onlyOnFrame")
    }
}

class AcMideaDecodeProbeTest {
    @Test
    fun printBmrkuwicFramesAsBytes() {
        val f = listOf(File("../app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
        assumeTrue(f != null)
        val lib = RandomAccessFile(f!!, "r").use { raf -> AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
        val refs = lib.allRefs()
        for (ref in listOf("midea/bmrkuwic", "lg/qpf6isuc", "whirlpool/tmdnlhtb", "lennox/xsnvr3qa")) {
            if (ref !in refs) { println("REVIEW2 decode: $ref not in pack"); continue }
            val d = lib.load(DeviceCategory.AC, ref) as AcRemote
            fun bytes(c: app.infra.core.IrCommand?): String {
                val p = (c as app.infra.core.RawCommand).first
                val sb = StringBuilder()
                var bits = 0; var n = 0
                var i = 2
                while (i + 1 < p.size) {
                    val space = p[i + 1]
                    if (space > 3000) { if (n > 0) sb.append("[${n}b]"); sb.append(" | "); bits = 0; n = 0; i += 4; continue }
                    bits = bits or ((if (space > 1000) 1 else 0) shl (n % 8)); n++
                    if (n % 8 == 0) { sb.append(String.format("%02X ", bits)); bits = 0 }
                    i += 2
                }
                return sb.toString().trim() + " (${p.size} entries, hdr ${p[0]}/${p[1]})"
            }
            val s = d.defaultState
            println("REVIEW2 decode $ref off      : ${bytes(d.commandFor(s.copy(power = false)))}")
            val fans = d.fans.ifEmpty { listOf("") }
            for (t in listOf(s.temperature - 1, s.temperature, s.temperature + 1)) {
                println("REVIEW2 decode $ref ${s.mode.id} ${t} ${fans.first()}: ${bytes(d.commandFor(s.copy(temperature = t, fan = fans.first())))}")
            }
        }
    }
}
