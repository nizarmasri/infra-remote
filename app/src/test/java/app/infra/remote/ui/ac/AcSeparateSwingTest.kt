package app.infra.remote.ui.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RawCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Remotes whose swing is not in the state frame (LG's 28-bit protocol): the swing is a frame of its own
 * ([AcRemote.swingCommand]) or only a stateless key ([AcRemote.keys]). The model keeps the swing row live although no
 * state frame depends on it, and [AcSends] sends exactly the frames the unit is missing.
 */
class AcSeparateSwingTest {

    private val lg: AcRemote = AcFixtures.lgSwing

    /** Virtual clock + scheduler, as in [AcThrottleTest]. */
    private class FakeTime : AcScheduler {
        var now = 1_000_000L
        private val tasks = ArrayList<Pair<Long, () -> Unit>>()

        override fun schedule(delayMs: Long, task: () -> Unit): () -> Unit {
            val entry = (now + delayMs) to task
            tasks += entry
            return { tasks.remove(entry) }
        }

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = tasks.filter { it.first <= end }.minByOrNull { it.first } ?: break
                tasks.remove(next)
                now = next.first
                next.second()
            }
            now = end
        }
    }

    /** The session's wiring without Android: every action passes the snapshot shown before it, like [AcSession]. */
    private class Rig(val remote: AcRemote, on: Boolean = true, swing: String = "off") {
        val t = FakeTime()
        val sent = ArrayList<IrCommand>()
        val model = AcModel(remote)
        val sends = AcSends(model, AcThrottle({ t.now }, t, { sent += it }))
        var s = model.restore(AcState(on, AcMode.COOL, 24f, "auto", swing))

        private fun change(next: AcSnapshot) {
            if (next == s) return
            val b = s
            s = next
            sends.change(s, b)
        }

        fun power() { val b = s; s = model.togglePower(s); sends.power(s, b) }
        fun step(up: Boolean) = change(model.step(s, up))
        fun swing(token: String) = change(model.setSwing(s, token))
        fun fail() { sends.failed()?.let { s = it } }
        fun hide() { sends.hidden()?.let { s = it } }

        /** The state frame of what is shown. */
        fun state(): IrCommand = remote.commandFor(s.state.copy(power = true))!!
        fun swingFrame(token: String = s.state.swing): IrCommand = remote.swingCommand(token)!!
    }

    // ------------------------------------------------------------------ model

    @Test
    fun theSwingRowIsLiveAlthoughNoStateFrameDependsOnIt() {
        val m = AcModel(lg)
        assertTrue(m.separateSwing)
        assertEquals("off", m.restingSwing)
        var s = m.restore(AcState(true, AcMode.COOL, 24f, "auto", "off"))
        for (mode in lg.modes) {
            s = m.setMode(s, mode)
            val v = m.view(s)
            assertEquals(SwingKind.SEGMENTS, v.swingKind)
            assertEquals(lg.swings, v.swings.map { it.token })
            assertTrue("$mode: every option offered", v.swings.all { it.enabled })
            assertEquals(s.state.swing, v.selectedSwing)
        }
        val before = s
        s = m.setSwing(s, "top")
        assertEquals(before.state.copy(swing = "top"), s.state)
        assertEquals("the state frame does not change", m.command(before), m.command(s))
        assertEquals(lg.swingCommand("top"), m.swingCommand(s))
        assertNotEquals(m.swingCommand(before), m.swingCommand(s))
        // the swing stays through temperature steps and mode changes
        s = m.step(s, true)
        assertEquals("top", s.state.swing)
        s = m.setMode(s, AcMode.HEAT)
        assertEquals("top", s.state.swing)
        s = m.setFan(s, "3")
        assertEquals("top", s.state.swing)
    }

    @Test
    fun ordinaryRemotesHaveNoSeparateSwing() {
        for ((name, def) in AcFixtures.byName) {
            if (def !is AcRemote || def === lg) continue
            val m = AcModel(def)
            assertFalse(name, m.separateSwing)
            assertNull(name, m.swingCommand(m.initial()))
        }
    }

    @Test
    fun aRemoteSavedBeforeItHadASwingOpensWithTheSwingOff() {
        val m = AcModel(lg)
        // what release 1.0.0 saved for this code set: no swing choice ("")
        val saved = AcCodec.decodeSaved(AcCodec.encode(AcSnapshot(true, AcState(true, AcMode.HEAT, 22f, "2", ""), AcState(true, AcMode.HEAT, 22f, "2", ""))))
        val s = m.restore(saved)
        assertEquals(AcState(true, AcMode.HEAT, 22f, "2", "off"), s.state)
        assertTrue(s.power)
    }

    @Test
    fun modelInvariantsHoldOnARandomWalk() {
        val m = AcModel(lg)
        AcChecks.walk(m, m.initial(), 600, Random(7), "lgSwing")
        assertTrue(AcChecks.failureWalk(m, m.initial(), 600, Random(8), "lgSwing") > 0)
        val k = AcModel(AcFixtures.lgKey)
        AcChecks.walk(k, k.initial(), 300, Random(9), "lgKey")
    }

    @Test
    fun aSwingKeyIsNoSwingOption() {
        val m = AcModel(AcFixtures.lgKey)
        assertFalse(m.separateSwing)
        assertEquals(SwingKind.NONE, m.swingKind)
        assertEquals(listOf(Keys.SWING), m.swingKeys.map { it.key })
        assertEquals("", m.initial().state.swing)
        assertTrue(AcModel(lg).swingKeys.isEmpty())
        assertTrue(AcModel(AcFixtures.gree).swingKeys.isEmpty())
    }

    // ------------------------------------------------------------------ what a change sends

    @Test
    fun aSwingChangeSendsTheSwingFrameAlone() {
        val r = Rig(lg)
        r.swing("on"); r.t.advance(1000)
        assertEquals(listOf(r.swingFrame("on")), r.sent)
        r.swing("top"); r.t.advance(1000)
        r.swing("off"); r.t.advance(1000)
        assertEquals(listOf(r.swingFrame("on"), r.swingFrame("top"), r.swingFrame("off")), r.sent)
    }

    @Test
    fun otherChangesSendTheStateFrameAlone() {
        val r = Rig(lg, swing = "on")
        r.step(true); r.t.advance(1000)
        assertEquals(listOf(r.state()), r.sent)
        r.swing("middle"); r.t.advance(1000)
        r.step(false); r.t.advance(1000)
        assertEquals(3, r.sent.size)
        assertEquals(r.swingFrame("middle"), r.sent[1])
        assertEquals("a step after a swing change does not repeat the swing", r.state(), r.sent[2])
    }

    @Test
    fun aStepRightAfterASwingChangeIsNotLost() {
        val r = Rig(lg)
        r.swing("on") // leading edge: the swing frame
        r.t.advance(100); r.step(true) // waits for the window
        r.t.advance(2000)
        assertEquals(listOf(r.swingFrame("on"), r.state()), r.sent)
    }

    @Test
    fun aSwingChangeRightAfterAStepIsNotLost() {
        val r = Rig(lg)
        r.step(true)
        val first = r.state()
        r.t.advance(100); r.swing("bottom")
        r.t.advance(2000)
        assertEquals(listOf(first, r.swingFrame("bottom")), r.sent)
    }

    @Test
    fun aSwingAndAStepCoalescedInOneWindowGoOutTogether() {
        val r = Rig(lg)
        r.step(true) // 25: leading edge
        val first = r.state()
        r.t.advance(80); r.swing("on") // pending: swing
        r.t.advance(80); r.step(true) // pending: 26 and the swing
        r.t.advance(2000)
        assertEquals(2, r.sent.size)
        assertEquals(first, r.sent[0])
        val both = r.sent[1] as RawCommand
        val state = r.state() as RawCommand
        val swing = r.swingFrame("on") as RawCommand
        assertEquals("state frame, the gap, then the swing frame", state.first.dropLast(1) + AcModel.SEPARATE_GAP_US + swing.first.toList(), both.first.toList())
        assertEquals(26f, r.s.state.temperature)
    }

    @Test
    fun aSwingTakenBackInsideTheWindowSendsNothingMore() {
        val r = Rig(lg)
        r.swing("on") // sent
        r.t.advance(80); r.swing("top") // pending
        r.t.advance(80); r.swing("on") // back at what the unit has
        r.t.advance(2000)
        assertEquals(listOf(r.swingFrame("on")), r.sent)
        // and the next real change still goes out
        r.swing("off"); r.t.advance(1000)
        assertEquals(listOf(r.swingFrame("on"), r.swingFrame("off")), r.sent)
    }

    @Test
    fun onThenOffInsideTheWindowSendsBoth() {
        val r = Rig(lg)
        r.swing("on")
        r.t.advance(100); r.swing("off") // the unit got "on": "off" is owed
        r.t.advance(2000)
        assertEquals(listOf(r.swingFrame("on"), r.swingFrame("off")), r.sent)
    }

    // ------------------------------------------------------------------ power

    @Test
    fun switchingOnWithTheRestingSwingSendsOneFrame() {
        val r = Rig(lg, on = false)
        r.power(); r.t.advance(1000)
        assertEquals(listOf(r.state()), r.sent)
        r.power(); r.t.advance(1000) // off
        r.power(); r.t.advance(1000) // on again
        assertEquals(3, r.sent.size)
        assertEquals(r.state(), r.sent[2])
    }

    @Test
    fun switchingOnRestoresAChosenSwingAfterTheStateFrame() {
        val r = Rig(lg, on = false, swing = "top")
        r.power(); r.t.advance(1000)
        assertEquals(listOf(AcModel.join(r.state(), r.swingFrame("top"))), r.sent)
        assertTrue("one pattern the emitter accepts", (r.sent[0] as RawCommand).first.sumOf { it.toLong() } < 450_000)
        r.power(); r.t.advance(1000) // off: the off frame only
        assertEquals(lg.commandFor(r.s.state.copy(power = false)), r.sent[1])
        r.power(); r.t.advance(1000) // a unit may forget its swing while off: sent again
        assertEquals(AcModel.join(r.state(), r.swingFrame("top")), r.sent[2])
    }

    @Test
    fun aSwingChosenWhileOffFollowsThePowerOn() {
        val r = Rig(lg, on = false)
        r.swing("on"); r.step(true); r.t.advance(1000) // previews: nothing sent
        assertEquals(0, r.sent.size)
        r.power(); r.t.advance(1000)
        assertEquals(listOf(AcModel.join(r.state(), r.swingFrame("on"))), r.sent)
    }

    @Test
    fun aSwingSwitchedOffWhileOffIsSentWithThePowerOn() {
        val r = Rig(lg, on = true)
        r.swing("on"); r.t.advance(1000)
        r.power(); r.t.advance(1000) // off; the unit may keep swinging when it comes back
        r.swing("off"); r.t.advance(1000) // preview
        assertEquals(2, r.sent.size)
        r.power(); r.t.advance(1000)
        assertEquals(AcModel.join(r.state(), r.swingFrame("off")), r.sent[2])
    }

    // ------------------------------------------------------------------ failed sends and covers

    @Test
    fun aFailedSwingFrameGoesBackToTheSwingTheUnitHas() {
        val r = Rig(lg)
        val before = r.s
        r.swing("on"); r.t.advance(100); r.fail()
        assertEquals(before, r.s)
        // the same choice again is sent again
        r.t.advance(1000); r.swing("on"); r.t.advance(1000)
        assertEquals(listOf(r.swingFrame("on"), r.swingFrame("on")), r.sent)
        assertEquals("on", r.s.state.swing)
    }

    @Test
    fun hidingDropsAPendingSwingAndShowsWhatTheUnitGot() {
        val r = Rig(lg)
        r.step(true) // sent
        r.t.advance(100); r.swing("top") // waits
        r.hide()
        r.t.advance(2000)
        assertEquals(1, r.sent.size)
        assertEquals("off", r.s.state.swing)
        assertEquals(25f, r.s.state.temperature)
        // chosen again once the app is back: sent
        r.swing("top"); r.t.advance(1000)
        assertEquals(r.swingFrame("top"), r.sent[1])
    }

    @Test
    fun aKeyedRemoteSendsPlainStateFrames() {
        val r = Rig(AcFixtures.lgKey, on = false)
        r.power(); r.t.advance(1000)
        r.step(true); r.t.advance(1000)
        assertEquals(2, r.sent.size)
        assertEquals(r.state(), r.sent[1])
        assertNull(r.model.swingCommand(r.s))
    }

    // ------------------------------------------------------------------ joining two frames

    @Test
    fun followedByMakesOnePatternOrNone() {
        val a = RawCommand(38_000, intArrayOf(9000, 4500, 560, 40_000))
        val b = RawCommand(38_000, intArrayOf(3000, 9000, 500, 40_000))
        assertEquals(listOf(9000, 4500, 560, 150_000, 3000, 9000, 500, 40_000), a.followedBy(b, 150_000)!!.first.toList())
        assertNull("different carriers", a.followedBy(RawCommand(36_000, b.first), 150_000))
        assertNull("a repeating command", a.followedBy(RawCommand(38_000, b.first, b.first), 150_000))
        assertNull("too long for one pattern", a.followedBy(b, 150_000, maxUs = 100_000))
        assertNull(a.followedBy(b, 0))
        // join falls back to the first frame when the two cannot be one pattern
        assertEquals(a, AcModel.join(a, RawCommand(36_000, b.first)))
    }
}
