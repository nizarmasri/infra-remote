package app.infra.remote.ui.add

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RemoteButton
import app.infra.core.sample.SampleLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingSessionTest {

    private fun c(f: Int): IrCommand = ProtocolCommand("NEC1", 4, -1, f)

    /** A probe with test command [test] and confirm commands [confirm]. */
    private fun p(test: Int, vararg confirm: Int) =
        Probe(Keys.POWER, "Power", c(test), confirm.map { ConfirmKey(Keys.VOL_UP, "Vol +", c(it)) })

    private fun session(vararg probes: Probe?, hint: PairingSession.Hint? = null): PairingSession =
        PairingSession(probes.size, hint).also { s -> probes.forEachIndexed { i, pr -> s.resolve(i, pr) } }

    private fun PairingSession.power(): PairingView.Power = view as PairingView.Power
    private fun PairingSession.confirm(): PairingView.Confirm = view as PairingView.Confirm

    @Test
    fun counterCountsDistinctTestSignals() {
        val s = session(p(1), p(1), p(2), p(3), p(2), p(4))
        val v = s.power()
        assertEquals(0, v.index)
        assertEquals(1, v.number)
        assertEquals(4, v.total)
        assertFalse(v.asked)
    }

    @Test
    fun noSkipsEveryLaterCandidateWithARejectedSignal() {
        val s = session(p(1), p(1), p(2), p(3), p(2), p(4))
        s.answerNo()
        assertEquals(2, s.power().index)
        assertEquals(2, s.power().number)
        s.answerNo()
        assertEquals(3, s.power().index)
        assertEquals(3, s.power().number)
        s.answerNo() // index 4 repeats signal 2 (rejected): skipped
        assertEquals(5, s.power().index)
        assertEquals(4, s.power().number)
        s.answerNo()
        assertEquals(PairingView.Exhausted, s.view)
    }

    @Test
    fun pressTurnsReadyIntoAsked() {
        val s = session(p(1), p(2))
        assertFalse(s.power().asked)
        s.pressed()
        assertTrue(s.power().asked)
        s.pressed()
        assertTrue(s.power().asked)
        s.answerNo()
        assertFalse(s.power().asked)
    }

    @Test
    fun yesWithoutConfirmKeysIsDone_withConfirmKeysGoesToConfirm() {
        val a = session(p(1, 10), p(2))
        a.answerYes() // one confirm key only: not enough for a Confirm step
        assertEquals(PairingView.Done(0, a.probe(0)!!), a.view)

        val b = session(p(1, 10, 11), p(2))
        b.answerYes()
        assertEquals(0, b.confirm().index)
        b.confirmPressed()
        b.answerAllWorked()
        assertTrue(b.view is PairingView.Done)
        assertEquals(0, (b.view as PairingView.Done).index)
    }

    @Test
    fun notAllTriesSameSignalSiblingsInConfirmThenRemainingSignals() {
        val s = session(
            p(1, 10, 11), // 0: group 1
            p(2, 20, 21), // 1: group 2
            p(1, 10, 11), // 2: group 1, identical confirm signals: skipped
            p(1, 12, 13), // 3: group 1, differs elsewhere: offered in Confirm
            p(1),         // 4: group 1, no confirm keys: skipped
            p(3, 30, 31), // 5: group 3
        )
        s.answerYes()
        assertEquals(0, s.confirm().index)
        s.answerNotAll()
        assertEquals(3, s.confirm().index)
        s.answerNotAll()
        // Siblings exhausted: continue with the remaining distinct power signals in order.
        val v = s.power()
        assertEquals(1, v.index)
        assertEquals(2, v.number)
        assertEquals(3, v.total)
        s.answerNo()
        assertEquals(5, s.power().index)
        s.answerNo()
        assertEquals(PairingView.Exhausted, s.view)
    }

    @Test
    fun reopenAfterDoneOffersTheCandidateAgain() {
        val s = session(p(1, 10, 11), p(2))
        s.answerYes(); s.confirmPressed(); s.answerAllWorked()
        assertTrue(s.view is PairingView.Done)
        s.reopen()
        assertEquals(0, s.power().index)
        assertTrue(s.power().asked)
        s.answerNo()
        assertEquals(1, s.power().index)
    }

    @Test
    fun notAllThenAllWorkedOnSibling() {
        val s = session(p(1, 10, 11), p(1, 10, 12))
        s.answerYes()
        s.answerNotAll()
        assertEquals(1, s.confirm().index)
        s.confirmPressed()
        s.answerAllWorked()
        assertEquals(1, (s.view as PairingView.Done).index)
    }

    @Test
    fun waitsForProbesThatHaveNotArrived() {
        val s = PairingSession(3)
        assertEquals(PairingView.Loading, s.view)
        s.resolve(0, p(1))
        assertEquals(0, s.power().index)
        assertEquals(3, s.power().total) // two unloaded candidates count as one each
        s.resolve(1, p(1))
        assertEquals(2, s.power().total)
        s.answerNo()
        assertEquals(PairingView.Loading, s.view) // must know candidate 2 before deciding
        s.resolve(2, p(2))
        assertEquals(2, s.power().index)
        assertEquals(2, s.power().number)
        assertEquals(2, s.power().total)
        assertTrue(s.fullyLoaded)
    }

    @Test
    fun answersWhileLoadingAreIgnored() {
        val s = PairingSession(2)
        s.answerNo(); s.answerYes(); s.pressed(); s.answerNotAll(); s.answerAllWorked()
        assertEquals(PairingView.Loading, s.view)
        s.resolve(1, p(2))
        assertEquals(PairingView.Loading, s.view) // still waiting for candidate 0
        s.resolve(0, p(1))
        assertEquals(0, s.power().index)
    }

    @Test
    fun untestableCandidatesAreSkipped() {
        val s = session(null, p(1), null)
        assertEquals(1, s.power().index)
        assertEquals(1, s.power().number)
        assertEquals(1, s.power().total)
        s.answerNo()
        assertEquals(PairingView.Exhausted, s.view)

        assertEquals(PairingView.Exhausted, session(null, null).view)
    }

    @Test
    fun noCandidatesIsExhausted() {
        assertEquals(PairingView.Exhausted, PairingSession(0).view)
    }

    @Test
    fun restartForgetsEverything() {
        val s = session(p(1), p(2))
        s.pressed(); s.answerNo(); s.pressed(); s.answerNo()
        assertEquals(PairingView.Exhausted, s.view)
        assertEquals(2, s.triedCount)
        s.restart()
        assertEquals(0, s.power().index)
        assertEquals(0, s.triedCount)
    }

    @Test
    fun triedCountsDistinctSignalsPressedOrAnswered() {
        val s = session(p(1), p(2), p(3), p(4))
        s.pressed(); s.pressed()
        assertEquals(1, s.triedCount)
        s.answerNo()
        s.answerNo() // answered without pressing still counts as tried
        s.pressed()
        assertEquals(3, s.triedCount)
    }

    @Test
    fun retestHintStartsWithSiblingsOfTheSavedSignal() {
        val hint = PairingSession.Hint(c(1), listOf(Keys.VOL_UP to c(10), Keys.VOL_UP to c(11)))
        // Candidates after the saved remote (which is excluded by the caller).
        val s = session(p(1, 10, 11), p(2, 20, 21), p(1, 12, 13), p(3), hint = hint)
        // 0 has the same confirm signals as the saved remote: skipped; 2 differs: offered in Confirm.
        assertEquals(2, s.confirm().index)
        s.answerNotAll()
        val v = s.power()
        assertEquals(1, v.index)
        assertEquals(1, v.number) // the saved signal's group is not counted
        assertEquals(2, v.total)
        s.answerNo()
        assertEquals(3, s.power().index)
        assertEquals(2, s.power().number)
        s.restart() // start over re-applies the hint
        assertEquals(2, s.confirm().index)
    }

    @Test
    fun retestHintWithoutSiblingsStartsInPower() {
        val s = session(p(2), p(3), hint = PairingSession.Hint(c(1), null))
        assertEquals(0, s.power().index)
        assertEquals(1, s.power().number)
        assertEquals(2, s.power().total)
    }

    // ------------------------------------------------------------------ probes

    private fun k(id: String, f: Int) = RemoteButton(id, Keys.label(id) ?: id, c(f))

    @Test
    fun buttonProbeUsesPowerThenFallbacks() {
        val full = ButtonRemote(listOf(k(Keys.VOL_UP, 2), k(Keys.POWER, 1), k(Keys.VOL_DOWN, 3), k(Keys.MUTE, 4), k(Keys.CH_UP, 5)))
        val pf = Probes.of(full, DeviceCategory.TV)!!
        assertEquals(Keys.POWER, pf.testKey)
        // Confirm = Power (neutral) · VOL − · VOL + · MUTE; CH + drops out.
        assertEquals(Keys.POWER, pf.power?.key)
        assertEquals(pf.test, pf.power?.command)
        assertEquals(listOf(Keys.VOL_DOWN, Keys.VOL_UP, Keys.MUTE), pf.confirm.map { it.key })

        val on = ButtonRemote(listOf(k(Keys.POWER_OFF, 9), k(Keys.POWER_ON, 8)))
        assertEquals(Keys.POWER_ON, Probes.of(on, DeviceCategory.TV)!!.testKey)
        assertEquals(Keys.POWER_ON, Probes.of(on, DeviceCategory.TV)!!.power?.key)
        val off = ButtonRemote(listOf(k(Keys.VOL_UP, 9), k(Keys.POWER_OFF, 8)))
        assertEquals(Keys.POWER_OFF, Probes.of(off, DeviceCategory.TV)!!.testKey)

        val vol = ButtonRemote(listOf(k(Keys.MUTE, 4), k(Keys.VOL_UP, 2), k(Keys.VOL_DOWN, 3)))
        val pv = Probes.of(vol, DeviceCategory.TV)!!
        assertEquals(Keys.VOL_UP, pv.testKey)
        assertEquals(listOf(Keys.VOL_DOWN, Keys.MUTE), pv.confirm.map { it.key }) // test key never repeated
        assertNull(pv.power) // not a power test: no Power key on Confirm

        val mute = ButtonRemote(listOf(k(Keys.CH_UP, 5), k(Keys.MUTE, 4)))
        val pm = Probes.of(mute, DeviceCategory.TV)!!
        assertEquals(Keys.MUTE, pm.testKey)
        assertFalse(pm.hasConfirm)

        val custom = ButtonRemote(listOf(RemoteButton("", "Eco", c(7))))
        val pc = Probes.of(custom, DeviceCategory.TV)!!
        assertEquals("", pc.testKey)
        assertEquals("Eco", pc.testLabel)

        assertNull(Probes.of(ButtonRemote(emptyList()), DeviceCategory.TV))
    }

    @Test
    fun confirmKeysSkipDuplicatesOfTheTestSignal() {
        // A code set whose POWER and MUTE send the same frame: MUTE cannot confirm anything.
        val r = ButtonRemote(listOf(k(Keys.POWER, 1), k(Keys.MUTE, 1), k(Keys.VOL_UP, 2), k(Keys.VOL_DOWN, 2)))
        val pr = Probes.of(r, DeviceCategory.TV)!!
        // MUTE equals POWER and VOL_UP equals VOL_DOWN (taken first): one usable key, no Confirm step.
        assertEquals(listOf(Keys.VOL_DOWN), pr.confirm.map { it.key })
        assertFalse(pr.hasConfirm)
    }

    @Test
    fun simpleAcProbePrefersKeysThatTurnTheUnitOn() {
        val r = ButtonRemote(
            listOf(k(Keys.POWER_OFF, 1), k(Keys.AC_HEAT, 3), k(Keys.AC_COOL, 2), k(Keys.AC_DRY, 4), RemoteButton("", "Cool 18°", c(5))),
        )
        val pr = Probes.of(r, DeviceCategory.AC)!!
        assertEquals(Keys.AC_COOL, pr.testKey)
        assertEquals(listOf(Keys.AC_HEAT, Keys.AC_DRY, Keys.POWER_OFF), pr.confirm.map { it.key })
        assertEquals(c(1), pr.off)
        assertFalse(pr.stateful)
    }

    @Test
    fun statefulAcProbeSendsTheOnStateAndConfirmsTemperature() {
        val lib = SampleLibrary()
        val ac = lib.load(DeviceCategory.AC, "smp-daikin-1")
        val pr = Probes.of(ac, DeviceCategory.AC)!!
        assertTrue(pr.stateful)
        assertEquals(Keys.POWER, pr.testKey)
        assertNotNull(pr.off)
        assertEquals(listOf(Keys.TEMP_DOWN, Keys.TEMP_UP), pr.confirm.map { it.key })
        assertTrue(pr.hasConfirm)
        // Two stateful Gree/Daikin sample sets produce different "on" frames only if their state differs.
        val gree = Probes.of(lib.load(DeviceCategory.AC, "smp-gree-1"), DeviceCategory.AC)!!
        assertTrue(gree.stateful)
    }

    @Test
    fun sampleSamsungSetsShareOnePowerSignal() {
        val lib = SampleLibrary()
        val sets = lib.codesets(DeviceCategory.TV, "samsung")
        val probes = sets.map { Probes.of(lib.load(DeviceCategory.TV, it.ref), DeviceCategory.TV) }
        val s = session(*probes.toTypedArray())
        assertEquals(1, s.power().total)
        s.answerYes()
        assertEquals(0, s.confirm().index)
        s.answerNotAll()
        // Samsung 2's volume, mute and channel frames equal Samsung 1's: nothing new to test.
        assertEquals(PairingView.Exhausted, s.view)
    }

    @Test
    fun allWorkedNeedsAConfirmKeyPressOnThatCandidate() {
        // A double tap on "Yes": the second tap lands on "All worked" before any confirm key was tried.
        val s = session(p(1, 10, 11), p(1, 12, 13))
        s.answerYes()
        s.answerAllWorked()
        assertEquals(0, s.confirm().index)
        assertFalse(s.confirm().pressed)
        s.confirmPressed()
        assertTrue(s.confirm().pressed)
        // "Not all" moves to the sibling, which needs its own press.
        s.answerNotAll()
        assertEquals(1, s.confirm().index)
        assertFalse(s.confirm().pressed)
        s.answerAllWorked()
        assertEquals(1, s.confirm().index)
        s.confirmPressed(); s.answerAllWorked()
        assertEquals(1, (s.view as PairingView.Done).index)
    }

    @Test
    fun answerGateIgnoresTapsRightAfterAViewChange() {
        var now = 1_000L
        val gate = AnswerGate({ now })
        gate.observe("power-0")
        assertFalse(gate.open())
        now += 449
        assertFalse(gate.open())
        now += 1
        assertTrue(gate.open())
        gate.observe("power-0") // same view (e.g. Ready → Asked): still open
        assertTrue(gate.open())
        gate.observe("confirm-0") // Yes → Confirm: the next 450 ms of taps are ignored
        now += 150
        assertFalse(gate.open())
        now += 300
        assertTrue(gate.open())
        assertEquals("confirm-3", AnswerGate.keyOf(PairingView.Confirm(3, p(1, 10, 11), pressed = true)))
    }

    @Test
    fun aReplayedJournalResumesTheSession() {
        // What the controller journals and replays after recreation: same answers, same place.
        val probes = listOf(p(1, 10, 11), p(2, 20, 21), p(2, 22, 23), p(3))
        fun replay(journal: List<String>): PairingSession {
            val s = PairingSession(probes.size)
            probes.forEachIndexed { i, pr -> s.resolve(i, pr) }
            for (a in journal) when (a) {
                "press" -> s.pressed(); "no" -> s.answerNo(); "yes" -> s.answerYes(); "cpress" -> s.confirmPressed()
                "notall" -> s.answerNotAll(); "all" -> s.answerAllWorked(); "reopen" -> s.reopen(); "restart" -> s.restart()
            }
            return s
        }
        val s = replay(listOf("press", "no", "press", "yes", "cpress", "notall"))
        assertEquals(2, s.confirm().index)
        assertEquals(2, s.triedCount)
        val back = replay(listOf("press", "no", "press", "yes", "cpress", "all", "reopen"))
        assertEquals(1, back.power().index)
        assertTrue(back.power().asked)
    }

    @Test
    fun confirmPowerKeyIsForTvLikeTypesAndOtherKeysFillIn() {
        // No MUTE: CH + fills the third slot after Power.
        val noMute = ButtonRemote(listOf(k(Keys.POWER, 1), k(Keys.VOL_UP, 2), k(Keys.VOL_DOWN, 3), k(Keys.CH_UP, 5)))
        val p = Probes.of(noMute, DeviceCategory.TV)!!
        assertEquals(listOf(Keys.VOL_DOWN, Keys.VOL_UP, Keys.CH_UP), p.confirm.map { it.key })
        for (cat in listOf(DeviceCategory.MEDIA_BOX, DeviceCategory.AUDIO, DeviceCategory.PROJECTOR)) {
            assertEquals(cat.id, Keys.POWER, Probes.of(noMute, cat)!!.power?.key)
        }
        // Fans and simple ACs keep their own Confirm keys (ACs have "Turn off").
        val fan = ButtonRemote(listOf(k(Keys.POWER, 1), k(Keys.FAN_SPEED_DOWN, 2), k(Keys.FAN_SPEED_UP, 3), k(Keys.OSCILLATE, 4)))
        assertNull(Probes.of(fan, DeviceCategory.FAN)!!.power)
        assertNull(Probes.of(ButtonRemote(listOf(k(Keys.POWER, 1), k(Keys.TEMP_UP, 2), k(Keys.TEMP_DOWN, 3))), DeviceCategory.AC)!!.power)
    }

    @Test
    fun noAnswersAreCountedAndResetByStartOver() {
        val s = session(p(1), p(2), p(3))
        s.answerNo(); s.answerNo()
        assertEquals(2, s.noAnswers)
        s.answerNo() // exhausted
        assertEquals(3, s.noAnswers)
        s.restart()
        assertEquals(0, s.noAnswers)
    }

    @Test
    fun onlyPlausibleModelNamesAreShown() {
        assertEquals(listOf("UE22D5000", "UE32H5500"), ModelNames.shown(listOf("UE22D5000", "UE32H5500", "UE40")))
        assertEquals(emptyList<String>(), ModelNames.shown(listOf("10107N", "test", "MF59-00242B", "BN59-01199F", "AKB75095307")))
        assertEquals(listOf("FTXS20LVMA"), ModelNames.shown(listOf("RG10B(D)/BGEF (Remote)", "FTXS20LVMA", "Generic TV")))
        assertEquals(listOf("kdl40w600"), ModelNames.shown(listOf("kdl40w600", "KDL40W600"))) // case-insensitive, no repeats
        assertTrue(ModelNames.plausible("LC32LE700"))
        assertFalse(ModelNames.plausible("RC-5"))
        assertFalse(ModelNames.plausible("Mltv"))
    }

    /** A probe with named confirm keys: [keys] = key to frame. */
    private fun pk(test: Int, vararg keys: Pair<String, Int>) =
        Probe(Keys.POWER, "Power", c(test), keys.map { (k, f) -> ConfirmKey(k, k, c(f)) })

    @Test
    fun notAllSkipsSiblingsWithNothingNewAndCountsVariants() {
        val s = session(
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 11, Keys.MUTE to 12), // 0: variant 1
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 11),                  // 1: all its keys already failed: skipped
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 13, Keys.MUTE to 12), // 2: VOL + differs: variant 2
            pk(2, Keys.VOL_DOWN to 20, Keys.VOL_UP to 21),                  // 3: next power signal
        )
        s.answerYes()
        assertEquals(0, s.confirm().index)
        assertEquals(1 to 2, s.confirm().variant to s.confirm().variants)
        assertTrue(s.confirm().powerConfirmed)
        s.answerNotAll()
        assertEquals(2, s.confirm().index)
        assertEquals(2 to 2, s.confirm().variant to s.confirm().variants)
        assertFalse(s.confirm().pressed) // a new variant starts unpressed
        s.answerNotAll()
        assertEquals(3, s.power().index) // siblings ran out: Ready on the next power signal
    }

    @Test
    fun variantsAreUnknownUntilEverythingHasLoaded() {
        val s = PairingSession(2)
        s.resolve(0, pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 11))
        s.answerYes()
        assertEquals(0 to 0, s.confirm().variant to s.confirm().variants)
        s.resolve(1, pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 12))
        assertEquals(1 to 2, s.confirm().variant to s.confirm().variants)
    }

    @Test
    fun retestOffersPowerDoesntWorkWhichMovesToTheNextPowerSignal() {
        val hint = PairingSession.Hint(c(1), listOf(Keys.VOL_DOWN to c(10), Keys.VOL_UP to c(11)))
        val s = session(
            pk(1, Keys.VOL_DOWN to 10, Keys.VOL_UP to 12), // sibling of the saved remote: variant 1 of 2
            pk(1, Keys.VOL_DOWN to 14, Keys.VOL_UP to 15), // another sibling
            pk(2, Keys.VOL_DOWN to 20, Keys.VOL_UP to 21),
            hint = hint,
        )
        val v = s.confirm()
        assertEquals(0, v.index)
        assertFalse(v.powerConfirmed)
        assertEquals(1 to 2, v.variant to v.variants)
        s.answerPowerFails()
        assertEquals(2, s.power().index) // the saved power signal and all its variants are left behind
        assertEquals(1, s.noAnswers)
        s.answerYes()
        assertTrue(s.confirm().powerConfirmed)
    }

    /** Review R3-A1b: a candidate whose send failed can be skipped with "No" but never confirmed. */
    @Test
    fun aFailedSendCanBeSkippedButNeverConfirmed() {
        val s = session(p(1, 10, 11), p(2, 20, 21))
        s.pressed()
        s.sendFailed() // carrier refused, encoding failure, HAL error
        assertTrue(s.power().asked) // "No, try next" stays available
        assertTrue(s.power().sendFailed)
        s.answerYes()
        assertEquals(0, s.power().index) // "Yes" is ignored: nothing was seen to work
        assertTrue(s.power().sendFailed)
        s.answerNo()
        assertEquals(1, s.power().index) // skipped
        assertFalse(s.power().sendFailed)
        assertFalse(s.power().asked)
    }

    /** A failed send on Ready (the press was never accepted) still offers "No" so the candidate can be skipped. */
    @Test
    fun aFailedSendBeforeAnyAnswerOffersSkip() {
        val s = session(p(1, 10, 11), p(2, 20, 21))
        s.sendFailed()
        assertTrue(s.power().asked)
        s.answerYes()
        assertEquals(0, s.power().index)
        s.answerNo()
        assertEquals(1, s.power().index)
    }

    @Test
    fun aLaterSuccessfulPressMakesTheCandidateConfirmableAgain() {
        val s = session(p(1, 10, 11), p(2, 20, 21))
        s.pressed(); s.sendFailed()
        s.pressed() // sent this time
        assertFalse(s.power().sendFailed)
        s.answerYes()
        assertEquals(0, s.confirm().index)
    }

    /** In Confirm, a confirm key whose send failed does not count as tried: "All worked" disarms. */
    @Test
    fun aFailedConfirmSendDisarmsAllWorked() {
        val s = session(p(1, 10, 11), p(2, 20, 21))
        s.pressed(); s.answerYes()
        s.confirmPressed()
        assertTrue(s.confirm().pressed)
        s.sendFailed()
        assertFalse(s.confirm().pressed)
        s.answerAllWorked()
        assertTrue(s.view is PairingView.Confirm) // not saved on a failed send
        s.answerNotAll() // still skippable
        assertTrue(s.view !is PairingView.Done)
    }

    /** Review R3-A1a: without an emitter nothing is pressed; the candidate offered is the most likely one. */
    @Test
    fun withoutAnEmitterTheFirstCandidateIsOfferedUntested() {
        val s = session(null, p(1, 10, 11), p(2, 20, 21))
        assertEquals(1, untestedCandidate(s.view))
        assertNull(untestedCandidate(PairingView.Loading))
        assertNull(untestedCandidate(PairingView.Exhausted))
    }
}
