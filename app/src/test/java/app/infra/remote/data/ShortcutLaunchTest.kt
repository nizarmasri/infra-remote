package app.infra.remote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Regression test for review finding m6: a launcher-shortcut launch opens its remote once; activity
 * recreation (process death, return from recents) must not switch back to it.
 * Mirrors how MainActivity uses [ShortcutLaunch] (onCreate with savedInstanceState, onNewIntent).
 */
class ShortcutLaunchTest {

    /** Stand-in for the activity's intent extras and the current remote. */
    private class FakeActivity(var extra: String?) {
        var current: String? = null
        fun onCreate(restoring: Boolean) = open(restoring)
        fun onNewIntent(newExtra: String?) { extra = newExtra; open(restoring = false) }
        private fun open(restoring: Boolean) {
            ShortcutLaunch.take(read = { extra }, remove = { extra = null }, restoring = restoring)?.let { current = it }
        }
    }

    @Test
    fun shortcutIsConsumedOnce() {
        val a = FakeActivity(extra = "ac")
        a.onCreate(restoring = false)
        assertEquals("ac", a.current)
        assertNull("extra removed after use", a.extra)

        a.current = "tv" // the user switches remote
        a.onCreate(restoring = true) // configuration recreation, same activity intent
        assertEquals("tv", a.current)
    }

    @Test
    fun processDeathRestoreIgnoresTheOriginalIntent() {
        // The system restores the activity with its ORIGINAL intent (extra present) and a saved state.
        val restored = FakeActivity(extra = "ac").apply { current = "tv" }
        restored.onCreate(restoring = true)
        assertEquals("tv", restored.current)
        assertNull(restored.extra)
    }

    @Test
    fun laterShortcutLaunchesStillWork() {
        val a = FakeActivity(extra = null)
        a.onCreate(restoring = false)
        assertNull(a.current)
        a.onNewIntent("fan")
        assertEquals("fan", a.current)
        a.current = "tv"
        a.onNewIntent(null) // plain launcher tap: keep the current remote
        assertEquals("tv", a.current)
        assertNull(ShortcutLaunch.take(read = { "  " }, remove = {}, restoring = false))
    }
}
