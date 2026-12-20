package review3

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.lib.ac.AcLibrary
import app.infra.remote.ui.ac.AcPresets
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Review 3 (R3-K1 exposure): how many fixed-button AC sets have a preset grid long enough to scroll on the
 * POCO X8 Pro Max (393.8 x ~730 dp body). Each grid row is a 64 dp key + 8 dp gap in 2 columns. Prints only.
 */
class Review3SimpleAcGridProbeTest {
    @Test
    fun presetGridSizes() {
        val f = listOf(File("src/main/assets/irdb/ac.pack"), File("app/src/main/assets/irdb/ac.pack")).firstOrNull { it.isFile }
        assumeTrue(f != null)
        val buf = RandomAccessFile(f!!, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        val lib = AcLibrary(buf)
        val rows = HashMap<Int, Int>()
        var sets = 0
        val examples = ArrayList<String>()
        for (b in lib.brands(DeviceCategory.AC)) for (info in lib.codesets(DeviceCategory.AC, b.id)) {
            val def = runCatching { lib.load(DeviceCategory.AC, info.ref) }.getOrNull() as? ButtonRemote ?: continue
            sets++
            val n = AcPresets.layout(def).presets.size
            val r = (n + 1) / 2
            rows.merge(r, 1, Int::plus)
            if (r >= 6 && examples.size < 8) examples += "${b.id}/${info.ref}:$n"
        }
        val atLeast = { k: Int -> rows.filterKeys { it >= k }.values.sum() }
        println("R3-K1 simple AC sets=$sets preset rows histogram=${rows.toSortedMap()}")
        println("R3-K1 sets with >= 5 rows (~360 dp of presets)=${atLeast(5)}, >= 6 rows=${atLeast(6)}, >= 8 rows=${atLeast(8)}; e.g. $examples")
    }
}
