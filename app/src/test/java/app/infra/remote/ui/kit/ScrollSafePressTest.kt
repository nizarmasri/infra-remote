package app.infra.remote.ui.kit

import app.infra.core.DeviceCategory
import app.infra.remote.debug.Fixtures
import app.infra.remote.ui.kit.ScrollSafePress.Step
import app.infra.remote.ui.remote.keysScrollSafe
import app.infra.remote.ui.remote.layout.RemoteLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA M2: in a scrolling body a gesture that turns into a scroll must never transmit. */
class ScrollSafePressTest {
    private val slop = 18f

    /** Feeds a gesture and returns every decision that would send (TAP / START_HOLD). */
    private fun sends(press: ScrollSafePress, events: List<Pair<Long, Pair<Float, Float>?>>): List<Step> {
        val out = ArrayList<Step>()
        for ((t, move) in events) {
            val steps = listOf(press.elapsed(t)) + if (move == null) listOf(press.released()) else listOf(press.moved(move.first, move.second))
            out += steps.filter { it == Step.TAP || it == Step.START_HOLD }
        }
        return out
    }

    @Test
    fun aDragPastTheSlopNeverSends() {
        for (repeats in listOf(false, true)) {
            val p = ScrollSafePress(repeats, slop)
            // Finger lands on a key and drags up to scroll; it lifts after 600ms, well past the hold time.
            val events = listOf(10L to (0f to -4f), 40L to (0f to -12f), 70L to (0f to -40f), 300L to (0f to -200f), 600L to null)
            assertEquals("repeats=$repeats", emptyList<Step>(), sends(p, events))
        }
    }

    @Test
    fun theFirstMovePastTheSlopCancels() {
        val p = ScrollSafePress(repeats = true, slop = slop)
        assertEquals(Step.WAIT, p.moved(0f, 10f))
        assertEquals(Step.CANCEL, p.moved(0f, 19f))
        assertEquals(Step.WAIT, p.released())
        assertEquals(Step.WAIT, p.elapsed(5000))
        assertNull(p.nextDeadline())
    }

    @Test
    fun aQuickReleaseIsOneTap() {
        val p = ScrollSafePress(repeats = true, slop = slop)
        assertEquals(listOf(Step.TAP), sends(p, listOf(20L to (1f to 2f), 90L to null)))
    }

    @Test
    fun aLongStillPressOnAOnceKeyStillTapsOnRelease() {
        val p = ScrollSafePress(repeats = false, slop = slop)
        assertEquals(listOf(Step.TAP), sends(p, listOf(100L to (2f to 0f), 900L to (3f to 1f), 1500L to null)))
    }

    @Test
    fun holdingStillStartsTheRepeatAfterTheDelay() {
        val p = ScrollSafePress(repeats = true, slop = slop, holdAfterMs = 400)
        assertEquals(Step.WAIT, p.elapsed(30))
        assertEquals(Step.SHOW_PRESSED, p.elapsed(70))
        assertEquals(400L, p.nextDeadline())
        assertEquals(Step.WAIT, p.elapsed(399))
        assertEquals(Step.START_HOLD, p.elapsed(400))
        assertEquals(Step.WAIT, p.released()) // the hold path releases it
    }

    @Test
    fun aLostPointerSendsNothing() {
        val p = ScrollSafePress(repeats = true, slop = slop)
        assertEquals(Step.CANCEL, p.lost())
        assertEquals(Step.WAIT, p.released())
    }

    @Test
    fun scrollingBodiesUseScrollSafeKeys() {
        val scrolls = RemoteLayout.plan(Fixtures.samsung, DeviceCategory.TV, 412f, 400f)
        assertTrue(scrolls.scroll)
        assertTrue(keysScrollSafe(scrolls))
        val fits = RemoteLayout.plan(Fixtures.samsung, DeviceCategory.TV, 412f, 784f)
        assertFalse(keysScrollSafe(fits))
    }
}
