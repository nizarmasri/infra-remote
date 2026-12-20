package app.infra.lib.ac

import app.infra.core.AcMode
import app.infra.core.ButtonRemote
import app.infra.core.Keys
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition

/**
 * Decodes one code-set payload (the inflated blob; format documented in
 * tools/pipeline/ac/acpipe/pack.py) into a remote.
 */
internal object Payload {
    /** Payload versions this reader understands (1 = XOR-ed symbol bytes, 2 = bit templates). */
    const val VERSION = 2
    private const val KIND_TABLE = 0
    private const val KIND_BUTTONS = 1
    private val MODES = AcMode.entries

    fun decode(data: ByteArray): RemoteDefinition {
        val r = ByteReader(data)
        val version = r.u8()
        if (version < 1 || version > VERSION) throw AcDataException("unsupported payload version $version")
        val kind = r.u8()
        val carrier = r.varint()
        if (carrier !in 20_000..100_000) throw AcDataException("implausible carrier $carrier")
        val alphabetSize = r.varint()
        if (alphabetSize !in 1..255) throw AcDataException("bad alphabet size $alphabetSize")
        val alphabet = IntArray(alphabetSize) {
            r.varint().also { if (it <= 0) throw AcDataException("non-positive duration") }
        }
        val frames = if (version == 1) readFrames(r, alphabetSize) else readTemplateFrames(r, alphabetSize)
        return when (kind) {
            KIND_TABLE -> readTable(r, carrier, alphabet, frames)
            KIND_BUTTONS -> readButtons(r, carrier, alphabet, frames)
            else -> throw AcDataException("unknown payload kind $kind")
        }
    }

    private fun readFrames(r: ByteReader, alphabetSize: Int): Array<ByteArray> {
        val count = r.varint()
        if (count !in 1..100_000) throw AcDataException("bad frame count $count")
        val lens = IntArray(count)
        val backs = IntArray(count)
        for (k in 0 until count) {
            lens[k] = r.varint()
            backs[k] = r.varint()
            if (lens[k] < 2 || lens[k] % 2 != 0 || lens[k] > 4096) throw AcDataException("bad frame length ${lens[k]}")
            if (backs[k] > k) throw AcDataException("bad frame reference")
            if (backs[k] > 0 && lens[k - backs[k]] != lens[k]) throw AcDataException("frame reference length mismatch")
        }
        val frames = arrayOfNulls<ByteArray>(count)
        for (k in 0 until count) {
            val f = r.bytes(lens[k])
            val back = backs[k]
            if (back > 0) {
                val ref = frames[k - back]!!
                for (i in f.indices) f[i] = (f[i].toInt() xor ref[i].toInt()).toByte()
            }
            for (b in f) if ((b.toInt() and 0xFF) >= alphabetSize) throw AcDataException("symbol out of range")
            frames[k] = f
        }
        @Suppress("UNCHECKED_CAST")
        return frames as Array<ByteArray>
    }

    /** Version 2: frames = template (literal pairs + data-bit slots) + XOR-chained bit strings. */
    private fun readTemplateFrames(r: ByteReader, alphabetSize: Int): Array<ByteArray> {
        val pairCount = r.varint()
        if (pairCount !in 1..65_536) throw AcDataException("bad pair count $pairCount")
        val pairs = ByteArray(pairCount * 2)
        for (i in pairs.indices) {
            val s = r.u8()
            if (s >= alphabetSize) throw AcDataException("pair symbol out of range")
            pairs[i] = s.toByte()
        }
        val zero = r.varint() - 1
        val one = r.varint() - 1
        if (zero >= pairCount || one >= pairCount) throw AcDataException("bad data pair")
        val templateCount = r.varint()
        if (templateCount !in 1..100_000) throw AcDataException("bad template count $templateCount")
        val templates = Array(templateCount) {
            val n = r.varint()
            if (n !in 1..2048) throw AcDataException("bad template length $n")
            IntArray(n) {
                val tok = r.varint()
                if (tok > pairCount) throw AcDataException("template token out of range")
                if (tok == 0 && (zero < 0 || one < 0)) throw AcDataException("data bit without data pairs")
                tok
            }
        }
        val dataBits = IntArray(templateCount) { t -> templates[t].count { it == 0 } }
        val count = r.varint()
        if (count !in 1..100_000) throw AcDataException("bad frame count $count")
        val tpl = IntArray(count)
        val backs = IntArray(count)
        for (k in 0 until count) {
            tpl[k] = r.varint()
            backs[k] = r.varint()
            if (tpl[k] >= templateCount) throw AcDataException("frame template out of range")
            if (backs[k] > k) throw AcDataException("bad frame reference")
            if (backs[k] > 0 && tpl[k - backs[k]] != tpl[k]) throw AcDataException("frame reference template mismatch")
        }
        val bits = arrayOfNulls<ByteArray>(count)
        for (k in 0 until count) {
            val b = r.bytes((dataBits[tpl[k]] + 7) / 8)
            if (backs[k] > 0) {
                val ref = bits[k - backs[k]]!!
                for (i in b.indices) b[i] = (b[i].toInt() xor ref[i].toInt()).toByte()
            }
            bits[k] = b
        }
        return Array(count) { k ->
            val t = templates[tpl[k]]
            val b = bits[k]!!
            val out = ByteArray(t.size * 2)
            var j = 0
            for (i in t.indices) {
                val p = if (t[i] == 0) {
                    val bit = (b[j ushr 3].toInt() ushr (j and 7)) and 1
                    j++
                    if (bit == 1) one else zero
                } else {
                    t[i] - 1
                }
                out[2 * i] = pairs[2 * p]
                out[2 * i + 1] = pairs[2 * p + 1]
            }
            out
        }
    }

    private fun readFrameIndex(r: ByteReader, frameCount: Int): Int {
        val f = r.varint()
        if (f >= frameCount) throw AcDataException("frame index $f out of range")
        return f
    }

    private fun readTable(r: ByteReader, carrier: Int, alphabet: IntArray, frames: Array<ByteArray>): TableAcRemote {
        val flags = r.u8()
        val step2 = r.u8()
        if (step2 !in 1..8) throw AcDataException("bad temperature step")
        val tempCount = r.varint()
        if (tempCount > 400) throw AcDataException("bad temperature count")
        val temps2 = IntArray(tempCount) { r.zigzag() }
        for (i in 1 until tempCount) if (temps2[i] <= temps2[i - 1]) throw AcDataException("temperatures not ascending")
        val modeCount = r.u8()
        if (modeCount !in 1..MODES.size) throw AcDataException("bad mode count")
        val modes = List(modeCount) {
            val o = r.u8()
            if (o >= MODES.size) throw AcDataException("bad mode $o")
            MODES[o]
        }
        if (modes.toSet().size != modes.size) throw AcDataException("duplicate mode")
        val fans = List(r.varint().also { if (it > 64) throw AcDataException("bad fan count") }) { r.string() }
        val swings = List(r.varint().also { if (it > 64) throw AcDataException("bad swing count") }) { r.string() }
        val off = readFrameIndex(r, frames.size)
        val powerOn = if (flags and 2 != 0) readFrameIndex(r, frames.size) else -1
        val axes = IntArray(modeCount)
        val grids = Array(modeCount) { m ->
            val a = r.u8()
            if (a > 7) throw AcDataException("bad axes")
            if ((a and 1 != 0 && fans.isEmpty()) || (a and 2 != 0 && swings.isEmpty()) || (a and 4 != 0 && tempCount == 0)) {
                throw AcDataException("axis without values")
            }
            axes[m] = a
            val size = (if (a and 1 != 0) fans.size else 1) * (if (a and 2 != 0) swings.size else 1) *
                (if (a and 4 != 0) tempCount else 1)
            IntArray(size) {
                val v = r.varint()
                if (v > frames.size) throw AcDataException("cell frame out of range")
                v
            }
        }
        return TableAcRemote(
            carrierHz = carrier, alphabet = alphabet, frames = frames, fahrenheit = flags and 1 != 0,
            step2 = step2, temps2 = temps2, modes = modes, fans = fans, swings = swings, offFrame = off,
            axes = axes, grids = grids, powerOnFrame = powerOn,
        )
    }

    private fun readButtons(r: ByteReader, carrier: Int, alphabet: IntArray, frames: Array<ByteArray>): ButtonRemote {
        val n = r.varint()
        if (n !in 1..1000) throw AcDataException("bad button count")
        val buttons = List(n) {
            val key = r.string()
            val label = r.string()
            val f = readFrameIndex(r, frames.size)
            RemoteButton(key, label.ifEmpty { Keys.label(key) ?: key }, RawCommand(carrier, expand(alphabet, frames[f]), null))
        }
        return ButtonRemote(buttons)
    }

    fun expand(alphabet: IntArray, frame: ByteArray): IntArray =
        IntArray(frame.size) { alphabet[frame[it].toInt() and 0xFF] }
}
