package app.infra.remote.ui.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.IrCommand
import app.infra.core.Keys
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import kotlin.math.abs
import kotlin.math.roundToInt

/** The axis a transition pins (the one the user changed). */
enum class AcAxis { MODE, TEMP, FAN, SWING }

/**
 * One moment of an AC remote: [power], the effective [state] (always one that has a command; its
 * own `power` field is always true) and the user's [intent] (what they last chose on each axis,
 * which may not exist in the current mode; it is what a mode change tries to restore).
 */
data class AcSnapshot(val power: Boolean, val state: AcState, val intent: AcState)

/** How the swing options are presented (DESIGN.md 4.12). */
enum class SwingKind {
    /** No choice (0 or 1 option): the row is not shown. */
    NONE,

    /** Independent vertical / horizontal swing: two toggle chips ("Up-down", "Side to side"). */
    TOGGLE_VH,

    /** A single on/off swing: one toggle chip. */
    TOGGLE_ONE,

    /** Positional swing (Off, Auto, 1-5, top/middle/bottom…): text segments with the fan rules. */
    SEGMENTS,
}

/** A selectable option of a row: [enabled] = choosing it reaches a state with a different frame. */
data class AcOption(val token: String, val enabled: Boolean)

/**
 * Everything the AC screen draws for one [AcSnapshot]. Pure data; computed by [AcModel.view].
 *
 * @param selectedFan null when the fan does not matter in this mode (row drawn disabled).
 * @param tempMatters false in modes without a temperature choice (readout shows a dash, rocker off).
 * @param up the state the + half moves to (null = disabled), likewise [down].
 */
data class AcView(
    val snapshot: AcSnapshot,
    val modes: List<Pair<AcMode, Boolean>>,
    val fans: List<AcOption>,
    val selectedFan: String?,
    val swingKind: SwingKind,
    val swings: List<AcOption>,
    val selectedSwing: String?,
    val swingV: Boolean,
    val swingH: Boolean,
    val swingVEnabled: Boolean,
    val swingHEnabled: Boolean,
    val tempMatters: Boolean,
    val up: AcState?,
    val down: AcState?,
) {
    val power: Boolean get() = snapshot.power
    val state: AcState get() = snapshot.state
}

/**
 * The pure state model of a stateful AC (no Compose, no Android). It only uses the [AcRemote]
 * contract (`commandFor` / `nearestValid` / option lists), so it copes with irregular devices:
 *
 * - **Cube per mode.** For a mode it evaluates `commandFor` once over the full cube
 *   fans × swings × native temperatures and keeps, per cell, the id of the distinct frame (or −1).
 *   Everything after that is array lookups.
 * - **Don't-care axes.** An axis "matters" in a mode only if changing it changes the frame. A mode
 *   whose frames ignore the temperature (often auto and dry) shows a dash and disables the rocker;
 *   Fan mode always does (no target temperature). A fan row that changes nothing is drawn disabled.
 * - **Pinned search.** When the user changes one axis, that axis is held and the closest existing
 *   cell is searched lexicographically: keep swing first, then temperature, then fan (the same
 *   priority as the library's `nearestValid`). A fan or swing option is offered only if it exists in
 *   this mode at the current temperature (choosing it never moves the temperature); otherwise it is
 *   disabled (0.23% of options on the real pack, see AcRealPackTest).
 * - **Missing cells.** Temperature steps go to the next temperature that exists and changes the
 *   frame (a gap is skipped, never bounced back from), and limits are per mode.
 * - **Separate swing.** A remote whose swing is a frame of its own ([AcRemote.swingCommand], LG) has
 *   the same state frame for every swing. Its cells are told apart by the swing as well ([separateSwing]),
 *   so the swing row is live in every mode; [swingCommand] is what a swing change sends.
 */
class AcModel(val remote: AcRemote) {

    /** Native temperature grid (min..max by step), ascending. */
    val temps: List<Float>

    private val fanList: List<String> = remote.fans.ifEmpty { listOf("") }
    private val swingList: List<String> = remote.swings.ifEmpty { listOf("") }
    private val nf = fanList.size
    private val ns = swingList.size
    private val nt: Int

    init {
        val step = remote.temperatureStep.takeIf { it > 0f && it.isFinite() } ?: 1f
        val lo = minOf(remote.minTemperature, remote.maxTemperature)
        val hi = maxOf(remote.minTemperature, remote.maxTemperature)
        val n = ((hi - lo) / step).roundToInt().coerceIn(0, 400)
        temps = List(n + 1) { round2(lo + it * step) }
        nt = temps.size
    }

    val swingKind: SwingKind = classifySwing(remote.swings)

    /**
     * True when the swing is sent as a frame of its own instead of travelling in the state frame: every swing option
     * has an [AcRemote.swingCommand]. The state frames of such a remote do not depend on the swing.
     */
    val separateSwing: Boolean = remote.swings.size >= 2 && remote.swings.all { token ->
        try { remote.swingCommand(token) != null } catch (_: RuntimeException) { false }
    }

    /** The swing a unit is in when nothing was chosen: "off", else the first option ("" without options). */
    val restingSwing: String = swingList[defaultSwingIndex()]

    /**
     * The remote's stateless swing keys ([AcRemote.keys] with the canonical swing id): keys that only toggle or step
     * the louvre on the unit. Drawn in the swing group as plain keys; each press is sent as it is.
     */
    val swingKeys: List<RemoteButton> = try { remote.keys.filter { it.key == Keys.SWING } } catch (_: RuntimeException) { emptyList() }

    /**
     * Hashes of the off frame(s): the off state frame and, unless it is a toggle (same frame for on and
     * off), the power-off command. Most tables have one constant off frame, so this is two calls at
     * load and one compare per evaluated cell.
     */
    private val offHashes: Set<Long> = run {
        val d = remote.defaultState
        fun h(f: () -> IrCommand?): Long? = try { f()?.let(::hashOf) } catch (_: RuntimeException) { null }
        val off = h { remote.commandFor(d.copy(power = false)) }
        val pOff = h { remote.powerCommand(false, d.copy(power = false)) }
        val pOn = h { remote.powerCommand(true, d.copy(power = true)) }
        setOfNotNull(off, pOff?.takeIf { it != pOn })
    }

    /**
     * One mode's cube, filled lazily: each cell holds a 64-bit hash of its frame ([NONE] = no frame,
     * [UNKNOWN] = not evaluated yet). Only the cells a search or check touches are evaluated, and no
     * frame is retained (a 300-entry pattern per cell would add up on large tables).
     */
    private inner class ModeTable(val mode: AcMode) {
        private val cells = LongArray(nf * ns * nt) // 0 = UNKNOWN

        fun id(fi: Int, si: Int, ti: Int): Long {
            val i = idx(fi, si, ti)
            val v = cells[i]
            if (v != UNKNOWN) return v
            val c = try {
                remote.commandFor(AcState(true, mode, temps[ti], fanList[fi], swingList[si]))
            } catch (_: RuntimeException) {
                null
            }
            // Guard against table bugs: an "on" cell whose frame is the off frame is no state at all.
            val h = if (c == null) NONE else hashOf(c).let { if (it in offHashes) NONE else if (separateSwing) withSwing(it, si) else it }
            cells[i] = h
            return h
        }

        fun valid(fi: Int, si: Int, ti: Int) = id(fi, si, ti) != NONE

        /** Does the temperature change the frame along the row (fi, si)? */
        fun tempVaries(fi: Int, si: Int): Boolean = varies(nt) { id(fi, si, it) }

        fun fanVaries(si: Int, ti: Int): Boolean = varies(nf) { id(it, si, ti) }

        fun swingVaries(fi: Int, ti: Int): Boolean = varies(ns) { id(fi, it, ti) }

        private inline fun varies(n: Int, cell: (Int) -> Long): Boolean {
            var first = NONE
            for (k in 0 until n) {
                val id = cell(k)
                if (id == NONE) continue
                if (first == NONE) first = id else if (id != first) return true
            }
            return false
        }
    }

    private val tables = HashMap<AcMode, ModeTable>()

    private fun idx(fi: Int, si: Int, ti: Int) = (fi * ns + si) * nt + ti

    private fun table(mode: AcMode): ModeTable = tables.getOrPut(mode) { ModeTable(mode) }

    /** Axis checks local to a state (O(axis length) cells): what the controls at this state can change. */
    private fun tempMatters(st: AcState): Boolean {
        // A fan-only mode has no target temperature (DESIGN 4.5, QA m14): always a dash and no rocker, even when the
        // table's frames carry the temperature; the stored temperature is still sent.
        if (st.mode == AcMode.FAN) return false
        val (fi, si) = fanIndex(st.fan) to swingIndex(st.swing)
        if (fi < 0 || si < 0) return false
        val t = table(st.mode)
        return t.tempVaries(fi, si) || (fi != defaultFanIndex() && t.tempVaries(defaultFanIndex(), si))
    }

    private fun fanMatters(st: AcState): Boolean {
        val (si, ti) = swingIndex(st.swing) to tempIndex(st.temperature)
        return si >= 0 && ti >= 0 && nf > 1 && table(st.mode).fanVaries(si, ti)
    }

    private fun swingMatters(st: AcState): Boolean {
        val (fi, ti) = fanIndex(st.fan) to tempIndex(st.temperature)
        return fi >= 0 && ti >= 0 && ns > 1 && table(st.mode).swingVaries(fi, ti)
    }

    // ------------------------------------------------------------------ indices and search

    private fun fanIndex(token: String): Int = fanList.indexOf(token)
    private fun swingIndex(token: String): Int = swingList.indexOf(token)
    private fun tempIndex(t: Float): Int = temps.indexOfFirst { abs(it - t) < 0.01f }

    private fun nearestTempIndex(t: Float): Int {
        var best = 0
        for (i in temps.indices) if (abs(temps[i] - t) < abs(temps[best] - t)) best = i
        return best
    }

    private fun defaultFanIndex() = fanList.indexOf("auto").takeIf { it >= 0 } ?: 0
    private fun defaultSwingIndex() = swingList.indexOf("off").takeIf { it >= 0 } ?: 0

    /** Indices 0 until n ordered by distance from [center] (ties: lower first). */
    private fun order(n: Int, center: Int): IntArray {
        val c = center.coerceIn(0, n - 1)
        val out = IntArray(n)
        var k = 0
        out[k++] = c
        var d = 1
        while (k < n) {
            if (c - d >= 0) out[k++] = c - d
            if (k < n && c + d < n) out[k++] = c + d
            d++
        }
        return out
    }

    private fun stateAt(mode: AcMode, fi: Int, si: Int, ti: Int) = AcState(true, mode, temps[ti], fanList[fi], swingList[si])

    /**
     * The closest existing state in [mode] to [intent], holding [pin] (if any) at the intent's value.
     * Lexicographic: same swing first, then nearest temperature, then nearest fan. Null if the
     * pinned value has no cell in this mode.
     */
    fun search(mode: AcMode, intent: AcState, pin: AcAxis?, keepTemp: Boolean = false, avoid: Long? = null): AcState? {
        if (mode !in remote.modes) return null
        val t = table(mode)
        val wantF = fanIndex(intent.fan).let { if (it >= 0) it else defaultFanIndex() }
        val wantS = swingIndex(intent.swing).let { if (it >= 0) it else defaultSwingIndex() }
        val fans = if (pin == AcAxis.FAN) intArrayOf(fanIndex(intent.fan).also { if (it < 0) return null }) else order(nf, wantF)
        val swings = if (pin == AcAxis.SWING) intArrayOf(swingIndex(intent.swing).also { if (it < 0) return null }) else order(ns, wantS)
        val tempsOrder = if (pin == AcAxis.TEMP || keepTemp) intArrayOf(tempIndex(intent.temperature).also { if (it < 0) return null })
        else order(nt, nearestTempIndex(intent.temperature))
        for (si in swings) for (ti in tempsOrder) for (fi in fans) {
            if (t.valid(fi, si, ti) && (avoid == null || t.id(fi, si, ti) != avoid)) return stateAt(mode, fi, si, ti)
        }
        return null
    }

    /** Frame hash of a state in its mode's cube, or [NONE]. */
    private fun idOf(s: AcState): Long {
        val fi = fanIndex(s.fan)
        val si = swingIndex(s.swing)
        val ti = tempIndex(s.temperature)
        if (fi < 0 || si < 0 || ti < 0 || s.mode !in remote.modes) return NONE
        return table(s.mode).id(fi, si, ti)
    }

    /** True if [s] (power on) has a command. */
    fun isValid(s: AcState): Boolean = idOf(s) != NONE

    /** The frame to send for a snapshot: the off frame, or the full state with power on. */
    /**
     * The frame for a power-key press that left the unit in [snapshot] (on or off): the remote's
     * [AcRemote.powerCommand] (some remotes send a separate, often toggling, power frame), falling back
     * to the state frame. Every other change sends [command].
     */
    fun powerCommand(snapshot: AcSnapshot): IrCommand? =
        try {
            remote.powerCommand(snapshot.power, snapshot.state.copy(power = snapshot.power))
        } catch (_: RuntimeException) {
            null
        } ?: command(snapshot)

    /** True if [token] on [axis] (fan or swing) has a state in this mode at the current temperature. */
    fun existsAtTemperature(s: AcSnapshot, axis: AcAxis, token: String): Boolean {
        val intent = when (axis) {
            AcAxis.FAN -> s.intent.copy(fan = token, temperature = s.state.temperature)
            AcAxis.SWING -> s.intent.copy(swing = token, temperature = s.state.temperature)
            else -> return false
        }
        return search(s.state.mode, intent, axis, keepTemp = true) != null
    }

    fun command(snapshot: AcSnapshot): IrCommand? =
        remote.commandFor(if (snapshot.power) snapshot.state.copy(power = true) else snapshot.state.copy(power = false))

    /** The separate frame that sets the snapshot's swing; null when the swing travels in the state frame ([command]). */
    fun swingCommand(snapshot: AcSnapshot): IrCommand? =
        if (!separateSwing) null else try { remote.swingCommand(snapshot.state.swing) } catch (_: RuntimeException) { null }

    // ------------------------------------------------------------------ creation and restore

    /** DESIGN.md 5.9 defaults for a new remote: off, Cool (or first), 24 °C, fan Auto (or first), swing off. */
    fun initial(): AcSnapshot {
        val mode = if (AcMode.COOL in remote.modes) AcMode.COOL else remote.modes.first()
        val intent = AcState(
            power = false, mode = mode, temperature = if (remote.fahrenheit) 75f else 24f,
            fan = fanList[defaultFanIndex()], swing = swingList[defaultSwingIndex()],
        )
        return settle(false, intent)
    }

    /**
     * Rebuilds a snapshot from a saved intent ([saved], its `power` = the power) or the defaults. [shown] is the
     * effective state the screen last showed (codec v2): when it still has a command it is restored exactly, so a
     * reopened remote shows (and later sends) what it showed before (R3-AC1); otherwise (old saved data, or a code
     * set that changed) the intent is snapped to an existing state.
     */
    fun restore(saved: AcState?, shown: AcState? = null): AcSnapshot {
        if (saved == null) return initial()
        if (shown != null && shown.mode in remote.modes && isValid(shown)) {
            return AcSnapshot(saved.power, shown.copy(power = true), saved.copy(mode = shown.mode))
        }
        return settle(saved.power, saved)
    }

    /** [restore] from what [AcCodec.decodeSaved] read (null = nothing saved). */
    fun restore(saved: AcSaved?): AcSnapshot = restore(saved?.intent, saved?.shown)

    /** An existing state for [intent]: its mode if possible, else the first mode that has one. */
    private fun settle(power: Boolean, intent: AcState): AcSnapshot {
        val modes = listOf(intent.mode) + remote.modes.filter { it != intent.mode }
        for (m in modes) {
            val s = search(m, intent.copy(mode = m), AcAxis.MODE) ?: continue
            return AcSnapshot(power, s, intent.copy(power = power, mode = m))
        }
        // No cell anywhere in the grid (should not happen): trust the library's default.
        val d = remote.defaultState.copy(power = true)
        return AcSnapshot(power, d, d.copy(power = power))
    }

    // ------------------------------------------------------------------ transitions

    fun togglePower(s: AcSnapshot): AcSnapshot = s.copy(power = !s.power, intent = s.intent.copy(power = !s.power))

    fun setMode(s: AcSnapshot, mode: AcMode): AcSnapshot {
        if (mode == s.state.mode) return s
        val intent = s.intent.copy(mode = mode)
        val next = search(mode, intent, AcAxis.MODE) ?: return s
        return s.copy(state = next, intent = intent)
    }

    fun setFan(s: AcSnapshot, fan: String): AcSnapshot {
        val intent = s.intent.copy(fan = fan)
        if (fan == s.state.fan) return s.copy(intent = intent)
        return s.copy(state = optionTarget(s, intent, AcAxis.FAN) ?: return s, intent = intent)
    }

    fun setSwing(s: AcSnapshot, swing: String): AcSnapshot {
        val intent = s.intent.copy(swing = swing)
        if (swing == s.state.swing) return s.copy(intent = intent)
        return s.copy(state = optionTarget(s, intent, AcAxis.SWING) ?: return s, intent = intent)
    }

    /**
     * Where choosing a fan/swing option ([intent] already holds it) leads. Normally the temperature is kept (the option
     * is only offered where it exists at this temperature). In Fan mode the temperature is hidden, so every option the
     * mode has at any temperature is offered and the state nearest the stored (intent) temperature whose frame differs
     * from the current one is taken (R3-AC2; e.g. hisense/632cdwma's fan 5 equals Auto except at 16).
     */
    private fun optionTarget(s: AcSnapshot, intent: AcState, axis: AcAxis): AcState? {
        val mode = s.state.mode
        if (mode == AcMode.FAN) return search(mode, intent, axis, avoid = idOf(s.state)) ?: search(mode, intent, axis)
        return search(mode, intent.copy(temperature = s.state.temperature), axis, keepTemp = true) ?: search(mode, intent, axis)
    }

    /** Swing token for independent vertical/horizontal flags, or null if the device lacks it. */
    fun swingFor(vertical: Boolean, horizontal: Boolean): String? {
        val t = when {
            vertical && horizontal -> "both"
            vertical -> "vertical"
            horizontal -> "horizontal"
            else -> "off"
        }
        return t.takeIf { it in remote.swings }
    }

    /** Toggles one of the two independent swing chips (falls back to the toggled axis alone if "both" is missing). */
    fun toggleSwingAxis(s: AcSnapshot, vertical: Boolean): AcSnapshot {
        val target = swingToggleTarget(s.state.swing, vertical) ?: return s
        return setSwing(s, target)
    }

    private fun swingToggleTarget(current: String, vertical: Boolean): String? {
        val v = current == "vertical" || current == "both"
        val h = current == "horizontal" || current == "both"
        val nv = if (vertical) !v else v
        val nh = if (vertical) h else !h
        return swingFor(nv, nh) ?: if (vertical && nv) swingFor(true, false) else if (!vertical && nh) swingFor(false, true) else null
    }

    /** Single on/off swing: the token that means "on". */
    val swingOnToken: String? = if (swingKind == SwingKind.TOGGLE_ONE) remote.swings.first { it != "off" } else null

    /** Temperature step; returns the same snapshot at a limit. */
    fun step(s: AcSnapshot, up: Boolean): AcSnapshot {
        val target = stepTarget(s, up) ?: return s
        return s.copy(state = target, intent = s.intent.copy(temperature = target.temperature))
    }

    /**
     * The state one step up/down: the next temperature (in this mode) that exists and changes the frame.
     * A step never changes the fan or swing to something the user did not choose: it goes to the nearest
     * temperature in that direction that exists with the user's chosen fan/swing (the intent) or, failing
     * that, with the current ones, skipping table holes. Only when no such temperature exists in that
     * direction does it fall back to any fan/swing (temperature pinned, nearest fan/swing).
     */
    fun stepTarget(s: AcSnapshot, up: Boolean): AcState? {
        val st = s.state
        if (!tempMatters(st)) return null
        val cur = idOf(st)
        val ti = tempIndex(st.temperature).let { if (it >= 0) it else nearestTempIndex(st.temperature) }
        val range = if (up) (ti + 1 until nt) else (ti - 1 downTo 0)
        val t = table(st.mode)
        val fiC = fanIndex(st.fan)
        val siC = swingIndex(st.swing)
        if (fiC >= 0 && siC >= 0) {
            val fiI = fanIndex(s.intent.fan).takeIf { it >= 0 } ?: fiC
            val siI = swingIndex(s.intent.swing).takeIf { it >= 0 } ?: siC
            for (k in range) {
                val a = t.id(fiI, siI, k)
                if (a != NONE && a != cur) return stateAt(st.mode, fiI, siI, k)
                if (fiI != fiC || siI != siC) {
                    val b = t.id(fiC, siC, k)
                    if (b != NONE && b != cur) return stateAt(st.mode, fiC, siC, k)
                }
            }
        }
        for (k in range) {
            val cand = search(st.mode, s.intent.copy(temperature = temps[k]), AcAxis.TEMP) ?: continue
            if (idOf(cand) != cur) return cand
        }
        return null
    }

    // ------------------------------------------------------------------ view

    fun view(s: AcSnapshot): AcView {
        val st = s.state
        val cur = idOf(st)
        val fanMatters = fanMatters(st)
        val swingMatters = swingMatters(st)
        val tempMatters = tempMatters(st)

        val modes = remote.modes.map { m ->
            m to (m == st.mode || modeAvailable(m, s.intent))
        }

        // Fan mode hides the temperature, so an axis is live if any option changes the frame at any temperature.
        val anyTemp = st.mode == AcMode.FAN
        val fanReach = if (remote.fans.size >= 2 && (fanMatters || anyTemp)) {
            remote.fans.map { f -> f != st.fan && reaches(s, AcAxis.FAN, f, cur) }
        } else null
        val fanLive = fanReach != null && (fanMatters || fanReach.any { it })
        val fanOpts = if (remote.fans.size < 2) emptyList() else remote.fans.mapIndexed { i, f ->
            AcOption(f, fanLive && (f == st.fan || fanReach!![i]))
        }
        val selectedFan = if (fanLive) st.fan else null

        val swingTokens: List<String> = when (swingKind) {
            SwingKind.SEGMENTS -> remote.swings
            SwingKind.TOGGLE_VH -> listOfNotNull(swingToggleTarget(st.swing, true), swingToggleTarget(st.swing, false))
            SwingKind.TOGGLE_ONE -> remote.swings
            SwingKind.NONE -> emptyList()
        }
        val swingLive = swingMatters || (anyTemp && swingTokens.any { it != st.swing && reaches(s, AcAxis.SWING, it, cur) })
        val swingOpts = if (swingKind == SwingKind.SEGMENTS) remote.swings.map { w ->
            AcOption(w, swingLive && (w == st.swing || reaches(s, AcAxis.SWING, w, cur)))
        } else emptyList()
        val selectedSwing = if (swingLive && swingKind != SwingKind.NONE) st.swing else null
        val v = st.swing == "vertical" || st.swing == "both"
        val h = st.swing == "horizontal" || st.swing == "both"
        val vEnabled = swingLive && swingKind == SwingKind.TOGGLE_VH &&
            (swingToggleTarget(st.swing, true)?.let { reaches(s, AcAxis.SWING, it, cur) } ?: false)
        val hEnabled = swingLive && swingKind == SwingKind.TOGGLE_VH &&
            (swingToggleTarget(st.swing, false)?.let { reaches(s, AcAxis.SWING, it, cur) } ?: false)

        return AcView(
            snapshot = s,
            modes = modes,
            fans = fanOpts,
            selectedFan = selectedFan,
            swingKind = swingKind,
            swings = swingOpts,
            selectedSwing = selectedSwing,
            swingV = swingLive && v,
            swingH = swingLive && h,
            swingVEnabled = vEnabled,
            swingHEnabled = hEnabled,
            tempMatters = tempMatters,
            up = stepTarget(s, true),
            down = stepTarget(s, false),
        )
    }

    /** Single-chip swing: enabled if switching between off and the on token changes the frame. */
    fun swingOneEnabled(view: AcView): Boolean {
        val on = swingOnToken ?: return false
        val s = view.snapshot
        if (view.selectedSwing == null) return false
        val target = if (s.state.swing == on) "off" else on
        return reaches(s, AcAxis.SWING, target, idOf(s.state))
    }

    private fun reaches(s: AcSnapshot, axis: AcAxis, token: String, cur: Long): Boolean {
        val intent = when (axis) {
            AcAxis.FAN -> s.intent.copy(fan = token)
            AcAxis.SWING -> s.intent.copy(swing = token)
            else -> return false
        }
        // Offered only if it exists at the current temperature (never silently moves the temperature); in Fan mode
        // (temperature hidden) at any temperature of the mode, the same target as setFan / setSwing.
        val r = if (s.state.mode == AcMode.FAN) {
            search(s.state.mode, intent, axis, avoid = cur)
        } else {
            search(s.state.mode, intent.copy(temperature = s.state.temperature), axis, keepTemp = true)
        } ?: return false
        return idOf(r) != cur
    }

    /** Cheap check through the library (no cube): does [mode] have any state near the intent? */
    private fun modeAvailable(mode: AcMode, intent: AcState): Boolean {
        val r = try {
            remote.nearestValid(intent.copy(power = true, mode = mode))
        } catch (_: RuntimeException) {
            null
        }
        if (r != null && r.mode == mode && isValid(r)) return true
        return search(mode, intent.copy(mode = mode), AcAxis.MODE) != null
    }

    companion object {
        private const val UNKNOWN = 0L
        private const val NONE = 1L

        /** 64-bit content hash of a frame (never [UNKNOWN] or [NONE]). */
        fun hashOf(c: IrCommand): Long {
            var h = -0x340d631b7bdddcdbL // FNV-1a offset basis
            fun mix(v: Int) {
                h = (h xor (v.toLong() and 0xffffffffL)) * 0x100000001b3L
            }
            when (c) {
                is RawCommand -> {
                    mix(c.carrierHz)
                    c.first.forEach(::mix)
                    mix(-1)
                    c.repeat?.forEach(::mix)
                }
                else -> {
                    mix(c.hashCode())
                    mix(c.toString().hashCode())
                }
            }
            return if (h == UNKNOWN || h == NONE) h + 2 else h
        }

        /** A state frame's hash told apart by the swing option, for remotes that send the swing separately. */
        private fun withSwing(h: Long, swingIndex: Int): Long {
            val m = (h xor (swingIndex + 1L) * -0x61c8864680b583ebL) * 0x100000001b3L
            return if (m == UNKNOWN || m == NONE) m + 2 else m
        }

        /** Silence between a state frame and the separate swing frame sent with it ([join]). */
        const val SEPARATE_GAP_US = 150_000

        /**
         * [first] then [second] as one command ([SEPARATE_GAP_US] apart), for a change that needs a state frame and a
         * separate swing frame. Falls back to [first] alone when they cannot be one pattern.
         */
        fun join(first: IrCommand, second: IrCommand): IrCommand =
            (first as? RawCommand)?.let { a -> (second as? RawCommand)?.let { b -> a.followedBy(b, SEPARATE_GAP_US) } } ?: first

        private fun round2(v: Float): Float = (v * 100f).roundToInt() / 100f

        private val vhTokens = setOf("off", "vertical", "horizontal", "both")

        fun classifySwing(swings: List<String>): SwingKind = when {
            swings.size < 2 -> SwingKind.NONE
            swings.all { it in vhTokens } && "vertical" in swings && "horizontal" in swings -> SwingKind.TOGGLE_VH
            swings.size == 2 && "off" in swings -> SwingKind.TOGGLE_ONE
            else -> SwingKind.SEGMENTS
        }
    }
}
