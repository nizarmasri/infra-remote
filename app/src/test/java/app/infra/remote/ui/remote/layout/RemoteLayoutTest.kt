package app.infra.remote.ui.remote.layout

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RemoteButton
import app.infra.core.sample.SampleLibrary
import app.infra.remote.debug.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.IdentityHashMap

class RemoteLayoutTest {

    // Body heights: emulator (914dp − 50 status − 24 nav − 56 header) and the mockup frame (915 − 36 − 24 − 56).
    private val emulatorBody = 784f
    private val mockBody = 799f

    private fun plan(r: ButtonRemote, c: DeviceCategory = DeviceCategory.TV, w: Float = 412f, h: Float = emulatorBody) =
        RemoteLayout.plan(r, c, w, h)

    private inline fun <reified T : Zone> RemotePlan.zone(): T? = zones.map { it.zone }.filterIsInstance<T>().firstOrNull()

    private fun Cell?.key(): String? = (this as? Cell.Key)?.button?.key

    @Test
    fun richTvMatchesMockup() {
        for (h in listOf(emulatorBody, mockBody)) {
            val p = plan(Fixtures.samsung, h = h)
            assertEquals(0, p.shrinkStep)
            assertFalse(p.scroll)
            assertEquals(
                listOf("TopRow", "Apps", "DPad", "NavRow", "Rail"),
                p.zones.map { it.zone::class.simpleName },
            )
            assertEquals(listOf(0f, 20f, 24f, 24f, 32f), p.zones.map { it.gapAbove })
            val top = p.zone<Zone.TopRow>()!!.row
            assertEquals(Keys.POWER, top.left.key())
            assertEquals(Keys.INPUT, top.centre.key())
            assertEquals(Cell.More, top.right)
            val apps = p.zone<Zone.Apps>()!!
            assertEquals(2, apps.columns)
            assertEquals(listOf("Netflix", "YouTube", "Prime Video", "Disney+"), apps.cells.map { it.label })
            assertEquals(240f, p.zone<Zone.DPad>()!!.size)
            val nav = p.zone<Zone.NavRow>()!!.row
            assertEquals(listOf(Keys.BACK, Keys.HOME, Keys.MENU), listOf(nav.left.key(), nav.centre.key(), nav.right.key()))
            val rail = p.zone<Zone.Rail>()!!
            assertEquals(RailMode.SPREAD, rail.mode)
            assertEquals("Vol", (rail.left as RailSide.Rocker).label)
            assertEquals("Ch", (rail.right as RailSide.Rocker).label)
            assertEquals(listOf(Keys.MUTE), rail.centre.filterIsInstance<Cell.Key>().map { it.button.key })
            assertTrue(Cell.Keypad in rail.centre)
            assertFalse(p.padInline)
            // tv-rich: 799 body − 748 stack − 16 bottom = 35dp spare (DESIGN 5.6: pad does not fit)
            assertEquals(764f, p.contentHeight, 0.01f)
        }
    }

    @Test
    fun richMoreSheetSectionsMatchMockup() {
        val more = plan(Fixtures.samsung).more
        val sections = more.groups.associate { g -> g.section to g.keys.map { it?.let(KeyText::label) } }
        assertEquals(listOf("Previous", "Rewind", "Play/Pause", "Forward", "Next", "Stop", "Record"), sections[MoreSection.PLAYBACK])
        assertEquals(4, sections[MoreSection.COLOURS]!!.size)
        assertEquals(listOf("TV", "HDMI 1", "HDMI 2", "HDMI 3", "AV", "USB"), sections[MoreSection.INPUTS])
        // Design QA D4: "Other" split into three alphabetical groups (canonical and custom merged).
        assertEquals(listOf("3D", "Aspect", "Picture", "PIP", "Sound", "Subtitles"), sections[MoreSection.PICTURE_SOUND])
        assertEquals(listOf("E-manual", "Exit", "Guide", "Info"), sections[MoreSection.MENUS])
        assertEquals(listOf("Ambient", "Sleep"), sections[MoreSection.OTHER])
        assertTrue(more.showFilter)
        // Digits, Last and Enter live in the Numbers sheet, never in More.
        val pad = plan(Fixtures.samsung).pad!!
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "Last", "0", "Enter"), pad.cells.map { it?.let(KeyText::label) })
    }

    @Test
    fun threeAppsUseOneRowWithShortLabels() {
        for (w in listOf(360f, 412f, 440f)) {
            val apps = plan(Fixtures.three, w = w, h = emulatorBody).zone<Zone.Apps>()!!
            assertEquals(3, apps.columns)
            assertTrue(apps.shortLabels)
            assertEquals(listOf("Netflix", "YouTube", "Prime"), apps.cells.map { it.label })
        }
    }

    @Test
    fun sparseTvSpillsNumberPadInline() {
        val p = plan(Fixtures.sparse)
        assertTrue(p.padInline)
        assertEquals(listOf("TopRow", "NumberPad", "NavRow", "Rail"), p.zones.map { it.zone::class.simpleName })
        val top = p.zone<Zone.TopRow>()!!.row
        assertEquals(Keys.POWER, top.left.key())
        assertEquals(Keys.INPUT, top.centre.key()) // Input always centre; no More (nothing left for it): N5
        assertNull(top.right)
        val nav = p.zone<Zone.NavRow>()!!.row
        assertEquals(Keys.EXIT, nav.left.key())
        assertNull(nav.centre)
        assertEquals(Keys.MENU, nav.right.key())
        val pad = p.zone<Zone.NumberPad>()!!
        assertEquals(Keys.DIGIT_DASH, pad.cells[9]!!.key)
        assertEquals(Keys.CH_PREV, pad.cells[11]!!.key)
        val rail = p.zone<Zone.Rail>()!!
        assertFalse(Cell.Keypad in rail.centre)
        assertTrue(p.more.isEmpty)
    }

    @Test
    fun soundbarFeatureGridAndMediaRow() {
        val p = plan(Fixtures.soundbar, DeviceCategory.AUDIO)
        assertEquals(listOf("TopRow", "FeatureGrid", "MediaRow", "Rail"), p.zones.map { it.zone::class.simpleName })
        val grid = p.zone<Zone.FeatureGrid>()!!
        assertEquals(listOf("Movie", "Music", "Night", "Clear voice", "Surround", "Bluetooth"), grid.cells.map(KeyText::label))
        val media = p.zone<Zone.MediaRow>()!!.row
        assertEquals(listOf(Keys.PREVIOUS, Keys.PLAY_PAUSE, Keys.NEXT), listOf(media.left.key(), media.centre.key(), media.right.key()))
        val rail = p.zone<Zone.Rail>()!!
        assertEquals("Bass", (rail.right as RailSide.Rocker).label)
        val moreLabels = p.more.groups.flatMap { it.keys }.mapNotNull { it?.let(KeyText::label) }
        assertTrue("Optical" in moreLabels && "HDMI 1" in moreLabels && "Dimmer" in moreLabels)
        assertEquals(Cell.More, p.zone<Zone.TopRow>()!!.row.right)
    }

    @Test
    fun fanUsesSpeedRockerModeTopCentreAndWholeRows() {
        val p = plan(Fixtures.fan, DeviceCategory.FAN)
        val rail = p.zone<Zone.Rail>()!!
        assertEquals("Speed", (rail.left as RailSide.Rocker).label)
        assertNull(rail.right)
        assertEquals(RailMode.SPREAD, rail.mode) // the lone rocker keeps the left column (D2)
        // Whole rows only, no full-width orphan (M2).
        val grid = p.zone<Zone.FeatureGrid>()!!
        assertEquals(listOf("Oscillate", "Timer", "Light", "Ionizer"), grid.cells.map(KeyText::label))
        // Mode takes the empty top-centre slot (D10); everything placed, so no More.
        val top = p.zone<Zone.TopRow>()!!.row
        assertEquals(Keys.POWER, top.left.key())
        assertEquals(Keys.FAN_MODE, top.centre.key()) // Mode always centre (design QA N5)
        assertNull(top.right)
        assertTrue(p.more.isEmpty)
    }

    @Test
    fun customPlusMinusPairsBecomeARocker() {
        val b = { k: String, label: String, n: Int -> RemoteButton(k, label, ProtocolCommand("NEC1", 1, -1, n)) }
        val dyson = ButtonRemote(
            listOf(
                b(Keys.POWER, "Power", 1), b(Keys.FAN_SPEED_UP, "Speed up", 2), b(Keys.FAN_SPEED_DOWN, "Speed down", 3),
                b(Keys.OSCILLATE, "Oscillate", 4), b(Keys.TIMER, "Timer", 5), b("", "Night", 6), b("", "Temperature down", 7),
                b("", "Temperature up", 8), b("", "Auto", 9), b("", "Cool", 10), b("", "Direction", 11), b(Keys.INFO, "Info", 12),
            ),
        )
        val p = plan(dyson, DeviceCategory.FAN)
        val rail = p.zone<Zone.Rail>()!!
        val right = rail.right as RailSide.Rocker
        assertEquals("Temp", right.label)
        assertEquals("Temperature up", right.up.label)
        // Free space is used before More (M3): three full rows.
        assertEquals(6, p.zone<Zone.FeatureGrid>()!!.cells.size)
    }

    @Test
    fun fiveAppsAreThreePlusTwo() {
        val b = { k: String, n: Int -> RemoteButton(k, k, ProtocolCommand("NEC1", 1, -1, n)) }
        val keys = listOf(Keys.POWER, Keys.APP_NETFLIX, Keys.APP_YOUTUBE, Keys.APP_PRIME_VIDEO, Keys.APP_DISNEY, Keys.APP_HULU,
            Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.OK, Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE)
        val apps = plan(ButtonRemote(keys.mapIndexed { i, k -> b(k, i) })).zone<Zone.Apps>()!!
        assertEquals(listOf(3, 2), apps.rowSizes)
        assertEquals(listOf("Netflix", "YouTube", "Prime", "Disney+", "Hulu"), apps.cells.map { it.label })
    }

    @Test
    fun navAndMediaRowsKeepCanonicalSlots() {
        val b = { k: String, n: Int -> RemoteButton(k, k, ProtocolCommand("NEC1", 1, -1, n)) }
        val box = ButtonRemote(listOf(Keys.POWER, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.OK, Keys.BACK, Keys.HOME,
            Keys.PLAY_PAUSE, Keys.FAST_FORWARD, Keys.VOL_UP, Keys.VOL_DOWN).mapIndexed { i, k -> b(k, i) })
        val p = plan(box, DeviceCategory.MEDIA_BOX)
        val nav = p.zone<Zone.NavRow>()!!.row
        assertEquals(Keys.BACK, nav.left.key()); assertEquals(Keys.HOME, nav.centre.key()); assertNull(nav.right)
        val media = p.zone<Zone.MediaRow>()!!
        assertNull(media.row.left); assertEquals(Keys.PLAY_PAUSE, media.row.centre.key()); assertEquals(Keys.FAST_FORWARD, media.row.right.key())
        // Play/Pause + FF is not a symmetric pair: round keys in their columns, not a bar (design QA N1).
        assertFalse(media.bar)
        assertEquals(p.metrics.key, media.height)
        val rail = p.zone<Zone.Rail>()!!
        assertEquals(RailMode.SPREAD, rail.mode); assertNull(rail.right) // VOL stays left (D2)
    }

    @Test
    fun upDownOnlyBecomesAVerticalRocker() {
        val b = { k: String, n: Int -> RemoteButton(k, k, ProtocolCommand("NEC1", 1, -1, n)) }
        val yamaha = ButtonRemote(listOf(Keys.POWER, Keys.UP, Keys.DOWN, Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE, Keys.PLAY_PAUSE).mapIndexed { i, k -> b(k, i) })
        val p = plan(yamaha, DeviceCategory.AUDIO)
        assertNull(p.zone<Zone.DPad>())
        assertNotNull(p.zone<Zone.UpDown>())
    }

    @Test
    fun oddSetFallbacks() {
        val p = plan(Fixtures.odd)
        val top = p.zone<Zone.TopRow>()!!.row
        assertTrue(top.left is Cell.SplitPower)
        val apps = p.zone<Zone.Apps>()!!
        assertEquals(3, apps.columns)
        assertEquals(6, apps.cells.size)
        assertTrue(apps.cells.last().moreApps)
        val dpad = p.zone<Zone.DPad>()!!
        assertNull(dpad.ok)
        val nav = p.zone<Zone.NavRow>()!!.row
        assertEquals(Keys.EXIT, nav.left.key())
        assertEquals(Keys.GUIDE, nav.centre.key()) // canonical slots: Guide stands in for Home (D2)
        assertNull(nav.right)
        val rail = p.zone<Zone.Rail>()!!
        assertEquals(Keys.CH_UP, (rail.right as RailSide.Single).button.key)
        val moreApps = p.more.groups.first { it.section == MoreSection.APPS }.keys.map { it!!.key }
        assertEquals(listOf(Keys.APP_HULU, Keys.APP_SPOTIFY, "APP_CRUNCHYROLL"), moreApps)
    }

    @Test
    fun minimalSetIsASimpleColumn() {
        val p = plan(Fixtures.minimal)
        assertEquals(1, p.zones.size)
        val simple = p.zones[0].zone as Zone.Simple
        assertEquals(Keys.POWER, simple.buttons.first().key)
        assertTrue(p.more.isEmpty)
    }

    @Test
    fun compactWidthMetrics() {
        val p = plan(Fixtures.samsung, w = 360f, h = 700f)
        assertTrue(p.metrics.compact)
        assertEquals(16f, p.metrics.margin)
        assertEquals(56f, p.metrics.key)
        assertEquals(200f, p.metrics.dpad)
        assertEquals(48f, p.metrics.appH)
        assertTrue(!p.scroll || p.shrinkStep == 3)
        assertEquals(256f, Metrics(440f).dpad)
        assertEquals(240f, Metrics(412f).dpad)
    }

    @Test
    fun shrinkOrderOnShortScreens() {
        // a) gaps first
        val a = plan(Fixtures.samsung, h = 750f)
        assertEquals(1, a.shrinkStep)
        assertTrue(a.contentHeight <= 750f)
        // b) then the d-pad, down to 184
        val b = plan(Fixtures.samsung, h = 700f)
        assertEquals(2, b.shrinkStep)
        assertTrue(b.zone<Zone.DPad>()!!.size in 184f..240f)
        assertTrue(b.contentHeight <= 700.5f)
        // c) then apps in one row of up to four, short labels
        val c = plan(Fixtures.samsung, h = 620f)
        assertEquals(3, c.shrinkStep)
        val apps = c.zone<Zone.Apps>()!!
        assertEquals(4, apps.columns)
        assertEquals(1, apps.rows)
        // d) then compact controls: 48dp keys, short rockers, tight gaps, d-pad down to 168 (QA M2)
        val d = plan(Fixtures.samsung, h = 580f)
        assertEquals(4, d.shrinkStep)
        assertFalse(d.scroll)
        assertTrue(d.metrics.tight)
        assertEquals(48f, d.metrics.key)
        assertEquals(48f, d.zone<Zone.TopRow>()!!.height)
        assertTrue(d.zone<Zone.DPad>()!!.size >= 168f)
        assertNotNull(d.zone<Zone.Apps>())
        // e) then the apps move into More's Apps section
        val e = plan(Fixtures.samsung, h = 500f)
        assertEquals(5, e.shrinkStep)
        assertFalse(e.scroll)
        assertNull(e.zone<Zone.Apps>())
        val moreApps = e.more.groups.first { it.section == MoreSection.APPS }.keys.filterNotNull().map { it.key }
        assertTrue(moreApps.containsAll(Fixtures.samsung.buttons.map { it.key }.filter { Keys.isApp(it) }))
        assertEquals(Cell.More, e.zone<Zone.TopRow>()!!.row.right)
        // f) last resort: scroll
        val f = plan(Fixtures.samsung, h = 420f)
        assertTrue(f.scroll)
    }

    /** QA M2: a 360x640dp screen (body 512 with 3-button navigation, 536 with gestures) never scrolls. */
    @Test
    fun shortScreen360x640FitsWithoutScrolling() {
        val sample = SampleLibrary()
        val sets = Fixtures.buttonFixtures.values.toList() + listOf(
            sample.load(DeviceCategory.TV, "smp-samsung-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.TV, "smp-lg-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.TV, "smp-sony-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.AUDIO, "smp-bose-1") as ButtonRemote to DeviceCategory.AUDIO,
        )
        for ((r, c) in sets) for (h in listOf(512f, 536f)) {
            val p = RemoteLayout.plan(r, c, 360f, h)
            assertFalse("${c.id} scrolls at 360x$h: ${p.describe()}", p.scroll)
            assertTrue("${c.id} overflows at 360x$h: ${p.describe()}", p.contentHeight <= h + 0.5f)
        }
        // The Samsung TV keeps its apps (one row of three full names) at 512.
        val tv = RemoteLayout.plan(Fixtures.samsung, DeviceCategory.TV, 360f, 512f)
        val apps = tv.zone<Zone.Apps>()!!
        assertEquals(3, apps.columns)
        assertEquals(1, apps.rows)
    }

    /** Every key ends up exactly once: on the surface, in the number pad, or in More. */
    @Test
    fun noKeyLostOrDuplicatedAcrossSizes() {
        val sample = SampleLibrary()
        val sets = Fixtures.buttonFixtures.values.toList() + listOf(
            sample.load(DeviceCategory.TV, "smp-samsung-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.TV, "smp-samsung-2") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.TV, "smp-lg-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.TV, "smp-sony-1") as ButtonRemote to DeviceCategory.TV,
            sample.load(DeviceCategory.AUDIO, "smp-bose-1") as ButtonRemote to DeviceCategory.AUDIO,
            randomish(60) to DeviceCategory.TV,
            randomish(25) to DeviceCategory.MEDIA_BOX,
            randomish(40) to DeviceCategory.PROJECTOR,
        )
        for ((remote, category) in sets) for (w in listOf(360f, 412f, 440f)) for (h in listOf(420f, 600f, 700f, 784f, 860f)) {
            val p = RemoteLayout.plan(remote, category, w, h)
            val seen = IdentityHashMap<RemoteButton, Int>()
            fun see(b: RemoteButton?) { if (b != null) seen[b] = (seen[b] ?: 0) + 1 }
            p.zones.forEach { z -> surfaceButtons(z.zone).forEach(::see) }
            p.pad?.cells?.forEach(::see)
            p.more.groups.forEach { g -> g.keys.forEach(::see) }
            p.dropped.forEach(::see) // duplicates of surface controls (H1.6), counted once
            val ctx = "$category ${remote.buttons.size} keys at ${w}x$h"
            for (b in remote.buttons) assertEquals("$ctx: ${b.key}/${b.label}", 1, seen[b] ?: 0)
            if (!p.scroll) assertTrue("$ctx overflows: ${p.describe()}", p.contentHeight <= h + 0.5f)
            // The More key exists exactly when the sheet has keys.
            val hasMoreKey = p.zones.any { z -> z.zone is Zone.TopRow && (z.zone as Zone.TopRow).row.let { it.left == Cell.More || it.centre == Cell.More || it.right == Cell.More } }
            if (p.zones.none { it.zone is Zone.Simple }) assertEquals(ctx, !p.more.isEmpty, hasMoreKey)
        }
    }

    @Test
    fun labelsAreCleaned() {
        assertEquals("TV CH down", KeyText.clean("TV CH v"))
        assertEquals("Center down", KeyText.clean("Center v"))
        assertEquals("VCR CH up", KeyText.clean("VCR CH ^"))
        assertEquals("A/B/C", KeyText.clean("A/b/c"))
        assertEquals("PBC", KeyText.clean("PBC"))
        assertEquals("HDMI 2", KeyText.clean("KEY_HDMI2"))
        assertEquals("Sound mode", KeyText.clean("SOUND_MODE"))
        assertEquals("3D", KeyText.clean("3D"))
        assertEquals("E-manual", KeyText.clean("E-Manual"))
        assertEquals("Eco sensor", KeyText.clean("ECO_SENSOR"))
        assertTrue(KeyText.clean("A very long custom function name").length <= 20)
        assertEquals("Function level down", KeyText.clean("Function level v"))
        assertEquals("< v", KeyText.clean("< v").lowercase())
        // Design QA H1: acronym pass on every label, sentence case, interior capitals kept, expansions.
        assertEquals("AV mode", KeyText.clean("Av mode"))
        assertEquals("LG channels", KeyText.clean("Lg Channels"))
        assertEquals("VCR", KeyText.clean("Vcr"))
        assertEquals("Live menu", KeyText.clean("Live Menu"))
        assertEquals("AD", KeyText.clean("Ad"))
        assertEquals("Media player", KeyText.clean("Media p"))
        assertEquals("Auto tune", KeyText.clean("Autoprg"))
        assertEquals("Time options", KeyText.clean("T.opt"))
        assertEquals("TV / Radio", KeyText.clean("Tv/rad"))
        assertEquals("Anynet+", KeyText.clean("Anynet"))
        assertEquals("YouTube", KeyText.clean("YouTube"))
        assertEquals("Component 1", KeyText.clean("Component1"))
        assertEquals("STB", KeyText.clean("Stb"))
    }

    private fun surfaceButtons(z: Zone): List<RemoteButton> {
        fun cells(r: Row3) = listOfNotNull(r.left, r.centre, r.right).flatMap(::cellButtons)
        return when (z) {
            is Zone.TopRow -> cells(z.row)
            is Zone.MediaRow -> cells(z.row)
            is Zone.NavRow -> cells(z.row)
            is Zone.RailRow -> cells(z.row)
            is Zone.Apps -> z.cells.mapNotNull { it.button }
            is Zone.FeatureGrid -> z.cells
            is Zone.NumberPad -> emptyList() // counted through plan.pad
            is Zone.DPad -> listOfNotNull(z.up, z.down, z.left, z.right, z.ok)
            is Zone.Rail -> z.centre.flatMap(::cellButtons) + listOfNotNull(z.left, z.right).flatMap { s ->
                when (s) {
                    is RailSide.Rocker -> listOf(s.up, s.down)
                    is RailSide.Single -> listOf(s.button)
                }
            }
            is Zone.Simple -> z.buttons
            is Zone.UpDown -> listOfNotNull(z.up, z.down, z.ok)
            is Zone.LeftRight -> listOf(z.left, z.right)
            is Zone.PadRow -> cells(z.row)
        }
    }

    private fun cellButtons(c: Cell): List<RemoteButton> = when (c) {
        is Cell.Key -> listOf(c.button)
        is Cell.SplitPower -> listOf(c.on, c.off)
        else -> emptyList()
    }

    /** A deterministic pseudo-random code set mixing canonical and custom keys. */
    private fun randomish(n: Int): ButtonRemote {
        val ids = Keys.all.map { it.id }
        var x = n * 2654435761L
        val picked = LinkedHashSet<String>()
        val out = ArrayList<RemoteButton>()
        while (out.size < n) {
            x = x * 6364136223846793005L + 1442695040888963407L
            val i = ((x ushr 33) % (ids.size + 8)).toInt()
            if (i >= ids.size) out += RemoteButton("", "CUSTOM_FN_${out.size}", ProtocolCommand("NEC1", 1, -1, out.size))
            else if (picked.add(ids[i])) out += RemoteButton(ids[i], ids[i], ProtocolCommand("NEC1", 1, -1, out.size))
        }
        return ButtonRemote(out)
    }

    @Test
    fun featureWordsMatchWholeWordsOnly() {
        val b = { k: String, label: String, n: Int -> RemoteButton(k, label, ProtocolCommand("NEC1", 1, -1, n)) }
        val audio = ButtonRemote(
            listOf(
                b(Keys.POWER, "Power", 1), b(Keys.VOL_UP, "Vol+", 2), b(Keys.VOL_DOWN, "Vol-", 3), b(Keys.MUTE, "Mute", 4),
                b("", "CD search fwd", 5), b("", "Record", 6), b("", "Function", 7), b("", "Economy", 8),
                b("", "ARC", 9), b("", "Night", 10), b("", "Dialogue", 11),
                b("", "Tuner", 19),
            ),
        )
        val grid = plan(audio, DeviceCategory.AUDIO).zone<Zone.FeatureGrid>()!!.cells.map(KeyText::label)
        // Priority (whole-word) matches first; the rest follow as leftovers in code-set order (M3).
        assertEquals(listOf("Night", "Dialogue", "ARC"), grid.take(3))
        assertEquals(listOf("CD search fwd", "Record", "Function"), grid.drop(3))
    }

    @Test
    fun appPriorityOrder() {
        val b = { k: String -> RemoteButton(k, k, ProtocolCommand("NEC1", 1, -1, 1)) }
        val ordered = RemoteLayout.orderApps(listOf(b("APP_ZZZ"), b(Keys.APP_HULU), b(Keys.APP_NETFLIX), b(Keys.APP_MAX), b("APP_AAA")))
        assertEquals(listOf(Keys.APP_NETFLIX, Keys.APP_MAX, Keys.APP_HULU, "APP_AAA", "APP_ZZZ"), ordered.map { it.key })
        assertNotNull(KeyText.app(Keys.APP_PRIME_VIDEO))
        assertEquals("Prime", KeyText.app(Keys.APP_PRIME_VIDEO)!!.short)
    }

    private fun kb(k: String, n: Int) = RemoteButton(k, Keys.label(k) ?: k, ProtocolCommand("NEC1", 1, -1, n))
    private fun keys(vararg k: String) = ButtonRemote(k.toList().mapIndexed { i, key -> kb(key, i) })

    /** Design QA N1: one segment of a bar reads as a slider. */
    @Test
    fun transportBarOnlyForThreeOrASymmetricPair() {
        val one = plan(keys(Keys.POWER, Keys.VOL_UP, Keys.VOL_DOWN, Keys.PLAY, Keys.MUTE), DeviceCategory.AUDIO).zone<Zone.MediaRow>()!!
        assertFalse(one.bar)
        assertEquals(Keys.PLAY, one.row.centre.key()); assertNull(one.row.left); assertNull(one.row.right)
        val pair = plan(keys(Keys.POWER, Keys.VOL_UP, Keys.VOL_DOWN, Keys.REWIND, Keys.FAST_FORWARD), DeviceCategory.MEDIA_BOX).zone<Zone.MediaRow>()!!
        assertTrue(pair.bar)
        val skip = plan(keys(Keys.POWER, Keys.VOL_UP, Keys.VOL_DOWN, Keys.PREVIOUS, Keys.NEXT), DeviceCategory.AUDIO).zone<Zone.MediaRow>()!!
        assertTrue(skip.bar)
        val mixed = plan(keys(Keys.POWER, Keys.VOL_UP, Keys.VOL_DOWN, Keys.REWIND, Keys.NEXT), DeviceCategory.AUDIO).zone<Zone.MediaRow>()!!
        assertFalse(mixed.bar)
        val all = plan(keys(Keys.POWER, Keys.REWIND, Keys.PLAY_PAUSE, Keys.FAST_FORWARD), DeviceCategory.MEDIA_BOX).zone<Zone.MediaRow>()!!
        assertTrue(all.bar)
        assertEquals(Metrics.FEATURE_H, all.height)
    }

    /** Design QA N3: the d-pad circle only for three or four arrows. */
    @Test
    fun partialPadsGetShapesTheirSize() {
        val optoma = plan(keys(Keys.POWER, Keys.RIGHT, Keys.OK, Keys.MENU, Keys.VOL_UP, Keys.VOL_DOWN), DeviceCategory.PROJECTOR)
        assertNull(optoma.zone<Zone.DPad>())
        val row = optoma.zone<Zone.PadRow>()!!.row
        assertNull(row.left); assertEquals(Keys.OK, row.centre.key()); assertEquals(Keys.RIGHT, row.right.key())

        val lr = plan(keys(Keys.POWER, Keys.LEFT, Keys.RIGHT, Keys.VOL_UP, Keys.VOL_DOWN), DeviceCategory.PROJECTOR)
        assertNull(lr.zone<Zone.DPad>())
        val rocker = lr.zone<Zone.LeftRight>()!!
        assertEquals(Keys.LEFT, rocker.left.key); assertEquals(64f, rocker.height)

        val upOk = plan(keys(Keys.POWER, Keys.UP, Keys.OK, Keys.VOL_UP, Keys.VOL_DOWN), DeviceCategory.PROJECTOR).zone<Zone.PadRow>()!!.row
        assertEquals(Keys.UP, upOk.left.key()); assertEquals(Keys.OK, upOk.centre.key()); assertNull(upOk.right)

        val okAlone = plan(keys(Keys.POWER, Keys.OK, Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE), DeviceCategory.PROJECTOR).zone<Zone.PadRow>()!!.row
        assertEquals(Keys.OK, okAlone.centre.key()); assertNull(okAlone.left); assertNull(okAlone.right)

        val upDownOk = plan(keys(Keys.POWER, Keys.UP, Keys.DOWN, Keys.OK, Keys.VOL_UP, Keys.VOL_DOWN), DeviceCategory.AUDIO).zone<Zone.UpDown>()!!
        assertEquals(Keys.OK, upDownOk.ok?.key)

        val three = plan(keys(Keys.POWER, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.OK, Keys.VOL_UP, Keys.VOL_DOWN), DeviceCategory.TV)
        assertNotNull(three.zone<Zone.DPad>())
    }

    /** Design QA N11: before a body scrolls, the transport keys wait in More › Playback. */
    @Test
    fun transportMovesToMoreBeforeScrolling() {
        val box = keys(
            Keys.POWER, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.OK, Keys.BACK, Keys.HOME, Keys.MENU,
            Keys.REWIND, Keys.PLAY_PAUSE, Keys.FAST_FORWARD, Keys.VOL_UP, Keys.VOL_DOWN, Keys.MUTE,
        )
        var h = 700f
        var p = RemoteLayout.plan(box, DeviceCategory.MEDIA_BOX, 360f, h)
        while (p.zone<Zone.MediaRow>() != null && h > 300f) { h -= 4f; p = RemoteLayout.plan(box, DeviceCategory.MEDIA_BOX, 360f, h) }
        assertEquals(6, p.shrinkStep)
        assertFalse("${p.describe()}", p.scroll)
        val playback = p.more.groups.first { it.section == MoreSection.PLAYBACK }.keys.filterNotNull().map { it.key }
        assertTrue(playback.containsAll(listOf(Keys.REWIND, Keys.PLAY_PAUSE, Keys.FAST_FORWARD)))
    }

    /** Design QA N8: "dn" reads "down" and pairs with "up" into a rocker. */
    @Test
    fun dnPairsWithUp() {
        assertEquals("Temperature down", KeyText.clean("Temperature dn"))
        val heater = ButtonRemote(listOf(
            kb(Keys.POWER, 0), kb(Keys.FAN_SPEED_UP, 1), kb(Keys.FAN_SPEED_DOWN, 2),
            RemoteButton("", "Temperature up", ProtocolCommand("NEC1", 5, -1, 40)),
            RemoteButton("", "Temperature dn", ProtocolCommand("NEC1", 5, -1, 41)),
            kb(Keys.OSCILLATE, 3), kb(Keys.TIMER, 4),
        ))
        val rail = plan(heater, DeviceCategory.FAN).zone<Zone.Rail>()!!
        assertEquals("Temp", (rail.right as RailSide.Rocker).label)
    }
}
