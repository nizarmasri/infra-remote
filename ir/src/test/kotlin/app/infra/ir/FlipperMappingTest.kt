package app.infra.ir

import app.infra.core.ProtocolCommand
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/**
 * Verifies the Flipper -> Infra formulas of IMPORT_MAPPING.md section 2. For each Flipper protocol
 * this re-implements the Flipper firmware's data[] packing (protocol-reference.md section 5: fields
 * packed into a buffer sent LSB first, or MSB first for RC5/RC6) to get the bits Flipper puts on air,
 * maps (address, command) with the documented formula, renders that with the production encoder,
 * decodes the bits back out of the rendered pattern, and requires the same bit sequence.
 */
class FlipperMappingTest {

    private fun lsbBits(data: Long, n: Int) = (0 until n).map { ((data shr it) and 1L).toInt() }
    private fun msbBits(v: Long, n: Int) = (n - 1 downTo 0).map { ((v shr it) and 1L).toInt() }
    private fun rev(v: Long, n: Int): Long = (0 until n).fold(0L) { acc, i -> acc or (((v shr i) and 1L) shl (n - 1 - i)) }

    /** Pulse-distance decoder: skips the lead-in pair, stops at the first long gap. */
    private fun pdBits(p: IntArray, threshold: Int): List<Int> {
        val out = ArrayList<Int>()
        var i = 2
        while (i + 1 < p.size && p[i + 1] < 6000) {
            out += if (p[i + 1] > threshold) 1 else 0
            i += 2
        }
        return out
    }

    /** Sony pulse-width decoder for the first frame of [n] bits. */
    private fun sonyBits(p: IntArray, n: Int) = (0 until n).map { if (p[2 + 2 * it] > 900) 1 else 0 }

    /** Expands a pattern into half-bit levels of [half] us (true = ON). */
    private fun levels(p: IntArray, half: Double, limit: Int): List<Boolean> {
        val out = ArrayList<Boolean>()
        for ((i, d) in p.withIndex()) {
            val n = Math.round(d / half).toInt()
            repeat(minOf(n, limit)) { out += i % 2 == 0 }
            if (out.size >= limit) break
        }
        return out
    }

    private fun check(name: String, expectedAir: List<Int>, cmd: ProtocolCommand, decode: (IntArray) -> List<Int>) {
        val t = Encoders.default.encode(cmd, 0)
        assertEquals("$name -> $cmd", expectedAir, decode(t.first))
    }

    private val rnd = Random(7)

    @Test
    fun nec() = repeat(300) {
        val a = rnd.nextLong(256); val c = rnd.nextLong(256)
        val data = a or ((a.inv() and 0xFF) shl 8) or (c shl 16) or ((c.inv() and 0xFF) shl 24)
        check("NEC $a $c", lsbBits(data, 32), ProtocolCommand("NEC1", mapOf("D" to a, "F" to c))) { pdBits(it, 1100) }
    }

    @Test
    fun necExt() = repeat(300) {
        val a = rnd.nextLong(65536); val c = rnd.nextLong(65536)
        val data = a or (c shl 16)
        val cmd = ProtocolCommand("NEC1-f16", mapOf("D" to (a and 0xFF), "S" to (a shr 8), "F" to (c and 0xFF), "E" to (c shr 8)))
        check("NECext $a $c", lsbBits(data, 32), cmd) { pdBits(it, 1100) }
        if ((c shr 8) == (c.inv() and 0xFF)) {
            val alt = ProtocolCommand("NEC1", mapOf("D" to (a and 0xFF), "S" to (a shr 8), "F" to (c and 0xFF)))
            check("NECext as NEC1", lsbBits(data, 32), alt) { pdBits(it, 1100) }
        }
    }

    @Test
    fun nec42() = repeat(300) {
        val a = rnd.nextLong(8192); val c = rnd.nextLong(256)
        val data = a or ((a.inv() and 0x1FFF) shl 13) or (c shl 26) or ((c.inv() and 0xFF) shl 34)
        val cmd = ProtocolCommand("Aiwa", mapOf("D" to (a and 0xFF), "S" to ((a shr 8) and 0x1F), "F" to c))
        check("NEC42 $a $c", lsbBits(data, 42), cmd) { pdBits(it, 1100) }
    }

    @Test
    fun samsung32() = repeat(300) {
        val a = rnd.nextLong(256); val c = rnd.nextLong(256)
        val data = a or (a shl 8) or (c shl 16) or ((c.inv() and 0xFF) shl 24)
        check("Samsung32 $a $c", lsbBits(data, 32), ProtocolCommand("NECx2", mapOf("D" to a, "S" to a, "F" to c))) { pdBits(it, 1100) }
    }

    @Test
    fun sirc() = repeat(300) {
        val c = rnd.nextLong(128)
        val a12 = rnd.nextLong(32)
        check("SIRC", lsbBits(c or (a12 shl 7), 12), ProtocolCommand("Sony12", mapOf("D" to a12, "F" to c))) { sonyBits(it, 12) }
        val a15 = rnd.nextLong(256)
        check("SIRC15", lsbBits(c or (a15 shl 7), 15), ProtocolCommand("Sony15", mapOf("D" to a15, "F" to c))) { sonyBits(it, 15) }
        val a20 = rnd.nextLong(8192)
        check("SIRC20", lsbBits(c or (a20 shl 7), 20),
            ProtocolCommand("Sony20", mapOf("D" to (a20 and 0x1F), "S" to ((a20 shr 5) and 0xFF), "F" to c))) { sonyBits(it, 20) }
    }

    @Test
    fun rc5AndRc5x() = repeat(300) {
        val a = rnd.nextLong(32); val c = rnd.nextLong(64)
        // Flipper: start 1, second start (1 RC5, 0 RC5X), toggle (0 on the first press), address, command, MSB first.
        fun air(second: Int) = listOf(1, second, 0) + msbBits(a, 5) + msbBits(c, 6)
        val decode = { p: IntArray ->
            val lv = listOf(false) + levels(p, 889.0, 27) // the dropped leading half of the start bit
            (0 until 14).map { if (!lv[2 * it] && lv[2 * it + 1]) 1 else 0 }
        }
        check("RC5", air(1), ProtocolCommand("RC5", mapOf("D" to a, "F" to c)), decode)
        check("RC5X", air(0), ProtocolCommand("RC5", mapOf("D" to a, "F" to c + 64)), decode)
    }

    @Test
    fun rc6() = repeat(300) {
        val a = rnd.nextLong(256); val c = rnd.nextLong(256)
        val air = listOf(1, 0, 0, 0, 0) + msbBits(a, 8) + msbBits(c, 8)
        check("RC6", air, ProtocolCommand("RC6", mapOf("D" to a, "F" to c))) { p ->
            val lv = levels(p, 444.0, 200).drop(8) // lead-in 6 + 2 units
            val bits = ArrayList<Int>()
            var i = 0
            for (b in 0 until 21) {
                val w = if (b == 4) 2 else 1 // toggle bit is double length
                bits += if (lv[i]) 1 else 0 // RC6: 1 = ON then OFF
                i += 2 * w
            }
            bits
        }
    }

    @Test
    fun rca() = repeat(300) {
        val a = rnd.nextLong(16); val c = rnd.nextLong(256)
        val data = a or (c shl 4) or ((a.inv() and 0xF) shl 12) or ((c.inv() and 0xFF) shl 16)
        check("RCA $a $c", lsbBits(data, 24), ProtocolCommand("RCA-38", mapOf("D" to rev(a, 4), "F" to rev(c, 8)))) { pdBits(it, 1400) }
    }

    @Test
    fun pioneer() = repeat(300) {
        val a = rnd.nextLong(256); val c = rnd.nextLong(256)
        val data = a or ((a.inv() and 0xFF) shl 8) or (c shl 16) or ((c.inv() and 0xFF) shl 24)
        check("Pioneer", lsbBits(data, 32), ProtocolCommand("Pioneer", mapOf("D" to a, "F" to c))) { pdBits(it, 1100) }
    }

    /** Flipper's Kaseikyo packing, then the vendor routing of IMPORT_MAPPING.md 2.1. */
    @Test
    fun kaseikyo() {
        val vendors = listOf(0x2002L, 0x3254L, 0x0103L, 0x2112L /* X = 0 generic */)
        for (vendor in vendors) repeat(300) {
            val g1 = rnd.nextLong(16); val g2 = rnd.nextLong(16); val id = rnd.nextLong(4); val c = rnd.nextLong(1024)
            val m = vendor and 0xFF; val n = vendor shr 8
            val x = ((m xor n) xor ((m xor n) shr 4)) and 0xF
            if (vendor == 0x2112L) assertEquals(0L, x)
            val d = longArrayOf(m, n, x or (g1 shl 4), g2 or ((c and 0xF) shl 4), ((id shl 6) or (c shr 4)) and 0xFF, 0)
            d[5] = d[2] xor d[3] xor d[4]
            val air = d.flatMap { lsbBits(it, 8) }
            val b2 = d[2]; val b3 = d[3]; val b4 = d[4]
            val cmd = when (vendor) {
                0x2002L -> ProtocolCommand("Panasonic", mapOf("D" to b2, "S" to b3, "F" to b4))
                0x3254L -> ProtocolCommand("Denon-K", mapOf("D" to g1, "S" to g2, "F" to (c or (id shl 10))))
                0x0103L -> ProtocolCommand("JVC-48", mapOf("D" to b2, "S" to b3, "F" to b4))
                else -> ProtocolCommand("Kaseikyo", mapOf("M" to m, "N" to n, "D" to g1, "S" to b3, "F" to b4, "E" to ((b3 xor b4) and 0xF)))
            }
            check("Kaseikyo vendor=${vendor.toString(16)}", air, cmd) { pdBits(it, 900) }
        }
    }

    /** Why other vendors with a non-zero parity nibble must stay raw: IRP Kaseikyo cannot match. */
    @Test
    fun kaseikyoNonZeroParityCannotBeExpressed() {
        val m = 0x34L; val n = 0x12L // vendor 0x1234, parity nibble 4
        val g1 = 3L; val g2 = 5L; val c = 100L
        val x = ((m xor n) xor ((m xor n) shr 4)) and 0xF
        val d = longArrayOf(m, n, x or (g1 shl 4), g2 or ((c and 0xF) shl 4), (c shr 4) and 0xFF, 0)
        d[5] = d[2] xor d[3] xor d[4]
        val air = d.flatMap { lsbBits(it, 8) }
        for (e in 0L..15L) {
            val t = Encoders.default.encode(ProtocolCommand("Kaseikyo", mapOf("M" to m, "N" to n, "D" to g1, "S" to d[3], "F" to d[4], "E" to e)), 0)
            org.junit.Assert.assertNotEquals(air, pdBits(t.first, 900))
        }
    }

    /** The worked examples table of IMPORT_MAPPING.md 2.2, via the same formulas. */
    @Test
    fun workedExamples() {
        fun enc(p: String, vararg kv: Pair<String, Long>) = Encoders.default.encode(ProtocolCommand(p, mapOf(*kv)), 0).first
        // Panasonic Netflix: 89 02 20 03 / 20 03 -> Panasonic {128, 9, 242}; on air 02 20 80 09 F2 7B.
        assertEquals(listOf(0x02L, 0x20, 0x80, 0x09, 0xF2, 0x7B).flatMap { lsbBits(it, 8) }, pdBits(enc("Panasonic", "D" to 128, "S" to 9, "F" to 242), 900))
        // Denon POWER: 51 54 32 01 / 03 -> Denon-K {5, 1, 1027}; bytes 54 32 50 31 40 21.
        assertEquals(listOf(0x54L, 0x32, 0x50, 0x31, 0x40, 0x21).flatMap { lsbBits(it, 8) }, pdBits(enc("Denon-K", "D" to 5, "S" to 1, "F" to 1027), 900))
        // JVC Power: 2A 03 01 00 / 01 01 -> JVC-48 {34, 26, 16}; bytes 03 01 22 1A 10 28.
        assertEquals(listOf(0x03L, 0x01, 0x22, 0x1A, 0x10, 0x28).flatMap { lsbBits(it, 8) }, pdBits(enc("JVC-48", "D" to 34, "S" to 26, "F" to 16), 900))
        // Apple remote NECext EE 87 / 5D AA -> NEC1-f16 {238, 135, 93, 170}.
        assertEquals(listOf(0xEEL, 0x87, 0x5D, 0xAA).flatMap { lsbBits(it, 8) }, pdBits(enc("NEC1-f16", "D" to 238, "S" to 135, "F" to 93, "E" to 170), 1100))
        // TCL power RCA 0F / 54 -> RCA-38 {15, 42}.
        val rcaData = 0xFL or (0x54L shl 4) or (0L shl 12) or ((0x54L.inv() and 0xFF) shl 16)
        assertEquals(lsbBits(rcaData, 24), pdBits(enc("RCA-38", "D" to 15, "F" to 42), 1400))
        // SIRC20 3A 0A / 1A -> Sony20 {26, 81, 26}.
        assertEquals(lsbBits(0x1AL or (0x0A3AL shl 7), 20), sonyBits(enc("Sony20", "D" to 26, "S" to 81, "F" to 26), 20))
    }
}
