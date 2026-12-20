package review2

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.CompositeLibrary
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.IrLibrary
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.ir.Encoders
import app.infra.lib.ac.AcLibrary
import app.infra.lib.buttons.ButtonLibrary
import app.infra.remote.ui.ac.AcAxis
import app.infra.remote.ui.ac.AcModel
import app.infra.remote.ui.ac.AcScheduler
import app.infra.remote.ui.ac.AcSnapshot
import app.infra.remote.ui.ac.AcThrottle
import app.infra.remote.ui.add.ConfirmKey
import app.infra.remote.ui.add.PairingSession
import app.infra.remote.ui.add.PairingView
import app.infra.remote.ui.add.Probe
import app.infra.remote.ui.add.Probes
import app.infra.remote.ui.add.RenderedSignalIds
import app.infra.remote.ui.add.SignalMatch
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.random.Random

/**
 * Throwaway probes for the flows-and-ac review (docs/review/flows-and-ac.md). Every probe PRINTS what it
 * observes ("REVIEW2 ..." lines in the test's stdout) instead of failing, so the suite stays green when a
 * reported bug is fixed. Delete whenever you like.
 */
class FlowsAcReviewProbeTest {

    private fun map(name: String): ByteBuffer? {
        val f = listOf(File("src/main/assets/irdb/$name"), File("app/src/main/assets/irdb/$name")).firstOrNull { it.isFile }
            ?: return null
        RandomAccessFile(f, "r").use { raf -> return raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()) }
    }

    private fun acLib(): AcLibrary? = map("ac.pack")?.let { AcLibrary(it) }

    private fun library(): IrLibrary? {
        val parts = ArrayList<IrLibrary>()
        map("buttons.pack")?.let { parts += ButtonLibrary(it) }
        map("ac.pack")?.let { parts += AcLibrary(it) }
        return if (parts.isEmpty()) null else CompositeLibrary(parts)
    }

    // ------------------------------------------------------------------ pairing session

    private fun probe(test: Int, confirm: List<Int>) = Probe(
        "power", "Power", ProtocolCommand("NEC1", 1, -1, test),
        confirm.map { ConfirmKey("k$it", "k$it", ProtocolCommand("NEC1", 1, -1, it)) },
    )

    @Test
    fun printWhatASecondAnswerTapDoes() {
        // Candidates 0 and 1 share the power signal (F=10) but differ in their confirm keys.
        val a = PairingSession(3)
        a.resolve(0, probe(10, listOf(1, 2)))
        a.resolve(1, probe(10, listOf(1, 3)))
        a.resolve(2, probe(20, listOf(1, 2)))
        a.pressed(); a.answerYes()
        a.answerNotAll() // tap 1: candidate 0's confirm keys failed -> sibling 1 in Confirm
        val afterFirst = a.view
        a.answerNotAll() // tap 2 (double tap, same screen position): sibling 1 never tried
        println("REVIEW2 double 'Not all': after tap 1 = $afterFirst; after tap 2 = ${a.view}")

        val b = PairingSession(1)
        b.resolve(0, probe(10, listOf(1, 2)))
        b.pressed(); b.answerYes()
        val confirm = b.view
        b.answerAllWorked() // second tap of a double tap on "Yes" lands on "All worked" (same place)
        println("REVIEW2 double 'Yes': after tap 1 = ${confirm.javaClass.simpleName}; after tap 2 = ${b.view.javaClass.simpleName}")
    }

    // ------------------------------------------------------------------ stateful AC probes on the real pack

    @Test
    fun printStatefulAcProbeShapes() {
        val lib = acLib()
        assumeTrue("ac.pack missing", lib != null)
        lib!!
        var stateful = 0
        var noConfirm = 0
        var oneConfirm = 0
        var noOff = 0
        val examples = ArrayList<String>()
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? AcRemote ?: continue
            stateful++
            val p = Probes.of(d, DeviceCategory.AC, ids = RenderedSignalIds(Encoders.default)) ?: continue
            if (p.confirm.isEmpty()) noConfirm++
            if (p.confirm.size == 1) oneConfirm++
            if (!p.hasConfirm && examples.size < 6) {
                val base = d.nearestValid(d.defaultState.copy(power = true))
                examples += "$ref default=${base.mode.id} ${base.temperature} (range ${d.minTemperature}-${d.maxTemperature}) confirm=${p.confirm.map { it.label }}"
            }
            if (p.off == null) noOff++
        }
        println("REVIEW2 stateful AC probes: $stateful sets; Yes saves without a temperature check (fewer than 2 confirm keys): ${noConfirm + oneConfirm} ($noConfirm with none, $oneConfirm with one); no 'Turn off': $noOff")
        examples.forEach { println("REVIEW2   e.g. $it") }
    }

    // ------------------------------------------------------------------ "same signal" merges

    /** Max per-duration difference and how many durations differ by more than 60 us (first forms). */
    private fun diff(a: RawCommand, b: RawCommand): Pair<Int, Int>? {
        val fa = SignalMatch.reduce(Encoders.default.encode(a, 0)).frames
        val fb = SignalMatch.reduce(Encoders.default.encode(b, 0)).frames
        if (fa.size != fb.size) return null
        var max = 0
        var big = 0
        for (k in fa.indices) {
            if (fa[k].size != fb[k].size) return null
            for (i in fa[k].indices) {
                val d = abs(fa[k][i] - fb[k][i])
                if (d > max) max = d
                if (d > 60) big++
            }
        }
        return max to big
    }

    private fun render(c: IrCommand): RawCommand {
        val t = Encoders.default.encode(c, 0)
        return RawCommand(t.carrierHz, t.first, t.repeat)
    }

    @Test
    fun printSuspiciousTestSignalMergesInTheRealPacks() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        var merged = 0
        var suspicious = 0
        val examples = ArrayList<String>()
        for (category in lib.categories) {
            for (b in lib.brands(category)) {
                val infos = lib.codesets(category, b.id)
                if (infos.size < 2) continue
                val ids = RenderedSignalIds(Encoders.default)
                val tests = infos.mapNotNull { info ->
                    val p = runCatching { Probes.of(lib.load(category, info.ref), category, ids = ids) }.getOrNull() ?: return@mapNotNull null
                    Triple(info.ref, p.test, p.signal)
                }
                val byId = tests.groupBy { it.third }
                for ((_, g) in byId) {
                    if (g.size < 2) continue
                    val rep = g[0]
                    for (o in g.drop(1)) {
                        if (o.second == rep.second) continue
                        merged++
                        val d = runCatching { diff(render(rep.second), render(o.second)) }.getOrNull() ?: continue
                        // Few durations far apart = a different symbol, not jitter or a scale/offset.
                        if (d.first >= 120 && d.second in 1..3) {
                            suspicious++
                            if (examples.size < 12) examples += "${category.id}/${b.id}: ${rep.first} ${rep.second} ~ ${o.first} ${o.second}: max diff ${d.first}us in ${d.second} durations"
                        }
                    }
                }
            }
        }
        println("REVIEW2 test-signal merges between non-identical commands: $merged; suspicious (1-3 durations differ by >= 120us): $suspicious")
        examples.forEach { println("REVIEW2   $it") }
    }

    @Test
    fun printFineStepProtocolFalseMerges() {
        // A raw capture identical to the rendering of one key vs the protocol parameters of another key.
        val enc = Encoders.default
        for (proto in listOf("XMP", "XMP-1", "NEC1", "RC6", "Sony12", "RECS80", "Kaseikyo", "Denon")) {
            var pairs = 0
            var merged = 0
            val eg = ArrayList<String>()
            val fs = (0 until 64).toList()
            val params = { f: Int -> if (proto.startsWith("XMP")) mapOf("D" to 1L, "S" to 2L, "F" to f.toLong()) else mapOf("D" to 1L, "F" to f.toLong()) }
            val cmds = fs.mapNotNull { f -> ProtocolCommand(proto, params(f)).takeIf { enc.canEncode(it) && runCatching { enc.encode(it) }.isSuccess } }
            for (i in cmds.indices) for (j in cmds.indices) {
                if (i == j) continue
                pairs++
                val ids = RenderedSignalIds(enc)
                val a = ids(render(cmds[i])) // the "capture"
                val b = ids(cmds[j])
                if (a == b) {
                    merged++
                    if (eg.size < 4) eg += "${cmds[i]} ~ ${cmds[j]}"
                }
            }
            println("REVIEW2 fine-step $proto: ${cmds.size} codes, capture-vs-params pairs merged: $merged of $pairs ${eg.joinToString("; ")}")
        }
    }

    @Test
    fun printButtonLibraryCategories() {
        val b = map("buttons.pack")?.let { ButtonLibrary(it) }
        assumeTrue("buttons.pack missing", b != null)
        val lib = library()!!
        println("REVIEW2 buttons.pack categories: ${b!!.categories.map { it.id }}; composite AC brands=${lib.brands(DeviceCategory.AC).size}")
        // Duplicate brand ids in a category would crash the brand list's LazyColumn keys.
        for (c in lib.categories) {
            val ids = lib.brands(c).map { it.id }
            val dup = ids.groupBy { it }.filter { it.value.size > 1 }.keys
            if (dup.isNotEmpty()) println("REVIEW2 duplicate brand ids in ${c.id}: $dup")
        }
    }

    // ------------------------------------------------------------------ AC model on the real pack

    @Test
    fun printAcModelInconsistencies() {
        val lib = acLib()
        assumeTrue("ac.pack missing", lib != null)
        lib!!
        val rnd = Random(3)
        var sets = 0
        var deadMode = 0
        var hiddenMode = 0
        var stepMovesFan = 0
        var stepMovesSwing = 0
        var invalid = 0
        var nullPower = 0
        var throws = 0
        val eg = LinkedHashMap<String, String>()
        for (ref in lib.allRefs()) {
            val d = lib.load(DeviceCategory.AC, ref) as? AcRemote ?: continue
            sets++
            val m = AcModel(d)
            var s: AcSnapshot = if (rnd.nextBoolean()) m.initial() else m.restore(
                AcState(rnd.nextBoolean(), d.modes[rnd.nextInt(d.modes.size)], d.minTemperature + rnd.nextInt(30),
                    (d.fans + "bogus").random(rnd), (d.swings + "bogus").random(rnd)),
            )
            try {
                repeat(120) {
                    val v = m.view(s)
                    if (!m.isValid(v.state) || d.commandFor(v.state.copy(power = true)) == null) {
                        invalid++; eg.putIfAbsent("invalid", "$ref ${v.state}")
                    }
                    if (m.powerCommand(s) == null || m.powerCommand(m.togglePower(s)) == null) {
                        nullPower++; eg.putIfAbsent("nullPower", "$ref ${v.state}")
                    }
                    for ((mode, enabled) in v.modes) {
                        if (mode == v.state.mode) continue
                        val moved = m.setMode(s, mode).state.mode == mode
                        if (enabled && !moved) { deadMode++; eg.putIfAbsent("deadMode", "$ref ${v.state} -> $mode") }
                        if (!enabled && moved) { hiddenMode++; eg.putIfAbsent("hiddenMode", "$ref ${v.state} -> $mode") }
                    }
                    for (t in listOfNotNull(v.up, v.down)) {
                        if (t.fan != v.state.fan) { stepMovesFan++; eg.putIfAbsent("stepMovesFan", "$ref ${v.state} -> $t") }
                        if (t.swing != v.state.swing) { stepMovesSwing++; eg.putIfAbsent("stepMovesSwing", "$ref ${v.state} -> $t") }
                    }
                    s = when (rnd.nextInt(6)) {
                        0 -> m.setMode(s, d.modes.random(rnd))
                        1 -> if (d.fans.isNotEmpty()) m.setFan(s, d.fans.random(rnd)) else s
                        2 -> if (d.swings.isNotEmpty()) m.setSwing(s, d.swings.random(rnd)) else s
                        3 -> m.step(s, true)
                        4 -> m.step(s, false)
                        else -> if (rnd.nextInt(4) == 0) m.togglePower(s) else m.step(s, rnd.nextBoolean())
                    }
                }
            } catch (e: Exception) {
                throws++; eg.putIfAbsent("throws", "$ref ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        println("REVIEW2 AcModel walk over $sets real sets: invalid=$invalid nullPower=$nullPower enabledButDeadMode=$deadMode disabledButReachableMode=$hiddenMode stepMovesFan=$stepMovesFan stepMovesSwing=$stepMovesSwing throws=$throws")
        eg.forEach { (k, v) -> println("REVIEW2   $k: $v") }
    }

    // ------------------------------------------------------------------ throttle

    private class FakeScheduler {
        var now = 0L
        private val tasks = ArrayList<Pair<Long, () -> Unit>>()
        val scheduler = AcScheduler { delay, task ->
            val entry = (now + delay) to task
            tasks += entry
            ({ tasks.remove(entry); Unit })
        }

        fun advance(to: Long) {
            while (true) {
                val next = tasks.filter { it.first <= to }.minByOrNull { it.first } ?: break
                tasks.remove(next)
                now = next.first
                next.second()
            }
            now = to
        }

        val pending: Int get() = tasks.size
    }

    @Test
    fun printThrottleFuzz() {
        val rnd = Random(5)
        var runs = 0
        var finalWrong = 0
        var tooClose = 0
        var leftover = 0
        val eg = ArrayList<String>()
        repeat(3000) {
            runs++
            val fs = FakeScheduler()
            val sent = ArrayList<Pair<Long, IrCommand>>()
            val immediates = HashSet<Int>()
            val th = AcThrottle({ fs.now }, fs.scheduler, { sent += fs.now to it })
            var last: IrCommand? = null
            val cmds = List(4) { k -> RawCommand(38000, intArrayOf(500, 500 + k * 50 + rnd.nextInt(2) * 200_000)) }
            repeat(1 + rnd.nextInt(12)) {
                fs.advance(fs.now + rnd.nextLong(0, 700))
                val c = cmds[rnd.nextInt(cmds.size)]
                if (rnd.nextInt(8) == 0) { immediates += sent.size; th.immediate(c) } else th.change(c)
                last = c
            }
            fs.advance(fs.now + 5_000)
            if (fs.pending != 0) leftover++
            if (sent.isEmpty() || sent.last().second != last) {
                finalWrong++; if (eg.size < 3) eg += "last=$last sent=${sent.map { it.second }}"
            }
            for (i in 1 until sent.size) {
                if (i in immediates) continue
                val gap = sent[i].first - sent[i - 1].first
                val need = maxOf(AcThrottle.WINDOW_MS, AcThrottle.durationMs(sent[i - 1].second))
                if (gap < need) tooClose++
            }
        }
        println("REVIEW2 throttle fuzz: $runs runs, final state not the last transmission=$finalWrong, coalesced sends closer than the window=$tooClose, timers left=$leftover ${eg.joinToString(" | ")}")
    }
}
