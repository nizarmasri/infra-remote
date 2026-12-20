package app.infra.lib.buttons

import app.infra.core.Brand
import app.infra.core.ButtonRemote
import app.infra.core.CodesetInfo
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.IrLibrary
import app.infra.core.Keys
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import app.infra.core.RemoteDefinition
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * The bundled library of button-style remotes (TVs, set-top boxes and players, projectors, audio,
 * fans), read lazily from `buttons.pack`.
 *
 * [pack] holds the whole pack (on Android a memory-mapped asset). It is treated as read-only and
 * never modified; the library keeps its own view of it, so callers may keep using their buffer.
 * Construction only parses the header; brand lists are built on first use and cached. All methods are
 * thread safe. A malformed pack makes the affected call throw [CorruptPackException].
 */
class ButtonLibrary(pack: ByteBuffer) : IrLibrary {

    private val data = PackData(pack)

    private class Category(
        val firstBrand: Int,
        val brandCount: Int,
        val firstCodeset: Int,
        val codesetCount: Int,
        val firstRef: Int,
        val refCount: Int,
    )

    private val cats: Map<DeviceCategory, Category>

    init {
        val (off, len) = data.section("CATS")
        val n = data.u32(off)
        if (4L + n.toLong() * PackData.CAT_SIZE > len) PackData.fail("CATS count $n too large")
        val brandRecords = data.section("BRND")[1] / PackData.BRAND_SIZE
        val setRecords = data.section("CSET")[1] / PackData.CSET_SIZE
        val refRecords = data.section("REFS")[1] / PackData.REF_SIZE
        val map = LinkedHashMap<DeviceCategory, Category>()
        for (i in 0 until n) {
            val at = off + 4 + i * PackData.CAT_SIZE
            val c = Category(
                data.u32(at + 4), data.u32(at + 8), data.u32(at + 12),
                data.u32(at + 16), data.u32(at + 20), data.u32(at + 24),
            )
            if (c.firstBrand.toLong() + c.brandCount > brandRecords ||
                c.firstCodeset.toLong() + c.codesetCount > setRecords ||
                c.firstRef.toLong() + c.refCount > refRecords
            ) PackData.fail("category $i out of bounds")
            val category = DeviceCategory.fromId(data.string(data.u32(at))) ?: continue
            if (category == DeviceCategory.AC || c.brandCount == 0) continue
            map[category] = c
        }
        cats = map
    }

    private val keyTable: List<String> by lazy { data.stringTable("KEYS") }
    private val protocolTable: List<String> by lazy { data.stringTable("PROT") }
    private val paramTable: List<String> by lazy { data.stringTable("PNAM") }

    private class BrandIndex(val brands: List<Brand>, val records: Map<String, Int>)

    private val brandCache = ConcurrentHashMap<DeviceCategory, BrandIndex>()

    override val categories: List<DeviceCategory> =
        DeviceCategory.entries.filter { it in cats }

    override fun brands(category: DeviceCategory): List<Brand> = brandIndex(category)?.brands ?: emptyList()

    private fun brandIndex(category: DeviceCategory): BrandIndex? {
        val c = cats[category] ?: return null
        brandCache[category]?.let { return it }
        val (off, _) = data.section("BRND")
        val list = ArrayList<Brand>(c.brandCount)
        val records = HashMap<String, Int>(c.brandCount * 2)
        for (i in 0 until c.brandCount) {
            val rec = c.firstBrand + i
            val at = off + rec * PackData.BRAND_SIZE
            val id = data.string(data.u32(at))
            val first = data.u32(at + 12)
            val count = data.u32(at + 16)
            if (first < c.firstCodeset || first.toLong() + count > c.firstCodeset.toLong() + c.codesetCount) {
                PackData.fail("brand $id code sets out of category range")
            }
            list += Brand(id, data.string(data.u32(at + 4)), data.i32(at + 8), count)
            records[id] = rec
        }
        val index = BrandIndex(java.util.Collections.unmodifiableList(list), records)
        return brandCache.putIfAbsent(category, index) ?: index
    }

    override fun codesets(category: DeviceCategory, brandId: String): List<CodesetInfo> {
        val index = brandIndex(category) ?: return emptyList()
        val rec = index.records[brandId] ?: return emptyList()
        val at = data.section("BRND")[0] + rec * PackData.BRAND_SIZE
        val first = data.u32(at + 12)
        val count = data.u32(at + 16)
        return List(count) { codesetInfo(first + it) }
    }

    private fun codesetRecord(index: Int): Int = data.section("CSET")[0] + index * PackData.CSET_SIZE

    private fun codesetInfo(index: Int): CodesetInfo {
        val at = codesetRecord(index)
        val (mo, ml) = data.section("MODL")
        val modelsOffset = data.u32(at + 4)
        if (modelsOffset >= ml) PackData.fail("models offset out of bounds")
        val cur = data.cursor(mo + modelsOffset, mo + ml)
        val n = cur.varInt(cur.remaining)
        val models = List(n) { data.string(cur.varInt()) }
        return CodesetInfo(
            ref = refString(data.raw32(at + 24), data.raw32(at + 28)),
            title = data.string(data.u32(at)),
            models = models,
            keyCount = data.u16(at + 16),
            stateful = false,
        )
    }

    override fun load(category: DeviceCategory, ref: String): RemoteDefinition =
        ButtonRemote(readButtons(findCodeset(category, ref)))

    override fun snapshot(category: DeviceCategory, ref: String): ByteArray {
        val index = findCodeset(category, ref)
        return Snapshots.encode(category, ref, readButtons(index))
    }

    override fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition =
        Snapshots.decode(category, snapshot)

    /** Binary search of the category's sorted ref index; throws [NoSuchElementException] if absent. */
    private fun findCodeset(category: DeviceCategory, ref: String): Int {
        val c = cats[category] ?: throw NoSuchElementException("No ${category.id} code sets in this library")
        val value = parseRef(ref) ?: throw NoSuchElementException("Unknown code set $ref")
        val base = data.section("REFS")[0] + c.firstRef * PackData.REF_SIZE
        var lo = 0
        var hi = c.refCount - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val at = base + mid * PackData.REF_SIZE
            val v = (data.raw32(at) shl 32) or data.raw32(at + 4)
            when {
                v < value -> lo = mid + 1
                v > value -> hi = mid - 1
                else -> {
                    val index = data.u32(at + 8)
                    if (index < c.firstCodeset || index >= c.firstCodeset + c.codesetCount) {
                        PackData.fail("ref index points outside category")
                    }
                    return index
                }
            }
        }
        throw NoSuchElementException("Unknown code set $ref")
    }

    private fun readButtons(index: Int): List<RemoteButton> {
        val at = codesetRecord(index)
        val (bo, bl) = data.section("BODY")
        val off = data.u32(at + 8)
        val len = data.u32(at + 12)
        if (off.toLong() + len > bl) PackData.fail("code set body out of bounds")
        val cur = data.cursor(bo + off, bo + off + len)
        val keysTable = keyTable
        val protocols = protocolTable
        val params = paramTable
        val nBases = cur.varInt(cur.remaining)
        val baseProtocol = arrayOfNulls<String>(nBases)
        val baseParams = arrayOfNulls<Map<String, Long>>(nBases)
        for (b in 0 until nBases) {
            val p = cur.varInt(protocols.size - 1)
            val np = cur.varInt(cur.remaining)
            val m = LinkedHashMap<String, Long>(np + 2)
            repeat(np) {
                val name = params[cur.varInt(params.size - 1)]
                m[name] = cur.varLong()
            }
            baseProtocol[b] = protocols[p]
            baseParams[b] = m
        }
        val symbols = if (data.version >= 2) IntArray(cur.varInt(minOf(cur.remaining, 256))) { cur.varInt(MAX_DURATION) } else EMPTY
        val n = cur.varInt(cur.remaining)
        val buttons = ArrayList<RemoteButton>(n)
        repeat(n) {
            val kref = cur.varInt()
            val keyIndex = (kref ushr 1) - 1
            val key = if (keyIndex < 0) "" else keysTable.getOrNull(keyIndex) ?: PackData.fail("key index out of range")
            val label = if (kref and 1 == 1) data.string(cur.varInt()) else Keys.label(key) ?: key
            val cref = cur.varInt(nBases)
            val command: IrCommand = if (cref < nBases) {
                val f = cur.varLong()
                val m = LinkedHashMap(baseParams[cref]!!)
                if (f > 0) m["F"] = f - 1
                ProtocolCommand(baseProtocol[cref]!!, m)
            } else {
                readRaw(cur, symbols)
            }
            buttons += RemoteButton(key, label, command)
        }
        if (cur.remaining != 0) PackData.fail("trailing bytes in code set body")
        return buttons
    }

    private fun readRaw(cur: Cursor, symbols: IntArray): RawCommand {
        val carrier = cur.varInt(MAX_CARRIER)
        val firstLen = cur.varInt(MAX_PATTERN)
        val mode = cur.varInt(2)
        val repeatLen = if (mode == 2) cur.varInt(MAX_PATTERN) else 0
        val encoding = if (data.version >= 2) cur.varInt(2) else 0
        val stream = IntArray(firstLen + repeatLen)
        when (encoding) {
            0 -> for (i in stream.indices) stream[i] = cur.varInt(MAX_DURATION)
            1 -> {
                var b = 0
                for (i in stream.indices) {
                    if (i % 2 == 0) b = cur.byte()
                    val s = if (i % 2 == 0) b and 0xF else b ushr 4
                    stream[i] = symbols.getOrElse(s) { PackData.fail("raw symbol $s out of range") }
                }
            }
            else -> for (i in stream.indices) {
                val s = cur.byte()
                stream[i] = symbols.getOrElse(s) { PackData.fail("raw symbol $s out of range") }
            }
        }
        val first = stream.copyOfRange(0, firstLen)
        val repeat = when (mode) {
            1 -> first
            2 -> stream.copyOfRange(firstLen, stream.size)
            else -> null
        }
        if (first.isEmpty() || first.size % 2 != 0 || (repeat != null && (repeat.isEmpty() || repeat.size % 2 != 0))) {
            PackData.fail("raw pattern has an odd or empty length")
        }
        return RawCommand(carrier, first, repeat)
    }

    internal companion object {
        const val MAX_CARRIER = 1_000_000
        const val MAX_DURATION = 2_000_000
        const val MAX_PATTERN = 8192
        private val EMPTY = IntArray(0)

        fun refString(high: Long, low: Long): String {
            val v = (high shl 32) or low
            val s = java.lang.Long.toHexString(v)
            return if (s.length >= 12) s else "0".repeat(12 - s.length) + s
        }

        fun parseRef(ref: String): Long? {
            if (ref.length != 12) return null
            var v = 0L
            for (ch in ref) {
                val d = Character.digit(ch, 16)
                if (d < 0) return null
                v = (v shl 4) or d.toLong()
            }
            return v
        }
    }
}
