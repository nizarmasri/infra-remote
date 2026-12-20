package app.infra.ir

import app.infra.core.IrCommand
import app.infra.core.IrEncoder
import app.infra.core.IrTransmission
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand

/** Single frames of a protocol command, for analysis tools (see [IrpEncoder.renderFrames]). */
internal class FrameParts(val carrierHz: Int, val unitUs: Double, val frame: IntArray, val repeat: IntArray?, val ending: IntArray?)

/** Entry point for the app: the encoder for every protocol in [Protocols.accepted] and raw codes. */
object Encoders {
    /** Pure, thread safe, stateless. Parses each protocol's IRP once, on first use. */
    val default: IrEncoder = IrpEncoder()

    /**
     * Parses the given protocols (canonical ids or aliases; unknown names are ignored) so the first
     * key press does not pay for it. Takes well under a millisecond per protocol; call it from a
     * background thread, for example when a remote is opened. Returns how many were warmed.
     */
    fun prewarm(protocols: Iterable<String>): Int {
        var n = 0
        for (name in protocols) {
            val c = Protocols.canonicalName(name) ?: continue
            Protocols.compiled(c)
            n++
        }
        return n
    }

    /** Warms every protocol the commands use (raw commands need no warming). */
    fun prewarmCommands(commands: Iterable<app.infra.core.IrCommand>): Int =
        prewarm(commands.mapNotNull { (it as? ProtocolCommand)?.protocol }.toSet())
}

/**
 * [IrEncoder] backed by the IRP interpreter.
 *
 * - Raw commands are passed through, cleaned to the pattern contract (see [cleanRawPattern]).
 * - Protocol commands: the name may be a canonical id or an alias; parameters the protocol does not
 *   declare are ignored; a missing parameter takes its IRP default; a declared `T` the caller did not
 *   give is the toggle `min + press mod (max - min + 1)`; values outside their declared range, or a
 *   missing required parameter, throw [IllegalArgumentException].
 * - `first` is the IRP intro (or one copy of the repeat part when the intro is empty), extended by
 *   the protocol's [Protocols.Policy]; `repeat` is one copy of the repeat part, or null if the
 *   protocol has none. Protocols with an ending sequence get it appended to `first` and `repeat` null,
 *   because [IrTransmission] has no slot for an ending.
 */
class IrpEncoder : IrEncoder {

    override val protocols: Set<String> get() = Protocols.accepted

    override fun canEncode(command: IrCommand): Boolean = when (command) {
        is RawCommand -> true
        is ProtocolCommand -> command.protocol in Protocols.accepted
    }

    override fun encode(command: IrCommand, press: Int): IrTransmission = when (command) {
        is RawCommand -> encodeRaw(command)
        is ProtocolCommand -> encodeProtocol(command, press)
    }

    private fun encodeRaw(c: RawCommand): IrTransmission {
        require(c.carrierHz > 0) { "raw signal has no carrier (${c.carrierHz} Hz); Android always modulates" }
        val first = cleanRawPattern(c.first)
        require(first.isNotEmpty()) { "raw signal is empty" }
        val repeat = c.repeat?.let { cleanRawPattern(it) }?.takeIf { it.isNotEmpty() }
        return IrTransmission(c.carrierHz, first, repeat)
    }

    private class Resolved(val canonical: String, val compiled: Protocols.Compiled, val env: HashMap<String, Long>)

    private fun resolve(c: ProtocolCommand, press: Int): Resolved {
        val canonical = Protocols.canonicalName(c.protocol)
            ?: throw IllegalArgumentException("unsupported protocol '${c.protocol}'")
        val compiled = Protocols.compiled(canonical)
        val implied = Protocols.impliedParameters(c.protocol)
        val extra = Protocols.extraDefaults[canonical] ?: emptyMap()
        val env = HashMap<String, Long>()
        for (spec in compiled.irp.params) {
            val given = c.params[spec.name] ?: implied[spec.name]
            val value = when {
                given != null -> given
                spec.name == "T" -> spec.min + Math.floorMod(press.toLong(), spec.max - spec.min + 1)
                spec.name in extra -> extra.getValue(spec.name)
                spec.default != null -> compiled.renderer.evaluate(spec.default, env)
                else -> throw IllegalArgumentException("$canonical: parameter ${spec.name} is required")
            }
            require(value in spec.min..spec.max) {
                "$canonical: parameter ${spec.name}=$value out of range ${spec.min}..${spec.max}"
            }
            env[spec.name] = value
        }
        return Resolved(canonical, compiled, env)
    }

    /**
     * Single frames for analysis tools (the build-time recognizer): the IRP intro, or one repeat
     * body when the intro is empty, and one repeat body (null if none), without send policies.
     */
    internal fun renderFrames(c: ProtocolCommand, press: Int): FrameParts {
        val r = resolve(c, press)
        val parts = r.compiled.renderer.render(r.env)
        val frame = if (parts.intro.isNotEmpty()) parts.intro else parts.repeat
        require(frame.isNotEmpty()) { "${r.canonical} renders no durations" }
        return FrameParts(
            carrierHz = Math.round(r.compiled.irp.general.frequencyHz).toInt(),
            unitUs = r.compiled.irp.general.unitMicros,
            frame = roundPattern(listOf(frame)),
            repeat = parts.repeat.takeIf { it.isNotEmpty() }?.let { roundPattern(listOf(it)) },
            ending = parts.ending.takeIf { it.isNotEmpty() }?.let { roundPattern(listOf(it)) },
        )
    }

    private fun encodeProtocol(c: ProtocolCommand, press: Int): IrTransmission {
        val r = resolve(c, press)
        val canonical = r.canonical
        val compiled = r.compiled
        val irp = compiled.irp
        val env = r.env

        val parts = compiled.renderer.render(env)
        val policy = Protocols.policy(canonical)
        val firstParts = ArrayList<DoubleArray>()
        var repeatPart: DoubleArray? = parts.repeat.takeIf { it.isNotEmpty() }
        val body = repeatPart
        when {
            parts.intro.isNotEmpty() && body != null -> {
                firstParts += parts.intro
                for (i in 0 until policy.extraRepeats) firstParts += body
            }
            parts.intro.isNotEmpty() -> for (i in 0 until maxOf(1, policy.minFrames)) firstParts += parts.intro
            body != null -> for (i in 0 until maxOf(1, policy.minFrames)) firstParts += body
            else -> throw IllegalArgumentException("$canonical renders no durations")
        }
        if (parts.ending.isNotEmpty()) {
            firstParts += parts.ending
            repeatPart = null
        }
        val carrier = Math.round(irp.general.frequencyHz).toInt()
        require(carrier > 0) { "$canonical is unmodulated and cannot be sent" }
        val first = roundPattern(firstParts)
        val rep = repeatPart?.let { roundPattern(listOf(it)) }
        checkLength(canonical, first)
        rep?.let { checkLength(canonical, it) }
        return IrTransmission(carrier, first, rep)
    }

    private fun checkLength(name: String, pattern: IntArray) {
        val total = pattern.sumOf { it.toLong() }
        require(total <= MAX_PATTERN_US) { "$name pattern is $total us, above the ${MAX_PATTERN_US} us limit" }
    }

    companion object {
        /** No pattern the encoder returns is longer than this (ConsumerIrService rejects > 2 s). */
        const val MAX_PATTERN_US = 1_900_000L

        /** Trailing gap appended to raw patterns with an odd number of entries, lower bound. */
        const val RAW_MIN_LEADOUT_US = 20_000
        /** Upper bound of that appended gap. */
        const val RAW_MAX_LEADOUT_US = 100_000

        /**
         * Concatenates parts (each ON-first, OFF-last) and rounds to whole microseconds by rounding
         * cumulative time, so every duration is within 1 us of its exact value and totals are exact.
         */
        internal fun roundPattern(parts: List<DoubleArray>): IntArray {
            val n = parts.sumOf { it.size }
            val out = IntArray(n)
            var t = 0.0
            var prev = 0L
            var i = 0
            for (part in parts) for (d in part) {
                t += d
                val r = Math.round(t)
                out[i++] = maxOf(1L, r - prev).toInt()
                prev = maxOf(prev + 1, r)
            }
            return out
        }

        /**
         * Cleans a raw pattern to the contract: negative durations are rejected, zero durations are
         * removed by merging their neighbours, a leading OFF is dropped, and an odd-length pattern
         * gets a trailing gap of the longest gap in the signal clamped to
         * [RAW_MIN_LEADOUT_US]..[RAW_MAX_LEADOUT_US]. Throws if the result is longer than
         * [MAX_PATTERN_US].
         */
        fun cleanRawPattern(pattern: IntArray): IntArray {
            val out = ArrayList<Int>(pattern.size + 1)
            var on = true // polarity of pattern[i]
            for (v in pattern) {
                require(v >= 0) { "negative duration $v in raw pattern" }
                if (v > 0) {
                    val outOn = out.size % 2 == 0 // polarity of the next slot in out
                    when {
                        out.isEmpty() && !on -> {} // leading gap: drop
                        outOn == on -> out += v
                        else -> out[out.size - 1] += v
                    }
                }
                on = !on
            }
            if (out.isEmpty()) return IntArray(0)
            if (out.size % 2 == 1) {
                var longestGap = 0
                for (i in 1 until out.size step 2) longestGap = maxOf(longestGap, out[i])
                out += longestGap.coerceIn(RAW_MIN_LEADOUT_US, RAW_MAX_LEADOUT_US)
            }
            val total = out.sumOf { it.toLong() }
            require(total <= MAX_PATTERN_US) { "raw pattern is $total us, above the $MAX_PATTERN_US us limit" }
            return out.toIntArray()
        }
    }
}
