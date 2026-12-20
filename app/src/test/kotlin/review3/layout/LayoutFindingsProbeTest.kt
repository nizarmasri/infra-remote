package review3.layout

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.RemoteButton
import app.infra.lib.buttons.ButtonLibrary
import app.infra.remote.ui.remote.layout.Cell
import app.infra.remote.ui.remote.layout.KeyText
import app.infra.remote.ui.remote.layout.PlusMinus
import app.infra.remote.ui.remote.layout.RailSide
import app.infra.remote.ui.remote.layout.RemoteLayout
import app.infra.remote.ui.remote.layout.Row3
import app.infra.remote.ui.remote.layout.Zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * review3 (fix-round review), area 4: reproductions of the layout findings in
 * docs/review/fix-round-review.md. Fixed by the lead; kept as regression tests.
 */
class LayoutFindingsProbeTest {

    private fun lib(): ButtonLibrary? {
        val f = File("src/main/assets/irdb/buttons.pack")
        if (!f.isFile) return null
        val buf = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        return ButtonLibrary(buf)
    }

    private fun cell(c: Cell?): List<RemoteButton> = when (c) {
        is Cell.Key -> listOf(c.button)
        is Cell.SplitPower -> listOf(c.on, c.off)
        else -> emptyList()
    }

    private fun row(r: Row3) = cell(r.left) + cell(r.centre) + cell(r.right)

    private fun surface(z: Zone): List<RemoteButton> = when (z) {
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

    /**
     * L1: `RemotePlan.dropped` matches custom keys to surface controls by cleaned label only. Parasound
     * audio set e1234a121ce0 has two custom keys, 'Audio 3' (NEC1 F=130) and 'AUDIO3' (F=154); both
     * clean to "Audio 3", one goes on the surface and the other is dropped: its signal is unreachable.
     */
    @Test
    fun aDroppedDuplicateMustSendWhatItsSurfaceTwinSends() {
        val lib = lib()
        assumeTrue(lib != null)
        // The pack rebuild renamed the set (was e1234a121ce0); same Parasound set, same two keys.
        val remote = lib!!.load(DeviceCategory.AUDIO, "aae736dadae9") as ButtonRemote
        assertTrue(remote.buttons.map { it.label }.containsAll(listOf("Audio 3", "AUDIO3")))
        for ((w, h) in listOf(412f to 784f, 360f to 512f)) {
            val p = RemoteLayout.plan(remote, DeviceCategory.AUDIO, w, h)
            val shown = p.zones.flatMap { surface(it.zone) }
            for (d in p.dropped) {
                val name = KeyText.label(d).lowercase()
                val twins = shown.filter { KeyText.label(it).lowercase() == name || KeyText.description(it).lowercase() == name }
                assertTrue(
                    "at ${w}x$h '${d.label}' (${d.command}) dropped as a duplicate of ${twins.map { "'${it.label}' (${it.command})" }}",
                    twins.any { it.command == d.command },
                )
            }
        }
    }

    /** L2: the typed-arrow rewrite doubles direction words and the single-letter rule capitalises arrows. */
    @Test
    fun typedArrowsReadAsWordsOnce() {
        assertEquals("Down", KeyText.clean("Down v"))       // today: "Down down"
        assertEquals("Up", KeyText.clean("Up ^"))           // today: "Up up"
        assertEquals("CH down (scan down)", KeyText.clean("CH v (scan v)")) // today: "CH V (scan V)"
    }

    /**
     * L3: custom ± rockers (design QA D10) are labelled with the base cut to 7 characters, lower-cased:
     * real sets show "Tv volu", "Zone 2 ", "Input s", "Tuner p", "Master ", "Strengt", "......".
     */
    @Test
    fun customRockerLabelsAreNotCutMidWord() {
        for (label in listOf("TV volume up", "Zone 2 vol. up", "Input select up", "StrengthUp", "Master volume ^")) {
            val base = PlusMinus.split(KeyText.clean(label))!!.first
            val short = PlusMinus.shortLabel(base)
            val b = base.lowercase()
            val s = short.lowercase()
            assertTrue("'$label' -> rocker label '$short'", !short.endsWith(" ") && (b == s || b.startsWith("$s ")))
        }
    }
}
