package app.infra.remote.ui.add

import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition

/*
 * The pairing test's decision logic (DESIGN.md 6.12), as a pure state machine over "probes" (what the
 * user presses to test each candidate). No Android imports: unit-tested in app/src/test.
 */

/** A key of the Confirm state: canonical id (or "" for a custom key), its label and its command. */
class ConfirmKey(val key: String, val label: String, val command: IrCommand)

/**
 * What testing one candidate needs.
 *
 * @param testKey the key the user presses: [Keys.POWER], or a fallback ([Keys.POWER_ON], [Keys.POWER_OFF],
 *   [Keys.VOL_UP], [Keys.MUTE], AC mode keys…), or "" for a custom button ([testLabel] then names it).
 *   Stateful ACs use [Keys.POWER]: the command is the "on" state.
 * @param test the command the test key sends (stateful ACs: `powerCommand(true, defaultState)`).
 * @param confirm keys for the Confirm state (at least two make a Confirm step). Stateful ACs: the
 *   temperature one step down and up from the default state.
 * @param off command that switches the device off again (stateful ACs; simple ACs with POWER_OFF), or null.
 * @param signal identity of [test]: candidates with equal signals form one group ("the same power signal").
 *   The command itself (exact equality) unless a signal-id function was given ([RenderedSignalIds]).
 * @param confirmSignature identities of the [confirm] commands, same rule.
 * @param onState stateful ACs: the state [test] switches the unit into (default, power on).
 * @param power the Confirm step's Power key (TVs, boxes, soundbars, projectors whose test key is a power
 *   key): the test command again, so a set the test just switched off can be switched back on before the
 *   other keys are tried. Neutral: pressing it is not an answer and does not arm "All worked".
 */
class Probe(
    val testKey: String,
    val testLabel: String,
    val test: IrCommand,
    val confirm: List<ConfirmKey>,
    val stateful: Boolean = false,
    val off: IrCommand? = null,
    val signal: Any = test,
    val confirmSignature: List<Any> = confirm.map { it.command },
    val onState: AcState? = null,
    val power: ConfirmKey? = null,
) {
    /**
     * A Confirm step is worth showing: two keys for button remotes; for a stateful AC one temperature
     * step is enough (a default at the edge of the range only has one direction, DESIGN.md 6.12).
     */
    val hasConfirm: Boolean get() = if (stateful) confirm.isNotEmpty() else confirm.size >= 2

    /** (key, signal) of each confirm key: what testing this candidate's Confirm step actually tries. */
    val confirmPairs: Set<Pair<String, Any>> get() = confirm.indices.mapTo(HashSet()) { confirm[it].key to confirmSignature[it] }
}

/** Builds [Probe]s from loaded definitions. */
object Probes {

    /** Test key order for button remotes (DESIGN.md 6.12 via the brief), then last-resort keys. */
    private val buttonTestKeys = listOf(Keys.POWER, Keys.POWER_ON, Keys.POWER_OFF, Keys.VOL_UP, Keys.MUTE)
    private val lastResortKeys = listOf(
        Keys.CH_UP, Keys.PLAY_PAUSE, Keys.PLAY, Keys.OK, Keys.FAN_SPEED, Keys.FAN_SPEED_UP, Keys.OSCILLATE, Keys.INPUT,
    )

    /** Simple (fixed-button) ACs: keys that turn the unit on first, then off, then anything. */
    private val simpleAcTestKeys = listOf(
        Keys.POWER, Keys.POWER_ON, Keys.AC_COOL, Keys.AC_AUTO, Keys.AC_HEAT, Keys.AC_DRY, Keys.AC_FAN,
        Keys.POWER_OFF, Keys.TEMP_UP, Keys.TEMP_DOWN,
    )

    private val tvConfirm = listOf(Keys.VOL_DOWN, Keys.VOL_UP, Keys.MUTE, Keys.CH_UP)

    /** Types whose Confirm step starts with Power (the test usually switched the device off). */
    private val powerOnConfirm = setOf(DeviceCategory.TV, DeviceCategory.MEDIA_BOX, DeviceCategory.AUDIO, DeviceCategory.PROJECTOR)

    /** Per-type confirm keys: the TV set first (spec), then type-specific fillers up to four. */
    private fun confirmKeys(category: DeviceCategory): List<String> = when (category) {
        DeviceCategory.TV -> tvConfirm
        DeviceCategory.MEDIA_BOX -> tvConfirm + listOf(Keys.CH_DOWN, Keys.UP, Keys.DOWN, Keys.OK, Keys.MENU, Keys.HOME)
        DeviceCategory.AUDIO -> tvConfirm + listOf(Keys.INPUT, Keys.BASS_UP, Keys.BASS_DOWN, Keys.PLAY_PAUSE)
        DeviceCategory.PROJECTOR -> tvConfirm + listOf(Keys.MENU, Keys.INPUT, Keys.UP, Keys.DOWN)
        DeviceCategory.FAN -> listOf(
            Keys.FAN_SPEED_DOWN, Keys.FAN_SPEED_UP, Keys.OSCILLATE, Keys.FAN_SPEED, Keys.TIMER, Keys.FAN_MODE, Keys.LIGHT,
        )
        DeviceCategory.AC -> listOf(
            Keys.TEMP_DOWN, Keys.TEMP_UP, Keys.AC_COOL, Keys.AC_HEAT, Keys.AC_DRY, Keys.AC_FAN, Keys.AC_AUTO, Keys.POWER_OFF,
        )
    }

    /**
     * The probe for a loaded definition, or null if it cannot be tested (no keys, no command).
     * [ids] gives each command its signal identity (default: the command itself, exact equality).
     */
    fun of(
        definition: RemoteDefinition,
        category: DeviceCategory,
        label: (RemoteButton) -> String = ::defaultLabel,
        ids: (IrCommand) -> Any = { it },
    ): Probe? =
        when (definition) {
            is ButtonRemote -> button(definition, category, label, ids)
            is AcRemote -> stateful(definition, ids)
        }

    private fun button(remote: ButtonRemote, category: DeviceCategory, label: (RemoteButton) -> String, ids: (IrCommand) -> Any): Probe? {
        val order = if (category == DeviceCategory.AC) simpleAcTestKeys else buttonTestKeys + lastResortKeys
        val test: RemoteButton = order.firstNotNullOfOrNull { remote[it] }
            ?: remote.buttons.firstOrNull()
            ?: return null
        val testId = ids(test.command)
        // Power · VOL − · VOL + · MUTE (CH + drops out); without a power test key, four other keys.
        val power = if (category in powerOnConfirm && (test.key == Keys.POWER || test.key == Keys.POWER_ON)) {
            ConfirmKey(test.key, label(test), test.command)
        } else {
            null
        }
        val max = if (power != null) 3 else 4
        val confirm = ArrayList<ConfirmKey>(4)
        val confirmIds = ArrayList<Any>(4)
        for (k in confirmKeys(category)) {
            if (confirm.size == max) break
            val b = remote[k] ?: continue
            if (b.key == test.key) continue
            val id = ids(b.command)
            if (id == testId || id in confirmIds) continue
            confirm += ConfirmKey(b.key, label(b), b.command)
            confirmIds += id
        }
        val off = if (category == DeviceCategory.AC && test.key != Keys.POWER_OFF && test.key != Keys.POWER) {
            remote[Keys.POWER_OFF]?.command?.takeIf { it != test.command }
        } else {
            null
        }
        return Probe(
            test.key, label(test), test.command, confirm, stateful = false, off = off,
            signal = testId, confirmSignature = confirmIds, power = power,
        )
    }

    /**
     * Stateful AC: the test key sends `powerCommand(true, defaultState)` (some units need a separate
     * power frame to switch on), "Turn off" sends `powerCommand(false, …)`, the temperature confirm keys
     * send `commandFor` one step down and up.
     */
    private fun stateful(ac: AcRemote, ids: (IrCommand) -> Any): Probe? {
        val base = ac.nearestValid(ac.defaultState.copy(power = true))
        val on = runCatching { ac.powerCommand(true, base) }.getOrNull() ?: ac.commandFor(base) ?: return null
        val testId = ids(on)
        val off = runCatching { ac.powerCommand(false, base) }.getOrNull()?.takeIf { it != on }
        val step = if (ac.temperatureStep > 0f) ac.temperatureStep else 1f
        val confirm = ArrayList<ConfirmKey>(2)
        val confirmIds = ArrayList<Any>(2)
        fun add(delta: Float, key: String, label: String) {
            val s = ac.nearestValid(base.copy(temperature = base.temperature + delta))
            if (s.temperature == base.temperature) return
            val cmd = ac.commandFor(s) ?: return
            val id = ids(cmd)
            if (id == testId || id in confirmIds) return
            confirm += ConfirmKey(key, label, cmd)
            confirmIds += id
        }
        add(-step, Keys.TEMP_DOWN, "Temp −")
        add(step, Keys.TEMP_UP, "Temp +")
        return Probe(Keys.POWER, "Power", on, confirm, stateful = true, off = off, signal = testId, confirmSignature = confirmIds, onState = base)
    }

    private fun defaultLabel(b: RemoteButton): String = b.label.ifEmpty { Keys.label(b.key) ?: b.key }
}

/** What the Test step shows (DESIGN.md 6.12 states). */
sealed interface PairingView {
    /** Waiting for the current candidate (or the candidate list) to load: keys shown but inert. */
    data object Loading : PairingView

    /**
     * Ready ([asked] = false) or Asked (after at least one press): the big test key.
     * [number] of [total] counts distinct test signals, not raw candidates; both are final once [loaded]
     * (every candidate's probe has arrived), before that unloaded candidates count as one each.
     */
    data class Power(
        val index: Int,
        val probe: Probe,
        val asked: Boolean,
        val number: Int,
        val total: Int,
        val loaded: Boolean = true,
        /** The last press of this candidate failed to send: it can be skipped ("No") but not confirmed. */
        val sendFailed: Boolean = false,
    ) : PairingView

    /**
     * Confirm: "Power works. Try a few more." [pressed] = a confirm key was pressed ("All worked" armed).
     * [variant] of [variants]: which of the power signal's distinct variants this is (0 = unknown yet).
     * [powerConfirmed] = false when the user never said the power key works (a retest starts here from the
     * saved remote's siblings): the step then offers "Power doesn't work".
     */
    data class Confirm(
        val index: Int,
        val probe: Probe,
        val pressed: Boolean = false,
        val variant: Int = 0,
        val variants: Int = 0,
        val powerConfirmed: Boolean = true,
    ) : PairingView

    /** No more candidates. */
    data object Exhausted : PairingView

    /** The user confirmed candidate [index]. */
    data class Done(val index: Int, val probe: Probe) : PairingView
}

/**
 * The pairing test's decision logic over [count] candidates in library order.
 *
 * - Candidates with equal test signals ([Probe.signal]) form one group; "Remote i of n" counts groups.
 * - **No** rejects the current test signal: every later candidate with an equal signal is skipped.
 * - **Yes** goes to Confirm when the candidate has confirm keys, else it is [PairingView.Done].
 * - **All worked** is accepted only after a confirm key was pressed on that candidate ([confirmPressed]),
 *   so a double tap on "Yes" cannot save a code set whose other keys were never tried.
 * - **Not all** tries the remaining candidates of the same group (same working power signal, different
 *   elsewhere) directly in Confirm, skipping those with no confirm keys and those whose every confirm key
 *   sends what that key sent in a variant that already failed (nothing new to try); when they run out it
 *   continues with the remaining distinct power signals. Confirm shows "Variant i of k" over that list.
 * - [hint] (Test buttons again): the saved remote's test signal and confirm keys. The session then
 *   starts as if the user had answered "Not all" on that remote, with "Power doesn't work"
 *   ([answerPowerFails]) to leave the saved remote's power signal for the next one.
 *
 * Probes arrive asynchronously through [resolve] (null = the candidate cannot be tested). The session
 * waits ([PairingView.Loading]) whenever its next decision needs a probe that has not arrived yet.
 * Not thread safe: call from one thread.
 */
class PairingSession(val count: Int, private val hint: Hint? = null) {

    /** The saved remote's test signal and its confirm keys' (key, signal) pairs (null: none). */
    class Hint(val test: Any, val confirmPairs: Collection<Pair<String, Any>>?)

    private enum class Mode { POWER, CONFIRM, EXHAUSTED, DONE }

    private val probes = arrayOfNulls<Probe>(count)
    private val resolved = BooleanArray(count)
    private var resolvedCount = 0

    private val visited = BooleanArray(count)
    private val rejected = HashSet<Any>()
    private val doneGroups = HashSet<Any>()
    private val failedConfirm = ArrayList<Set<Pair<String, Any>>>()
    private val tried = LinkedHashSet<Any>()
    private var chain: Any? = null
    private var chainFromHint = false

    private var mode = Mode.POWER
    private var cur = -1
    private var asked = false
    private var confirmTried = false
    private var sendFailed = false
    private var waiting = true

    /** Increments on every change (cheap change detection for the UI). */
    var version: Int = 0
        private set

    init {
        reset()
    }

    /** All probes have arrived. */
    val fullyLoaded: Boolean get() = resolvedCount == count

    /** Distinct test signals the user has pressed so far ("You've tried {i} of {n}"). */
    val triedCount: Int get() = tried.size

    /** "No" answers since the start (or the last restart): after many, the step adds a hint (DESIGN 6.12). */
    var noAnswers: Int = 0
        private set

    /** Index of the current candidate, or -1. */
    val current: Int get() = cur

    fun probe(index: Int): Probe? = probes.getOrNull(index)

    fun resolve(index: Int, probe: Probe?) {
        if (index !in 0 until count || resolved[index]) return
        resolved[index] = true
        probes[index] = probe
        resolvedCount++
        if (waiting) advance()
        version++
    }

    val view: PairingView
        get() {
            if (waiting) return PairingView.Loading
            return when (mode) {
                Mode.EXHAUSTED -> PairingView.Exhausted
                Mode.DONE -> PairingView.Done(cur, probes[cur]!!)
                Mode.CONFIRM -> {
                    val (variant, variants) = variantOf(cur)
                    PairingView.Confirm(cur, probes[cur]!!, confirmTried, variant, variants, powerConfirmed = !chainFromHint)
                }
                Mode.POWER -> {
                    val (number, total) = counter(cur)
                    PairingView.Power(cur, probes[cur]!!, asked, number, total, fullyLoaded, sendFailed)
                }
            }
        }

    /** The test key was pressed on the current candidate (Ready → Asked); a new press clears [sendFailed]. */
    fun pressed() {
        if (waiting || mode != Mode.POWER) return
        tried += probes[cur]!!.signal
        if (!asked || sendFailed) {
            asked = true
            sendFailed = false
            version++
        }
    }

    /**
     * The emitter refused the current candidate's last send (carrier, encoding, HAL). In Ready/Asked the
     * candidate stays skippable ("No") but cannot be confirmed ("Yes" is ignored) until a later press;
     * in Confirm it disarms "All worked" until another confirm key is pressed.
     */
    fun sendFailed() {
        if (waiting) return
        when (mode) {
            Mode.POWER -> if (!sendFailed || !asked) {
                asked = true
                sendFailed = true
                version++
            }
            Mode.CONFIRM -> if (confirmTried) {
                confirmTried = false
                version++
            }
            else -> {}
        }
    }

    /** "No, try next". */
    fun answerNo() {
        if (waiting || mode != Mode.POWER) return
        val p = probes[cur]!!
        tried += p.signal
        rejected += p.signal
        noAnswers++
        visited[cur] = true
        advance()
        version++
    }

    /** "Yes": Confirm when the candidate has confirm keys, else done. */
    fun answerYes() {
        if (waiting || mode != Mode.POWER || sendFailed) return
        val p = probes[cur]!!
        tried += p.signal
        mode = if (p.hasConfirm) Mode.CONFIRM else Mode.DONE
        confirmTried = false
        chainFromHint = false
        version++
    }

    /**
     * "Power doesn't work" (Confirm reached without a Yes, i.e. a retest): the power signal itself is
     * rejected, its other variants are skipped, and the next power signal is offered in Ready.
     */
    fun answerPowerFails() {
        if (waiting || mode != Mode.CONFIRM) return
        val p = probes[cur]!!
        tried += p.signal
        rejected += p.signal
        doneGroups += p.signal
        noAnswers++
        visited[cur] = true
        chain = null
        chainFromHint = false
        advance()
        version++
    }

    /** A confirm key was pressed on the current candidate: "All worked" can now be answered. */
    fun confirmPressed() {
        if (waiting || mode != Mode.CONFIRM || confirmTried) return
        confirmTried = true
        version++
    }

    /** "All worked" (only after [confirmPressed] on this candidate). */
    fun answerAllWorked() {
        if (waiting || mode != Mode.CONFIRM || !confirmTried) return
        mode = Mode.DONE
        version++
    }

    /** "Not all": try the same power signal's other candidates, then the remaining signals. */
    fun answerNotAll() {
        if (waiting || mode != Mode.CONFIRM) return
        val p = probes[cur]!!
        visited[cur] = true
        failedConfirm += p.confirmPairs
        chain = p.signal
        advance()
        version++
    }

    /** Back from the Name step: the confirmed candidate is offered again, already asked. */
    fun reopen() {
        if (mode != Mode.DONE) return
        mode = Mode.POWER
        asked = true
        // A "No" now rejects this power signal: no sibling of it may follow in Confirm (review R3-A2).
        chain = null
        chainFromHint = false
        version++
    }

    /** "Start over": back to the first candidate, forgetting every answer. */
    fun restart() {
        reset()
        version++
    }

    private fun reset() {
        visited.fill(false)
        rejected.clear(); doneGroups.clear(); failedConfirm.clear(); tried.clear()
        noAnswers = 0
        chain = null
        chainFromHint = false
        asked = false
        cur = -1
        mode = Mode.POWER
        if (hint != null) {
            chain = hint.test
            chainFromHint = true
            hint.confirmPairs?.let { failedConfirm += it.toSet() }
        }
        advance()
    }

    /** Moves to the next candidate per the rules above, or waits for a probe. */
    private fun advance() {
        waiting = false
        asked = false
        confirmTried = false
        sendFailed = false
        val group = chain
        if (group != null) {
            for (j in 0 until count) {
                if (!resolved[j]) return wait(j)
                val p = probes[j] ?: continue
                if (visited[j] || p.signal != group) continue
                if (!p.hasConfirm || covered(p.confirmPairs, failedConfirm)) continue
                cur = j; mode = Mode.CONFIRM
                return
            }
            doneGroups += group
            chain = null
            chainFromHint = false
        }
        for (j in 0 until count) {
            if (!resolved[j]) return wait(j)
            val p = probes[j] ?: continue
            if (visited[j] || p.signal in rejected || p.signal in doneGroups) continue
            cur = j; mode = Mode.POWER
            return
        }
        cur = -1
        mode = Mode.EXHAUSTED
    }

    private fun covered(pairs: Set<Pair<String, Any>>, by: List<Set<Pair<String, Any>>>): Boolean =
        by.any { it.containsAll(pairs) }

    /**
     * "Variant i of k" for Confirm on [index]: the group's candidates with confirm keys, in order, each
     * one that brings something new (not covered by the saved remote, for a retest, or by an earlier one).
     * (0, 0) until every candidate has arrived.
     */
    private fun variantOf(index: Int): Pair<Int, Int> {
        if (!fullyLoaded) return 0 to 0
        val group = probes[index]?.signal ?: return 0 to 0
        val seen = ArrayList<Set<Pair<String, Any>>>()
        if (hint != null && hint.test == group) hint.confirmPairs?.let { seen += it.toSet() }
        var number = 0
        var total = 0
        for (j in 0 until count) {
            val p = probes[j] ?: continue
            if (p.signal != group || !p.hasConfirm) continue
            val pairs = p.confirmPairs
            if (covered(pairs, seen)) continue
            seen += pairs
            total++
            if (j == index) number = total
        }
        return if (number == 0) 0 to 0 else number to total
    }

    private fun wait(j: Int) {
        cur = j
        waiting = true
    }

    /**
     * "Remote i of n": [index]'s group number among distinct test signals, and the number of distinct
     * signals (unloaded candidates count as one each until they arrive). The retest hint's own signal
     * is not counted: its candidates are offered through Confirm.
     */
    private fun counter(index: Int): Pair<Int, Int> {
        val groupNumber = HashMap<Any, Int>()
        var number = 0
        var total = 0
        for (j in 0 until count) {
            if (!resolved[j]) {
                total++
                continue
            }
            val p = probes[j] ?: continue
            if (hint != null && p.signal == hint.test) continue
            val g = groupNumber.getOrPut(p.signal) { ++total }
            if (j == index) number = g
        }
        return number.coerceAtLeast(1) to total.coerceAtLeast(number).coerceAtLeast(1)
    }
}

/**
 * The candidate "Save without testing" saves on a phone without an IR blaster (review R3-A1a): the one
 * the Test step shows, which is the most likely (candidates are in popularity order and nothing was
 * answered). Null while loading or when there is nothing to offer.
 */
fun untestedCandidate(view: PairingView): Int? = (view as? PairingView.Power)?.index

/**
 * Ignores answer taps that arrive within [windowMs] of the Test step changing what it shows: the answer
 * rows of Ready/Asked and Confirm sit in the same place, so the second tap of a double tap would
 * otherwise answer a question the user has not seen (DESIGN.md 6.12). Pure; [clock] in milliseconds.
 */
class AnswerGate(private val clock: () -> Long, private val windowMs: Long = 450) {
    private var key: Any? = null
    private var since = Long.MIN_VALUE / 2

    /** Call with an identity of what is shown (kind + candidate) after every change. */
    fun observe(viewKey: Any?) {
        if (viewKey != key) {
            key = viewKey
            since = clock()
        }
    }

    /** True when an answer tap may be acted on now. */
    fun open(): Boolean = clock() - since >= windowMs

    companion object {
        /** What counts as "the screen changed": the kind of view and its candidate. */
        fun keyOf(view: PairingView): Any = when (view) {
            is PairingView.Power -> "power-${view.index}"
            is PairingView.Confirm -> "confirm-${view.index}"
            is PairingView.Done -> "done-${view.index}"
            PairingView.Exhausted -> "exhausted"
            PairingView.Loading -> "loading"
        }
    }
}
