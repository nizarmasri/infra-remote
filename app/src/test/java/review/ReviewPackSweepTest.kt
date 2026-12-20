package review

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.IrLibrary
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.ir.Encoders
import app.infra.lib.ac.AcLibrary
import app.infra.lib.buttons.ButtonLibrary
import app.infra.remote.ui.kit.Hold
import app.infra.remote.ui.kit.KeyActions
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Reviewer's sweep: every command of the real packs through Encoders.default and a copy of the
 * sender's call planner (450 ms / 1000 entries, split at OFF gaps >= 10 ms, trailing gap trimmed).
 * Prints counts only; no assertions (data, not code, decides these numbers).
 */
class ReviewPackSweepTest {

    private fun map(name: String): ByteBuffer? {
        val f = listOf(File("src/main/assets/irdb/$name"), File("app/src/main/assets/irdb/$name")).firstOrNull { it.isFile } ?: return null
        RandomAccessFile(f, "r").use { raf -> return raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()) }
    }

    /** Copy of app.infra.ir.CallPlanner (internal to :ir): returns (signalUs, entries) per call. */
    private fun plan(p: IntArray): List<Pair<Long, Int>> {
        val prefix = LongArray(p.size + 1)
        for (i in p.indices) prefix[i + 1] = prefix[i] + p[i]
        val out = ArrayList<Pair<Long, Int>>()
        fun split(a: Int, b: Int) {
            val sig = prefix[b - 1] - prefix[a]
            val entries = b - a - 1
            if (sig <= 450_000 && entries <= 1000) { out += sig to entries; return }
            var g = -1
            var i = a + 1
            while (i < b - 1) { if (p[i] >= 10_000 && (g < 0 || p[i] > p[g])) g = i; i += 2 }
            if (g < 0) { out += sig to entries; return }
            split(a, g + 1); split(g + 1, b)
        }
        split(0, p.size)
        return out
    }

    private class Stats(val name: String) {
        var commands = 0
        var raw = 0
        var encodeFail = HashMap<String, Int>()
        var carrierOut = HashMap<Int, Int>()
        var firstOver450 = 0
        var splitFirst = 0
        var overBudgetCall = 0
        val overBudgetExamples = ArrayList<String>()
        var repeatHoldNoRepeat = 0
        var repeatHoldNoRepeatRaw = 0
        var maxFirstUs = 0L
        var maxEntries = 0
        var over500 = 0
        val over500Gaps = ArrayList<Int>()
        val holdNoRepeatDur = ArrayList<Long>()
        val holdNoRepeatShortByCat = HashMap<String, Int>()
        fun print() {
            println("REVIEW-SWEEP $name: commands=$commands raw=$raw encodeFail=${encodeFail.values.sum()} ${encodeFail.entries.sortedByDescending { it.value }.take(6)}")
            println("REVIEW-SWEEP $name: carriers outside 30-60 kHz=${carrierOut.entries.sortedByDescending { it.value }.take(8)}")
            println("REVIEW-SWEEP $name: first>450ms=$firstOver450 splitFirst=$splitFirst callsOverBudgetSentWhole=$overBudgetCall maxFirst=${maxFirstUs}us maxEntries=$maxEntries")
            overBudgetExamples.take(6).forEach { println("REVIEW-SWEEP $name:   over budget: $it") }
            println("REVIEW-SWEEP $name: Hold.Repeat/Continuous keys without a repeat part (resend first)=$repeatHoldNoRepeat (raw $repeatHoldNoRepeatRaw)")
            println("REVIEW-SWEEP $name: calls > 500 ms (kernel IR_MAX_DURATION) sent whole=$over500; their longest OFF gap (us) sorted=${over500Gaps.sorted()}")
            val d = holdNoRepeatDur.sorted()
            println("REVIEW-SWEEP $name: hold-no-repeat keys with first <= 125 ms by category/key: ${holdNoRepeatShortByCat.entries.sortedByDescending { it.value }.take(12)}")
            if (d.isNotEmpty()) println("REVIEW-SWEEP $name: hold-no-repeat first durations us min=${d.first()} median=${d[d.size / 2]} max=${d.last()}; <=125ms (2+ sends in a 250 ms press)=${d.count { it <= 125_000 }}")
        }
    }

    private fun check(st: Stats, cmd: IrCommand, key: String, where: String) {
        st.commands++
        if (cmd is RawCommand) st.raw++
        val tx = try {
            Encoders.default.encode(cmd, 0)
        } catch (e: Exception) {
            val k = if (cmd is ProtocolCommand) cmd.protocol else "raw: ${e.message?.take(40)}"
            st.encodeFail.merge(k, 1, Int::plus)
            return
        }
        if (tx.carrierHz !in 30_000..60_000) st.carrierOut.merge(tx.carrierHz, 1, Int::plus)
        val firstUs = tx.first.sumOf { it.toLong() }
        st.maxFirstUs = maxOf(st.maxFirstUs, firstUs)
        st.maxEntries = maxOf(st.maxEntries, tx.first.size)
        if (firstUs - tx.first.last() > 450_000) st.firstOver450++
        for ((label, p) in listOfNotNull("first" to tx.first, tx.repeat?.let { "repeat" to it })) {
            val calls = plan(p)
            if (label == "first" && calls.size > 1) st.splitFirst++
            for ((sig, n) in calls) if (sig > 450_000 || n > 1000) {
                if (sig > 500_000) {
                    st.over500++
                    var g = 0
                    var i = 1
                    while (i < p.size - 1) { g = maxOf(g, p[i]); i += 2 }
                    st.over500Gaps += g
                }
                st.overBudgetCall++
                if (st.overBudgetExamples.size < 6) st.overBudgetExamples += "$where key=$key $label ${sig}us ${n}e ($cmd)"
            }
        }
        val hold = KeyActions.holdFor(key)
        if (hold != Hold.None && tx.repeat == null) {
            st.repeatHoldNoRepeat++
            st.holdNoRepeatDur += tx.first.sumOf { it.toLong() }
            if (tx.first.sumOf { it.toLong() } <= 125_000) st.holdNoRepeatShortByCat.merge(where.substringBefore('/') + ":" + key, 1, Int::plus)
            if (cmd is RawCommand) st.repeatHoldNoRepeatRaw++
        }
    }

    private fun sweep(lib: IrLibrary, categories: List<DeviceCategory>, name: String) {
        val st = Stats(name)
        for (c in categories) for (b in lib.brands(c)) for (info in lib.codesets(c, b.id)) {
            val def = try { lib.load(c, info.ref) } catch (e: Exception) { st.encodeFail.merge("load: ${e.javaClass.simpleName}", 1, Int::plus); continue }
            when (def) {
                is ButtonRemote -> def.buttons.forEach { check(st, it.command, it.key, "${c.id}/${b.id}/${info.ref}") }
                is AcRemote -> {
                    val states = buildList {
                        add(def.defaultState)
                        add(def.defaultState.copy(power = false))
                        for (m in def.modes) for (t in listOf(def.minTemperature, def.maxTemperature)) add(def.nearestValid(def.defaultState.copy(mode = m, temperature = t)))
                    }
                    for (s in states) def.commandFor(s)?.let { check(st, it, "", "${c.id}/${b.id}/${info.ref} ${s.mode} ${s.temperature}") }
                }
            }
        }
        st.print()
    }

    /** Dumps the structure of the longest over-budget capture: is it one frame repeated with short gaps? */
    @Test
    fun dumpLongestOverBudgetCapture() {
        val buf = map("buttons.pack")
        assumeTrue(buf != null)
        val lib = ButtonLibrary(buf!!)
        for ((brand, ref, key) in listOf(Triple("lasko", "1f3fd7f42344", "POWER"), Triple("honeywell", "ee8f78c3c623", "OSCILLATE"))) {
            // (lead) The pack is rebuilt in place; skip captures that no longer exist.
            val def = runCatching { lib.load(DeviceCategory.FAN, ref) as ButtonRemote }.getOrNull() ?: continue
            val p = Encoders.default.encode((def[key] ?: continue).command, 0).first
            // Cut at OFF gaps >= 3 ms and describe each burst: entries, duration, and a hash of its rounded shape.
            val bursts = ArrayList<String>()
            var startI = 0
            var i = 1
            while (i < p.size) {
                if (p[i] >= 3_000 || i == p.size - 1) {
                    val seg = p.copyOfRange(startI, i)
                    val shape = seg.joinToString("") { if (it < 800) "s" else "L" } // short/long symbols
                    bursts += "${seg.size}e/${seg.sumOf { it.toLong() } / 1000}ms[$shape]+gap${p[i] / 1000}ms"
                    startI = i + 1
                }
                i += 2
            }
            println("REVIEW-DUMP fan/$brand/$ref $key total=${p.sumOf { it.toLong() } / 1000}ms entries=${p.size} bursts=${bursts.size}: ${bursts.joinToString("  ")}")
        }
    }

    @Test
    fun buttonsPack() {
        val buf = map("buttons.pack")
        assumeTrue(buf != null)
        val lib = ButtonLibrary(buf!!)
        sweep(lib, lib.categories, "buttons")
    }

    @Test
    fun acPack() {
        val buf = map("ac.pack")
        assumeTrue(buf != null)
        val lib = try { AcLibrary(buf!!) } catch (e: Throwable) { println("REVIEW-SWEEP ac: cannot open (${e.message})"); return }
        sweep(lib, lib.categories, "ac")
        @Suppress("UNUSED_VARIABLE") val unused = AcMode.COOL
    }
}
