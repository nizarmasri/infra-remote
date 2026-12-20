package review2

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.RawCommand
import app.infra.lib.ac.AcDataException
import app.infra.lib.ac.AcLibrary
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.random.Random

/**
 * Throwaway probes for the flows-and-ac review (docs/review/flows-and-ac.md). They PRINT what they find
 * (so the suite stays green) and only fail on a crash of the probe itself. Delete whenever you like.
 */
class AcPackReviewProbeTest {

    private fun lib(): AcLibrary? {
        val f = listOf(File("../app/src/main/assets/irdb/ac.pack"), File("app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
            ?: return null
        RandomAccessFile(f, "r").use { raf -> return AcLibrary(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
    }

    private fun patternProblem(c: IrCommand?): String? {
        if (c == null) return "null"
        if (c !is RawCommand) return null
        val p = c.first
        if (p.isEmpty() || p.size % 2 != 0) return "odd/empty length ${p.size}"
        if (p.any { it <= 0 }) return "non-positive duration"
        val total = p.sumOf { it.toLong() }
        if (total > 1_900_000L) return "total ${total}us > 1.9s"
        if (c.carrierHz !in 20_000..100_000) return "carrier ${c.carrierHz}"
        return null
    }

    @Test
    fun walkEveryStatefulCodeSet() {
        val lib = lib()
        assumeTrue("ac.pack missing", lib != null)
        lib!!
        val rnd = Random(7)
        val refs = lib.allRefs()
        var stateful = 0
        var simple = 0
        val problems = LinkedHashMap<String, MutableList<String>>()
        fun note(kind: String, what: String) {
            val l = problems.getOrPut(kind) { ArrayList() }
            if (l.size < 6) l += what else if (l.size == 6) l += "..."
            counts[kind] = (counts[kind] ?: 0) + 1
        }
        var offGrid = 0
        var offGridSets = 0
        var powerSeparate = 0
        var nonIdempotent = 0
        var modeLost = 0
        var largestSnap = 0 to ""
        for (ref in refs) {
            val def = try {
                lib.load(DeviceCategory.AC, ref)
            } catch (e: Exception) {
                note("load throws", "$ref ${e.javaClass.simpleName}: ${e.message}")
                continue
            }
            val snap = lib.snapshot(DeviceCategory.AC, ref)
            if (snap.size > largestSnap.first) largestSnap = snap.size to ref
            val restored = lib.restore(DeviceCategory.AC, snap)
            when (def) {
                is ButtonRemote -> {
                    simple++
                    for (b in def.buttons) patternProblem(b.command)?.let { note("simple pattern", "$ref ${b.key}/${b.label}: $it") }
                    val r = restored as ButtonRemote
                    if (r.buttons.size != def.buttons.size || r.buttons.indices.any { r.buttons[it].command != def.buttons[it].command }) {
                        note("simple snapshot differs", ref)
                    }
                }
                is AcRemote -> {
                    stateful++
                    val r = restored as AcRemote
                    if (def.fans.toSet().size != def.fans.size || def.swings.toSet().size != def.swings.size) note("duplicate fan/swing tokens", "$ref ${def.fans} ${def.swings}")
                    if (def.fans.any { it.isBlank() } || def.swings.any { it.isBlank() }) note("blank fan/swing token", "$ref ${def.fans} ${def.swings}")
                    if (def.modes.isEmpty()) note("no modes", ref)
                    val d = def.defaultState
                    if (!d.power) note("defaultState power off", ref)
                    if (def.commandFor(d) == null) note("defaultState has no command", ref)
                    if (d.mode !in def.modes) note("defaultState mode not in modes", ref)
                    patternProblem(def.powerCommand(true, d))?.let { note("powerCommand(true, default)", "$ref: $it") }
                    patternProblem(def.powerCommand(false, d))?.let { note("powerCommand(false, default)", "$ref: $it") }
                    if (def.powerCommand(true, d) != def.commandFor(d)) powerSeparate++
                    // Grid regularity: every state temperature must lie on min + k*step (AcModel's grid).
                    val step = def.temperatureStep
                    var off = 0
                    val states = (def as Any).javaClass.getMethod("allStates").invoke(def) as List<*>
                    for (s0 in states) {
                        val s = s0 as AcState
                        val k = (s.temperature - def.minTemperature) / step
                        if (kotlin.math.abs(k - kotlin.math.round(k)) > 0.01f) off++
                        val c = def.commandFor(s)
                        patternProblem(c)?.let { note("state pattern", "$ref $s: $it") }
                        if (c != r.commandFor(s)) note("restore differs (commandFor)", "$ref $s")
                        if (def.powerCommand(true, s) != r.powerCommand(true, s)) note("restore differs (powerCommand)", "$ref $s")
                        patternProblem(def.powerCommand(true, s))?.let { note("powerCommand(true, s) pattern", "$ref $s: $it") }
                        patternProblem(def.powerCommand(false, s))?.let { note("powerCommand(false, s) pattern", "$ref $s: $it") }
                    }
                    if (off > 0) { offGrid += off; offGridSets++ ; note("state temperature off min+k*step grid", "$ref ($off states) step=$step min=${def.minTemperature}") }
                    // Random states through nearestValid: must have a command, keep a valid mode, be idempotent.
                    val fanPool = def.fans + listOf("", "bogus")
                    val swingPool = def.swings + listOf("", "bogus")
                    repeat(300) {
                        val mode = AcMode.entries[rnd.nextInt(AcMode.entries.size)]
                        val t = def.minTemperature - 6f + rnd.nextInt(((def.maxTemperature - def.minTemperature + 12f) * 2f).toInt() + 1) / 2f
                        val s = AcState(rnd.nextBoolean(), mode, if (rnd.nextInt(40) == 0) Float.NaN else t,
                            fanPool[rnd.nextInt(fanPool.size)], swingPool[rnd.nextInt(swingPool.size)])
                        val n = try { def.nearestValid(s) } catch (e: Exception) {
                            note("nearestValid throws", "$ref $s ${e.javaClass.simpleName}: ${e.message}"); return@repeat
                        }
                        if (n.power != s.power) note("nearestValid changes power", "$ref $s -> $n")
                        val on = n.copy(power = true)
                        if (def.commandFor(on) == null) note("nearestValid state has no command", "$ref $s -> $n")
                        if (def.nearestValid(n) != n) { nonIdempotent++; note("nearestValid not idempotent", "$ref $s -> $n -> ${def.nearestValid(n)}") }
                        if (mode in def.modes && n.mode != mode) {
                            modeLost++
                        }
                        if (n.fan !in def.fans && def.fans.isNotEmpty()) note("nearestValid fan not in fans", "$ref $s -> $n")
                        if (n.swing !in def.swings && def.swings.isNotEmpty()) note("nearestValid swing not in swings", "$ref $s -> $n")
                        if (def.powerCommand(false, n) == null) note("powerCommand(false) null", "$ref $n")
                        patternProblem(def.powerCommand(true, on))?.let { note("powerCommand(true, nearest) pattern", "$ref $n: $it") }
                    }
                }
            }
        }
        println("REVIEW2 ac walk: ${refs.size} refs, stateful=$stateful simple=$simple, separate power frame=$powerSeparate")
        println("REVIEW2 ac walk: off-grid state temperatures=$offGrid in $offGridSets sets; mode in modes but nearestValid left it=$modeLost; non-idempotent=$nonIdempotent")
        println("REVIEW2 ac walk: largest snapshot ${largestSnap.first} bytes (${largestSnap.second})")
        for ((k, v) in problems) println("REVIEW2 problem [$k] x${counts[k]}: ${v.joinToString(" | ")}")
        if (problems.isEmpty()) println("REVIEW2 ac walk: no problems")
    }

    private val counts = HashMap<String, Int>()

    @Test
    fun corruptAndTruncatedSnapshotsNeverEscapeAsOtherExceptions() {
        val lib = lib()
        assumeTrue("ac.pack missing", lib != null)
        lib!!
        val refs = lib.allRefs()
        val rnd = Random(11)
        val picks = (refs.shuffled(rnd).take(40) + refs.first() + refs.last()).distinct()
        var tried = 0
        var accepted = 0
        val odd = ArrayList<String>()
        for (ref in picks) {
            val snap = lib.snapshot(DeviceCategory.AC, ref)
            val variants = ArrayList<ByteArray>()
            for (n in 0 until snap.size step maxOf(1, snap.size / 60)) variants += snap.copyOf(n)
            repeat(60) {
                val b = snap.copyOf()
                val i = rnd.nextInt(b.size)
                b[i] = (b[i].toInt() xor (1 shl rnd.nextInt(8))).toByte()
                variants += b
            }
            // Header-only corruption that keeps the payload CRC valid: version byte, ref length.
            variants += snap.copyOf().also { it[4] = 9 }
            variants += snap.copyOf().also { it[6] = 0x7f }
            for (v in variants) {
                tried++
                try {
                    val d = lib.restore(DeviceCategory.AC, v)
                    accepted++
                    // An accepted snapshot must be usable without throwing.
                    if (d is AcRemote) {
                        val s = d.defaultState
                        d.commandFor(s); d.powerCommand(true, s); d.powerCommand(false, s); d.nearestValid(s.copy(temperature = 99f))
                    }
                } catch (e: AcDataException) {
                    // expected
                } catch (e: Throwable) {
                    if (odd.size < 10) odd += "$ref len=${v.size}: ${e.javaClass.name}: ${e.message}"
                }
            }
        }
        println("REVIEW2 snapshot fuzz: $tried variants, accepted=$accepted, non-AcDataException=${odd.size}")
        odd.forEach { println("REVIEW2 snapshot fuzz odd: $it") }
    }

    @Test
    fun restoreCostOfTheLargestSnapshots() {
        val lib = lib()
        assumeTrue("ac.pack missing", lib != null)
        lib!!
        val sized = lib.allRefs().map { it to lib.snapshot(DeviceCategory.AC, it) }.sortedByDescending { it.second.size }
        val top = sized.take(5)
        for ((ref, snap) in top) {
            // first call in this JVM for this snapshot (classes already loaded by the snapshot() calls above)
            val t0 = System.nanoTime()
            val d = lib.restore(DeviceCategory.AC, snap)
            val first = (System.nanoTime() - t0) / 1000
            var best = Long.MAX_VALUE
            repeat(20) {
                val t = System.nanoTime()
                lib.restore(DeviceCategory.AC, snap)
                best = minOf(best, (System.nanoTime() - t) / 1000)
            }
            val rt = Runtime.getRuntime()
            System.gc(); Thread.sleep(50)
            val before = rt.totalMemory() - rt.freeMemory()
            val keep = List(20) { lib.restore(DeviceCategory.AC, snap) }
            System.gc(); Thread.sleep(50)
            val after = rt.totalMemory() - rt.freeMemory()
            val per = (after - before) / keep.size
            val states = if (d is AcRemote) (d as Any).javaClass.getMethod("getStateCount").invoke(d) else "-"
            println("REVIEW2 restore $ref: snapshot ${snap.size} B, first ${first}us, best ${best}us, ~${per / 1024} KiB retained each, states=$states, $d")
        }
    }
}
