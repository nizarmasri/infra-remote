package app.infra.lib.ac

import app.infra.core.Brand
import app.infra.core.CodesetInfo
import app.infra.core.DeviceCategory
import app.infra.core.IrLibrary
import app.infra.core.RemoteDefinition
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The bundled air-conditioner library (`assets/irdb/ac.pack`), for [DeviceCategory.AC] only.
 *
 * [pack] holds the whole pack from its current position (typically a memory-mapped asset). The
 * constructor only validates the 48-byte header; brands, code-set lists and code sets are read
 * lazily. The buffer is never modified and its position is never moved, so it may be shared.
 *
 * Stateful code sets load as [app.infra.core.AcRemote]; simple ones (a few fixed captures) as
 * [app.infra.core.ButtonRemote] with the canonical AC keys. [snapshot] bytes are self-contained
 * (the code set's compressed payload plus a header and checksum), so [restore] never touches the
 * pack. Thread safe. Malformed data throws [AcDataException].
 */
class AcLibrary(pack: ByteBuffer) : IrLibrary {

    private val buf: ByteBuffer = pack.slice().order(ByteOrder.LITTLE_ENDIAN)
    private val size = buf.limit()

    private val brandCount: Int
    private val entryCount: Int
    private val blobCount: Int
    private val brandsOff: Int
    private val entriesOff: Int
    private val refIndexOff: Int
    private val blobTableOff: Int
    private val stringsOff: Int
    private val stringsSize: Int

    init {
        if (size < HEADER) throw AcDataException("pack too small ($size bytes)")
        if (buf.get(0) != 'I'.code.toByte() || buf.get(1) != 'A'.code.toByte() ||
            buf.get(2) != 'C'.code.toByte() || buf.get(3) != 'P'.code.toByte()
        ) throw AcDataException("not an AC pack (bad magic)")
        val version = buf.getShort(4).toInt() and 0xFFFF
        if (version != FORMAT_VERSION) throw AcDataException("unsupported AC pack version $version")
        brandCount = u32(8)
        entryCount = u32(12)
        blobCount = u32(16)
        brandsOff = u32(20)
        entriesOff = u32(24)
        refIndexOff = u32(28)
        blobTableOff = u32(32)
        stringsOff = u32(36)
        stringsSize = u32(40)
        val total = u32(44)
        if (total > size) throw AcDataException("pack truncated ($size of $total bytes)")
        checkRange(brandsOff, brandCount.toLong() * BRAND_SIZE, "brand table")
        checkRange(entriesOff, entryCount.toLong() * ENTRY_SIZE, "entry table")
        checkRange(refIndexOff, entryCount.toLong() * 4, "ref index")
        checkRange(blobTableOff, blobCount.toLong() * BLOB_SIZE, "blob table")
        checkRange(stringsOff, stringsSize.toLong(), "strings")
    }

    private fun u32(at: Int): Int {
        if (at < 0 || at + 4 > size) throw AcDataException("offset $at out of bounds")
        val v = buf.getInt(at)
        if (v < 0) throw AcDataException("value out of range at $at")
        return v
    }

    private fun u16(at: Int): Int {
        if (at < 0 || at + 2 > size) throw AcDataException("offset $at out of bounds")
        return buf.getShort(at).toInt() and 0xFFFF
    }

    private fun checkRange(off: Int, len: Long, what: String) {
        if (off < HEADER || len < 0 || off + len > size) throw AcDataException("$what out of bounds")
    }

    private fun bytesAt(off: Int, len: Int): ByteArray {
        if (off < 0 || len < 0 || off.toLong() + len > size) throw AcDataException("range $off+$len out of bounds")
        val out = ByteArray(len)
        val d = buf.duplicate() // own position: thread safe, never moves the shared buffer
        // Buffer.position(int) (not the JDK 9+ covariant ByteBuffer override, absent on older Android)
        (d as java.nio.Buffer).position(off)
        d.get(out)
        return out
    }

    private fun string(rel: Int): String {
        if (rel < 0 || rel >= stringsSize) throw AcDataException("string offset $rel out of bounds")
        var p = stringsOff + rel
        val limit = stringsOff + stringsSize
        var len = 0
        var shift = 0
        while (true) {
            if (p >= limit) throw AcDataException("string length out of bounds")
            val b = buf.get(p++).toInt() and 0xFF
            len = len or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 21) throw AcDataException("string length too long")
        }
        if (p + len > limit) throw AcDataException("string out of bounds")
        return String(bytesAt(p, len), Charsets.UTF_8)
    }

    // ------------------------------------------------------------------ index

    private class BrandRec(val brand: Brand, val firstEntry: Int)

    private val brandRecs: List<BrandRec> by lazy {
        List(brandCount) { i ->
            val at = brandsOff + i * BRAND_SIZE
            val count = u16(at + 10)
            val first = u32(at + 12)
            if (first.toLong() + count > entryCount) throw AcDataException("brand $i entries out of bounds")
            BrandRec(Brand(string(u32(at)), string(u32(at + 4)), u16(at + 8), count), first)
        }
    }

    private val brandList: List<Brand> by lazy { brandRecs.map { it.brand } }

    private val brandIndex: Map<String, Int> by lazy {
        HashMap<String, Int>(brandCount * 2).also { m -> brandRecs.forEachIndexed { i, b -> m[b.brand.id] = i } }
    }

    private fun entryAt(i: Int): Int {
        if (i < 0 || i >= entryCount) throw AcDataException("entry $i out of bounds")
        return entriesOff + i * ENTRY_SIZE
    }

    private fun entryInfo(i: Int): CodesetInfo {
        val at = entryAt(i)
        val brand = u16(at + 12)
        if (brand >= brandCount) throw AcDataException("entry $i brand out of bounds")
        val ordinal = u16(at + 14)
        val keys = u16(at + 16)
        val flags = buf.get(at + 18).toInt() and 0xFF
        val modelsStr = string(u32(at + 4))
        val models = if (modelsStr.isEmpty()) emptyList() else modelsStr.split('\n')
        val name = brandRecs[brand].brand.name
        return CodesetInfo(string(u32(at)), "$name AC ${ordinal + 1}", models, keys, flags and 1 != 0)
    }

    /** Entry index for a ref by binary search over the ref index (refs are ASCII), or -1. */
    private fun findEntry(ref: String): Int {
        var lo = 0
        var hi = entryCount - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val e = u32(refIndexOff + mid * 4)
            val c = string(u32(entryAt(e))).compareTo(ref)
            when {
                c < 0 -> lo = mid + 1
                c > 0 -> hi = mid - 1
                else -> return e
            }
        }
        return -1
    }

    private fun blobOf(entry: Int): ByteArray {
        val b = u32(entryAt(entry) + 8)
        if (b >= blobCount) throw AcDataException("blob index out of bounds")
        val at = blobTableOff + b * BLOB_SIZE
        val off = u32(at)
        val len = u32(at + 4)
        val crc = buf.getInt(at + 8)
        val data = bytesAt(off, len)
        if (Codec.crc32(data) != crc) throw AcDataException("code set data corrupt (checksum)")
        return data
    }

    private fun requireAc(category: DeviceCategory) {
        require(category == DeviceCategory.AC) { "AcLibrary only serves AC, not ${category.id}" }
    }

    private fun entryFor(category: DeviceCategory, ref: String): Int {
        requireAc(category)
        val e = findEntry(ref)
        if (e < 0) throw NoSuchElementException("Unknown AC code set $ref")
        return e
    }

    // ------------------------------------------------------------------ IrLibrary

    override val categories: List<DeviceCategory> = listOf(DeviceCategory.AC)

    override fun brands(category: DeviceCategory): List<Brand> =
        if (category == DeviceCategory.AC) brandList else emptyList()

    override fun codesets(category: DeviceCategory, brandId: String): List<CodesetInfo> {
        if (category != DeviceCategory.AC) return emptyList()
        val b = brandIndex[brandId] ?: return emptyList()
        val rec = brandRecs[b]
        return List(rec.brand.codesetCount) { entryInfo(rec.firstEntry + it) }
    }

    override fun load(category: DeviceCategory, ref: String): RemoteDefinition =
        Payload.decode(Codec.inflate(blobOf(entryFor(category, ref))))

    override fun snapshot(category: DeviceCategory, ref: String): ByteArray =
        Snapshot.write(ref, blobOf(entryFor(category, ref)))

    override fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition {
        requireAc(category)
        return Snapshot.read(snapshot)
    }

    /** Every ref in the pack (all brands), in brand order then pairing order. */
    fun allRefs(): List<String> = List(entryCount) { string(u32(entryAt(it))) }

    companion object {
        const val FORMAT_VERSION = 1
        private const val HEADER = 48
        private const val BRAND_SIZE = 16
        private const val ENTRY_SIZE = 24
        private const val BLOB_SIZE = 12

        /** Ref stored in a snapshot (for diagnostics), or null if the bytes are not an AC snapshot. */
        fun snapshotRef(snapshot: ByteArray): String? = try {
            Snapshot.ref(snapshot)
        } catch (e: AcDataException) {
            null
        }
    }
}

/**
 * Snapshot format: "IACS", u8 version, u8 flags (0), string ref (varint length + UTF-8),
 * u32 LE crc32 of the payload, varint payload length, payload = the code set's raw-deflate blob
 * exactly as stored in the pack.
 *  - v1: payload versions 1-2 without a power-on frame;
 *  - v2: same layout; the payload may carry a separate power-on frame (table flags bit 1), and may be
 *    payload version 3 (a table with frames outside its states: a separate swing, stateless keys).
 * Readers accept every version up to [VERSION]; future versions must keep reading v1 and v2.
 *
 * A code set's ref ends in a hash of what it transmits for its states, so a snapshot of the same ref
 * taken from a later pack holds the same states; it may hold more outside them (the swing frames LG
 * code sets gained), which is why the app renews saved snapshots from the pack after an update.
 */
internal object Snapshot {
    const val VERSION = 2

    fun write(ref: String, blob: ByteArray): ByteArray {
        val refBytes = ref.toByteArray(Charsets.UTF_8)
        val out = java.io.ByteArrayOutputStream(blob.size + refBytes.size + 16)
        out.write(byteArrayOf('I'.code.toByte(), 'A'.code.toByte(), 'C'.code.toByte(), 'S'.code.toByte(), VERSION.toByte(), 0))
        writeVarint(out, refBytes.size)
        out.write(refBytes)
        val crc = Codec.crc32(blob)
        out.write(byteArrayOf(crc.toByte(), (crc shr 8).toByte(), (crc shr 16).toByte(), (crc shr 24).toByte()))
        writeVarint(out, blob.size)
        out.write(blob)
        return out.toByteArray()
    }

    private fun header(snapshot: ByteArray): ByteReader {
        if (snapshot.size < 6 || snapshot[0] != 'I'.code.toByte() || snapshot[1] != 'A'.code.toByte() ||
            snapshot[2] != 'C'.code.toByte() || snapshot[3] != 'S'.code.toByte()
        ) throw AcDataException("not an AC snapshot")
        val r = ByteReader(snapshot, 4)
        val version = r.u8()
        if (version < 1 || version > VERSION) throw AcDataException("unsupported AC snapshot version $version")
        r.u8()
        return r
    }

    fun ref(snapshot: ByteArray): String = header(snapshot).string()

    fun read(snapshot: ByteArray): RemoteDefinition {
        val r = header(snapshot)
        r.string()
        val crc = r.u32le()
        val blob = r.bytes(r.varint())
        if (Codec.crc32(blob) != crc) throw AcDataException("AC snapshot corrupt (checksum)")
        return Payload.decode(Codec.inflate(blob))
    }

    private fun writeVarint(out: java.io.ByteArrayOutputStream, value: Int) {
        var v = value
        while (true) {
            val b = v and 0x7F
            v = v ushr 7
            if (v != 0) {
                out.write(b or 0x80)
            } else {
                out.write(b)
                return
            }
        }
    }
}
