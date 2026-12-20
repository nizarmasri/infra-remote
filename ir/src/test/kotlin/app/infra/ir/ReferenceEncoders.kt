package app.infra.ir

/**
 * Hand-written, imperative reference encoders, one per protocol, written from the protocol
 * descriptions (protocol-reference.md, IrpProtocols.xml prose and IRP read by a human), sharing no
 * code with the production IRP interpreter. Used by [ReferenceComparisonTest] to confirm the
 * interpreter's output for randomised parameters.
 *
 * Conventions (documented production behaviour): a frame starts with ON (a leading OFF is moved to
 * the end of the frame); `first` = what one tap sends (Sony 3 frames, Pioneer 2, Sharp/Denon
 * normal+inverted+normal); `repeat` = what is sent while held.
 */
object ReferenceEncoders {

    class Expected(val carrier: Int, val first: DoubleArray, val repeat: DoubleArray?)

    /** One frame under construction. */
    class W(private val unit: Double) {
        private val out = ArrayList<Double>()
        private var lead = 0.0
        private var elapsed = 0.0

        fun on(units: Double) = onUs(units * unit)
        fun off(units: Double) = offUs(units * unit)
        fun onUs(us: Double): W {
            elapsed += us
            if (out.size % 2 == 0) out.add(us) else out[out.size - 1] += us
            return this
        }
        fun offUs(us: Double): W {
            elapsed += us
            when {
                out.isEmpty() -> lead += us
                out.size % 2 == 1 -> out.add(us)
                else -> out[out.size - 1] += us
            }
            return this
        }
        /** Pads with OFF so the frame lasts [totalUs] from its start. */
        fun padTo(totalUs: Double): W = offUs(totalUs - elapsed)

        /** Pulse-distance / pulse-width bits: each symbol is (mark units, space units). */
        fun bits(v: Long, n: Int, msb: Boolean, zero: Pair<Double, Double>, one: Pair<Double, Double>): W {
            for (b in bitList(v, n, msb)) {
                val (m, s) = if (b == 1) one else zero
                on(m); off(s)
            }
            return this
        }

        /** Bi-phase bit: [zeroMarkFirst] true means 0 = mark then space (RC5); false = RC6 style. */
        fun biphase(v: Long, n: Int, msb: Boolean, half: Double, zeroMarkFirst: Boolean): W {
            for (b in bitList(v, n, msb)) {
                val markFirst = if (b == 0) zeroMarkFirst else !zeroMarkFirst
                if (markFirst) { on(half); off(half) } else { off(half); on(half) }
            }
            return this
        }

        fun build(): DoubleArray {
            val o = ArrayList(out)
            if (o.size % 2 == 1) o.add(0.0)
            o[o.size - 1] += lead
            return o.toDoubleArray()
        }
    }

    fun bitList(v: Long, n: Int, msb: Boolean): List<Int> {
        val l = (0 until n).map { ((v shr it) and 1L).toInt() }
        return if (msb) l.reversed() else l
    }

    fun cat(vararg parts: DoubleArray): DoubleArray = parts.fold(DoubleArray(0)) { a, b -> a + b }
    fun times(n: Int, p: DoubleArray): DoubleArray = cat(*Array(n) { p })

    private fun Map<String, Long>.v(k: String): Long = getValue(k)
    private fun Map<String, Long>.v(k: String, def: Long): Long = this[k] ?: def
    private fun pop(v: Long) = java.lang.Long.bitCount(v).toLong()
    private fun inv(v: Long, n: Int) = v.inv() and ((1L shl n) - 1)

    private val PD = 1.0 to 1.0
    private val PD1 = 1.0 to 3.0

    /** NEC-style 32-bit frame with lead (16,-8) or (8,-8), 108 ms period, unit 564. */
    private fun necFrame(lead: Double, bytes: List<Long>, unit: Double = 564.0, period: Double = 108_000.0): DoubleArray {
        val w = W(unit).on(lead).off(8.0)
        for (b in bytes) w.bits(b, 8, false, PD, PD1)
        return w.on(1.0).padTo(period).build()
    }
    private fun ditto(unit: Double = 564.0) = W(unit).on(16.0).off(4.0).on(1.0).padTo(108_000.0).build()

    val all: Map<String, (Map<String, Long>, Int) -> Expected> = buildMap {
        // ---------------------------------------------------------------- NEC family
        fun necStd(p: Map<String, Long>): List<Long> {
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F")
            return listOf(d, s, f, inv(f, 8))
        }
        fun necF16(p: Map<String, Long>): List<Long> {
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F"); val e = p.v("E", 255 - f)
            return listOf(d, s, f, e)
        }
        put("NEC1") { p, _ -> necFrame(16.0, necStd(p)).let { Expected(38400, cat(it, ditto()), ditto()) } }
        put("NEC2") { p, _ -> necFrame(16.0, necStd(p)).let { Expected(38400, cat(it, it), it) } }
        put("NEC1-f16") { p, _ -> necFrame(16.0, necF16(p)).let { Expected(38400, cat(it, ditto()), ditto()) } }
        put("NEC2-f16") { p, _ -> necFrame(16.0, necF16(p)).let { Expected(38400, cat(it, it), it) } }
        fun xRepeat(p: Map<String, Long>) = W(564.0).on(8.0).off(8.0)
            .bits(inv(p.v("D"), 8) and 1, 1, false, PD, PD1).on(1.0).padTo(108_000.0).build()
        put("NECx1") { p, _ -> Expected(38400, cat(necFrame(8.0, necStd(p)), xRepeat(p)), xRepeat(p)) }
        put("NECx2") { p, _ -> necFrame(8.0, necStd(p)).let { Expected(38400, cat(it, it), it) } }
        put("NECx1-f16") { p, _ -> Expected(38400, cat(necFrame(8.0, necF16(p)), xRepeat(p)), xRepeat(p)) }
        put("NECx2-f16") { p, _ -> necFrame(8.0, necF16(p)).let { Expected(38400, cat(it, it), it) } }
        put("NEC1-rnc") { p, _ ->
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F")
            val rnc = ((inv(f, 8) shr 4) and 0xF) or ((inv(f, 8) and 0xF) shl 4) // ~F:4:4 then ~F:4
            Expected(38400, cat(necFrame(16.0, listOf(d, s, f, rnc)), ditto()), ditto())
        }
        put("NEC1-Yamaha") { p, _ ->
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F"); val y = p.v("Y")
            val e0 = ((y shr 1) and 1 xor 1) xor (f and 1)
            val e7 = ((y and 1) xor 1) xor ((f shr 7) and 1)
            val mid = (f.inv() shr 1) and 0x3F
            val b4 = e0 or (mid shl 1) or (e7 shl 7)
            Expected(38400, cat(necFrame(16.0, listOf(d, s, f, b4)), ditto()), ditto())
        }
        fun nec48(p: Map<String, Long>): DoubleArray {
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F"); val e = p.v("E")
            return necFrame(16.0, listOf(d, s, f, inv(f, 8), e, inv(e, 8)))
        }
        put("48-NEC1") { p, _ -> Expected(38400, cat(nec48(p), ditto()), ditto()) }
        put("48-NEC2") { p, _ -> nec48(p).let { Expected(38400, cat(it, it), it) } }
        put("Apple") { p, _ ->
            val d = p.v("D", 238); val s = 135L; val f = p.v("F"); val pair = p.v("PairID", 0)
            val c = 1 - (pop(d) + pop(s) + pop(f) + pop(pair)) % 2
            Expected(38400, cat(necFrame(16.0, listOf(d, s, c or (f shl 1), pair)), ditto()), ditto())
        }
        put("Dgtec") { p, _ ->
            val d = p.v("D"); val f = p.v("F")
            val w = W(560.0).on(16.0).off(8.0).bits(d, 8, false, PD, PD1).bits(f, 8, false, PD, PD1)
                .bits(inv(f, 8), 8, false, PD, PD1).on(1.0).padTo(108_000.0)
            val dit = W(560.0).on(16.0).off(4.0).on(1.0).padTo(108_000.0).build()
            Expected(38000, cat(w.build(), dit), dit)
        }
        put("Roku") { p, _ ->
            val d = p.v("D"); val s = p.v("S", 255 - d); val f = p.v("F")
            fun fr(mid: Long, last: Long) = W(564.0).on(16.0).off(8.0).bits(d, 8, false, PD, PD1).bits(s, 8, false, PD, PD1)
                .bits(f, 7, false, PD, PD1).bits(mid, 1, false, PD, PD1).bits(inv(f, 7), 7, false, PD, PD1)
                .bits(last, 1, false, PD, PD1).on(1.0).padTo(108_000.0).build()
            Expected(38000, fr(0, 1), fr(1, 0))
        }
        put("Tivo") { p, _ ->
            val f = p.v("F"); val u = p.v("U")
            val w = W(564.0).on(16.0).off(8.0).bits(133, 8, false, PD, PD1).bits(48, 8, false, PD, PD1)
                .bits(f, 8, false, PD, PD1).bits(u, 4, false, PD, PD1).bits(inv(f shr 4, 4), 4, false, PD, PD1)
                .on(1.0).off(78.0)
            Expected(38400, w.build(), W(564.0).on(16.0).off(4.0).on(1.0).off(173.0).build())
        }
        put("Pioneer") { p, _ ->
            val fr = necFrame(16.0, necStd(p))
            Expected(40000, cat(fr, fr), fr)
        }
        put("Pioneer-2Part") { p, _ ->
            val d0 = p.v("D0"); val f0 = p.v("F0"); val d = p.v("D", d0); val f = p.v("F", f0)
            val a = necFrame(16.0, listOf(d0, inv(d0, 8), f0, inv(f0, 8)), period = 90_000.0)
            val b = necFrame(16.0, listOf(d, inv(d, 8), f, inv(f, 8)), period = 90_000.0)
            Expected(40000, cat(a, b), b)
        }
        put("Samsung20") { p, _ ->
            val w = W(564.0).on(8.0).off(8.0).bits(p.v("D"), 6, false, PD, PD1).bits(p.v("S"), 6, false, PD, PD1)
                .bits(p.v("F"), 8, false, PD, PD1).on(1.0).padTo(100_000.0)
            w.build().let { Expected(38400, it, it) }
        }
        put("Samsung36") { p, _ ->
            val f = p.v("F")
            val w = W(560.0).onUs(4500.0).offUs(4500.0).bits(p.v("D"), 8, false, PD, PD1).bits(p.v("S"), 8, false, PD, PD1)
                .on(1.0).off(9.0).bits(p.v("E"), 4, false, PD, PD1).bits(f, 8, false, PD, PD1).bits(inv(f, 8), 8, false, PD, PD1)
                .on(1.0).padTo(108_000.0)
            w.build().let { Expected(37900, it, it) }
        }
        put("Kathrein") { p, _ ->
            val d = p.v("D"); val f = p.v("F")
            val a = W(540.0).on(16.0).off(8.0).bits(d, 4, false, PD, PD1).bits(inv(d, 4), 4, false, PD, PD1)
                .bits(f, 8, false, PD, PD1).bits(inv(f, 8), 8, false, PD, PD1).on(1.0).padTo(105_000.0).build()
            val b = W(540.0).on(16.0).off(8.0).bits(f, 8, false, PD, PD1).on(1.0).padTo(105_000.0).build()
            Expected(38000, cat(a, b), b)
        }
        fun aiwaFrame(p: Map<String, Long>): DoubleArray {
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F")
            return W(550.0).on(16.0).off(8.0).bits(d, 8, false, PD, PD1).bits(s, 5, false, PD, PD1)
                .bits(inv(d, 8), 8, false, PD, PD1).bits(inv(s, 5), 5, false, PD, PD1)
                .bits(f, 8, false, PD, PD1).bits(inv(f, 8), 8, false, PD, PD1).on(1.0).off(42.0).build()
        }
        put("Aiwa") { p, _ -> Expected(38123, aiwaFrame(p), W(550.0).on(16.0).off(8.0).on(1.0).off(165.0).build()) }
        put("Aiwa2") { p, _ -> aiwaFrame(p).let { Expected(38000, it, it) } }
        fun proton(p: Map<String, Long>) = W(500.0).on(16.0).off(8.0).bits(p.v("D"), 8, false, PD, PD1)
            .on(1.0).off(8.0).bits(p.v("F"), 8, false, PD, PD1).on(1.0).padTo(63_000.0).build()
        put("Proton") { p, _ -> proton(p).let { Expected(38500, it, it) } }
        put("Proton-40") { p, _ -> proton(p).let { Expected(40500, it, it) } }
        put("Konka") { p, _ ->
            W(500.0).on(6.0).off(6.0).bits(p.v("D"), 8, true, 1.0 to 3.0, 1.0 to 5.0).bits(p.v("F"), 8, true, 1.0 to 3.0, 1.0 to 5.0)
                .on(1.0).off(8.0).on(1.0).off(46.0).build().let { Expected(38000, it, it) }
        }
        put("Mitsubishi") { p, _ ->
            W(300.0).bits(p.v("D"), 8, false, 1.0 to 3.0, 1.0 to 7.0).bits(p.v("F"), 8, false, 1.0 to 3.0, 1.0 to 7.0)
                .on(1.0).off(80.0).build().let { Expected(32600, it, it) }
        }
        put("Logitech") { p, _ ->
            val d = p.v("D"); val f = p.v("F"); val z = 3.0 to 4.0; val o = 3.0 to 8.0
            W(127.0).on(31.0).off(36.0).bits(d, 4, false, z, o).bits(inv(d, 4), 4, false, z, o)
                .bits(f, 8, false, z, o).bits(inv(f, 8), 8, false, z, o).on(3.0).offUs(50_000.0)
                .build().let { Expected(38000, it, it) }
        }

        // ---------------------------------------------------------------- Kaseikyo family
        fun kas(lead: List<Long>, tail: W.() -> Unit, carrier: Int = 37000, leadout: Double = 173.0): Expected {
            val w = W(432.0).on(8.0).off(4.0)
            for (b in lead) w.bits(b, 8, false, PD, PD1)
            w.tail()
            w.on(1.0).off(leadout)
            return w.build().let { Expected(carrier, it, it) }
        }
        fun W.byte(v: Long) = bits(v, 8, false, PD, PD1)
        fun W.nib(v: Long) = bits(v, 4, false, PD, PD1)
        put("Panasonic") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F")
            kas(listOf(2, 32), { byte(d); byte(s); byte(f); byte(d xor s xor f) })
        }
        put("Panasonic2") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val x = p.v("X")
            kas(listOf(2, 32), { byte(d); byte(s); byte(x); byte(f); byte(d xor s xor x xor f) })
        }
        put("JVC-48") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F")
            kas(listOf(3, 1), { byte(d); byte(s); byte(f); byte(d xor s xor f) })
        }
        put("JVC-56") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val x = p.v("X")
            kas(listOf(3, 1), { byte(d); byte(s); byte(x); byte(f); byte(d xor s xor x xor f) })
        }
        put("Kaseikyo") { p, _ ->
            val m = p.v("M"); val n = p.v("N"); val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val e = p.v("E")
            val x = ((m xor n) shr 4 xor (m xor n)) and 0xF
            val chk = d xor s xor f xor (e * 16)
            val c = ((chk shr 4) xor chk) and 0xF
            kas(listOf(m, n), { nib(x); nib(d); byte(s); byte(f); nib(e); nib(c) })
        }
        put("Kaseikyo56") { p, _ ->
            val m = p.v("M"); val n = p.v("N"); val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val e = p.v("E"); val g = p.v("G")
            val h = ((m xor n) shr 4 xor (m xor n)) and 0xF
            kas(listOf(m, n), { nib(h); nib(d); byte(s); byte(e); byte(f); byte(g) })
        }
        put("Denon-K") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F")
            val chk = ((d * 16) xor s xor (f * 16) xor ((f shr 4) and 0xFF)) and 0xFF
            kas(listOf(84, 50), { nib(0); nib(d); nib(s); bits(f, 12, false, PD, PD1); byte(chk) })
        }
        put("Fujitsu") { p, _ ->
            val d = p.v("D"); val s = p.v("S", d); val f = p.v("F"); val e = p.v("E", 0)
            kas(listOf(20, 99), { nib(0); nib(e); byte(d); byte(s); byte(f) }, leadout = 110.0)
        }
        put("Teac-K") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val x = p.v("X", 1)
            val t = (d + (s and 0xF) + (s shr 4) + (f and 0xF) + (f shr 4)) and 0xFF
            val w = W(432.0).on(8.0).off(4.0).byte(67).byte(83).nib(x).nib(d).byte(s).byte(f).byte(t).on(1.0).off(100.0)
            Expected(37000, w.build(), W(432.0).on(8.0).off(8.0).on(1.0).off(100.0).build())
        }
        put("SharpDVD") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val e = p.v("E", 1)
            val c = (d xor (s and 0xF) xor (s shr 4) xor (f and 0xF) xor (f shr 4) xor (e and 0xF)) and 0xF
            val w = W(400.0).on(8.0).off(4.0).byte(170).byte(90).nib(15).nib(d).byte(s).byte(f).nib(e).nib(c).on(1.0).off(48.0)
            w.build().let { Expected(38000, it, it) }
        }
        put("Mitsubishi-K") { p, _ ->
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F")
            val t = (-(s and 0xF) - (s shr 4) - (f and 0xF) - (f shr 4) + 15) and 0xF
            kas(listOf(35, 203), { nib(6); byte(d); byte(s); byte(f); nib(t) }, leadout = 100.0)
        }

        // ---------------------------------------------------------------- Sony
        fun sony(vararg fields: Pair<Long, Int>): DoubleArray {
            val w = W(600.0).on(4.0).off(1.0)
            for ((v, n) in fields) w.bits(v, n, false, 1.0 to 1.0, 2.0 to 1.0)
            return w.padTo(45_000.0).build()
        }
        put("Sony8") { p, _ -> Expected(40000, times(3, sony(p.v("F") to 8)), null) }
        put("Sony12") { p, _ -> sony(p.v("F") to 7, p.v("D") to 5).let { Expected(40000, times(3, it), it) } }
        put("Sony15") { p, _ -> sony(p.v("F") to 7, p.v("D") to 8).let { Expected(40000, times(3, it), it) } }
        put("Sony20") { p, _ -> sony(p.v("F") to 7, p.v("D") to 5, p.v("S") to 8).let { Expected(40000, times(3, it), it) } }

        // ---------------------------------------------------------------- Philips RC5 / RC6
        fun rc5(vararg fields: Pair<Long, Int>, gapAfter: Int = -1): DoubleArray {
            val w = W(889.0)
            fields.forEachIndexed { i, (v, n) ->
                w.biphase(v, n, true, 1.0, zeroMarkFirst = true)
                if (i == gapAfter) w.off(4.0)
            }
            return w.padTo(114_000.0).build()
        }
        put("RC5") { p, press ->
            val f = p.v("F"); val t = (press and 1).toLong()
            rc5(1L to 1, ((f shr 6) and 1 xor 1) to 1, t to 1, p.v("D") to 5, (f and 0x3F) to 6).let { Expected(36000, cat(it, it), it) }
        }
        put("RC5-7F") { p, press ->
            val d = p.v("D"); val t = (press and 1).toLong()
            rc5(1L to 1, ((d shr 5) and 1 xor 1) to 1, t to 1, (d and 0x1F) to 5, p.v("F") to 7).let { Expected(36000, cat(it, it), it) }
        }
        put("StreamZap") { p, press ->
            val f = p.v("F"); val t = (press and 1).toLong()
            rc5(1L to 1, ((f shr 6) and 1 xor 1) to 1, t to 1, p.v("D") to 6, (f and 0x3F) to 6).let { Expected(36000, cat(it, it), it) }
        }
        put("RC5x") { p, press ->
            val s = p.v("S"); val t = (press and 1).toLong()
            rc5(1L to 1, ((s shr 6) and 1 xor 1) to 1, t to 1, p.v("D") to 5, (s and 0x3F) to 6, p.v("F") to 6, gapAfter = 3)
                .let { Expected(36000, cat(it, it), it) }
        }
        fun rc6(mode: Long, toggle: Long, fields: List<Pair<Long, Int>>, end: (W) -> Unit): DoubleArray {
            val w = W(444.0).on(6.0).off(2.0)
            w.biphase(1, 1, true, 1.0, zeroMarkFirst = false)
            w.biphase(mode, 3, true, 1.0, zeroMarkFirst = false)
            w.biphase(toggle, 1, true, 2.0, zeroMarkFirst = false)
            for ((v, n) in fields) w.biphase(v, n, true, 1.0, zeroMarkFirst = false)
            end(w)
            return w.build()
        }
        put("RC6") { p, press ->
            rc6(0, (press and 1).toLong(), listOf(p.v("D") to 8, p.v("F") to 8)) { it.padTo(107_000.0) }.let { Expected(36000, cat(it, it), it) }
        }
        put("RC6-6-20") { p, press ->
            rc6(6, (press and 1).toLong(), listOf(p.v("D") to 8, p.v("S") to 4, p.v("F") to 8)) { it.offUs(100_000.0) }
                .let { Expected(36000, cat(it, it), it) }
        }
        put("Replay") { p, press ->
            rc6(6, (press and 1).toLong(), listOf(p.v("D") to 8, p.v("S") to 8, p.v("F") to 8)) { it.offUs(100_000.0) }
                .let { Expected(36000, cat(it, it), it) }
        }
        put("RC6-M-16") { p, press ->
            rc6(p.v("M"), (press and 1).toLong(), listOf(p.v("D") to 8, p.v("F") to 8)) { it.padTo(107_000.0) }.let { Expected(36000, cat(it, it), it) }
        }
        put("RC6-M-24") { p, press ->
            rc6(p.v("M"), (press and 1).toLong(), listOf(p.v("D") to 8, p.v("S") to 8, p.v("F") to 8)) { it.padTo(105_000.0) }
                .let { Expected(36000, cat(it, it), it) }
        }
        put("RC6-M-32") { p, press ->
            rc6(p.v("M"), (press and 1).toLong(), listOf(p.v("OEM1") to 8, p.v("OEM2") to 8, p.v("D") to 8, p.v("F") to 8)) { it.padTo(107_000.0) }
                .let { Expected(36000, cat(it, it), it) }
        }
        put("MCE") { p, press ->
            // RC6 mode 6 with the trailer bit fixed to a double-length 0, then OEM 128, S, toggle, D:7, F.
            val w = W(444.0).on(6.0).off(2.0)
            w.biphase(1, 1, true, 1.0, false)
            w.biphase(6, 3, true, 1.0, false)
            w.biphase(0, 1, true, 2.0, false)
            w.biphase(128, 8, true, 1.0, false)
            w.biphase(p.v("S"), 8, true, 1.0, false)
            w.biphase((press and 1).toLong(), 1, true, 1.0, false)
            w.biphase(p.v("D"), 7, true, 1.0, false)
            w.biphase(p.v("F"), 8, true, 1.0, false)
            w.padTo(107_000.0).build().let { Expected(36000, cat(it, it), it) }
        }

        // ---------------------------------------------------------------- JVC, Sharp, Denon
        put("JVC") { p, _ ->
            val d = p.v("D"); val f = p.v("F")
            val a = W(527.0).on(16.0).off(8.0).bits(d, 8, false, PD, PD1).bits(f, 8, false, PD, PD1).on(1.0).padTo(59_080.0).build()
            val b = W(527.0).bits(d, 8, false, PD, PD1).bits(f, 8, false, PD, PD1).on(1.0).padTo(46_420.0).build()
            Expected(37900, a, b)
        }
        fun twoHalf(p: Map<String, Long>, normalTail: Long, invertedTail: Long): Expected {
            val d = p.v("D"); val f = p.v("F"); val z = 1.0 to 3.0; val o = 1.0 to 7.0
            val n = W(264.0).bits(d, 5, false, z, o).bits(f, 8, false, z, o).bits(normalTail, 2, false, z, o).on(1.0).padTo(67_000.0).build()
            val i = W(264.0).bits(d, 5, false, z, o).bits(inv(f, 8), 8, false, z, o).bits(invertedTail, 2, false, z, o).on(1.0).padTo(67_000.0).build()
            return Expected(38000, cat(n, i, n), cat(i, n))
        }
        put("Sharp") { p, _ -> twoHalf(p, 1, 2) }
        put("Denon") { p, _ -> twoHalf(p, 0, 3) }

        // ---------------------------------------------------------------- RCA
        fun rca(p: Map<String, Long>, leadMark: Double, stopMark: Double): DoubleArray {
            val d = p.v("D"); val f = p.v("F"); val z = 1.0 to 2.0; val o = 1.0 to 4.0
            return W(460.0).on(leadMark).off(8.0).bits(d, 4, true, z, o).bits(f, 8, true, z, o)
                .bits(inv(d, 4), 4, true, z, o).bits(inv(f, 8), 8, true, z, o).on(stopMark).off(16.0).build()
        }
        put("RCA") { p, _ -> rca(p, 8.0, 1.0).let { Expected(58000, it, it) } }
        put("RCA-38") { p, _ -> rca(p, 8.0, 1.0).let { Expected(38700, it, it) } }
        put("RCA(Old)") { p, _ -> Expected(58000, rca(p, 40.0, 2.0), rca(p, 8.0, 2.0)) }
        put("RCA-38(Old)") { p, _ -> Expected(38700, rca(p, 40.0, 2.0), rca(p, 8.0, 2.0)) }

        // ---------------------------------------------------------------- RECS80, Velleman, Thomson, Akai
        put("RECS80") { p, press ->
            W(158.0).bits(1, 1, true, 1.0 to 31.0, 1.0 to 47.0).bits((press and 1).toLong(), 1, true, 1.0 to 31.0, 1.0 to 47.0)
                .bits(p.v("D"), 3, true, 1.0 to 31.0, 1.0 to 47.0).bits(p.v("F"), 6, true, 1.0 to 31.0, 1.0 to 47.0)
                .on(1.0).offUs(45_000.0).build().let { Expected(38000, it, it) }
        }
        put("Velleman") { p, press ->
            val z = 700.0 to 5060.0; val o = 700.0 to 7590.0
            W(1.0).bits(1, 1, true, z, o).bits((press and 1).toLong(), 1, true, z, o).bits(p.v("D"), 3, true, z, o)
                .bits(p.v("F"), 6, true, z, o).on(700.0).offUs(55_000.0).build().let { Expected(38000, it, it) }
        }
        put("Thomson") { p, press ->
            val d = p.v("D"); val z = 1.0 to 4.0; val o = 1.0 to 9.0
            W(500.0).bits(d and 0xF, 4, false, z, o).bits((press and 1).toLong(), 1, false, z, o).bits((d shr 4) and 1, 1, false, z, o)
                .bits(p.v("F"), 6, false, z, o).on(1.0).padTo(80_000.0).build().let { Expected(33000, it, it) }
        }
        put("Thomson7") { p, press ->
            val z = 1.0 to 4.0; val o = 1.0 to 9.0
            W(500.0).bits(p.v("D"), 4, false, z, o).bits((press and 1).toLong(), 1, false, z, o)
                .bits(p.v("F"), 7, false, z, o).on(1.0).padTo(80_000.0).build().let { Expected(33000, it, it) }
        }
        put("Akai") { p, _ ->
            val z = 1.0 to 2.6; val o = 1.0 to 6.3
            W(289.0).bits(p.v("D"), 3, false, z, o).bits(p.v("F"), 7, false, z, o).on(1.0).padTo(25_300.0)
                .build().let { Expected(38000, it, it) }
        }

        // ---------------------------------------------------------------- cable / satellite
        put("G.I.Cable") { p, _ ->
            val d = p.v("D"); val f = p.v("F"); val z = 1.0 to 4.5; val o = 1.0 to 9.0
            val c = (-(d + (f and 0xF) + (f shr 4))) and 0xF
            val a = W(490.0).on(18.0).off(9.0).bits(f, 8, false, z, o).bits(d, 4, false, z, o).bits(c, 4, false, z, o).on(1.0).off(84.0).build()
            Expected(38700, a, W(490.0).on(18.0).off(4.5).on(1.0).off(178.0).build())
        }
        put("Dish_Network") { p, _ ->
            val z = 1.0 to 7.0; val o = 1.0 to 4.0
            val body = W(406.0).bits(p.v("F"), 6, true, z, o).bits(p.v("S"), 5, false, z, o).bits(p.v("D"), 5, false, z, o)
                .on(1.0).off(15.0).build()
            Expected(57600, cat(W(406.0).on(1.0).off(15.0).build(), body), body)
        }
        put("Dishplayer") { p, _ ->
            val z = 1.0 to 5.0; val o = 1.0 to 3.0
            val body = W(535.0).bits(p.v("F"), 6, true, z, o).bits(p.v("S"), 5, true, z, o).bits(p.v("D"), 2, true, z, o)
                .on(1.0).off(11.0).build()
            Expected(38400, cat(W(535.0).on(1.0).off(11.0).build(), body), body)
        }
        for ((name, cfg) in mapOf(
            "DirecTV_P0" to (40000 to 15.0), "DirecTV_P1" to (40000 to 50.0), "DirecTV_P2" to (38000 to 15.0),
            "DirecTV_P3" to (38000 to 50.0), "DirecTV_P4" to (57000 to 15.0), "DirecTV_P5" to (57000 to 50.0),
        )) {
            put(name) { p, _ ->
                val d = p.v("D"); val f = p.v("F")
                val c = (7 * ((f shr 6) and 3) + 5 * ((f shr 4) and 3) + 3 * ((f shr 2) and 3) + (f and 3)) and 0xF
                val sym = listOf(1.0 to 1.0, 1.0 to 2.0, 2.0 to 1.0, 2.0 to 2.0)
                fun frame(lead: Double): DoubleArray {
                    val w = W(600.0).on(lead).off(2.0)
                    val stream = bitList(d, 4, true) + bitList(f, 8, true) + bitList(c, 4, true)
                    for (i in stream.indices step 2) {
                        val (m, s) = sym[stream[i] * 2 + stream[i + 1]]
                        w.on(m); w.off(s)
                    }
                    return w.on(1.0).off(cfg.second).build()
                }
                Expected(cfg.first, frame(10.0), frame(5.0))
            }
        }

        // ---------------------------------------------------------------- Nokia / RCMM
        fun nokia(bitsMsb: List<Int>, period: Double): DoubleArray {
            val per = 1_000_000.0 / 36000.0
            val w = W(per).on(15.0).off(10.0)
            for (i in bitsMsb.indices step 2) { w.on(6.0); w.off(10.0 + 6.0 * (bitsMsb[i] * 2 + bitsMsb[i + 1])) }
            return w.on(6.0).padTo(period).build()
        }
        put("Nokia") { p, _ ->
            nokia(bitList(p.v("D"), 8, true) + bitList(p.v("S"), 8, true) + bitList(p.v("F"), 8, true), 100_000.0).let { Expected(36000, it, it) }
        }
        put("Nokia12") { p, _ ->
            nokia(bitList(p.v("D"), 4, true) + bitList(p.v("F"), 8, true), 100_000.0).let { Expected(36000, it, it) }
        }
        put("Nokia32") { p, press ->
            nokia(bitList(p.v("D"), 8, true) + bitList(p.v("S"), 8, true) + listOf(press and 1) + bitList(p.v("X"), 7, true) +
                bitList(p.v("F"), 8, true), 100_000.0).let { Expected(36000, it, it) }
        }

        // ---------------------------------------------------------------- 4-4 lead, complemented fields
        fun fourFour(unit: Double, carrier: Int, n: Int, m: Int, leadout: W.() -> Unit, p: Map<String, Long>): Expected {
            val d = p.v("D"); val f = p.v("F")
            val w = W(unit).on(4.0).off(4.0).bits(d, n, false, PD, PD1).bits(f, m, false, PD, PD1)
                .bits(inv(d, n), n, false, PD, PD1).bits(inv(f, m), m, false, PD, PD1).on(1.0)
            w.leadout()
            return w.build().let { Expected(carrier, it, it) }
        }
        put("Panasonic_Old") { p, _ -> fourFour(833.0, 57600, 5, 6, { offUs(44_000.0) }, p) }
        put("Emerson") { p, _ -> fourFour(872.0, 36700, 6, 6, { off(39.0) }, p) }
        put("ScAtl-6") { p, _ -> fourFour(846.0, 57600, 6, 6, { off(40.0) }, p) }

        // ---------------------------------------------------------------- XMP
        fun xmp(p: Map<String, Long>, variant: Int): Expected {
            val spaces = listOf(760, 896, 1032, 1168, 1304, 1449, 1576, 1712, 1848, 1984, 2120, 2256, 2392, 2528, 2664, 2800)
            val s = p.v("S"); val d = p.v("D"); val f = p.v("F"); val oem = p.v("OEM", 68)
            fun frame(t: Long): DoubleArray {
                val c1 = (-(s + (s shr 4) + 15 + oem + (oem shr 4) + d + (d shr 4))) and 0xF
                val fField = if (variant == 1) (f * 256) and 0xFFFF else f
                val c2 = if (variant == 1) (-(s + (s shr 4) + t + 256 * f + 16 * f + f + (f shr 4))) and 0xF
                else (-(s + (s shr 4) + t + f + (f shr 4) + (f shr 8) + (f shr 12))) and 0xF
                val w = W(1.0)
                fun nib(v: Long) { w.onUs(210.0); w.offUs(spaces[(v and 0xF).toInt()].toDouble()) }
                nib(s shr 4); nib(c1); nib(s); nib(15); nib(oem shr 4); nib(oem); nib(d shr 4); nib(d)
                w.onUs(210.0); w.offUs(13_800.0)
                nib(s shr 4); nib(c2); nib(t); nib(s)
                nib(fField shr 12); nib(fField shr 8); nib(fField shr 4); nib(fField)
                w.onUs(210.0); w.offUs(80_400.0)
                return w.build()
            }
            return Expected(38000, frame(0), frame(8))
        }
        put("XMP") { p, _ -> xmp(p, 0) }
        put("XMP-1") { p, _ -> xmp(p, 1) }
        put("XMP-2") { p, _ -> xmp(p, 2) }

        // ---------------------------------------------------------------- long tail
        put("Bose") { p, _ ->
            val f = p.v("F")
            W(500.0).on(2.0).off(3.0).bits(f, 8, true, PD, PD1).bits(inv(f, 8), 8, true, PD, PD1).on(1.0).offUs(50_000.0)
                .build().let { Expected(38000, it, it) }
        }
        put("Lumagen") { p, _ ->
            val f = p.v("F"); val c = (pop(f) + 1) and 1; val z = 1.0 to 6.0; val o = 1.0 to 12.0
            W(416.0).bits(p.v("D"), 4, true, z, o).bits(c, 1, true, z, o).bits(f, 7, true, z, o).on(1.0).off(26.0)
                .build().let { Expected(38400, it, it) }
        }
        put("GXB") { p, _ ->
            val f = p.v("F"); val par = 1 - pop(f) % 2; val z = 1.0 to 3.0; val o = 3.0 to 1.0
            W(520.0).on(1.0).off(1.0).bits(p.v("D"), 4, true, z, o).bits(f, 8, true, z, o).bits(par, 1, true, z, o)
                .on(1.0).padTo(100_000.0).build().let { Expected(38300, it, it) }
        }
        put("F12") { p, _ ->
            val z = 1.0 to 3.0; val o = 3.0 to 1.0
            val one = W(422.0).bits(p.v("D"), 3, false, z, o).bits(p.v("S"), 1, false, z, o).bits(p.v("F"), 8, false, z, o).off(80.0).build()
            cat(one, one).let { Expected(37900, it, it) }
        }
        put("PaceMSS") { p, press ->
            val z = 1.0 to 7.0; val o = 1.0 to 11.0
            W(630.0).on(1.0).off(5.0).on(1.0).off(5.0).bits((press and 1).toLong(), 1, true, z, o).bits(p.v("D"), 1, true, z, o)
                .bits(p.v("F"), 8, true, z, o).on(1.0).padTo(120_000.0).build().let { Expected(38000, it, it) }
        }
        put("Xiaomi") { p, _ ->
            val d = p.v("D"); val f = p.v("F")
            val c = ((d shr 4) xor (d and 0xF) xor (f shr 4) xor (f and 0xF)) and 0xF
            val w = W(290.0).onUs(1000.0).off(2.0)
            val stream = bitList(d, 8, true) + bitList(f, 8, true) + bitList(c, 4, true)
            for (i in stream.indices step 2) { w.on(2.0); w.off(2.0 + stream[i] * 2 + stream[i + 1]) }
            w.on(2.0).padTo(30_000.0).build().let { Expected(36000, it, it) }
        }
        fun grundig(carrier: Int, p: Map<String, Long>, press: Int): Expected {
            // 2-bit symbols over T:1,F:8,D:7 (msb first); each symbol is a gap/flash pattern.
            val sym = listOf(listOf(-4.0, 2.0), listOf(-3.0, 1.0, -1.0, 1.0), listOf(-2.0, 1.0, -2.0, 1.0), listOf(-1.0, 1.0, -3.0, 1.0))
            val w = W(578.0).onUs(806.0).offUs(2960.0).onUs(1346.0)
            val stream = listOf(press and 1) + bitList(p.v("F"), 8, true) + bitList(p.v("D"), 7, true)
            for (i in stream.indices step 2) for (x in sym[stream[i] * 2 + stream[i + 1]]) if (x < 0) w.off(-x) else w.on(x)
            return w.off(100.0).build().let { Expected(carrier, it, it) }
        }
        put("Grundig16-30") { p, press -> grundig(30300, p, press) }
        put("Grundig16") { p, press -> grundig(35700, p, press) }
        put("Blaupunkt") { p, _ ->
            fun bp(w: W, v: Long, n: Int) = w.biphase(v, n, false, 1.0, zeroMarkFirst = false)
            val start = W(512.0).on(1.0).off(5.0).also { bp(it, 1023, 10) }.off(44.0).build()
            val body = W(512.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, p.v("F"), 6); bp(it, p.v("D"), 3) }.off(236.0).build()
            Expected(30300, cat(start, body, start), null)
        }
        put("NRC17") { p, _ ->
            fun bp(w: W, v: Long, n: Int) = w.biphase(v, n, false, 1.0, zeroMarkFirst = false)
            val start = W(500.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, 254, 8); bp(it, 255, 8) }.off(28.0).build()
            val body = W(500.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, p.v("F"), 8); bp(it, p.v("D"), 8) }.off(220.0).build()
            val end = W(500.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, 254, 8); bp(it, 255, 8) }.off(200.0).build()
            Expected(38000, cat(start, body, end), null)
        }
        put("NRC16") { p, _ ->
            fun bp(w: W, v: Long, n: Int) = w.biphase(v, n, false, 1.0, zeroMarkFirst = false)
            fun startEnd() = W(500.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, 254, 8); bp(it, 127, 7) }.offUs(15_000.0).build()
            val body = W(500.0).on(1.0).off(5.0).also { bp(it, 1, 1); bp(it, p.v("F"), 8); bp(it, p.v("D"), 7) }.offUs(110_000.0).build()
            Expected(38000, cat(startEnd(), body, startEnd()), null)
        }
        put("CanalSat") { p, _ ->
            fun frame(t: Long): DoubleArray {
                val w = W(250.0).on(1.0).off(1.0)
                for ((v, n) in listOf(p.v("D") to 7, p.v("S") to 6, t to 1, 0L to 1, p.v("F") to 7)) w.biphase(v, n, true, 1.0, false)
                return w.offUs(89_000.0).build()
            }
            Expected(55500, frame(0), frame(1))
        }
        fun zaptor(carrier: Int, p: Map<String, Long>): Expected {
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val e = p.v("E")
            fun frame(t: Long): DoubleArray {
                val c = ((d and 0xF) + (d shr 4) + (s and 0xF) + ((s shr 4) and 7) + 8 * t + (f and 0xF) + (f shr 4) + e) and 15
                val w = W(330.0).on(8.0).off(6.0).on(2.0)
                for ((v, n) in listOf(d to 8, t to 1, s to 7, f to 8, e to 4, c to 4)) w.biphase(v, n, true, 1.0, false)
                return w.offUs(74_000.0).build()
            }
            return Expected(carrier, cat(frame(0), frame(1)), null)
        }
        put("Zaptor-36") { p, _ -> zaptor(36000, p) }
        put("Zaptor-56") { p, _ -> zaptor(56000, p) }
        fun sejin(carrier: Int, p: Map<String, Long>): Expected {
            val d = p.v("D"); val s = p.v("S"); val f = p.v("F"); val e = p.v("E", 0)
            val c = ((d and 0xF) + (d shr 4) + (f and 0xF) + (f shr 4) + (s and 0xF) + (s shr 4) + e) and 0xF
            val w = W(310.0).on(3.0)
            val stream = listOf(1, 1) + bitList(d, 8, true) + bitList(f, 8, true) + bitList(s, 8, true) + bitList(e, 4, true) + bitList(c, 4, true)
            for (i in stream.indices step 2) {
                val pos = stream[i] * 2 + stream[i + 1] // symbol 0 -> 1000, 1 -> 0100, 2 -> 0010, 3 -> 0001
                for (slot in 0 until 4) if (slot == pos) w.on(1.0) else w.off(1.0)
            }
            w.off(77.0)
            return w.build().let { Expected(carrier, it, it) }
        }
        put("Sejin-1-38") { p, _ -> sejin(38800, p) }
        put("Sejin-1-56") { p, _ -> sejin(56300, p) }
        put("Zenith") { p, _ ->
            val n = p.v("D").toInt(); val f = p.v("F")
            val w = W(520.0)
            fun bit(b: Int) { if (b == 0) { w.on(1.0); w.off(10.0) } else { w.on(1.0); w.off(1.0); w.on(1.0); w.off(8.0) } }
            bit(p.v("S").toInt())
            for (b in bitList(f, n, true)) { if (b == 0) { bit(0); bit(1) } else { bit(1); bit(0) } }
            w.offUs(90_000.0).build().let { Expected(40000, it, it) }
        }
        put("G.I.4DTV") { p, _ ->
            val d = p.v("D"); val f = p.v("F")
            fun c(mf: Long, md: Long) = (((d shr 2) and 1) + pop(f and mf) + pop(d and md)) and 1
            val w = W(992.0).on(5.0).off(2.0).bits(f, 6, false, PD, PD1).bits(d, 2, false, PD, PD1)
            for (bit in listOf(c(25, 1), c(43, 3), c(22, 3), c(44, 2))) w.bits(bit, 1, false, PD, PD1)
            w.on(1.0).off(60.0).build().let { Expected(37300, it, it) }
        }
    }
}
