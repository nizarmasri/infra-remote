package app.infra.remote.ui.kit

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Top placement requests during screen transitions: the newest live request wins, in any leave order. */
class SnackbarPlacementTest {
    @Test
    fun enteringScreenWinsWhateverOrderTheyLeaveIn() {
        val s = SnackbarState()
        val home = Any()
        val test = Any()
        s.putTop(home, 64.dp)
        s.putTop(test, 120.dp) // entering screen composes before the leaving one disposes
        assertEquals(120.dp, s.effectiveTop)
        s.removeTop(home) // leaving screen disposes
        assertEquals(120.dp, s.effectiveTop)
        s.removeTop(test)
        assertNull(s.effectiveTop) // back to the bottom placement, nothing stale left behind
    }

    @Test
    fun anUpdateKeepsItsRank() {
        val s = SnackbarState()
        val home = Any()
        val test = Any()
        s.putTop(home, 64.dp)
        s.putTop(test, 120.dp)
        s.putTop(home, 2.dp) // home's free space changed while the other screen is on top
        assertEquals(120.dp, s.effectiveTop)
        s.removeTop(test)
        assertEquals(2.dp, s.effectiveTop)
    }

    @Test
    fun theOlderSaveAndRestoreFormStillRestoresTheBottom() {
        val s = SnackbarState()
        val home = Any()
        s.putTop(home, 64.dp)
        val previous = s.topOffset // a screen saving the old value
        s.topOffset = 64.dp
        assertEquals(64.dp, s.effectiveTop)
        s.removeTop(home)
        s.topOffset = previous
        assertNull(s.effectiveTop)
    }
}
