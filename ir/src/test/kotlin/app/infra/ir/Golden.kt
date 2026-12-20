package app.infra.ir

import app.infra.core.ProtocolCommand
import app.infra.ir.tools.MiniJson
import java.io.File

/** Access to docs/research/golden-vectors.json and the Flipper mapping of IMPORT_MAPPING.md section 2. */
object Golden {
    val file = File("../docs/research/golden-vectors.json")

    @Suppress("UNCHECKED_CAST")
    val json: Map<String, Any?> by lazy { MiniJson.parse(file.readText()) as Map<String, Any?> }

    @Suppress("UNCHECKED_CAST")
    fun list(key: String): List<Map<String, Any?>> = json[key] as List<Map<String, Any?>>

    fun ints(v: Any?): IntArray = (v as List<*>).map { (it as Number).toInt() }.toIntArray()

    private fun le(hex: String): Long =
        hex.trim().split(Regex("\\s+")).map { it.toLong(16) }.withIndex().sumOf { (i, b) -> b shl (8 * i) }

    private fun rev(v: Long, n: Int): Long = (0 until n).fold(0L) { acc, i -> acc or (((v shr i) and 1L) shl (n - 1 - i)) }

    /** IMPORT_MAPPING.md section 2, executable. Null when the signal has no IRP equivalent. */
    fun flipper(protocol: String, address: String, command: String): ProtocolCommand? {
        val a = le(address)
        val c = le(command)
        fun pc(p: String, vararg kv: Pair<String, Long>) = ProtocolCommand(p, mapOf(*kv))
        return when (protocol) {
            "NEC" -> pc("NEC1", "D" to (a and 0xFF), "F" to (c and 0xFF))
            "NECext" -> pc("NEC1-f16", "D" to (a and 0xFF), "S" to ((a shr 8) and 0xFF), "F" to (c and 0xFF), "E" to ((c shr 8) and 0xFF))
            "NEC42" -> pc("Aiwa", "D" to (a and 0xFF), "S" to ((a shr 8) and 0x1F), "F" to (c and 0xFF))
            "NEC42ext" -> if (((a shr 13) and 0x1FFF) == (a.inv() and 0x1FFF) && ((c shr 8) and 0xFF) == (c.inv() and 0xFF)) {
                pc("Aiwa", "D" to (a and 0xFF), "S" to ((a shr 8) and 0x1F), "F" to (c and 0xFF))
            } else null
            "Samsung32" -> pc("NECx2", "D" to (a and 0xFF), "S" to (a and 0xFF), "F" to (c and 0xFF))
            "SIRC" -> pc("Sony12", "D" to (a and 0x1F), "F" to (c and 0x7F))
            "SIRC15" -> pc("Sony15", "D" to (a and 0xFF), "F" to (c and 0x7F))
            "SIRC20" -> pc("Sony20", "D" to (a and 0x1F), "S" to ((a shr 5) and 0xFF), "F" to (c and 0x7F))
            "RC5" -> pc("RC5", "D" to (a and 0x1F), "F" to (c and 0x3F))
            "RC5X" -> pc("RC5", "D" to (a and 0x1F), "F" to (c and 0x3F) + 64)
            "RC6" -> pc("RC6", "D" to (a and 0xFF), "F" to (c and 0xFF))
            "RCA" -> pc("RCA-38", "D" to rev(a and 0xF, 4), "F" to rev(c and 0xFF, 8))
            "Pioneer" -> pc("Pioneer", "D" to (a and 0xFF), "F" to (c and 0xFF))
            "Kaseikyo" -> {
                val g2 = a and 0xF; val g1 = (a shr 4) and 0xF; val vendor = (a shr 8) and 0xFFFF; val id = (a shr 24) and 3
                val m = vendor and 0xFF; val n = vendor shr 8
                val x = ((m xor n) xor ((m xor n) shr 4)) and 0xF
                val b2 = x or (g1 shl 4); val b3 = g2 or ((c and 0xF) shl 4); val b4 = ((id shl 6) or (c shr 4)) and 0xFF
                when {
                    vendor == 0x2002L -> pc("Panasonic", "D" to b2, "S" to b3, "F" to b4)
                    vendor == 0x3254L -> pc("Denon-K", "D" to g1, "S" to g2, "F" to (c or (id shl 10)))
                    vendor == 0x0103L -> pc("JVC-48", "D" to b2, "S" to b3, "F" to b4)
                    x == 0L -> pc("Kaseikyo", "M" to m, "N" to n, "D" to g1, "S" to b3, "F" to b4, "E" to ((b3 xor b4) and 0xF))
                    else -> null
                }
            }
            else -> null
        }
    }

    /**
     * Compares a captured/foreign frame with a rendering: every entry except a final gap within
     * max([rel], [absUs]) of the rendering. Returns null if fine, else a description.
     */
    fun compareFrame(capture: IntArray, rendered: IntArray, rel: Double, absUs: Int): String? {
        val n = if (capture.size % 2 == 0) capture.size - 1 else capture.size
        if (rendered.size < n) return "rendering has ${rendered.size} entries, capture ${capture.size}"
        for (i in 0 until n) {
            val tol = maxOf(rendered[i] * rel, absUs.toDouble())
            if (Math.abs(capture[i] - rendered[i]) > tol) return "entry $i: capture ${capture[i]} vs rendered ${rendered[i]}"
        }
        return null
    }
}
