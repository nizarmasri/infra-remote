package app.infra.remote.ui.add

import app.infra.core.IrCommand
import app.infra.core.IrEncoder
import app.infra.core.IrTransmission
import app.infra.core.ProtocolCommand
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * "Is this the same infrared signal?" for the pairing test. Library commands that look different can
 * render to the same signal: a raw capture vs protocol parameters, captures with slightly different
 * timings, protocol aliases, explicit vs defaulted parameters. Comparing the rendered signal with a
 * timing tolerance merges them, and so does comparing frames rather than whole patterns (encoders send a
 * frame plus repeats, captures usually hold one frame). Pure: unit-tested in app/src/test.
 */

/**
 * One rendering of a command, reduced for comparison: carrier and its frames (see [SignalMatch.frames]).
 * [exact] = rendered from protocol parameters (no capture jitter): two exact signals are compared tightly.
 */
class RenderedSignal(val carrierHz: Int, val frames: List<IntArray>, val exact: Boolean = false)

object SignalMatch {

    /** An off gap at least this long separates frames (TV protocols stay well below it inside a frame). */
    const val FRAME_GAP_US = 10_000

    /** Frames after the first shorter than this are repeat markers (NEC "ditto"), not part of the command. */
    private const val MARKER_MAX = 8

    /** Durations match within max(20 %, 150 µs) (a capture is involved). */
    fun close(a: Int, b: Int): Boolean = abs(a - b) <= max(150, max(a, b) / 5)

    /**
     * Durations match within max(3 %, 30 µs): both rendered from protocol parameters, so equal signals
     * render (nearly) identically, and fine-step protocols (XMP: 137 µs per nibble value) stay apart.
     */
    fun closeExact(a: Int, b: Int): Boolean = abs(a - b) <= max(30, max(a, b) * 3 / 100)

    /** Carriers match within 10 % (0 only matches 0). */
    fun sameCarrier(a: Int, b: Int): Boolean {
        if (a == b) return true
        if (min(a, b) <= 0) return false
        return abs(a - b) * 10 <= max(a, b)
    }

    fun same(a: RenderedSignal, b: RenderedSignal): Boolean {
        if (!sameCarrier(a.carrierHz, b.carrierHz)) return false
        if (a.frames.size != b.frames.size) return false
        val exact = a.exact && b.exact
        for (k in a.frames.indices) if (!sameFrame(a.frames[k], b.frames[k], exact)) return false
        return true
    }

    /**
     * Same frame. Exact (both from parameters): every duration within [closeExact]. With a capture: every
     * duration within [close] (the loose gate), and then the timing difference must be systematic, not a
     * different code: after removing either a uniform scale (a capture running fast or slow) or a constant
     * offset (receivers stretch marks and shorten spaces), separately for marks and spaces, every duration
     * is within max(6 %, 100 µs) for marks and max(3 %, 100 µs) for spaces. So protocols with fine steps
     * (XMP: 137 µs per nibble value, up to 2.8 ms) keep
     * neighbouring key codes apart.
     */
    fun sameFrame(x: IntArray, y: IntArray, exact: Boolean = false): Boolean {
        if (x.size != y.size) return false
        if (exact) {
            for (i in x.indices) if (!closeExact(x[i], y[i])) return false
            return true
        }
        for (i in x.indices) if (!close(x[i], y[i])) return false
        return fitsScale(x, y) || fitsOffset(x, y)
    }

    /** Residual allowed after the fit: marks max(6 %, 100 µs); spaces max(3 %, 100 µs) (XMP steps 137 µs). */
    private fun residualOk(x: Int, predicted: Double, space: Boolean): Boolean =
        abs(x - predicted) <= max(100.0, x * if (space) 0.03 else 0.06)

    private fun fitsScale(x: IntArray, y: IntArray): Boolean {
        var onX = 0L; var onY = 0L; var offX = 0L; var offY = 0L
        for (i in x.indices) if (i % 2 == 0) { onX += x[i]; onY += y[i] } else { offX += x[i]; offY += y[i] }
        val kOn = if (onY > 0) onX.toDouble() / onY else 1.0
        val kOff = if (offY > 0) offX.toDouble() / offY else 1.0
        for (i in x.indices) if (!residualOk(x[i], y[i] * (if (i % 2 == 0) kOn else kOff), i % 2 == 1)) return false
        return true
    }

    private fun fitsOffset(x: IntArray, y: IntArray): Boolean {
        fun median(parity: Int): Double {
            val d = x.indices.filter { it % 2 == parity }.map { x[it] - y[it] }.sorted()
            return if (d.isEmpty()) 0.0 else d[d.size / 2].toDouble()
        }
        val on = median(0)
        val off = median(1)
        for (i in x.indices) if (!residualOk(x[i], y[i] + (if (i % 2 == 0) on else off), i % 2 == 1)) return false
        return true
    }

    fun reduce(t: IrTransmission, exact: Boolean = false): RenderedSignal = RenderedSignal(t.carrierHz, frames(t.first), exact)

    /**
     * [pattern] (on, off, on, off…, ending with the final gap) as frames: the final gap is dropped, the
     * pattern is split at off gaps of [FRAME_GAP_US] or more (gaps dropped), each frame that repeats itself
     * with shorter gaps is reduced to one copy ([collapse]), a frame equal to the one before it is dropped,
     * and so are short repeat markers after the first frame. So a single captured frame, the same frame sent
     * three times (Sony) and a frame plus NEC repeat codes all reduce alike, while multi-frame
     * air-conditioner signals keep every distinct frame.
     */
    fun frames(pattern: IntArray): List<IntArray> {
        val end = if (pattern.size % 2 == 0) pattern.size - 1 else pattern.size
        val raw = ArrayList<IntArray>()
        var start = 0
        for (i in 0 until end) {
            if (i % 2 == 1 && pattern[i] >= FRAME_GAP_US) {
                if (i > start) raw += pattern.copyOfRange(start, i)
                start = i + 1
            }
        }
        if (end > start) raw += pattern.copyOfRange(start, end)
        val out = ArrayList<IntArray>(raw.size)
        for (whole in raw) {
            val f = collapse(whole)
            if (out.isNotEmpty() && (f.size < MARKER_MAX || sameFrame(f, out.last()))) continue
            out += f
        }
        return out
    }

    /**
     * The renderings a command can have: toggle protocols (RC5, RC6…) differ between presses, so both
     * toggle states are kept and a capture of either matches. Empty if the command cannot be encoded.
     * [toggles] answers whether a protocol renders differently on the next press (null = find out).
     */
    fun forms(encoder: IrEncoder, command: IrCommand, toggles: ((String) -> Boolean?)? = null): List<RenderedSignal> {
        val exact = command is ProtocolCommand
        val first = runCatching { encoder.encode(command, 0) }.getOrNull() ?: return emptyList()
        val r0 = reduce(first, exact)
        if (r0.frames.isEmpty()) return emptyList()
        if (command !is ProtocolCommand || toggles?.invoke(command.protocol) == false) return listOf(r0)
        val r1 = runCatching { encoder.encode(command, 1) }.getOrNull()?.let { reduce(it, exact) }
        return if (r1 == null || r1.frames.isEmpty() || same(r0, r1)) listOf(r0) else listOf(r0, r1)
    }

    /**
     * A frame that is one sub-frame repeated with short gaps (< [FRAME_GAP_US]) reduced to that sub-frame.
     * The sub-frame must have at least [MARKER_MAX] durations, and the gap between copies must be at least
     * twice its longest duration: a frame whose second half happens to equal its first (RECS80 F=19 vs 51)
     * is not a repeat.
     */
    fun collapse(frame: IntArray): IntArray {
        val n = frame.size + 1 // as if the frame still had its final gap
        var p = MARKER_MAX
        while (p < n) {
            if (n % p == 0 && frame[p - 1] >= 2 * maxOf(frame, p - 1)) {
                var ok = true
                for (i in p until frame.size) if (!close(frame[i], frame[i - p])) { ok = false; break }
                if (ok) return frame.copyOf(p - 1)
            }
            p += 2
        }
        return frame
    }

    private fun maxOf(a: IntArray, count: Int): Int {
        var m = 0
        for (i in 0 until count) if (a[i] > m) m = a[i]
        return m
    }

    /** Cheap bucket key: carrier-independent frame layout (count and sizes). */
    fun shape(r: RenderedSignal): String = r.frames.joinToString(",") { it.size.toString() }
}

/**
 * Assigns signal ids: equal ids mean the same infrared signal (see [SignalMatch]). Each new command is
 * compared with one representative per id seen so far (first come); commands that cannot be encoded get
 * an id of their own. One instance per brand session. Thread safe.
 */
class RenderedSignalIds(private val encoder: IrEncoder) : (IrCommand) -> Any {
    private val known = HashMap<IrCommand, Int>()
    private val byShape = HashMap<String, MutableList<Pair<RenderedSignal, Int>>>()
    private val toggling = HashMap<String, Boolean>()
    private var next = 0

    @Synchronized
    override fun invoke(command: IrCommand): Any {
        known[command]?.let { return it }
        val forms = SignalMatch.forms(encoder, command) { protocol -> toggling[protocol] }
        if (command is ProtocolCommand && forms.isNotEmpty()) {
            toggling[command.protocol] = (toggling[command.protocol] ?: false) || forms.size > 1
        }
        var id = -1
        loop@ for (f in forms) {
            for ((rep, repId) in byShape[SignalMatch.shape(f)].orEmpty()) {
                if (SignalMatch.same(rep, f)) { id = repId; break@loop }
            }
        }
        if (id < 0) {
            id = next++
            for (f in forms) byShape.getOrPut(SignalMatch.shape(f)) { ArrayList(2) } += f to id
        }
        known[command] = id
        return id
    }

    /** Distinct ids handed out so far. */
    val size: Int @Synchronized get() = next
}
