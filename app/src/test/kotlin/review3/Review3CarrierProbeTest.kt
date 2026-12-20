package review3

import app.infra.core.AcRemote
import app.infra.core.ButtonRemote
import app.infra.core.IrCommand
import app.infra.core.IrLibrary
import app.infra.ir.Encoders
import app.infra.lib.ac.AcLibrary
import app.infra.lib.buttons.ButtonLibrary
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Review 3 (R3-IR3): every carrier in both packs through a copy of :ir's Carrier.resolve (internal) and the
 * app's snapCarrier, with the POCO X8 Pro Max's reported list. Prints; no assertions (data decides).
 */
class Review3CarrierProbeTest {
    private val poco = listOf(30_000..30_000, 33_000..33_000, 36_000..36_000, 38_000..38_000, 40_000..40_000, 56_000..56_000)

    /** Copy of app.infra.ir.Carrier.resolve (live tree, 2026-12-20). */
    private fun resolve(hz: Int, ranges: List<IntRange>, tolerance: Double): Int? {
        if (ranges.isEmpty() || ranges.any { hz in it }) return hz
        var best: Int? = null
        for (r in ranges) {
            val candidate = if (hz < r.first) r.first else r.last
            if (best == null || Math.abs(candidate - hz) < Math.abs(best - hz)) best = candidate
        }
        return best?.takeIf { Math.abs(it - hz) <= it * tolerance }
    }

    private fun map(name: String): ByteBuffer? {
        val f = listOf(File("src/main/assets/irdb/$name"), File("app/src/main/assets/irdb/$name")).firstOrNull { it.isFile } ?: return null
        RandomAccessFile(f, "r").use { raf -> return raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()) }
    }

    /** R3-IR4: commands whose `first` (trailing gap excluded) is over 500 ms, i.e. sent whole by ADAPTIVE. */
    private val over500 = ArrayList<String>()

    /**
     * Copy of app.infra.ir.CallPlanner.plan with the CONSERVATIVE budget (live tree, 2026-12-20: 450 ms / 1000
     * entries, split gaps >= 10 ms, else >= 3 ms, gaps within 70 % of the longest, greedy packing, trailing gap
     * trimmed). Returns the signal length (us) of each call: what m2 / CONSERVATIVE sends.
     */
    private fun conservativeCalls(pattern: IntArray): List<Long> {
        val maxUs = 450_000L; val maxEntries = 1000; val minGap = 10_000; val fbGap = 3_000
        val prefix = LongArray(pattern.size + 1)
        for (i in pattern.indices) prefix[i + 1] = prefix[i] + pattern[i]
        fun fits(a: Int, b: Int) = prefix[b - 1] - prefix[a] <= maxUs && b - a - 1 <= maxEntries
        val out = ArrayList<IntRange>()
        fun split(a: Int, b: Int) {
            if (fits(a, b)) { out += a until b; return }
            var cand = (a + 1 until b - 1 step 2).filter { pattern[it] >= minGap }
            if (cand.isEmpty()) cand = (a + 1 until b - 1 step 2).filter { pattern[it] >= fbGap }
            if (cand.isEmpty()) { out += a until b; return }
            val longest = cand.maxOf { pattern[it] }
            val cuts = cand.filter { pattern[it] >= longest * 0.7 }
            val pieces = ArrayList<IntRange>()
            var start = a
            while (true) {
                if (fits(start, b)) { pieces += start until b; break }
                var cut = -1
                for (g in cuts) { if (g <= start) continue; if (fits(start, g + 1)) cut = g else break }
                if (cut < 0) cut = cuts.firstOrNull { it > start } ?: -1
                if (cut < 0) { pieces += start until b; break }
                pieces += start..cut
                start = cut + 1
            }
            for (pc in pieces) if (pc.first == a && pc.last == b - 1) out += pc else split(pc.first, pc.last + 1)
        }
        split(0, pattern.size)
        return out.map { r -> prefix[r.last] - prefix[r.first] }
    }

    private fun carriers(lib: IrLibrary, out: HashMap<Int, Int>, examples: HashMap<Int, String>) {
        fun add(c: IrCommand, where: String) {
            val tx = runCatching { Encoders.default.encode(c, 0) }.getOrNull() ?: return
            val hz = tx.carrierHz
            out.merge(hz, 1, Int::plus)
            examples.putIfAbsent(hz, where)
            val sig = tx.first.sumOf { it.toLong() } - tx.first.last()
            if (sig > 500_000) {
                val calls = conservativeCalls(tx.first)
                over500 += "$where ${sig / 1000}ms -> conservative calls ${calls.map { it / 1000 }}ms (largest ${calls.max() / 1000}ms)"
            }
        }
        for (cat in lib.categories) for (b in lib.brands(cat)) for (info in lib.codesets(cat, b.id)) {
            val def = runCatching { lib.load(cat, info.ref) }.getOrNull() ?: continue
            when (def) {
                is ButtonRemote -> def.buttons.forEach { add(it.command, "${cat.id}/${b.id}/${info.ref} ${it.key.ifEmpty { it.label }}") }
                is AcRemote -> {
                    def.commandFor(def.defaultState)?.let { add(it, "${cat.id}/${b.id}/${info.ref} default") }
                    def.powerCommand(false, def.defaultState)?.let { add(it, "${cat.id}/${b.id}/${info.ref} off") }
                }
            }
        }
    }

    @Test
    fun everyPackCarrierAgainstThePocoList() {
        val counts = HashMap<Int, Int>()
        val examples = HashMap<Int, String>()
        map("buttons.pack")?.let { carriers(ButtonLibrary(it), counts, examples) }
        map("ac.pack")?.let { carriers(AcLibrary(it), counts, examples) }
        assumeTrue(counts.isNotEmpty())
        var refused = 0
        var shifted5 = 0
        for ((hz, n) in counts.entries.sortedBy { it.key }) {
            val engine = resolve(hz, poco, 0.15)
            val app = engine // the app transmits exactly the carrier the engine resolved (R3-IR3 fix)
            val shift = if (engine == null) Double.NaN else Math.abs(engine - hz) * 100.0 / hz
            if (engine == null) refused += n
            if (engine != null && shift > 5.0) shifted5 += n
            if (engine == null || shift > 3.0) println("R3-CARRIER $hz Hz x$n -> engine=$engine app=$app shift=${"%.1f".format(shift)}% e.g. ${examples[hz]}")
        }
        println("R3-CARRIER distinct=${counts.size} commands=${counts.values.sum()} refusedOnPoco=$refused shiftedOver5%=$shifted5")
        println("R3-IR4 commands with first > 500 ms (sent whole in one call by the ADAPTIVE budget; AC sets: default and off state only): ${over500.size}")
        over500.forEach { println("R3-IR4   $it") }
        println("R3-CARRIER histogram=${counts.entries.sortedByDescending { it.value }.take(25).map { "${it.key}:${it.value}" }}")
    }
}
