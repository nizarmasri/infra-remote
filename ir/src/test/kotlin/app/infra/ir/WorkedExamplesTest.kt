package app.infra.ir

import app.infra.ir.TestUtil.encode
import app.infra.ir.TestUtil.total
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The worked examples of docs/research/protocol-reference.md section 2, reproduced exactly. */
class WorkedExamplesTest {

    @Test
    fun nec1LgPower() {
        // 2.7: NEC1 D=4 S=-1(251) F=8.
        val t = encode("NEC1", "D" to 4, "F" to 8)
        assertEquals(38400, t.carrierHz)
        val expected = ArrayList<Int>()
        expected += 9024; expected += 4512
        fun byte(v: Int) = (0 until 8).forEach { i -> expected += 564; expected += if ((v shr i) and 1 == 1) 1692 else 564 }
        byte(4); byte(251); byte(8); byte(0xF7)
        expected += 564; expected += 39756
        // A press sends the frame plus one ditto (consumerir-notes section 7 item 9).
        assertArrayEquals(expected.toIntArray() + intArrayOf(9024, 2256, 564, 96156), t.first)
        assertEquals(216000L, t.first.total())
        assertArrayEquals(intArrayOf(9024, 2256, 564, 96156), t.repeat)
    }

    @Test
    fun rc5PhilipsStandby() {
        // 2.8: RC5 D=0 F=12 T=0: bits 1 1 0 00000 001100, bi-phase 889 us, leading gap dropped, 114 ms.
        val t = encode("RC5", "D" to 0, "F" to 12, press = 0)
        assertEquals(36000, t.carrierHz)
        val bits = "11000000001100"
        val halves = ArrayList<Pair<Boolean, Int>>() // (on, us)
        for (b in bits) if (b == '1') { halves += false to 889; halves += true to 889 } else { halves += true to 889; halves += false to 889 }
        val merged = ArrayList<Int>()
        var lastOn: Boolean? = null
        var leading = 0
        for ((on, d) in halves) {
            if (merged.isEmpty() && !on) { leading += d; continue }
            if (on == lastOn) merged[merged.size - 1] += d else merged += d
            lastOn = on
        }
        val sum = merged.sum() + leading
        if (lastOn == true) merged += 114000 - sum + leading else merged[merged.size - 1] += 114000 - sum + leading
        val frame = merged.toIntArray()
        assertArrayEquals(frame + frame, t.first) // a press sends the frame twice, same toggle
        assertArrayEquals(frame, t.repeat) // RC5 repeats the whole frame, same toggle
        assertEquals(114000L, t.repeat!!.total())
        // The next press flips the toggle (third bit).
        val t2 = encode("RC5", "D" to 0, "F" to 12, press = 1)
        assertEquals(false, t.first.contentEquals(t2.first))
    }

    @Test
    fun sony12Power() {
        // 2.9: Sony12 D=1 F=21: +2400 -600, F lsb first (1,0,1,0,1,0,0), D (1,0,0,0,0), pad to 45 ms; x3.
        val t = encode("Sony12", "D" to 1, "F" to 21)
        assertEquals(40000, t.carrierHz)
        val frame = ArrayList<Int>()
        frame += 2400; frame += 600
        for (b in listOf(1, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 0)) { frame += if (b == 1) 1200 else 600; frame += 600 }
        frame[frame.size - 1] = 45000 - frame.dropLast(1).sum()
        val f = frame.toIntArray()
        assertArrayEquals(f + f + f, t.first)
        assertArrayEquals(f, t.repeat)
    }

    @Test
    fun aliasesRenderLikeCanonical() {
        val a = encode("NEC", "D" to 4, "F" to 8)
        val b = encode("NEC1", "D" to 4, "F" to 8)
        assertArrayEquals(b.first, a.first)
        val y = encode("NEC1-y2", "D" to 122, "F" to 30)
        val y2 = encode("NEC1-Yamaha", "D" to 122, "F" to 30, "Y" to 2)
        assertArrayEquals(y2.first, y.first)
        val tv = encode("Tivo unit=3", "D" to 133, "S" to 48, "F" to 7)
        val tv2 = encode("Tivo", "D" to 133, "S" to 48, "F" to 7, "U" to 3)
        assertArrayEquals(tv2.first, tv.first)
    }

    @Test
    fun noRepeatProtocolHasNullRepeat() {
        assertNull(encode("Sony8", "F" to 5).repeat)
    }
}
