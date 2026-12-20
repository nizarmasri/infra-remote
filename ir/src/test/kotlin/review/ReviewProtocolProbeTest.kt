package review

import app.infra.core.ProtocolCommand
import app.infra.ir.Encoders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Reviewer's independent hand computations of `first` / `repeat` for the protocols that matter most
 * (written from the IRP strings in docs/research/IrpProtocols.xml, not from the encoder's code).
 */
class ReviewProtocolProbeTest {

    /** Builds a pattern from signed durations (+ on, - off), merging same-level neighbours. */
    private class B {
        val d = ArrayList<Double>()
        private var leading = 0.0
        fun on(us: Double) { if (d.size % 2 == 0) d += us else d[d.size - 1] += us }
        fun off(us: Double) { if (d.isEmpty()) leading += us else if (d.size % 2 == 1) d += us else d[d.size - 1] += us }
        fun total() = d.sum() + leading
        fun padTo(us: Double) { off(us - total()) }
        fun frame(): DoubleArray { val out = d.toDoubleArray(); out[out.size - 1] += leading; return out }
    }

    private fun lsb(v: Long, n: Int) = (0 until n).map { (v shr it) and 1L }
    private fun msb(v: Long, n: Int) = (n - 1 downTo 0).map { (v shr it) and 1L }

    private fun check(name: String, expected: List<DoubleArray>, actual: IntArray) {
        val exp = expected.flatMap { it.toList() }
        assertEquals("$name length (exp $exp)\nact ${actual.toList()}", exp.size, actual.size)
        for (i in exp.indices) assertTrue("$name[$i]: exp ${exp[i]} act ${actual[i]}", abs(exp[i] - actual[i]) <= 1.5)
    }

    @Test
    fun nec1() {
        val u = 564.0
        val d = 4L; val s = 255L - d; val f = 8L
        val frame = B().apply {
            on(16 * u); off(8 * u)
            for (bit in lsb(d, 8) + lsb(s, 8) + lsb(f, 8) + lsb(f.inv() and 0xFF, 8)) { on(u); off(if (bit == 1L) 3 * u else u) }
            on(u); padTo(108_000.0)
        }.frame()
        val ditto = B().apply { on(16 * u); off(4 * u); on(u); padTo(108_000.0) }.frame()
        val tx = Encoders.default.encode(ProtocolCommand("NEC1", mapOf("D" to d, "F" to f)), 0)
        assertEquals(38400, tx.carrierHz)
        check("NEC1 first", listOf(frame, ditto), tx.first) // frame + 1 ditto (notes 2.7 / 7.9)
        check("NEC1 repeat", listOf(ditto), tx.repeat!!)
    }

    @Test
    fun necx2() {
        val u = 564.0
        val d = 7L; val s = 7L; val f = 2L // Samsung-style: S == D
        val frame = B().apply {
            on(8 * u); off(8 * u)
            for (bit in lsb(d, 8) + lsb(s, 8) + lsb(f, 8) + lsb(f.inv() and 0xFF, 8)) { on(u); off(if (bit == 1L) 3 * u else u) }
            on(u); padTo(108_000.0)
        }.frame()
        val tx = Encoders.default.encode(ProtocolCommand("NECx2", mapOf("D" to d, "S" to s, "F" to f)), 0)
        check("NECx2 first", listOf(frame, frame), tx.first)
        check("NECx2 repeat", listOf(frame), tx.repeat!!)
    }

    @Test
    fun sony12_15_20() {
        val u = 600.0
        fun sony(vararg fields: Pair<Long, Int>): DoubleArray = B().apply {
            on(4 * u); off(u)
            for ((v, n) in fields) for (bit in lsb(v, n)) { on(if (bit == 1L) 2 * u else u); off(u) }
            padTo(45_000.0)
        }.frame()
        val f12 = sony(19L to 7, 1L to 5)
        val t12 = Encoders.default.encode(ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L)), 0)
        assertEquals(40000, t12.carrierHz)
        check("Sony12 first", listOf(f12, f12, f12), t12.first)
        check("Sony12 repeat", listOf(f12), t12.repeat!!)
        val f15 = sony(21L to 7, 164L to 8)
        check("Sony15 first", listOf(f15, f15, f15), Encoders.default.encode(ProtocolCommand("Sony15", mapOf("D" to 164L, "F" to 21L)), 0).first)
        val f20 = sony(57L to 7, 26L to 5, 73L to 8)
        check("Sony20 first", listOf(f20, f20, f20), Encoders.default.encode(ProtocolCommand("Sony20", mapOf("D" to 26L, "S" to 73L, "F" to 57L)), 0).first)
    }

    @Test
    fun rc5ToggleAndFrames() {
        val u = 889.0
        fun rc5(d: Long, f: Long, t: Long): DoubleArray = B().apply {
            on(u) // second half of start bit S1 (the first half is silent)
            val bits = listOf(((f shr 6) and 1L) xor 1L, t) + msb(d, 5) + msb(f and 0x3F, 6)
            for (bit in bits) if (bit == 1L) { off(u); on(u) } else { on(u); off(u) }
            padTo(114_000.0)
        }.frame()
        for (press in 0..3) {
            val t = (press % 2).toLong()
            val fr = rc5(5L, 16L, t)
            val tx = Encoders.default.encode(ProtocolCommand("RC5", mapOf("D" to 5L, "F" to 16L)), press)
            assertEquals(36000, tx.carrierHz)
            check("RC5 first press $press", listOf(fr, fr), tx.first) // same toggle twice
            check("RC5 repeat press $press", listOf(fr), tx.repeat!!)
        }
        // F >= 64 (RC5 extended field bit): second start bit becomes 0.
        val fr = rc5(0L, 70L, 0L)
        check("RC5 F=70", listOf(fr, fr), Encoders.default.encode(ProtocolCommand("RC5", mapOf("D" to 0L, "F" to 70L)), 0).first)
    }

    @Test
    fun rc6ToggleAndFrames() {
        val u = 444.0
        fun rc6(d: Long, f: Long, t: Long): DoubleArray = B().apply {
            on(6 * u); off(2 * u)
            on(u); off(u) // start bit 1: <-1,1|1,-1> symbol 1 = +1,-1
            repeat(3) { off(u); on(u) } // mode 000
            if (t == 1L) { on(2 * u); off(2 * u) } else { off(2 * u); on(2 * u) } // double-width trailer
            for (bit in msb(d, 8) + msb(f, 8)) if (bit == 1L) { on(u); off(u) } else { off(u); on(u) }
            padTo(107_000.0)
        }.frame()
        for (press in 0..1) {
            val fr = rc6(4L, 12L, press.toLong())
            val tx = Encoders.default.encode(ProtocolCommand("RC6", mapOf("D" to 4L, "F" to 12L)), press)
            check("RC6 first press $press", listOf(fr, fr), tx.first)
            check("RC6 repeat press $press", listOf(fr), tx.repeat!!)
        }
    }

    @Test
    fun jvc() {
        val u = 527.0
        val lead = B().apply {
            on(16 * u); off(8 * u)
            for (bit in lsb(3L, 8) + lsb(23L, 8)) { on(u); off(if (bit == 1L) 3 * u else u) }
            on(u); padTo(59_080.0)
        }.frame()
        val rep = B().apply {
            for (bit in lsb(3L, 8) + lsb(23L, 8)) { on(u); off(if (bit == 1L) 3 * u else u) }
            on(u); padTo(46_420.0)
        }.frame()
        val tx = Encoders.default.encode(ProtocolCommand("JVC", mapOf("D" to 3L, "F" to 23L)), 0)
        assertEquals(37900, tx.carrierHz)
        check("JVC first", listOf(lead), tx.first) // one lead-in frame for a tap
        check("JVC repeat", listOf(rep), tx.repeat!!)
    }

    @Test
    fun panasonicAndKaseikyo() {
        val u = 432.0
        fun kase(vararg fields: Pair<Long, Int>): DoubleArray = B().apply {
            on(8 * u); off(4 * u)
            for ((v, n) in fields) for (bit in lsb(v, n)) { on(u); off(if (bit == 1L) 3 * u else u) }
            on(u); off(173 * u)
        }.frame()
        val d = 128L; val s = 0L; val f = 61L
        val fr = kase(2L to 8, 32L to 8, d to 8, s to 8, f to 8, (d xor s xor f) to 8)
        val tx = Encoders.default.encode(ProtocolCommand("Panasonic", mapOf("D" to d, "S" to s, "F" to f)), 0)
        assertEquals(37000, tx.carrierHz)
        check("Panasonic first", listOf(fr), tx.first)
        check("Panasonic repeat", listOf(fr), tx.repeat!!)
    }

    @Test
    fun sharpAndDenonTwoHalves() {
        val tx = Encoders.default.encode(ProtocolCommand("Sharp", mapOf("D" to 1L, "F" to 2L)), 0)
        // normal (67 ms) + inverted (67 ms) + normal (67 ms); repeat = inverted + normal.
        assertEquals(201_000L, tx.first.sumOf { it.toLong() })
        assertEquals(134_000L, tx.repeat!!.sumOf { it.toLong() })
        assertNull(Encoders.default.encode(ProtocolCommand("Blaupunkt", mapOf("D" to 1L, "F" to 2L)), 0).repeat)
        assertNotNull(tx.repeat)
    }

    /** Prints the shapes for the review document (no assertions). */
    @Test
    fun printShapes() {
        val cases = listOf(
            ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 8L)),
            ProtocolCommand("NECx2", mapOf("D" to 7L, "S" to 7L, "F" to 2L)),
            ProtocolCommand("Sony12", mapOf("D" to 1L, "F" to 19L)),
            ProtocolCommand("RC5", mapOf("D" to 5L, "F" to 16L)),
            ProtocolCommand("RC6", mapOf("D" to 4L, "F" to 12L)),
            ProtocolCommand("JVC", mapOf("D" to 3L, "F" to 23L)),
            ProtocolCommand("Panasonic", mapOf("D" to 128L, "S" to 0L, "F" to 61L)),
            ProtocolCommand("Kaseikyo", mapOf("M" to 3L, "N" to 1L, "D" to 0L, "S" to 0L, "F" to 1L, "E" to 0L)),
        )
        for (c in cases) {
            val t = Encoders.default.encode(c, 0)
            println("REVIEW-SHAPE $c carrier=${t.carrierHz} first=${t.first.size}e/${t.first.sumOf { it.toLong() }}us repeat=${t.repeat?.size}e/${t.repeat?.sumOf { it.toLong() }}us")
        }
    }
}
