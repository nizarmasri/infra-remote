package app.infra.core

/**
 * A command as stored in the code library. It is either a set of protocol parameters
 * ([ProtocolCommand], compact, rendered on demand by an [IrEncoder]) or a raw capture ([RawCommand]).
 */
sealed interface IrCommand

/**
 * A command described by protocol parameters.
 *
 * @param protocol canonical protocol id. Canonical ids are the protocol names used by
 *   IrpTransmogrifier's `IrpProtocols.xml` (for example "NEC1", "NECx2", "RC5", "RC6", "Sony12",
 *   "Panasonic", "JVC"). Data importers must translate other vocabularies (Flipper "Samsung32",
 *   LIRC names…) into these ids. The set an encoder supports is [IrEncoder.protocols].
 * @param params IRP-style named parameters: "D" device, "S" subdevice, "F" function, plus any
 *   protocol specific extras such as "E", "M", "N". A parameter that is absent takes the default the
 *   protocol's IRP definition gives it. The toggle "T" is never stored: it is supplied by the
 *   encoder from the press counter.
 */
class ProtocolCommand(val protocol: String, val params: Map<String, Long>) : IrCommand {

    /** Convenience for the common device / subdevice / function triple. Pass -1 to omit a value. */
    constructor(protocol: String, device: Int, subdevice: Int, function: Int) : this(
        protocol,
        buildMap {
            if (device >= 0) put("D", device.toLong())
            if (subdevice >= 0) put("S", subdevice.toLong())
            if (function >= 0) put("F", function.toLong())
        },
    )

    val device: Int get() = (params["D"] ?: -1L).toInt()
    val subdevice: Int get() = (params["S"] ?: -1L).toInt()
    val function: Int get() = (params["F"] ?: -1L).toInt()

    override fun equals(other: Any?): Boolean =
        other is ProtocolCommand && other.protocol == protocol && other.params == params

    override fun hashCode(): Int = 31 * protocol.hashCode() + params.hashCode()

    override fun toString(): String = "$protocol$params"
}

/**
 * A raw capture: carrier frequency plus on/off durations.
 *
 * Patterns follow the Android `ConsumerIrManager` convention: microseconds, alternating
 * on, off, on, off… starting with ON. Every pattern has an even number of entries, i.e. it ends
 * with the OFF gap that pads the frame to its full period, so patterns can be sent back to back.
 *
 * @param first sent once when the key goes down.
 * @param repeat sent again and again for as long as the key is held, or null if holding the key
 *   has no effect beyond the first frame.
 */
class RawCommand(val carrierHz: Int, val first: IntArray, val repeat: IntArray? = null) : IrCommand {

    override fun equals(other: Any?): Boolean =
        other is RawCommand && other.carrierHz == carrierHz && other.first.contentEquals(first) &&
            (other.repeat?.contentEquals(repeat) ?: (repeat == null))

    override fun hashCode(): Int =
        31 * (31 * carrierHz + first.contentHashCode()) + (repeat?.contentHashCode() ?: 0)

    override fun toString(): String = "Raw(${carrierHz}Hz, ${first.size} first, ${repeat?.size ?: 0} repeat)"

    /**
     * This frame, [gapUs] of silence, then [next], as one pattern: for remotes that need two frames
     * for one change (a state frame and a separate swing frame). Null when the two cannot be one
     * pattern: different carriers, a repeating command, or longer than [maxUs] in total (Android
     * rejects patterns over two seconds).
     */
    fun followedBy(next: RawCommand, gapUs: Int, maxUs: Long = MAX_PATTERN_US): RawCommand? {
        if (carrierHz != next.carrierHz || repeat != null || next.repeat != null) return null
        if (first.isEmpty() || first.size % 2 != 0 || next.first.isEmpty() || gapUs <= 0) return null
        val total = first.sumOf { it.toLong() } - first.last() + gapUs + next.first.sumOf { it.toLong() }
        if (total > maxUs) return null
        val out = IntArray(first.size + next.first.size)
        first.copyInto(out)
        out[first.size - 1] = gapUs
        next.first.copyInto(out, first.size)
        return RawCommand(carrierHz, out, null)
    }

    companion object {
        /** Longest pattern handed to the emitter as one command. */
        const val MAX_PATTERN_US = 1_900_000L
    }
}

/**
 * A command rendered into something a transmitter can send. Same pattern convention as [RawCommand].
 */
class IrTransmission(val carrierHz: Int, val first: IntArray, val repeat: IntArray?) {
    /** Total duration of [first] in microseconds. */
    val firstDurationUs: Long get() = first.sumOf { it.toLong() }
}

/** Renders library commands into transmissions. Implementations are pure and thread safe. */
interface IrEncoder {
    /** Canonical protocol ids this encoder can render (see [ProtocolCommand.protocol]). */
    val protocols: Set<String>

    /** True for every [RawCommand] and for [ProtocolCommand]s whose protocol is in [protocols]. */
    fun canEncode(command: IrCommand): Boolean

    /**
     * @param press index of this key press (0, 1, 2…), incremented by the caller on every new press
     *   and kept constant while a key is held. Toggle protocols (RC5, RC6…) derive their toggle bit
     *   from it; other protocols ignore it.
     * @throws IllegalArgumentException if the command cannot be encoded.
     */
    fun encode(command: IrCommand, press: Int = 0): IrTransmission
}

/** The physical IR emitter (Android `ConsumerIrManager`) or a test double. */
interface IrTransmitter {
    /** False on phones without an IR blaster. */
    val hasEmitter: Boolean

    /** Carrier ranges in Hz the emitter reports, empty if unknown. */
    val carrierRanges: List<IntRange>

    /**
     * Sends one pattern. Blocks until the pattern has been emitted. [pattern] is microseconds,
     * alternating on/off, starting with ON. Unlike library patterns it may have an odd length:
     * the send engine trims the trailing OFF gap (and paces gaps itself), so a call usually ends
     * on an ON pulse. Implementations must accept both. Throws if the emitter rejects it.
     */
    fun transmit(carrierHz: Int, pattern: IntArray)
}

/**
 * The press / hold engine the UI talks to. It owns a single worker thread, so calls return
 * immediately and transmissions never overlap. Implemented in the `:ir` module.
 */
interface IrSender {

    interface Listener {
        /** Called (on the worker thread) when the emitter starts and stops being busy. */
        fun onActiveChanged(active: Boolean) {}

        /** Called (on the worker thread) when a transmission fails. */
        fun onError(command: IrCommand, error: Throwable) {}
    }

    var listener: Listener?

    /**
     * A key went down. Sends the command once and then keeps repeating it until [release] is
     * called, if the command repeats. Use for keys such as volume, channel and arrows.
     */
    fun press(command: IrCommand)

    /** The held key was released. The frame in flight is completed, then repeating stops. */
    fun release()

    /**
     * Sends the command exactly once (a tap, an air-conditioner state, a pairing test).
     * Taps are queued in order behind anything still being sent.
     */
    fun tap(command: IrCommand)

    /** Stops the worker thread. The sender cannot be used afterwards. */
    fun close()
}
