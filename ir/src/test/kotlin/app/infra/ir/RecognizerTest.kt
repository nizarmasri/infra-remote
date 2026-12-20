package app.infra.ir

import app.infra.core.ProtocolCommand
import app.infra.ir.tools.MiniJson
import app.infra.ir.tools.Recognizer
import app.infra.ir.tools.processLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

class RecognizerTest {

    companion object {
        val recognizer by lazy { Recognizer() }
    }

    private val enc = Encoders.default as IrpEncoder

    /** True if both commands put the same first frame on air (final gap excluded, 2 us rounding). */
    private fun sameAir(a: ProtocolCommand, pa: Int, b: ProtocolCommand, pb: Int): Boolean {
        val fa = enc.renderFrames(a, pa).frame
        val fb = enc.renderFrames(b, pb).frame
        if (fa.size != fb.size) return false
        return (0 until fa.size - 1).all { Math.abs(fa[it] - fb[it]) <= 2 }
    }

    private fun jitter(p: IntArray, rnd: Random, rel: Double = 0.10, abs: Int = 40): IntArray =
        IntArray(p.size) { maxOf(1, (p[it] * (1 + rnd.nextDouble(-rel, rel)) + rnd.nextInt(-abs, abs + 1)).toInt()) }

    @Test
    fun modelsExistForNearlyEveryProtocol() {
        println("recognizer: no model for ${recognizer.unsupported}")
        assertTrue("unsupported: ${recognizer.unsupported}", recognizer.unsupported.size <= 3)
    }

    /**
     * Realistic receiver noise: +-4 % and +-50 us per duration. Protocols with multi-level symbols
     * 136-170 us apart (XMP, Nokia/RCMM) only survive about +-60 us in total, so they get +-1 % +-30 us.
     */
    private fun noiseFor(name: String): Pair<Double, Int> =
        if (name.startsWith("XMP") || name.startsWith("Nokia")) 0.01 to 30 else 0.04 to 50

    @Test
    fun roundTripWithTimingJitter() {
        val rnd = Random(99)
        val wrong = ArrayList<String>()
        val missedBy = HashMap<String, Int>()
        var total = 0
        var missed = 0
        for (name in Protocols.canonical) {
            if (name in recognizer.unsupported) continue
            val (rel, abs) = noiseFor(name)
            for (i in 0 until 60) {
                val params = TestUtil.randomParams(name, rnd)
                val press = i % 2
                val cmd = ProtocolCommand(name, params)
                val t = enc.encode(cmd, press)
                // A capture: the press (first) plus a couple of repeats, with timing noise.
                var capture = t.first
                repeat(2) { capture += t.repeat ?: t.first }
                val r = recognizer.recognize(t.carrierHz, jitter(capture, rnd, rel, abs))
                total++
                if (r == null) {
                    missed++
                    missedBy.merge(name, 1, Int::plus)
                    continue
                }
                if (!sameAir(cmd, press, ProtocolCommand(r.protocol, r.params), r.press)) {
                    wrong += "$name $params press=$press: recognised as ${r.protocol} ${r.params} (different signal)"
                }
            }
        }
        println("round trip: $total captures, $missed unrecognised $missedBy, ${wrong.size} wrong")
        if (wrong.isNotEmpty()) fail(wrong.take(20).joinToString("\n"))
        assertTrue("unrecognised: $missedBy", missed <= total / 50)
        assertTrue("unrecognised: $missedBy", missedBy.values.all { it <= 6 })
    }

    @Test
    fun cleanRoundTripIsAlwaysRecognised() {
        val rnd = Random(7)
        val failures = ArrayList<String>()
        for (name in Protocols.canonical) {
            if (name in recognizer.unsupported) continue
            for (i in 0 until 30) {
                val cmd = ProtocolCommand(name, TestUtil.randomParams(name, rnd))
                val t = enc.encode(cmd, i % 2)
                val r = recognizer.recognize(t.carrierHz, t.first)
                if (r == null || !sameAir(cmd, i % 2, ProtocolCommand(r.protocol, r.params), r.press)) {
                    failures += "$name ${cmd.params} -> ${r?.protocol} ${r?.params}"
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.take(30).joinToString("\n"))
    }

    @Test
    fun randomNoiseIsNeverRecognised() {
        val rnd = Random(5)
        var hits = 0
        val examples = ArrayList<String>()
        repeat(3000) {
            val n = 2 * rnd.nextInt(2, 80)
            val p = IntArray(n) { rnd.nextInt(150, 6000) }
            p[n - 1] = 50_000
            val r = recognizer.recognize(38000, p)
            if (r != null) { hits++; if (examples.size < 3) examples += "${r.protocol} ${r.params} <- ${p.toList()}" }
        }
        assertEquals("noise recognised: $examples", 0, hits)
    }

    @Test
    fun corruptedFramesAreNotMisreported() {
        // Change one duration of a valid frame far outside tolerance: either unknown, or a protocol whose
        // re-encoding reproduces the corrupted capture (never a silent mismatch).
        val rnd = Random(11)
        var checked = 0
        for (name in listOf("NEC1", "Sony12", "RC5", "RC6", "Panasonic", "JVC", "Sharp", "Denon", "Aiwa", "Mitsubishi")) {
            repeat(50) {
                val cmd = ProtocolCommand(name, TestUtil.randomParams(name, rnd))
                val f = enc.renderFrames(cmd, 0).frame.copyOf()
                val i = rnd.nextInt(f.size - 1)
                f[i] = f[i] * 3 + 700
                val r = recognizer.recognize(enc.encode(cmd, 0).carrierHz, f) ?: return@repeat
                val again = enc.renderFrames(ProtocolCommand(r.protocol, r.params), r.press).frame
                // The reported first frame must be reproduced by the reported command.
                val firstPart = f.copyOf(minOf(f.size, r.firstEntries))
                assertNull("$name corrupted at $i recognised as ${r.protocol} ${r.params}", Golden.compareFrame(firstPart, again, 0.2, 150))
                checked++
            }
        }
        println("corrupted frames that still matched some protocol exactly: $checked")
    }

    @Test
    fun goldenFlipperCaptures() {
        assumeTrue(Golden.file.exists())
        val failures = ArrayList<String>()
        var ok = 0
        for (v in Golden.list("flipper")) {
            if (v["kind"] != "decoder") continue
            @Suppress("UNCHECKED_CAST")
            val exp = v["expected_first"] as Map<String, Any?>
            val cmd = Golden.flipper(exp["protocol"] as String, exp["address"] as String, exp["command"] as String) ?: continue
            val capture = Golden.ints(v["first_frame_us"])
            val r = recognizer.recognize(0, capture)
            if (r == null) { failures += "${v["file"]} ${v["name"]} ($cmd): not recognised"; continue }
            val rc = ProtocolCommand(r.protocol, r.params)
            if ((0..1).none { sameAir(cmd, it, rc, r.press) }) failures += "${v["file"]} ${v["name"]}: expected $cmd, got $rc"
            else ok++
        }
        println("golden Flipper captures recognised: $ok, problems: ${failures.size}")
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun goldenDerivedAndIrremoteVectors() {
        assumeTrue(Golden.file.exists())
        var ok = 0
        val failures = ArrayList<String>()
        for (v in Golden.list("derived_irp")) {
            val proto = v["protocol"] as String
            val params = Regex("\\b([A-Z])=(\\d+)").findAll((v["params"] as String).substringBefore("("))
                .associate { it.groupValues[1] to it.groupValues[2].toLong() }
            val cmd = ProtocolCommand(proto, params - "T")
            val r = recognizer.recognize((v["carrier_hz"] as Number).toInt(), Golden.ints(v["timings_us"]))
            if (r == null || !sameAir(cmd, (params["T"] ?: 0).toInt(), ProtocolCommand(r.protocol, r.params), r.press)) {
                failures += "$proto $params -> ${r?.protocol} ${r?.params}"
            } else ok++
        }
        // IRremoteESP8266 outputs of valid frames: recognised as an equivalent command.
        for (v in Golden.list("irremoteesp8266")) {
            val decoded = v["decoded_first_frame"] as? String ?: continue
            val call = v["call"] as String
            val proto0 = decoded.substringBefore(' ')
            if (proto0 !in setOf("Sony12", "Sony15", "Sony20", "NECx2", "JVC", "Panasonic", "RC5", "Aiwa", "Sharp", "Denon", "Mitsubishi", "G.I.Cable", "Dish_Network")) continue
            if (Regex(",\\s*(8|64)\\s*[,)]").containsMatchIn(call) || call.contains("0x4321")) continue
            val r = recognizer.recognize((v["carrier_hz"] as Number).toInt(), Golden.ints(v["timings_us"]))
            if (r == null) failures += "$call ($decoded): not recognised" else ok++
        }
        println("golden derived + IRremoteESP8266 recognised: $ok")
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun splitReportsRepeats() {
        val cmd = ProtocolCommand("NEC1", mapOf("D" to 4L, "F" to 8L))
        val t = enc.encode(cmd, 0)
        val capture = t.first + t.repeat!! + t.repeat!!
        val r = recognizer.recognize(38000, capture)!!
        assertEquals("NEC1", r.protocol)
        assertEquals(mapOf("D" to 4L, "S" to 251L, "F" to 8L), r.params)
        assertEquals(68, r.firstEntries)
        assertEquals(4, r.repeatEntries)
        assertEquals(3, r.repeats) // the press's own ditto plus two more
        assertEquals(0, r.unmatchedEntries)
        // Samsung: full-frame repeats choose NECx2.
        val sam = enc.encode(ProtocolCommand("NECx2", mapOf("D" to 7L, "S" to 7L, "F" to 2L)), 0)
        assertEquals("NECx2", recognizer.recognize(38000, sam.first)!!.protocol)
        // Pioneer and NEC2 differ only in carrier.
        val pio = enc.encode(ProtocolCommand("Pioneer", mapOf("D" to 170L, "F" to 28L)), 0)
        assertEquals("Pioneer", recognizer.recognize(40000, pio.first)!!.protocol)
        // A 48-bit NEC frame is not reported as its 32-bit prefix.
        val n48 = enc.encode(ProtocolCommand("48-NEC1", mapOf("D" to 24L, "F" to 2L, "E" to 9L)), 0)
        assertEquals("48-NEC1", recognizer.recognize(38400, n48.first)!!.protocol)
    }

    @Test
    fun cliLineFormat() {
        val ok = processLine(recognizer, """{"id": "a1", "carrierHz": 38000, "pattern": [9000, 4500, 560, 560, 560, 560, 560, 1690, 560, 560, 560, 560, 560, 560, 560, 560, 560, 560, 560, 1690, 560, 1690, 560, 560, 560, 1690, 560, 1690, 560, 1690, 560, 1690, 560, 1690, 560, 560, 560, 560, 560, 560, 560, 1690, 560, 560, 560, 560, 560, 560, 560, 560, 560, 1690, 560, 1690, 560, 1690, 560, 560, 560, 1690, 560, 1690, 560, 1690, 560, 1690, 560, 40000]}""")
        assertTrue(ok.second)
        @Suppress("UNCHECKED_CAST")
        val m = MiniJson.parse(ok.first) as Map<String, Any?>
        assertEquals("a1", m["id"])
        assertEquals("NEC1", m["protocol"])
        assertEquals(mapOf("D" to 4L, "S" to 251L, "F" to 8L), m["params"])
        val no = processLine(recognizer, """{"id": 7, "carrierHz": 38000, "pattern": [100, 200, 300, 400]}""")
        assertEquals("""{"id": 7, "protocol": null}""", no.first)
        val bad = processLine(recognizer, """{"id": "x", "pattern": "oops"}""")
        assertTrue(bad.first.contains("\"error\""))
    }

    @Test
    fun throughput() {
        val rnd = Random(3)
        val captures = (0 until 3000).map {
            val name = listOf("NEC1", "NECx2", "RC5", "Sony12", "Panasonic", "RC6", "JVC").random(rnd)
            val cmd = ProtocolCommand(name, TestUtil.randomParams(name, rnd))
            enc.encode(cmd, 0).let { it.carrierHz to jitter(it.first, rnd, 0.04, 50) }
        }
        recognizer.recognize(38000, captures[0].second)
        val t0 = System.nanoTime()
        var n = 0
        for ((c, p) in captures) if (recognizer.recognize(c, p) != null) n++
        val us = (System.nanoTime() - t0) / 1000.0 / captures.size
        println("recognizer: ${"%.0f".format(us)} us per capture, $n of ${captures.size} recognised")
        assertTrue(n >= captures.size * 0.99)
        assertTrue("too slow: $us us per capture", us < 20_000)
    }
}
