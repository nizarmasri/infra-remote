package app.infra.lib.ac

import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Thrown when pack, payload or snapshot bytes are malformed or corrupt. */
class AcDataException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/** Bounds-checked sequential reader over a byte array. */
internal class ByteReader(private val data: ByteArray, start: Int = 0, private val end: Int = data.size) {
    var pos: Int = start
        private set

    val remaining: Int get() = end - pos

    fun u8(): Int {
        if (pos >= end) throw AcDataException("unexpected end of data at $pos")
        return data[pos++].toInt() and 0xFF
    }

    fun u32le(): Int {
        if (end - pos < 4) throw AcDataException("unexpected end of data at $pos")
        val v = (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or
            ((data[pos + 2].toInt() and 0xFF) shl 16) or ((data[pos + 3].toInt() and 0xFF) shl 24)
        pos += 4
        return v
    }

    /** Unsigned LEB128, at most 31 bits. */
    fun varint(): Int {
        var result = 0
        var shift = 0
        while (true) {
            val b = u8()
            result = result or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw AcDataException("varint too long at $pos")
        }
        if (result < 0) throw AcDataException("varint out of range at $pos")
        return result
    }

    fun zigzag(): Int {
        val v = varint()
        return (v ushr 1) xor -(v and 1)
    }

    fun bytes(n: Int): ByteArray {
        if (n < 0 || n > end - pos) throw AcDataException("length $n out of bounds at $pos")
        val out = data.copyOfRange(pos, pos + n)
        pos += n
        return out
    }

    fun string(): String {
        val n = varint()
        if (n > end - pos) throw AcDataException("string length $n out of bounds at $pos")
        val s = String(data, pos, n, Charsets.UTF_8)
        pos += n
        return s
    }
}

internal object Codec {
    /** Hard cap on an inflated payload (a code set is a few hundred kB at most). */
    private const val MAX_PAYLOAD = 16 shl 20

    fun crc32(data: ByteArray): Int {
        val c = CRC32()
        c.update(data, 0, data.size)
        return c.value.toInt()
    }

    /** Inflates raw deflate data (zlib nowrap), as written by Python's zlib with wbits = -15. */
    fun inflate(compressed: ByteArray): ByteArray {
        val inflater = Inflater(true)
        try {
            // nowrap mode wants one extra dummy byte after the deflate stream.
            val input = compressed.copyOf(compressed.size + 1)
            inflater.setInput(input, 0, input.size)
            var out = ByteArray(maxOf(1024, compressed.size * 8))
            var n = 0
            while (!inflater.finished()) {
                if (n == out.size) {
                    if (out.size >= MAX_PAYLOAD) throw AcDataException("payload too large")
                    out = out.copyOf(minOf(out.size * 2, MAX_PAYLOAD))
                }
                val k = inflater.inflate(out, n, out.size - n)
                if (k == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw AcDataException("truncated or corrupt compressed data")
                }
                n += k
            }
            return if (n == out.size) out else out.copyOf(n)
        } catch (e: DataFormatException) {
            throw AcDataException("corrupt compressed data: ${e.message}", e)
        } finally {
            inflater.end()
        }
    }
}
