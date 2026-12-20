package review3.add

import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.remote.ui.add.ConfirmKey
import app.infra.remote.ui.add.PairingSession
import app.infra.remote.ui.add.PairingView
import app.infra.remote.ui.add.Probe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review 3 probes for the add flow's pairing state machine (see docs/review/fix-round-review.md). */
class AddFlowReview3ProbeTest {

    private fun c(f: Int): IrCommand = ProtocolCommand("NEC1", 4, -1, f)

    private fun pk(test: Int, vararg keys: Pair<String, Int>) =
        Probe(Keys.POWER, "Power", c(test), keys.map { (k, f) -> ConfirmKey(k, k, c(f)) })

    private fun session(vararg probes: Probe?, hint: PairingSession.Hint? = null): PairingSession =
        PairingSession(probes.size, hint).also { s -> probes.forEachIndexed { i, p -> s.resolve(i, p) } }

    /**
     * Back from Name after a "Not all" chain: the candidate is reopened in Asked. Answering "No" (the
     * power key does not work after all) rejects its power signal, yet the session offers the next
     * sibling of that same signal in Confirm ("Power works. Try a few more.").
     */
    @Test
    fun reopenThenNoMustNotOfferTheRejectedSignalInConfirm() {
        val s = session(
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 11),
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 12),
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 13),
            pk(2, Keys.VOL_DOWN to 20, Keys.VOL_UP to 21),
        )
        s.pressed(); s.answerYes(); s.confirmPressed(); s.answerNotAll() // candidate 1 in Confirm (chain = signal 1)
        s.confirmPressed(); s.answerAllWorked()                         // Done → Name step
        assertTrue(s.view is PairingView.Done)
        s.reopen()                                                      // Back from Name
        assertTrue(s.view is PairingView.Power)
        s.answerNo()                                                    // "No, try next": signal 1 does not work
        val v = s.view
        println("REVIEW3 after reopen + No: $v")
        // Expected: Ready on candidate 3 (signal 2). Observed: Confirm on candidate 2 (signal 1, just rejected).
        assertFalse("offered the rejected signal's sibling in Confirm: $v", v is PairingView.Confirm)
    }

    /** Same root cause in a retest whose save failed (controller.reopen()): "No" lands on a sibling that still offers "Power doesn't work". */
    @Test
    fun retestReopenThenNoMustNotOfferTheRejectedSignalInConfirm() {
        val hint = PairingSession.Hint(c(1), listOf(Keys.VOL_DOWN to c(10), Keys.VOL_UP to c(11)))
        val s = session(
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 12),
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 13),
            pk(2, Keys.VOL_DOWN to 20, Keys.VOL_UP to 21),
            hint = hint,
        )
        s.confirmPressed(); s.answerAllWorked() // retest All worked → Done; saveRetest fails → reopen
        s.reopen()
        s.answerNo()
        val v = s.view
        println("REVIEW3 retest reopen + No: $v")
        assertFalse("offered the rejected signal's sibling in Confirm: $v", v is PairingView.Confirm)
    }
}
