package app.infra.remote.diag

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.lib.buttons.ButtonLibrary
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Prints facts about the real buttons.pack that matter for the remote screen (no assertions). */
class PackDiagnosticsTest {
    @Test
    fun samsungAppKeys() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        val sets = lib.codesets(DeviceCategory.TV, "samsung")
        val first = lib.load(DeviceCategory.TV, sets[0].ref) as ButtonRemote
        println("DIAG samsung sets=${sets.size} first=${sets[0].ref} '${sets[0].title}' keys=${first.buttons.size}")
        println("DIAG first apps=" + first.buttons.filter { Keys.isApp(it.key) || it.label.contains("tube", true) }.map { "${it.key}/${it.label}" })
        println("DIAG first customs=" + first.buttons.filter { it.key.isEmpty() }.map { it.label })
        var withYt = 0
        var withNetflix = 0
        sets.forEachIndexed { i, s ->
            val r = lib.load(DeviceCategory.TV, s.ref) as ButtonRemote
            if (r.has(Keys.APP_YOUTUBE)) { withYt++; if (withYt <= 3) println("DIAG youtube in #$i ${s.ref} '${s.title}' keys=${r.buttons.size}") }
            if (r.has(Keys.APP_NETFLIX)) withNetflix++
        }
        println("DIAG samsung sets with APP_YOUTUBE=$withYt with APP_NETFLIX=$withNetflix")
        var tvYt = 0; var tvSets = 0
        for (b in lib.brands(DeviceCategory.TV)) for (s in lib.codesets(DeviceCategory.TV, b.id)) {
            tvSets++; if ((lib.load(DeviceCategory.TV, s.ref) as ButtonRemote).has(Keys.APP_YOUTUBE)) tvYt++
        }
        println("DIAG all TV sets=$tvSets with APP_YOUTUBE=$tvYt")
        val appKeys = HashMap<String, Int>()
        for (c in lib.categories) for (b in lib.brands(c)) for (s in lib.codesets(c, b.id)) {
            (lib.load(c, s.ref) as? ButtonRemote)?.buttons?.filter { Keys.isApp(it.key) }?.forEach { appKeys.merge(it.key, 1, Int::plus) }
        }
        println("DIAG app keys in pack: " + appKeys.entries.sortedByDescending { it.value }.joinToString { "${it.key}=${it.value}" })
    }

    @Test
    fun moreSheetsOfPopularTvs() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        for (brand in listOf("samsung", "lg", "sony", "tcl", "hisense", "philips", "panasonic")) {
            val info = lib.codesets(DeviceCategory.TV, brand).firstOrNull() ?: continue
            val r = lib.load(DeviceCategory.TV, info.ref) as ButtonRemote
            val p = app.infra.remote.ui.remote.layout.RemoteLayout.plan(r, DeviceCategory.TV, 412f, 784f)
            println("MORE $brand ${info.ref} keys=${r.buttons.size} ${p.describe()}")
            p.more.groups.forEach { g ->
                println("MORE   ${g.section}: " + g.keys.joinToString(", ") { it?.let(app.infra.remote.ui.remote.layout.KeyText::label) ?: "·" })
            }
            if (p.dropped.isNotEmpty()) println("MORE   dropped: " + p.dropped.joinToString { it.label })
        }
    }

    @Test
    fun cleanedLabelTable() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        val counts = HashMap<String, Int>()
        for (c in lib.categories) for (b in lib.brands(c)) for (s in lib.codesets(c, b.id)) {
            (lib.load(c, s.ref) as? ButtonRemote)?.buttons?.filter { it.key.isEmpty() }?.forEach { counts.merge(it.label, 1, Int::plus) }
        }
        val changed = counts.entries.filter { app.infra.remote.ui.remote.layout.KeyText.clean(it.key) != it.key.trim() }
            .sortedByDescending { it.value }
        println("CLEAN distinct=${counts.size} changed=${changed.size}")
        changed.take(150).forEach { println("CLEAN ${it.value}\t${it.key}\t-> ${app.infra.remote.ui.remote.layout.KeyText.clean(it.key)}") }
        counts.entries.sortedByDescending { it.value }.take(60).forEach { println("TOP ${it.value}\t${it.key}\t-> ${app.infra.remote.ui.remote.layout.KeyText.clean(it.key)}") }
    }

    /** Sets for manual checks: many apps + a filtered More sheet (p5), and d-pads missing a wedge (p11). */
    @Test
    fun setsForManualChecks() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        var moreApps = 0
        var partial = 0
        for (c in lib.categories) for (b in lib.brands(c)) lib.codesets(c, b.id).forEachIndexed { i, s ->
            val r = lib.load(c, s.ref) as? app.infra.core.ButtonRemote ?: return@forEachIndexed
            val p = app.infra.remote.ui.remote.layout.RemoteLayout.plan(r, c, 412f, 784f)
            val apps = p.zones.map { it.zone }.filterIsInstance<app.infra.remote.ui.remote.layout.Zone.Apps>().firstOrNull()
            if (moreApps < 3 && apps != null && apps.cells.any { it.moreApps } && p.more.showFilter) {
                moreApps++; println("MANUAL moreapps ${c.id} ${b.id} index=$i ref=${s.ref} more=${p.more.keyCount}")
            }
            val pad = p.zones.map { it.zone }.filterIsInstance<app.infra.remote.ui.remote.layout.Zone.DPad>().firstOrNull()
            if (partial < 3 && pad != null && listOf(pad.up, pad.down, pad.left, pad.right).any { it == null }) {
                partial++; println("MANUAL partialpad ${c.id} ${b.id} index=$i ref=${s.ref} up=${pad.up != null} down=${pad.down != null} left=${pad.left != null} right=${pad.right != null} ok=${pad.ok != null}")
            }
        }
    }

    @Test
    fun findParasoundAudio3() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        for (c in lib.categories) for (b in lib.brands(c)) for (s in lib.codesets(c, b.id)) {
            val r = lib.load(c, s.ref) as? app.infra.core.ButtonRemote ?: continue
            val labels = r.buttons.map { it.label }
            if ("Audio 3" in labels && "AUDIO3" in labels) println("FIND ${c.id} ${b.id} ${s.ref}")
        }
    }

    /** Design round 2 shots: one-media-key audio sets, Optoma partial pads, Roku and Samsung soundbars. */
    @Test
    fun designRoundTwoSets() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        val media = setOf(app.infra.core.Keys.PLAY, app.infra.core.Keys.PLAY_PAUSE, app.infra.core.Keys.REWIND,
            app.infra.core.Keys.FAST_FORWARD, app.infra.core.Keys.PREVIOUS, app.infra.core.Keys.NEXT)
        val arrows = setOf(app.infra.core.Keys.UP, app.infra.core.Keys.DOWN, app.infra.core.Keys.LEFT, app.infra.core.Keys.RIGHT)
        for (c in lib.categories) for (b in lib.brands(c)) lib.codesets(c, b.id).forEachIndexed { i, s ->
            val r = lib.load(c, s.ref) as? app.infra.core.ButtonRemote ?: return@forEachIndexed
            val keys = r.buttons.map { it.key }.toSet()
            val m = keys.intersect(media); val a = keys.intersect(arrows)
            if (c.id == "audio" && b.id in setOf("lg", "philips") && m.size == 1) println("ONEMEDIA ${b.id} index=$i ${s.ref} $m")
            if (b.id == "optoma" && a.size in 1..2) println("OPTOMA index=$i ${s.ref} $a ok=${app.infra.core.Keys.OK in keys}")
            if ((b.id == "roku" || (b.id == "samsung" && c.id == "audio")) && i < 2) println("SHORT ${c.id} ${b.id} index=$i ${s.ref}")
        }
    }

    @Test
    fun appKeyCensus() {
        val f = File("src/main/assets/irdb/buttons.pack")
        assumeTrue(f.isFile)
        val lib = ButtonLibrary(RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) })
        val counts = java.util.TreeMap<String, Int>()
        var sets = 0
        for (c in lib.categories) for (b in lib.brands(c)) for (s in lib.codesets(c, b.id)) {
            sets++
            val r = lib.load(c, s.ref) as? app.infra.core.ButtonRemote ?: continue
            r.buttons.filter { app.infra.core.Keys.isApp(it.key) || it.key.startsWith("INPUT_HDMI") }.forEach { counts.merge(it.key, 1, Int::plus) }
        }
        println("CENSUS sets=$sets")
        counts.forEach { (k, n) -> println("CENSUS $k $n listed=${app.infra.core.Keys.label(k) != null} name=${if (app.infra.core.Keys.isApp(k)) app.infra.remote.ui.remote.layout.KeyText.appInfo(app.infra.core.RemoteButton(k, "", app.infra.core.ProtocolCommand("NEC1", 1, -1, 1))).let { it.name + "|" + it.short + "|" + it.swatch } else ""}") }
        val samsung = lib.codesets(app.infra.core.DeviceCategory.TV, "samsung").first()
        val r = lib.load(app.infra.core.DeviceCategory.TV, samsung.ref) as app.infra.core.ButtonRemote
        println("CENSUS samsung first ${samsung.ref} apps=${r.buttons.filter { app.infra.core.Keys.isApp(it.key) }.map { it.key }}")
    }
}
