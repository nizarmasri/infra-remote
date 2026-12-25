package app.infra.lib.ac

import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.IrCommand
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A stateful AC backed by a table of recorded (or generated) frames: one frame per available
 * (mode, fan, swing, temperature) combination plus the off frame.
 *
 * Tables may be irregular. Per mode, each axis is either selectable or "don't care":
 *  - a mode without temperature choice (typically fan mode) ignores [AcState.temperature];
 *    [nearestValid] keeps the requested temperature (clamped to the range) so the display does
 *    not jump when switching modes, and [commandFor] accepts any temperature for that mode;
 *  - likewise for fan and swing in a mode that has no such choice (for example dry mode with a
 *    fixed fan): any requested value is accepted, and [nearestValid] keeps it if it is one of
 *    [fans] / [swings] (otherwise it picks the default token).
 * Missing cells (a combination that was never captured) make [commandFor] return null;
 * [nearestValid] then snaps to the closest existing cell: same mode if possible, same swing if
 * possible, nearest temperature, then nearest fan by position.
 *
 * Two kinds of frames live outside the grid, for protocols that do not put everything in the state
 * frame (LG's 28-bit one):
 *  - a separate swing ([swingFrames]): [swings] lists the options, no mode has a swing axis (so every
 *    swing is accepted and kept by [commandFor] and [nearestValid], and changes no state frame), and
 *    [swingCommand] gives the frame that sets one;
 *  - stateless [keys], sent as they are.
 */
internal class TableAcRemote(
    private val carrierHz: Int,
    private val alphabet: IntArray,
    private val frames: Array<ByteArray>,
    override val fahrenheit: Boolean,
    private val step2: Int,
    private val temps2: IntArray,
    override val modes: List<AcMode>,
    override val fans: List<String>,
    override val swings: List<String>,
    private val offFrame: Int,
    private val axes: IntArray,
    private val grids: Array<IntArray>,
    /** Frame of a separate power-on / power-key button, or -1 (see [powerCommand]). */
    private val powerOnFrame: Int = -1,
    /** Per entry of [swings], the frame that sets it; null when the swing is part of the state. */
    private val swingFrames: IntArray? = null,
    override val keys: List<RemoteButton> = emptyList(),
) : AcRemote {

    init {
        require(swingFrames == null || swingFrames.size == swings.size) { "one swing frame per swing option" }
    }

    override val temperatureStep: Float get() = step2 / 2f

    override val minTemperature: Float =
        if (temps2.isNotEmpty()) temps2.first() / 2f else if (fahrenheit) 75f else 24f
    override val maxTemperature: Float =
        if (temps2.isNotEmpty()) temps2.last() / 2f else minTemperature

    /** Number of selectable states (cells with a frame). */
    val stateCount: Int = grids.sumOf { g -> g.count { it != 0 } }

    private fun hasFan(m: Int) = axes[m] and 1 != 0
    private fun hasSwing(m: Int) = axes[m] and 2 != 0
    private fun hasTemp(m: Int) = axes[m] and 4 != 0
    private fun nF(m: Int) = if (hasFan(m)) fans.size else 1
    private fun nS(m: Int) = if (hasSwing(m)) swings.size else 1
    private fun nT(m: Int) = if (hasTemp(m)) temps2.size else 1

    private val defaultFan: String = when {
        "auto" in fans -> "auto"
        else -> fans.firstOrNull() ?: ""
    }
    private val defaultSwing: String = when {
        "off" in swings -> "off"
        else -> swings.firstOrNull() ?: ""
    }

    override val defaultState: AcState = run {
        val mode = if (AcMode.COOL in modes) AcMode.COOL else modes.first()
        nearestValid(AcState(true, mode, if (fahrenheit) 75f else 24f, defaultFan, defaultSwing))
    }

    fun frameCommand(index: Int): RawCommand =
        RawCommand(carrierHz, Payload.expand(alphabet, frames[index]), null)

    /** Index of a temperature in [temps2], or -1. Temperatures are keyed in half degrees. */
    private fun tempIndex(t: Float): Int {
        if (t.isNaN()) return -1
        val t2 = (t * 2f).roundToInt()
        if (abs(t * 2f - t2) > 0.01f) return -1
        val i = temps2.binarySearch(t2)
        return if (i >= 0) i else -1
    }

    /** True when the swing is sent as a frame of its own ([swingCommand]). */
    val separateSwing: Boolean get() = swingFrames != null

    override fun swingCommand(swing: String): RawCommand? {
        val frames = swingFrames ?: return null
        val i = swings.indexOf(swing)
        return if (i < 0) null else frameCommand(frames[i])
    }

    /** The remote's separate power-on frame, if it has one (diagnostics and tests). */
    fun powerOnCommand(): RawCommand? = if (powerOnFrame >= 0) frameCommand(powerOnFrame) else null

    /**
     * Most tables transmit the complete state including power, so switching on is just the state
     * frame. Remotes with a separate power-on / power-key frame (SmartIR files with an "on"
     * command, IRext remotes whose power key toggles) get that frame first, then, after
     * [POWER_ON_DELAY_US] (the delay SmartIR waits before sending the state), the state frame, as
     * one pattern: the unit switches on and adopts the displayed state. Switching off is the off
     * frame.
     */
    override fun powerCommand(on: Boolean, state: AcState): IrCommand? {
        val stateCmd = commandFor(state.copy(power = on)) as RawCommand? ?: return null
        if (!on || powerOnFrame < 0) return stateCmd
        val onFrame = frameCommand(powerOnFrame).first
        val st = stateCmd.first
        if (onFrame.contentEquals(st)) return stateCmd
        val total = onFrame.sumOf { it.toLong() } - onFrame.last() + POWER_ON_DELAY_US + st.sumOf { it.toLong() }
        if (total > MAX_PATTERN_US) return RawCommand(carrierHz, onFrame, null)
        val out = IntArray(onFrame.size + st.size)
        onFrame.copyInto(out)
        out[onFrame.size - 1] = POWER_ON_DELAY_US
        st.copyInto(out, onFrame.size)
        return RawCommand(carrierHz, out, null)
    }

    override fun commandFor(state: AcState): IrCommand? {
        if (!state.power) return frameCommand(offFrame)
        val m = modes.indexOf(state.mode)
        if (m < 0) return null
        val fi = if (hasFan(m)) fans.indexOf(state.fan).also { if (it < 0) return null } else 0
        val si = if (hasSwing(m)) swings.indexOf(state.swing).also { if (it < 0) return null } else 0
        val ti = if (hasTemp(m)) tempIndex(state.temperature).also { if (it < 0) return null } else 0
        val cell = grids[m][(fi * nS(m) + si) * nT(m) + ti]
        return if (cell == 0) null else frameCommand(cell - 1)
    }

    private fun snapTemperature(t: Float): Float {
        if (temps2.isEmpty()) return minTemperature
        val c = if (t.isNaN()) minTemperature else t.coerceIn(minTemperature, maxTemperature)
        // nearest existing temperature of the table (the grid's temperature axis)
        var best = temps2[0]
        for (v in temps2) if (abs(v - c * 2f) < abs(best - c * 2f)) best = v
        return best / 2f
    }

    override fun nearestValid(state: AcState): AcState {
        var m = modes.indexOf(state.mode)
        if (m < 0 || grids[m].all { it == 0 }) m = modes.indexOf(if (AcMode.COOL in modes) AcMode.COOL else modes.first())
        val grid = grids[m]
        val wantF = fans.indexOf(state.fan).let { if (it >= 0) it else fans.indexOf(defaultFan).coerceAtLeast(0) }
        val wantS = swings.indexOf(state.swing).let { if (it >= 0) it else swings.indexOf(defaultSwing).coerceAtLeast(0) }
        val wantT2 = (if (state.temperature.isNaN()) minTemperature * 2f else state.temperature * 2f)
            .coerceIn(minTemperature * 2f - 200f, maxTemperature * 2f + 200f)
        val ns = nS(m)
        val nt = nT(m)
        var bestCost = Long.MAX_VALUE
        var best = -1
        for (idx in grid.indices) {
            if (grid[idx] == 0) continue
            val ti = idx % nt
            val si = (idx / nt) % ns
            val fi = idx / (nt * ns)
            var cost = 0L
            if (hasSwing(m) && si != wantS) cost += 1_000_000_000L
            if (hasTemp(m)) cost += (abs(temps2[ti] - wantT2) * 10_000f).toLong()
            if (hasFan(m)) cost += abs(fi - wantF).toLong() * 10L
            if (cost < bestCost) {
                bestCost = cost
                best = idx
            }
        }
        if (best < 0) throw IllegalStateException("mode ${modes[m]} has no states (m=$m grid=${grid.size}/${grid.count { it != 0 }} axes=${axes.toList()} temps=${temps2.toList()} want=$state)")
        val ti = best % nt
        val si = (best / nt) % ns
        val fi = best / (nt * ns)
        val fan = when {
            hasFan(m) -> fans[fi]
            state.fan in fans -> state.fan
            else -> defaultFan
        }
        val swing = when {
            hasSwing(m) -> swings[si]
            state.swing in swings -> state.swing
            else -> defaultSwing
        }
        val temp = if (hasTemp(m)) temps2[ti] / 2f else snapTemperature(state.temperature)
        return AcState(state.power, modes[m], temp, fan, swing)
    }

    /** Every state that has a frame (power on), for tests and diagnostics. */
    fun allStates(): List<AcState> {
        val out = ArrayList<AcState>(stateCount)
        for (m in modes.indices) {
            val ns = nS(m)
            val nt = nT(m)
            for (idx in grids[m].indices) {
                if (grids[m][idx] == 0) continue
                val ti = idx % nt
                val si = (idx / nt) % ns
                val fi = idx / (nt * ns)
                out += AcState(
                    true, modes[m],
                    if (hasTemp(m)) temps2[ti] / 2f else defaultState.temperature,
                    if (hasFan(m)) fans[fi] else (if (fans.isEmpty()) "" else defaultFan),
                    if (hasSwing(m)) swings[si] else (if (swings.isEmpty()) "" else defaultSwing),
                )
            }
        }
        return out
    }

    /** Per-mode axis description, for tests: (fan selectable, swing selectable, temperature selectable). */
    fun axesOf(mode: AcMode): Triple<Boolean, Boolean, Boolean>? {
        val m = modes.indexOf(mode)
        if (m < 0) return null
        return Triple(hasFan(m), hasSwing(m), hasTemp(m))
    }

    companion object {
        /** Gap between a separate power-on frame and the state frame in [powerCommand]. */
        const val POWER_ON_DELAY_US = 500_000
        private const val MAX_PATTERN_US = 1_900_000L
    }

    override fun toString(): String =
        "TableAcRemote(${modes.joinToString { it.id }}; fans=$fans; swings=$swings${if (separateSwing) " (separate)" else ""}; " +
            "${minTemperature}-${maxTemperature}${if (fahrenheit) "F" else "C"}; states=$stateCount" +
            "${if (keys.isEmpty()) "" else "; keys=${keys.map { it.key.ifEmpty { it.label } }}"})"
}
