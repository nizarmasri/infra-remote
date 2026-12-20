package app.infra.remote.ui.add

import app.infra.core.AcRemote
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Sweeps every brand of every category of the bundled packs through the pairing logic and the brand
 * catalog: nothing may throw, and the numbers that matter for the UI are printed (distinct test signals
 * vs raw candidates, untestable sets, largest brand, POPULAR resolution). Skipped if a pack is missing.
 */
class RealLibraryPairingTest {

    private fun map(name: String): ByteBuffer? {
        val f = listOf(File("src/main/assets/irdb/$name"), File("app/src/main/assets/irdb/$name")).firstOrNull { it.isFile }
            ?: return null
        RandomAccessFile(f, "r").use { raf -> return raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()) }
    }

    private fun library(): IrLibrary? {
        val parts = ArrayList<IrLibrary>()
        map("buttons.pack")?.let { parts += ButtonLibrary(it) }
        map("ac.pack")?.let { parts += AcLibrary(it) }
        return if (parts.isEmpty()) null else CompositeLibrary(parts)
    }

    /**
     * Review R3-A4: the retest hint is built from `lib.load(ref)` (off the main thread) instead of the store's
     * snapshot. That is only right if a ref loads to what its snapshot restores to: same probe signal and
     * confirm pairs, for a stride of code sets in every category.
     */
    @Test
    fun aRefLoadsToWhatItsSnapshotRestores() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        var checked = 0
        for (category in lib.categories) {
            for (b in lib.brands(category).take(40)) {
                for (info in lib.codesets(category, b.id).filterIndexed { i, _ -> i % 5 == 0 }) {
                    val loaded = Probes.of(lib.load(category, info.ref), category)
                    val restored = Probes.of(lib.restore(category, lib.snapshot(category, info.ref)), category)
                    assertEquals("${category.id} ${info.ref}", restored?.signal, loaded?.signal)
                    assertEquals("${category.id} ${info.ref}", restored?.confirmPairs, loaded?.confirmPairs)
                    checked++
                }
            }
        }
        println("REF-vs-SNAPSHOT checked $checked code sets")
        assertTrue(checked > 100)
    }

    @Test
    fun everyBrandPairsWithoutErrors() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        for (category in lib.categories) {
            val brands = lib.brands(category)
            var sets = 0
            var untestable = 0
            var groups = 0
            var withConfirm = 0
            var largest = "" to 0
            var slowest = 0L
            val testKeys = HashMap<String, Int>()
            val single = ArrayList<String>()
            val t0 = System.nanoTime()
            for (b in brands) {
                val infos = lib.codesets(category, b.id)
                if (infos.size > largest.second) largest = b.name to infos.size
                val start = System.nanoTime()
                val ids = RenderedSignalIds(Encoders.default)
                val probes = infos.map { info ->
                    runCatching { Probes.of(lib.load(category, info.ref), category, ids = ids) }.getOrNull()
                }
                slowest = maxOf(slowest, (System.nanoTime() - start) / 1_000_000)
                sets += infos.size
                if (infos.size == 1 && single.size < 3) single += b.id
                probes.filterNotNull().forEach { p ->
                    val k = if (p.stateful) "STATEFUL" else p.testKey.ifEmpty { "custom" }
                    testKeys[k] = (testKeys[k] ?: 0) + 1
                }
                untestable += probes.count { it == null }
                withConfirm += probes.count { it?.hasConfirm == true }
                val s = PairingSession(infos.size)
                probes.forEachIndexed { i, p -> s.resolve(i, p) }
                val v = s.view
                if (v is PairingView.Power) groups += v.total
                // Walk to exhaustion answering "No" (worst case for a user) and check it terminates.
                var steps = 0
                while (s.view is PairingView.Power && steps < infos.size + 1) { s.answerNo(); steps++ }
                assertTrue("${b.name}: did not terminate", s.view == PairingView.Exhausted || infos.isEmpty() || probes.all { it == null })
            }
            val ms = (System.nanoTime() - t0) / 1_000_000
            println(
                "PAIRING ${category.id}: ${brands.size} brands, $sets sets, $groups distinct test signals, " +
                    "$untestable untestable, $withConfirm with confirm keys, largest ${largest.first} (${largest.second}), " +
                    "slowest brand load ${slowest}ms, total ${ms}ms",
            )
            println("  test keys ${testKeys.entries.sortedByDescending { it.value }.joinToString { "${it.key}=${it.value}" }}; single-candidate brands $single")
        }
    }

    private fun describe(c: IrCommand): String = when (c) {
        is ProtocolCommand -> "${c.protocol}${c.params.entries.sortedBy { it.key }.joinToString(",", "(", ")") { "${it.key}=${it.value}" }}"
        is RawCommand -> "raw ${c.first.size}@${c.carrierHz / 1000}k"
    }

    /**
     * "Remote i of n" for major TV brands: distinct test signals by exact command equality (before) vs
     * rendered signal with tolerance (after, what the app uses), and what the remaining signals are.
     */
    @Test
    fun majorBrandsCollapseToFewSignals() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        val brands = listOf("samsung", "lg", "sony", "tcl", "hisense", "philips", "panasonic").map { DeviceCategory.TV to it } +
            listOf("mitsubishi-electric", "daikin", "gree", "midea", "lg", "samsung").map { DeviceCategory.AC to it }
        for ((tv, brandId) in brands) {
            val infos = lib.codesets(tv, brandId)
            if (infos.isEmpty()) { println("SIGNALS ${tv.id}/$brandId: no code sets"); continue }
            val defs = infos.map { lib.load(tv, it.ref) }
            val exact = defs.map { Probes.of(it, tv) }
            val ids = RenderedSignalIds(Encoders.default)
            val rendered = defs.map { Probes.of(it, tv, ids = ids) }
            fun counter(probes: List<Probe?>): Int {
                val s = PairingSession(probes.size)
                probes.forEachIndexed { i, p -> s.resolve(i, p) }
                return (s.view as? PairingView.Power)?.total ?: 0
            }
            val before = counter(exact)
            val after = counter(rendered)
            assertTrue(after <= before)
            println("SIGNALS ${tv.id}/$brandId: ${infos.size} code sets, distinct test signals before=$before after=$after")
            val groups = rendered.filterNotNull().groupBy { it.signal }.values.sortedByDescending { it.size }
            println("  groups by size: " + groups.map { it.size }.joinToString(" "))
            if (tv == DeviceCategory.TV) println("  " + groups.joinToString("; ") { g -> "${g.size}x ${g.first().testKey.ifEmpty { "custom" }} ${describe(g.first().test)}" })
        }
    }

    /**
     * False-merge check: within one code set, differently keyed buttons whose commands differ but render to
     * the same signal. Each hit is a data duplicate or the tolerance merging two real keys; printed by protocol.
     * Also counts stateful AC sets whose power key differs from the state frame (powerCommand).
     */
    @Test
    fun renderedEquivalenceDoesNotMergeRealKeys() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        val enc = Encoders.default
        val byProtocol = HashMap<String, Int>()
        val examples = ArrayList<String>()
        var pairs = 0
        var separatePower = 0
        var stateful = 0
        val firstSeparate = ArrayList<String>()
        for (category in lib.categories) for (b in lib.brands(category)) for ((index, info) in lib.codesets(category, b.id).withIndex()) {
            val d = runCatching { lib.load(category, info.ref) }.getOrNull() ?: continue
            if (d is AcRemote) {
                stateful++
                val base = d.nearestValid(d.defaultState.copy(power = true))
                if (runCatching { d.powerCommand(true, base) != d.commandFor(base) }.getOrDefault(false)) {
                    separatePower++
                    if (index == 0 && firstSeparate.size < 5) firstSeparate += "${b.id}/${info.ref}"
                }
                continue
            }
            val buttons = (d as ButtonRemote).buttons
            val ids = RenderedSignalIds(enc)
            val seen = HashMap<Any, app.infra.core.RemoteButton>()
            for (btn in buttons) {
                val id = ids(btn.command)
                val other = seen[id]
                if (other == null) { seen[id] = btn; continue }
                if (other.key == btn.key || other.command == btn.command) continue
                pairs++
                val proto = (btn.command as? ProtocolCommand)?.protocol ?: "raw"
                val otherProto = (other.command as? ProtocolCommand)?.protocol ?: "raw"
                val k = "$otherProto~$proto"
                byProtocol[k] = (byProtocol[k] ?: 0) + 1
                if (examples.size < 12) examples += "${category.id}/${b.id}/${info.ref}: ${other.key} ${describe(other.command)} ~ ${btn.key} ${describe(btn.command)}"
            }
        }
        println("MERGES within code sets: $pairs pairs; by protocol ${byProtocol.entries.sortedByDescending { it.value }.joinToString { "${it.key}=${it.value}" }}")
        examples.forEach { println("  $it") }
        println("POWERCOMMAND: $separatePower of $stateful stateful AC sets have a separate power-on frame; first candidate of its brand: $firstSeparate")
    }

    @Test
    fun popularBrandsResolveInTheRealLibrary() {
        val lib = library()
        assumeTrue("packs missing", lib != null)
        lib!!
        for (category in lib.categories) {
            val brands = lib.brands(category)
            val t0 = System.nanoTime()
            val catalog = BrandCatalog(brands, category)
            val built = (System.nanoTime() - t0) / 1_000_000
            val t1 = System.nanoTime()
            for (q in listOf("s", "sa", "sam", "samsung", "l", "lg", "mi", "xyz")) catalog.search(q)
            val searched = (System.nanoTime() - t1) / 1_000_000 / 8
            val wanted = BrandCuration.popular[category].orEmpty().map { it.first() }
            val missing = wanted.filter { w -> catalog.popular.none { BrandText.query(it.brand.name) in BrandCuration.popular[category]!!.first { it.first() == w }.map(BrandText::query) } }
            println(
                "POPULAR ${category.id}: ${catalog.popular.map { it.brand.name }} missing=$missing " +
                    "(catalog ${built}ms for ${brands.size}, search ~${searched}ms)",
            )
            println("  search 'sa' → ${catalog.search("sa").take(8).map { it.entry.brand.name }}")
        }
    }
}
