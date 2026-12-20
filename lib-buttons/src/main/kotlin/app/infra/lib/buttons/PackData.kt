package app.infra.lib.buttons

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Thrown when the pack (or a snapshot) is malformed. The reader never loops or reads out of bounds. */
class CorruptPackException(message: String) : IllegalStateException(message)

/**
 * Low-level, bounds-checked view of `buttons.pack`. All reads are absolute, so one instance can be
 * shared by many threads.
 *
 * Format (little-endian, version 2; written by tools/pipeline/buttons/lib/pack.py):
 *
 *     header  "INFRABTN" u16 version(2) u16 headerSize(24) u32 fileSize u32 crc32(bytes 24..end) u32 sectionCount
 *     table   sectionCount x { tag[4], u32 offset, u32 length }   (sections 4-byte aligned)
 *     STRS    u32 n, u32 offsets[n+1] (relative to the blob), UTF-8 blob
 *     KEYS    u32 n, u32 string[n]      key ids used by bodies (canonical, APP_*, INPUT_*)
 *     PROT    u32 n, u32 string[n]      protocol ids
 *     PNAM    u32 n, u32 string[n]      parameter names
 *     CATS    u32 n, n x {category, firstBrand, brandCount, firstCodeset, codesetCount, firstRef, refCount}
 *     BRND    20-byte records {id, name, i32 popularity, firstCodeset, codesetCount}, best-known first
 *     CSET    32-byte records {title, modelsOffset, bodyOffset, bodyLength, u16 keyCount, u16 flags,
 *             brand, refHigh, refLow}
 *     REFS    12-byte records {refHigh, refLow, codeset}, sorted by ref within each category
 *     MODL    per code set: varint n, varint string[n]
 *     BODY    per code set: varint nBases, nBases x {varint protocol, varint nParams, nParams x
 *             {varint name, varint value}}, varint nSymbols, nSymbols x varint duration (ascending;
 *             version 2 only), varint nButtons, nButtons x button
 *     button  varint keyRef ((keyIndex + 1) << 1 | hasLabel; keyIndex -1 = custom key),
 *             [varint labelString], varint commandRef:
 *               < nBases  protocol command on that base, then varint F+1 (0 = no F)
 *               = nBases  raw: varint carrierHz, varint firstLength, varint repeatMode
 *                         (0 none, 1 same as first, 2 own), [varint repeatLength], varint encoding
 *                         (version 2 only), then first + repeat durations: encoding 0 = varints,
 *                         1 = 4-bit symbol indexes (low nibble first), 2 = 8-bit symbol indexes
 */
internal class PackData(pack: ByteBuffer) {
    val buf: ByteBuffer = pack.slice().order(ByteOrder.LITTLE_ENDIAN)
    val size: Int = buf.limit()

    private val sections = HashMap<String, IntArray>()

    /** 1 or 2: version 2 adds the per-code-set duration table used by raw commands. */
    val version: Int

    val strCount: Int
    private val strOffsets: Int
    private val strBlob: Int
    private val strBlobEnd: Int

    init {
        if (size < HEADER_SIZE) fail("pack too small ($size bytes)")
        for (i in MAGIC.indices) if (buf.get(i) != MAGIC[i]) fail("bad magic")
        val version = u16(8)
        if (version != 1 && version != VERSION) fail("unsupported pack version $version")
        this.version = version
        if (u16(10) != HEADER_SIZE) fail("bad header size")
        val fileSize = u32(12)
        if (fileSize != size) fail("file size $fileSize does not match buffer size $size")
        val n = u32(20)
        if (n > 64 || HEADER_SIZE + 12L * n > size) fail("bad section count $n")
        for (i in 0 until n) {
            val at = HEADER_SIZE + 12 * i
            val tag = String(CharArray(4) { (buf.get(at + it).toInt() and 0xFF).toChar() })
            val off = u32(at + 4)
            val len = u32(at + 8)
            if (off.toLong() + len > size) fail("section $tag out of bounds")
            sections[tag] = intArrayOf(off, len)
        }
        val (so, sl) = section("STRS")
        if (sl < 4) fail("STRS too small")
        strCount = u32(so)
        if (strCount.toLong() * 4 + 8 > sl) fail("STRS count $strCount too large")
        strOffsets = so + 4
        strBlob = strOffsets + 4 * (strCount + 1)
        strBlobEnd = so + sl
    }

    fun section(tag: String): IntArray = sections[tag] ?: fail("missing section $tag")

    fun u16(at: Int): Int {
        check(at, 2)
        return buf.getShort(at).toInt() and 0xFFFF
    }

    /** Unsigned 32-bit value that must fit an Int (offsets, counts, indexes). */
    fun u32(at: Int): Int {
        check(at, 4)
        val v = buf.getInt(at)
        if (v < 0) fail("value out of range at $at")
        return v
    }

    fun i32(at: Int): Int {
        check(at, 4)
        return buf.getInt(at)
    }

    fun raw32(at: Int): Long {
        check(at, 4)
        return buf.getInt(at).toLong() and 0xFFFFFFFFL
    }

    fun check(at: Int, n: Int) {
        if (at < 0 || at.toLong() + n > size) fail("read of $n bytes at $at outside pack ($size bytes)")
    }

    fun string(index: Int): String {
        if (index < 0 || index >= strCount) fail("string index $index out of range")
        val start = strBlob + u32(strOffsets + 4 * index)
        val end = strBlob + u32(strOffsets + 4 * index + 4)
        if (end < start || end > strBlobEnd) fail("string $index out of bounds")
        val bytes = ByteArray(end - start)
        for (i in bytes.indices) bytes[i] = buf.get(start + i)
        return String(bytes, Charsets.UTF_8)
    }

    /** A table section of string indexes (KEYS, PROT, PNAM), resolved once. */
    fun stringTable(tag: String): List<String> {
        val (off, len) = section(tag)
        if (len < 4) fail("$tag too small")
        val n = u32(off)
        if (4L + 4L * n > len) fail("$tag count $n too large")
        return List(n) { string(u32(off + 4 + 4 * it)) }
    }

    fun cursor(start: Int, end: Int): Cursor {
        if (start < 0 || end < start || end > size) fail("range $start..$end outside pack")
        return Cursor(buf, start, end)
    }

    companion object {
        val MAGIC = "INFRABTN".toByteArray(Charsets.US_ASCII)
        const val VERSION = 2
        const val HEADER_SIZE = 24
        const val CAT_SIZE = 28
        const val BRAND_SIZE = 20
        const val CSET_SIZE = 32
        const val REF_SIZE = 12

        fun fail(message: String): Nothing = throw CorruptPackException(message)
    }
}

/** Bounds-checked sequential reader over `[pos, end)` of a buffer, using absolute reads only. */
internal class Cursor(private val buf: ByteBuffer, var pos: Int, private val end: Int) {
    val remaining: Int get() = end - pos

    fun byte(): Int {
        if (pos >= end) PackData.fail("read past end of record")
        return buf.get(pos++).toInt() and 0xFF
    }

    fun varLong(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (shift > 63) PackData.fail("varint too long")
            val b = byte()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
    }

    /** A varint that must be a non-negative Int no larger than [max]. */
    fun varInt(max: Int = Int.MAX_VALUE): Int {
        val v = varLong()
        if (v < 0 || v > max) PackData.fail("value $v out of range (max $max)")
        return v.toInt()
    }
}
