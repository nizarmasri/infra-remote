package app.infra.lib.buttons

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.IrCommand
import app.infra.core.ProtocolCommand
import app.infra.core.RawCommand
import app.infra.core.RemoteButton
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Self-contained, versioned encoding of a button remote, independent of the pack.
 *
 * Version 1:
 *
 *     "IBS" u8 version(1)
 *     string category id, string ref, varint buttonCount
 *     button: string key, string label, u8 kind
 *       kind 0 (protocol): string protocol, varint n, n x {string name, zigzag varint value}
 *       kind 1 (raw): varint carrierHz, varint firstLength, durations, u8 repeatMode
 *                     (0 none, 1 same as first, 2 own), [varint repeatLength, durations]
 *     string = varint byte length + UTF-8 bytes
 *
 * Future versions must keep decoding version 1 (saved remotes outlive app updates).
 */
internal object Snapshots {
    private val MAGIC = byteArrayOf('I'.code.toByte(), 'B'.code.toByte(), 'S'.code.toByte())
    private const val VERSION = 1
    private const val MAX_BUTTONS = 4096
    private const val MAX_PATTERN = ButtonLibrary.MAX_PATTERN

    fun encode(category: DeviceCategory, ref: String, buttons: List<RemoteButton>): ByteArray {
        val out = ByteArrayOutputStream(64 + buttons.size * 12)
        out.write(MAGIC)
        out.write(VERSION)
        out.string(category.id)
        out.string(ref)
        out.varint(buttons.size.toLong())
        for (b in buttons) {
            out.string(b.key)
            out.string(b.label)
            when (val c = b.command) {
                is ProtocolCommand -> {
                    out.write(0)
                    out.string(c.protocol)
                    out.varint(c.params.size.toLong())
                    for ((k, v) in c.params) {
                        out.string(k)
                        out.varint((v shl 1) xor (v shr 63))
                    }
                }
                is RawCommand -> {
                    out.write(1)
                    out.varint(c.carrierHz.toLong())
                    out.varint(c.first.size.toLong())
                    for (v in c.first) out.varint(v.toLong())
                    val r = c.repeat
                    when {
                        r == null -> out.write(0)
                        r === c.first || r.contentEquals(c.first) -> out.write(1)
                        else -> {
                            out.write(2)
                            out.varint(r.size.toLong())
                            for (v in r) out.varint(v.toLong())
                        }
                    }
                }
            }
        }
        return out.toByteArray()
    }

    fun decode(category: DeviceCategory, bytes: ByteArray): ButtonRemote {
        try {
            val cur = Cursor(ByteBuffer.wrap(bytes), 0, bytes.size)
            for (m in MAGIC) if (cur.byte() != (m.toInt() and 0xFF)) bad("not a button-remote snapshot")
            val version = cur.byte()
            if (version != 1) bad("unsupported snapshot version $version")
            val cat = cur.string()
            if (cat != category.id) bad("snapshot is for category $cat, not ${category.id}")
            cur.string() // ref: informational
            val n = cur.varInt(MAX_BUTTONS)
            val buttons = ArrayList<RemoteButton>(n)
            repeat(n) {
                val key = cur.string()
                val label = cur.string()
                val command: IrCommand = when (cur.byte()) {
                    0 -> {
                        val protocol = cur.string()
                        val np = cur.varInt(64)
                        val params = LinkedHashMap<String, Long>(np + 1)
                        repeat(np) {
                            val name = cur.string()
                            val z = cur.varLong()
                            params[name] = (z ushr 1) xor -(z and 1)
                        }
                        ProtocolCommand(protocol, params)
                    }
                    1 -> {
                        val carrier = cur.varInt(ButtonLibrary.MAX_CARRIER)
                        val first = IntArray(cur.varInt(MAX_PATTERN)) { cur.varInt(ButtonLibrary.MAX_DURATION) }
                        val repeat = when (cur.byte()) {
                            0 -> null
                            1 -> first
                            2 -> IntArray(cur.varInt(MAX_PATTERN)) { cur.varInt(ButtonLibrary.MAX_DURATION) }
                            else -> bad("bad repeat mode")
                        }
                        RawCommand(carrier, first, repeat)
                    }
                    else -> bad("bad command kind")
                }
                buttons += RemoteButton(key, label, command)
            }
            if (cur.remaining != 0) bad("trailing bytes in snapshot")
            return ButtonRemote(buttons)
        } catch (e: CorruptPackException) {
            throw IllegalArgumentException("Corrupt snapshot: ${e.message}", e)
        }
    }

    private fun bad(message: String): Nothing = throw IllegalArgumentException(message)

    private fun Cursor.string(): String {
        val n = varInt(remaining)
        val b = ByteArray(n) { byte().toByte() }
        return String(b, Charsets.UTF_8)
    }

    private fun ByteArrayOutputStream.varint(value: Long) {
        var v = value
        while (true) {
            val b = (v and 0x7F).toInt()
            v = v ushr 7
            if (v == 0L) {
                write(b)
                return
            }
            write(b or 0x80)
        }
    }

    private fun ByteArrayOutputStream.string(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        varint(b.size.toLong())
        write(b)
    }
}
