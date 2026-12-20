package app.infra.remote.ui.add

import app.infra.core.AcMode
import app.infra.core.AcState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Review R3-A6: the AC state the test left the unit in is journaled, so it survives process death. */
class AcJournalTest {

    @Test
    fun theLeftStateRoundTripsThroughTheJournal() {
        val state = AcState(power = true, mode = AcMode.values().first(), temperature = 25.5f, fan = "auto", swing = "off")
        val entry = PairingController.acEntry(7, state)
        assertNotNull(entry)
        assertEquals(7 to state, PairingController.parseAcEntry(entry!!))
    }

    @Test
    fun turnedOffIsKeptToo() {
        val state = AcState(power = false, mode = AcMode.values().last(), temperature = 18f, fan = "high", swing = "on")
        assertEquals(3 to state, PairingController.parseAcEntry(PairingController.acEntry(3, state)!!))
    }

    @Test
    fun otherJournalEntriesAreNotAcStates() {
        for (e in listOf("press", "no", "yes", "cpress", "sendfail", "ac:", "ac:x:2|1", "ac:4:garbage")) {
            assertNull(e, PairingController.parseAcEntry(e))
        }
    }
}
