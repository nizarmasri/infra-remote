package app.infra.remote.ui.ac

import app.infra.core.IrCommand
import app.infra.core.RawCommand
import org.junit.Assert.assertEquals
import org.junit.Test

class AcThrottleTest {

    /** Virtual clock + scheduler: tasks run when [advance] passes their due time. */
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

    private fun cmd(i: Int, durationUs: Int = 100_000): IrCommand = RawCommand(38000, intArrayOf(i + 1000, durationUs - i - 1000))

    private fun setup(): Triple<FakeTime, MutableList<Pair<Long, IrCommand>>, AcThrottle> {
        val t = FakeTime()
        val sent = ArrayList<Pair<Long, IrCommand>>()
        val th = AcThrottle({ t.now }, t, { sent += t.now to it })
        return Triple(t, sent, th)
    }

    @Test
    fun singleChangeSendsOnceImmediately() {
        val (t, sent, th) = setup()
        th.change(cmd(1))
        t.advance(2000)
        assertEquals(listOf(1_000_000L to cmd(1)), sent)
    }

    @Test
    fun rapidTapsSendLeadingThenFinalAfterTheWindow() {
        val (t, sent, th) = setup()
        th.change(cmd(1)) // t=0 leading
        t.advance(100); th.change(cmd(2))
        t.advance(100); th.change(cmd(3))
        t.advance(2000)
        assertEquals(listOf(0L to cmd(1), 350L to cmd(3)), sent.map { (it.first - 1_000_000L) to it.second })
    }

    @Test
    fun holdingTheRockerSendsAtMostOncePerWindowAndEndsWithTheFinalState() {
        val (t, sent, th) = setup()
        // First step at 0, repeat steps at 400 then every 110 ms until 1500.
        th.change(cmd(0))
        var at = 400L
        var i = 1
        t.advance(400)
        while (at <= 1500) {
            th.change(cmd(i++))
            t.advance(110); at += 110
        }
        t.advance(2000)
        val times = sent.map { it.first - 1_000_000L }
        for (k in 1 until times.size) assert(times[k] - times[k - 1] >= 350) { "gap ${times[k] - times[k - 1]} in $times" }
        assertEquals("ends with the final state", cmd(i - 1), sent.last().second)
        assert(sent.size <= 6) { "too many frames: $times" }
    }

    @Test
    fun longFramesWidenTheWindow() {
        val (t, sent, th) = setup()
        th.change(cmd(1, durationUs = 540_000))
        t.advance(100); th.change(cmd(2))
        t.advance(2000)
        assertEquals(listOf(0L, 540L), sent.map { it.first - 1_000_000L })
    }

    @Test
    fun backAndForthInsideTheWindowSendsNothingExtra() {
        val (t, sent, th) = setup()
        th.change(cmd(1)) // sent
        t.advance(50); th.change(cmd(2))
        t.advance(50); th.change(cmd(1)) // back to what was sent
        t.advance(2000)
        assertEquals(listOf(cmd(1)), sent.map { it.second })
    }

    @Test
    fun powerSendsNowAndDropsThePendingFrame() {
        val (t, sent, th) = setup()
        th.change(cmd(1))
        t.advance(50); th.change(cmd(2)) // pending
        t.advance(50); th.immediate(cmd(99)) // off
        t.advance(2000)
        assertEquals(listOf(cmd(1), cmd(99)), sent.map { it.second })
    }

    @Test
    fun flushSendsThePendingFrameAtOnce() {
        val (t, sent, th) = setup()
        th.change(cmd(1))
        t.advance(50); th.change(cmd(2))
        th.flush()
        t.advance(2000)
        assertEquals(listOf(0L to cmd(1), 50L to cmd(2)), sent.map { (it.first - 1_000_000L) to it.second })
    }

    @Test
    fun quietPeriodReopensTheLeadingEdge() {
        val (t, sent, th) = setup()
        th.change(cmd(1))
        t.advance(400)
        th.change(cmd(2))
        assertEquals(2, sent.size)
        assertEquals(400L, sent[1].first - 1_000_000L)
    }

    // ------------------------------------------------------------------ AcSends (power vs state frames)

    /** The session's wiring without Android: each action passes the snapshot shown before it, like [AcSession]. */
    private class Rig(remote: app.infra.core.AcRemote, on: Boolean = false) {
        val t = FakeTime()
        val sent = ArrayList<IrCommand>()
        val model = AcModel(remote)
        val sends = AcSends(model, AcThrottle({ t.now }, t, { sent += it }))
        var s = model.restore(app.infra.core.AcState(on, app.infra.core.AcMode.COOL, 24f, "auto", "off"))

        fun power() { val b = s; s = model.togglePower(s); sends.power(s, b) }
        fun step(up: Boolean) { val b = s; s = model.step(s, up); sends.change(s, b) }
        fun mode(m: app.infra.core.AcMode) { val b = s; s = model.setMode(s, m); sends.change(s, b) }
        /** The root's SendEvent.Failed reaching the session. */
        fun fail() { sends.failed()?.let { s = it } }
        /** Window focus lost. */
        fun hide() { sends.hidden()?.let { s = it } }
    }

    @Test
    fun toggleStyleRemoteSendsItsPowerFrameOnEveryPowerPress() {
        val toggle = AcFixtures.toggle
        val r = Rig(toggle)
        val powerFrame = toggle.powerCommand(true, r.s.state)
        r.power(); r.t.advance(1000)
        r.step(true); r.t.advance(1000)
        r.power(); r.t.advance(1000)
        r.power(); r.t.advance(1000)
        assertEquals(4, r.sent.size)
        assertEquals(powerFrame, r.sent[0])
        assertEquals("the temperature change sends the state frame", toggle.commandFor(r.s.state.copy(power = true)), r.sent[1])
        assertEquals(powerFrame, r.sent[2])
        assertEquals(powerFrame, r.sent[3])
    }

    @Test
    fun identicalPowerFramesAreNeverDeduplicatedEvenInsideTheWindow() {
        val r = Rig(AcFixtures.toggle)
        r.power(); r.t.advance(50)
        r.power(); r.t.advance(50)
        r.power(); r.t.advance(2000)
        assertEquals(3, r.sent.size)
        assertEquals(1, r.sent.toSet().size)
    }

    @Test
    fun powerDropsAPendingStateFrame() {
        val r = Rig(AcFixtures.toggle)
        r.power(); r.t.advance(1000)
        r.step(true) // leading: sent
        r.t.advance(50); r.step(true) // pending
        r.t.advance(50); r.power() // off: drops the pending 26
        r.t.advance(2000)
        assertEquals(3, r.sent.size)
        assertEquals(AcFixtures.toggle.powerCommand(false, r.s.state), r.sent.last())
    }

    @Test
    fun defaultRemotesSendTheFullStateWithThePowerBit() {
        val gree = AcFixtures.gree
        val r = Rig(gree)
        r.power(); r.t.advance(1000)
        r.power(); r.t.advance(1000)
        assertEquals(gree.commandFor(r.s.state.copy(power = true)), r.sent[0])
        assertEquals(gree.commandFor(r.s.state.copy(power = false)), r.sent[1])
    }

    @Test
    fun changesWhileOffSendNothing() {
        val r = Rig(AcFixtures.gree)
        r.step(true); r.step(true); r.t.advance(2000)
        assertEquals(0, r.sent.size)
        r.power(); r.t.advance(1000)
        assertEquals("power on sends the previewed state", AcFixtures.gree.commandFor(r.s.state.copy(power = true)), r.sent.single())
        assertEquals(26f, r.s.state.temperature)
    }

    // ------------------------------------------------------------------ failed sends (QA p15) and covers (QA m1)

    @Test
    fun aFailedSendGoesBackToTheStateShownBeforeWhenNothingWasEverSent() {
        val r = Rig(AcFixtures.gree, on = true) // reopened while on: nothing sent yet
        val before = r.s
        r.mode(app.infra.core.AcMode.HEAT)
        r.t.advance(100); r.fail()
        assertEquals(before, r.s)
        // The same change again is sent again, not dropped as a repeat of the failed frame.
        r.t.advance(1000); r.mode(app.infra.core.AcMode.HEAT)
        assertEquals(2, r.sent.size)
        assertEquals(app.infra.core.AcMode.HEAT, r.s.state.mode)
    }

    @Test
    fun aFailedSendGoesBackToTheLastStateTheUnitReceived() {
        val r = Rig(AcFixtures.gree, on = true)
        r.step(true); r.t.advance(1000) // 25 received
        val received = r.s
        r.step(true); r.t.advance(100) // 26 fails
        r.fail()
        assertEquals(received, r.s)
        assertEquals(25f, r.s.state.temperature)
    }

    @Test
    fun aFailureDropsThePendingFrame() {
        val r = Rig(AcFixtures.gree, on = true)
        r.step(true) // 25 sent
        r.t.advance(50); r.step(true) // 26 waits
        r.t.advance(50); r.fail()
        r.t.advance(2000)
        assertEquals(1, r.sent.size)
        assertEquals(24f, r.s.state.temperature)
    }

    @Test
    fun aPowerPressRightAfterAChangeDoesNotCountTheChangeAsReceived() {
        val r = Rig(AcFixtures.gree, on = true)
        val before = r.s
        r.step(true) // 25 handed over
        r.t.advance(50); r.power() // off handed over before 25's failure arrived
        r.t.advance(50); r.fail() // 25's failure
        assertEquals("unknown frames are not 'received'", before, r.s)
        r.t.advance(50); r.fail() // and the off frame's
        assertEquals(before, r.s)
    }

    @Test
    fun aFailedPowerOnGoesBackToOff() {
        val r = Rig(AcFixtures.gree)
        r.step(true); r.t.advance(1000) // preview while off: nothing sent
        val off = r.s
        r.power(); r.t.advance(100); r.fail()
        assertEquals(off, r.s)
        assertEquals(false, r.s.power)
    }

    @Test
    fun hidingDropsThePendingFrameAndShowsWhatTheUnitGot() {
        val r = Rig(AcFixtures.gree, on = true)
        r.step(false) // 23 sent
        r.t.advance(100); r.step(false) // 22 waits
        r.t.advance(100); r.step(false) // 21 waits
        r.hide()
        r.t.advance(2000)
        assertEquals(1, r.sent.size)
        assertEquals(23f, r.s.state.temperature)
        // Nothing waiting: hiding changes nothing.
        val shown = r.s
        r.hide()
        assertEquals(shown, r.s)
    }
}
