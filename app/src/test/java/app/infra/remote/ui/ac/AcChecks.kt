package app.infra.remote.ui.ac

import app.infra.core.AcMode
import app.infra.core.AcState
import app.infra.core.IrCommand
import kotlin.random.Random

/**
 * Invariants of the AC state model, shared by the fixture tests and the real-pack walk:
 *  1. the effective state always has a command (on and off);
 *  2. no dead controls: every enabled option / rocker half leads to a valid state whose frame differs
 *     (for a swing sent as a frame of its own: whose swing frame differs, the state frame staying as it is);
 *  3. disabled things never break the state (applying them anyway keeps a valid state).
 */
object AcChecks {

    class Failure(msg: String) : AssertionError(msg)

    fun invariants(model: AcModel, s: AcSnapshot, where: String) {
        val v = model.view(s)
        fun fail(m: String): Nothing = throw Failure("$where: $m (state=${s.state}, power=${s.power})")
        if (!model.isValid(s.state)) fail("effective state has no command")
        if (model.command(s) == null) fail("no frame to send")
        if (model.powerCommand(s) == null) fail("no power frame")
        if (model.command(s.copy(power = true)) == null) fail("no on-frame")
        val cur = model.command(s.copy(power = true))
        if (!v.tempMatters && (v.up != null || v.down != null)) fail("rocker enabled in a mode without temperature")
        if (s.state.mode == AcMode.FAN && v.tempMatters) fail("temperature offered in Fan mode")
        for (up in listOf(true, false)) stepKeepsFanAndSwing(model, s, up, ::fail)
        v.up?.let { u ->
            val n = model.step(s, true)
            if (n.state != u) fail("step up target mismatch")
            if (n.state.temperature <= s.state.temperature) fail("step up did not raise the temperature")
            if (model.command(n.copy(power = true)) == cur) fail("step up is a dead control")
        }
        v.down?.let { d ->
            val n = model.step(s, false)
            if (n.state != d) fail("step down target mismatch")
            if (n.state.temperature >= s.state.temperature) fail("step down did not lower the temperature")
            if (model.command(n.copy(power = true)) == cur) fail("step down is a dead control")
        }
        for ((m, enabled) in v.modes) {
            if (!enabled || m == s.state.mode) continue
            val n = model.setMode(s, m)
            if (n.state.mode != m) fail("mode $m enabled but not reached")
            if (!model.isValid(n.state)) fail("mode $m gives an invalid state")
        }
        for (o in v.fans) {
            if (!o.enabled || o.token == s.state.fan) continue
            val n = model.setFan(s, o.token)
            if (n.state.fan != o.token) fail("fan ${o.token} enabled but not reached")
            // Fan mode hides the temperature: there an option may take the state nearest the stored temperature.
            if (s.state.mode != AcMode.FAN && n.state.temperature != s.state.temperature) fail("fan ${o.token} moved the temperature")
            if (model.command(n.copy(power = true)) == cur) fail("fan ${o.token} is a dead control")
        }
        for (o in v.swings) {
            if (!o.enabled || o.token == s.state.swing) continue
            val n = model.setSwing(s, o.token)
            if (n.state.swing != o.token) fail("swing ${o.token} enabled but not reached")
            // Fan mode hides the temperature: there an option may take the state nearest the stored temperature.
            if (s.state.mode != AcMode.FAN && n.state.temperature != s.state.temperature) fail("swing ${o.token} moved the temperature")
            if (model.separateSwing) {
                // The swing is a frame of its own: the state frame stays, the swing frame is the option's own.
                if (model.command(n.copy(power = true)) != cur) fail("separate swing ${o.token} changed the state frame")
                val own = model.swingCommand(n) ?: fail("separate swing ${o.token} has no frame")
                if (own == model.swingCommand(s)) fail("swing ${o.token} is a dead control")
                if (own != model.remote.swingCommand(o.token)) fail("swing ${o.token} sends another option's frame")
                if (n.state.copy(swing = s.state.swing) != s.state) fail("separate swing ${o.token} changed another setting")
            } else {
                if (model.swingCommand(n) != null) fail("a swing frame without a separate swing")
                if (model.command(n.copy(power = true)) == cur) fail("swing ${o.token} is a dead control")
            }
        }
        if (model.separateSwing) {
            // Independent of the state: every option is offered in every mode, the current one selected.
            if (v.swingKind == SwingKind.NONE) fail("separate swing without a swing row")
            if (v.selectedSwing != s.state.swing) fail("separate swing not selected")
            if (v.swingKind == SwingKind.SEGMENTS && v.swings.any { !it.enabled }) fail("a separate swing option is disabled")
        }
        if (v.swingVEnabled) {
            val n = model.toggleSwingAxis(s, true)
            if (model.command(n.copy(power = true)) == cur) fail("up-down chip is a dead control")
        }
        if (v.swingHEnabled) {
            val n = model.toggleSwingAxis(s, false)
            if (model.command(n.copy(power = true)) == cur) fail("side-to-side chip is a dead control")
        }
        if (v.swingKind == SwingKind.TOGGLE_ONE && model.swingOneEnabled(v)) {
            val on = model.swingOnToken!!
            val n = model.setSwing(s, if (s.state.swing == on) "off" else on)
            if (model.command(n.copy(power = true)) == cur) fail("swing chip is a dead control")
        }
        if (v.selectedFan != null && v.selectedFan != s.state.fan) fail("selected fan differs from state")
    }

    /**
     * A temperature step never changes the fan or swing when a temperature with the current fan and swing
     * exists in that direction (it may return to the user's chosen fan/swing, the intent). Checked against
     * the remote itself, independently of the model's search.
     */
    private fun stepKeepsFanAndSwing(model: AcModel, s: AcSnapshot, up: Boolean, fail: (String) -> Nothing) {
        if (s.state.mode == AcMode.FAN) return // no temperature in Fan mode
        val r = model.remote
        val st = s.state.copy(power = true)
        val cur = r.commandFor(st) ?: return
        val off = r.commandFor(st.copy(power = false))
        val ahead = model.temps.filter { if (up) it > st.temperature + 0.01f else it < st.temperature - 0.01f }
        val sameExists = ahead.any { t ->
            val c = r.commandFor(st.copy(temperature = t))
            c != null && c != cur && c != off
        }
        if (!sameExists) return
        val n = model.step(s, up).state
        if (n == s.state) fail("step ${if (up) "up" else "down"} blocked although a same fan/swing temperature exists")
        if (n.fan != s.state.fan && n.fan != s.intent.fan) fail("step ${if (up) "up" else "down"} changed the fan to ${n.fan}")
        if (n.swing != s.state.swing && n.swing != s.intent.swing) fail("step ${if (up) "up" else "down"} changed the swing to ${n.swing}")
    }

    /** The v1 encoding (intent + power only) older installs saved. */
    fun v1(st: AcState): String =
        listOf("1", if (st.power) "1" else "0", st.mode.id, st.temperature.toString(), st.fan, st.swing).joinToString("|")

    /** A random walk over every kind of action (enabled and disabled), checking [invariants] after each. */
    fun walk(model: AcModel, start: AcSnapshot, steps: Int, rnd: Random, where: String): AcSnapshot {
        var s = start
        invariants(model, s, "$where start")
        repeat(steps) { i ->
            val r = model.remote
            s = when (rnd.nextInt(10)) {
                0 -> model.togglePower(s)
                1, 2 -> model.setMode(s, r.modes.random(rnd))
                3 -> if (r.fans.isEmpty()) s else model.setFan(s, r.fans.random(rnd))
                4 -> if (r.swings.isEmpty()) s else model.setSwing(s, r.swings.random(rnd))
                5 -> model.toggleSwingAxis(s, rnd.nextBoolean())
                6, 7 -> model.step(s, true)
                else -> model.step(s, false)
            }
            // Every action is saved; a reopened screen must show exactly what was shown (R3-AC1).
            val reopened = model.restore(AcCodec.decodeSaved(AcCodec.encode(s)))
            if (reopened.state != s.state || reopened.power != s.power || reopened.intent != s.intent.copy(power = s.power)) {
                throw Failure("$where step $i: reopened as ${reopened.state} power=${reopened.power} intent=${reopened.intent}, " +
                    "shown ${s.state} power=${s.power} intent=${s.intent}")
            }
            if (i % 37 == 0) s = model.restore(AcCodec.decodeSaved(v1(s.intent.copy(power = s.power)))) // data saved before v2
            invariants(model, s, "$where step $i")
        }
        return s
    }

    /**
     * QA p15 on a real set: random actions through [AcSends] with a virtual clock, random send failures, and checks
     * that every failure goes back to a snapshot the unit received (sent, settled, not failed) or, while nothing was,
     * to the one shown before the first change sent; and that it is valid and reopens exactly.
     */
    fun failureWalk(model: AcModel, start: AcSnapshot, steps: Int, rnd: Random, where: String): Int {
        var now = 0L
        val due = ArrayList<Pair<Long, () -> Unit>>()
        val scheduler = AcScheduler { d, task -> val e = (now + d) to task; due += e; ({ due.remove(e) }) }
        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = due.filter { it.first <= end }.minByOrNull { it.first } ?: break
                due.remove(next); now = next.first; next.second()
            }
            now = end
        }
        // Allowed targets: a snapshot whose frame really went to the emitter, or one shown just before a frame was
        // handed over (the fallback while nothing was received).
        val allowed = HashSet<AcSnapshot>()
        var handed: AcSnapshot? = null
        val sends = AcSends(model, AcThrottle({ now }, scheduler, { _: IrCommand -> handed?.let { allowed += it } }))
        var s = start
        var failures = 0
        repeat(steps) { i ->
            val r = model.remote
            val before = s
            val next = when (rnd.nextInt(9)) {
                0 -> model.togglePower(s)
                1, 2 -> model.setMode(s, r.modes.random(rnd))
                3 -> if (r.fans.isEmpty()) s else model.setFan(s, r.fans.random(rnd))
                4 -> if (r.swings.isEmpty()) s else model.setSwing(s, r.swings.random(rnd))
                5, 6 -> model.step(s, true)
                else -> model.step(s, false)
            }
            if (next != s) {
                s = next
                val isPower = next.power != before.power
                val frame = if (isPower) model.powerCommand(next) else if (next.power) model.command(next) else null
                if (frame != null) { allowed += before; handed = next }
                if (isPower) sends.power(next, before) else sends.change(next, before)
            }
            advance(listOf(30L, 120L, 400L, 1200L).random(rnd))
            if (rnd.nextInt(5) == 0) {
                failures++
                val target = sends.failed()
                handed = target
                if (target != null) {
                    if (target !in allowed) throw Failure("$where step $i: a failure went back to a state never shown: ${target.state} power=${target.power}")
                    s = target
                    invariants(model, s, "$where after failure $i")
                    val reopened = model.restore(AcCodec.decodeSaved(AcCodec.encode(s)))
                    if (reopened.state != s.state || reopened.power != s.power) throw Failure("$where step $i: reverted state reopens differently")
                }
            }
        }
        return failures
    }
}
