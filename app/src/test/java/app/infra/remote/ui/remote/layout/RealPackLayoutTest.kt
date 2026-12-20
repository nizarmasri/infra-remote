package app.infra.remote.ui.remote.layout

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.RemoteButton
import app.infra.lib.buttons.ButtonLibrary
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.IdentityHashMap

/** Lays out every code set of the real buttons.pack at three phone sizes. */
class RealPackLayoutTest {

    @Test
    fun everyRealCodeSetLaysOutCompletely() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue("buttons.pack not found", f.isFile)
        val buf = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        val lib = ButtonLibrary(buf)
        var sets = 0
        var scrolled = 0
        var shrunk = 0
        var dropped = 0
        val zoneCounts = HashMap<String, Int>()
        // 360x512 / 360x536 = the body of a 360x640dp screen with 3-button / gesture navigation (QA M2).
        // 360x432 = the body of a 360x560dp screen with 3-button navigation (design QA N11).
        val sizes = listOf(360f to 432f, 360f to 512f, 360f to 536f, 360f to 700f, 412f to 784f, 440f to 860f)
        val tinyScroll = HashMap<String, Int>()
        val tinySteps = HashMap<Int, Int>()
        val shortScroll = HashMap<String, Int>()
        val shortSteps = HashMap<Int, Int>()
        for (category in lib.categories) for (brand in lib.brands(category)) for (info in lib.codesets(category, brand.id)) {
            val remote = lib.load(category, info.ref) as? ButtonRemote ?: continue
            sets++
            for ((w, h) in sizes) {
                val p = RemoteLayout.plan(remote, category, w, h)
                val seen = IdentityHashMap<RemoteButton, Int>()
                fun see(b: RemoteButton?) { if (b != null) seen[b] = (seen[b] ?: 0) + 1 }
                p.zones.forEach { z -> buttonsOf(z.zone).forEach(::see) }
                p.pad?.cells?.forEach(::see)
                p.more.groups.forEach { g -> g.keys.forEach(::see) }
                p.dropped.forEach(::see)
                // Duplicate canonical keys in a code set: the second copy lands in More, never lost.
                for (b in remote.buttons) assertEquals("${category.id}/${brand.id}/${info.ref} ${b.key}/${b.label} at $w", 1, seen[b] ?: 0)
                if (!p.scroll) assertTrue("${info.ref} overflows at ${w}x$h: ${p.describe()}", p.contentHeight <= h + 0.5f)
                if (w == 360f && h == 432f) {
                    if (p.scroll) tinyScroll.merge(category.id, 1, Int::plus)
                    tinySteps.merge(p.shrinkStep, 1, Int::plus)
                    // When it still scrolls, the rail is the last zone, so the body can pin it (N11).
                    if (p.scroll && p.zones.any { it.zone is Zone.Rail || it.zone is Zone.RailRow }) {
                        val last = p.zones.last().zone
                        assertTrue("${info.ref}: rail not last", last is Zone.Rail || last is Zone.RailRow)
                    }
                }
                if (w == 360f && h == 512f) {
                    if (p.scroll) shortScroll.merge(category.id, 1, Int::plus)
                    shortSteps.merge(p.shrinkStep, 1, Int::plus)
                }
                if (w == 412f) {
                    if (p.scroll) scrolled++
                    if (p.shrinkStep > 0) shrunk++
                    dropped += p.dropped.size
                    p.zones.forEach { z -> zoneCounts.merge(z.zone::class.simpleName!!, 1, Int::plus) }
                }
            }
        }
        println("RealPackLayoutTest: $sets code sets; at 412x784 scrolled=$scrolled shrunk=$shrunk dropped=$dropped zones=$zoneCounts")
        println("RealPackLayoutTest: at 360x512 scrolled by category=$shortScroll shrink steps=$shortSteps")
        println("RealPackLayoutTest: at 360x432 scrolled by category=$tinyScroll shrink steps=$tinySteps")
        assertTrue(sets > 0)
    }

    private fun buttonsOf(z: Zone): List<RemoteButton> {
        fun cell(c: Cell?): List<RemoteButton> = when (c) {
            is Cell.Key -> listOf(c.button)
            is Cell.SplitPower -> listOf(c.on, c.off)
            else -> emptyList()
        }
        fun row(r: Row3) = cell(r.left) + cell(r.centre) + cell(r.right)
        return when (z) {
            is Zone.TopRow -> row(z.row)
            is Zone.MediaRow -> row(z.row)
            is Zone.NavRow -> row(z.row)
            is Zone.RailRow -> row(z.row)
            is Zone.Apps -> z.cells.mapNotNull { it.button }
            is Zone.FeatureGrid -> z.cells
            is Zone.NumberPad -> emptyList()
            is Zone.DPad -> listOfNotNull(z.up, z.down, z.left, z.right, z.ok)
            is Zone.Rail -> z.centre.flatMap(::cell) + listOfNotNull(z.left, z.right).flatMap {
                when (it) {
                    is RailSide.Rocker -> listOf(it.up, it.down)
                    is RailSide.Single -> listOf(it.button)
                }
            }
            is Zone.Simple -> z.buttons
            is Zone.UpDown -> listOfNotNull(z.up, z.down, z.ok)
            is Zone.LeftRight -> listOf(z.left, z.right)
            is Zone.PadRow -> row(z.row)
        }
    }

    @Suppress("unused")
    private val categories = DeviceCategory.entries
}
