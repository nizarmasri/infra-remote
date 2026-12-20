package app.infra.remote.ui.ac

import app.infra.remote.ui.kit.Hold
import app.infra.remote.ui.kit.KeyAction
import app.infra.remote.ui.kit.ScrollSafePress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Scrolling AC regions (QA M2, lead's hard rule): a gesture that turns into a scroll never transmits. AcPage provides
 * `LocalScrollSafeKeys` exactly while its region scrolls; preset keys there go through the kit's [ScrollSafePress].
 * These tests pin the AC side: when the region counts as scrolling, and that a preset ([RecordingAction]) sends and
 * records "last sent" only for a tap or a held-still repeat, never for a drag.
 */
class AcScrollSafeTest {

    private class CountingKey(override val hold: Hold = Hold.None) : KeyAction {
        var downs = 0
        var ups = 0
        override fun onDown() { downs++ }
        override fun onUp(cancelled: Boolean) { ups++ }
    }

    /** Drives [action] through [press] the way the kit's scroll-safe gesture does (TAP = down + up, CANCEL = nothing). */
    private fun drive(action: KeyAction, step: ScrollSafePress.Step) {
        when (step) {
            ScrollSafePress.Step.TAP -> { action.onDown(); action.onUp(false) }
            ScrollSafePress.Step.START_HOLD -> action.onDown()
            else -> Unit
        }
    }

    @Test
    fun regionScrollsOnlyWhenItsContentOverflows() {
        assertFalse("fits", acRegionScrolls(0))
        assertFalse("not measured yet", acRegionScrolls(Int.MAX_VALUE))
        assertTrue(acRegionScrolls(1))
        assertTrue(acRegionScrolls(800))
    }

    @Test
    fun dragFromAPresetSendsNothing() {
        val key = CountingKey()
        var recorded = 0
        val preset = RecordingAction(key, canSend = { true }) { recorded++ }
        val press = ScrollSafePress(repeats = false, slop = 8f)
        drive(preset, press.elapsed(70))   // pressed visuals only
        drive(preset, press.moved(0f, -3f)) // still within the slop
        drive(preset, press.moved(0f, -40f)) // the scroll takes it
        drive(preset, press.released())
        assertEquals(0, key.downs)
        assertEquals(0, recorded)
    }

    @Test
    fun tapOnAPresetSendsAndRecordsOnce() {
        val key = CountingKey()
        var recorded = 0
        val preset = RecordingAction(key, canSend = { true }) { recorded++ }
        val press = ScrollSafePress(repeats = false, slop = 8f)
        drive(preset, press.elapsed(70))
        drive(preset, press.moved(2f, 1f))
        drive(preset, press.released())
        drive(preset, press.released())
        assertEquals(1, key.downs)
        assertEquals(1, key.ups)
        assertEquals(1, recorded)
    }

    @Test
    fun repeatingKeyHeldStillStillHolds() {
        val key = CountingKey(Hold.Repeat)
        val preset = RecordingAction(key, canSend = { true }) {}
        val press = ScrollSafePress(repeats = true, slop = 8f)
        drive(preset, press.elapsed(70))
        assertEquals(0, key.downs)
        drive(preset, press.elapsed(400))
        assertEquals(1, key.downs)
        drive(preset, press.moved(0f, -40f)) // after the hold started, a move no longer cancels it
        assertEquals(1, key.downs)
    }

    @Test
    fun withoutAnEmitterNothingIsRecorded() {
        val key = CountingKey()
        var recorded = 0
        val preset = RecordingAction(key, canSend = { false }) { recorded++ }
        drive(preset, ScrollSafePress(repeats = false, slop = 8f).released())
        assertEquals(1, key.downs) // the kit action still runs (it shows the no-IR message)
        assertEquals(0, recorded)
    }
}
