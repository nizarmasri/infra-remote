package app.infra.ir

import app.infra.core.IrTransmission
import app.infra.core.ProtocolCommand
import kotlin.random.Random

/** Shared helpers for the :ir tests. */
object TestUtil {
    val enc = Encoders.default

    fun cmd(protocol: String, vararg p: Pair<String, Long>) = ProtocolCommand(protocol, mapOf(*p))

    fun encode(protocol: String, vararg p: Pair<String, Long>, press: Int = 0): IrTransmission =
        enc.encode(cmd(protocol, *p), press)

    /** Random valid parameters for a protocol (every declared non-toggle parameter is given). */
    fun randomParams(protocol: String, rnd: Random): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (p in Protocols.parameters(protocol)!!) {
            if (p.toggle) continue
            out[p.name] = if (p.max - p.min >= Int.MAX_VALUE) rnd.nextLong(p.min, p.max) else p.min + rnd.nextLong(p.max - p.min + 1)
        }
        return out
    }

    fun IntArray.total(): Long = sumOf { it.toLong() }

    fun assertWithin(expected: IntArray, actual: IntArray, tolUs: Int, msg: String) {
        if (expected.size != actual.size || expected.indices.any { kotlin.math.abs(expected[it] - actual[it]) > tolUs }) {
            throw AssertionError("$msg\nexpected ${expected.toList()}\nactual   ${actual.toList()}")
        }
    }
}
