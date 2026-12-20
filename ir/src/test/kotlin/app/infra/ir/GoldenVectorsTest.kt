package app.infra.ir

import app.infra.core.ProtocolCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * docs/research/golden-vectors.json: spec-exact renders from an independent renderer, exact
 * IRremoteESP8266 encoder outputs, and real noisy Flipper captures with their expected decodes.
 */
class GoldenVectorsTest {

    @Before
    fun present() = assumeTrue("golden vectors not present", Golden.file.exists())

    private fun parseParams(text: String): Map<String, Long> =
        Regex("\\b([A-Za-z]+)=(-?\\d+)").findAll(text).associate { it.groupValues[1] to it.groupValues[2].toLong() }

    /** first, then repeat frames: what a long press would put on air. */
    private fun stream(cmd: ProtocolCommand, press: Int = 0): IntArray {
        val t = Encoders.default.encode(cmd, press)
        var s = t.first
        repeat(8) { s += t.repeat ?: t.first }
        return s
    }

    @Test
    fun derivedIrpVectorsMatchExactly() {
        val failures = ArrayList<String>()
        val vectors = Golden.list("derived_irp")
        assertEquals(16, vectors.size)
        for (v in vectors) {
            val proto = v["protocol"] as String
            val params = parseParams((v["params"] as String).substringBefore("("))
            val press = (params["T"] ?: 0L).toInt()
            val timings = Golden.ints(v["timings_us"])
            val cmd = ProtocolCommand(proto, params - "T")
            assertEquals("$proto carrier", (v["carrier_hz"] as Number).toInt(), Encoders.default.encode(cmd, press).carrierHz)
            val mine = stream(cmd, press)
            // Every entry except the very last (the final gap) must be equal within 1 us of rounding.
            Golden.compareFrame(timings, mine, 0.0, 1)?.let { failures += "$proto $params: $it" }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun irremoteEsp8266EncoderOutputsMatch() {
        val failures = ArrayList<String>()
        var checked = 0
        for (v in Golden.list("irremoteesp8266")) {
            val decoded = v["decoded_first_frame"] as? String ?: continue
            var proto = decoded.substringBefore(' ')
            if (proto !in Protocols.accepted || decoded.contains("mode=") || decoded.contains("bytes=")) continue
            // Non-standard bit counts (sendDISH(x, 8), sendDISH(x, 64)...) are not real frames of the protocol.
            if (Regex(",\\s*(8|64)\\s*[,)]").containsMatchIn(v["call"] as String)) continue
            // Synthetic test values that are not valid frames (the complement byte is wrong):
            // sendPioneer(0) has byte4 = 0 instead of ~F; sendSamsung36(0) has byte5 = 0 ("byte5=0").
            if (decoded.contains("byte5=") || (v["call"] as String).startsWith("sendPioneer(")) continue
            val params = parseParams(decoded.substringAfter(' ').replace(Regex("\\(.*?\\)"), "")).filterKeys { it in setOf("D", "S", "F", "E") }
            if (proto == "NEC1" && "E" in params) proto = "NEC1-f16"
            val press = Regex("\\bT=(\\d)").find(decoded)?.groupValues?.get(1)?.toInt() ?: 0
            val first = Golden.ints(v["first_frame_us"])
            val cmd = ProtocolCommand(proto, params)
            val mine = try {
                stream(cmd, press)
            } catch (e: IllegalArgumentException) {
                // e.g. sendMitsubishi(0x4321) decodes to D=194, outside IRP Mitsubishi's D:0..127.
                println("skipped ${v["call"]}: ${e.message}")
                continue
            }
            // IRremoteESP8266 uses its own nominal timings: max(10 %, 60 us) as the research recommends,
            // 20 % where its constants differ from IRP's (Pioneer bit mark 487 vs 564, Samsung36 490 vs 560).
            val rel = if (proto == "Pioneer" || proto == "Samsung36") 0.20 else 0.10
            Golden.compareFrame(first, mine, rel, 60)?.let { failures += "${v["call"]} -> $cmd: $it" }
            val carrier = (v["carrier_hz"] as Number).toInt()
            val mineCarrier = Encoders.default.encode(cmd, press).carrierHz
            if (Math.abs(carrier - mineCarrier) > mineCarrier * 0.1) failures += "${v["call"]} carrier $carrier vs $mineCarrier"
            checked++
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
        assertTrue("checked only $checked vectors", checked >= 70)
    }

    @Test
    fun flipperCapturesMatchTheMappedCommands() {
        val failures = ArrayList<String>()
        var checked = 0
        for (v in Golden.list("flipper")) {
            if (v["kind"] != "decoder") continue
            @Suppress("UNCHECKED_CAST")
            val exp = v["expected_first"] as Map<String, Any?>
            val cmd = Golden.flipper(exp["protocol"] as String, exp["address"] as String, exp["command"] as String) ?: continue
            val capture = Golden.ints(v["first_frame_us"])
            // Real remotes and captures: receivers tolerate about 25 %; RCA marks run 20 % long.
            val results = (0..1).map { press -> Golden.compareFrame(capture, stream(cmd, press), 0.25, 150) }
            if (results.all { it != null }) failures += "${v["file"]} ${v["name"]} -> $cmd: ${results[0]}"
            checked++
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
        assertTrue("checked only $checked captures", checked >= 40)
    }
}
