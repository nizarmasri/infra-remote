package app.infra.ir

import app.infra.core.ProtocolCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Independent confirmation of the IRP interpreter: for every canonical protocol, the production
 * output must equal the hand-written [ReferenceEncoders] output (within 2 us per duration, because
 * of rounding) across randomised parameters and several presses.
 */
class ReferenceComparisonTest {

    @Test
    fun everyCanonicalProtocolHasAReference() {
        val missing = Protocols.canonical - ReferenceEncoders.all.keys
        assertEquals("protocols without an independent reference: $missing", emptySet<String>(), missing)
    }

    @Test
    fun productionMatchesReferenceForRandomParameters() {
        val rnd = Random(20261219)
        val failures = ArrayList<String>()
        var compared = 0
        for ((name, ref) in ReferenceEncoders.all) {
            if (name !in Protocols.canonical) { failures += "$name: reference for an unsupported protocol"; continue }
            for (i in 0 until 300) {
                val params = TestUtil.randomParams(name, rnd)
                // Also exercise defaults: drop an optional parameter now and then.
                val defaults = Protocols.parameters(name)!!.filter { it.default != null }.map { it.name }
                val p = if (defaults.isNotEmpty() && i % 3 == 0) params - defaults.random(rnd) else params
                val press = i % 4
                val msg = "$name $p press=$press"
                try {
                    val exp = ref(p, press)
                    val act = Encoders.default.encode(ProtocolCommand(name, p), press)
                    if (exp.carrier != act.carrierHz) { failures += "$msg carrier ${act.carrierHz} != ${exp.carrier}"; break }
                    compare(msg + " first", exp.first, act.first)?.let { failures += it }
                    compared++
                    val er = exp.repeat
                    val ar = act.repeat
                    if ((er == null) != (ar == null)) failures += "$msg repeat presence differs (expected ${er != null})"
                    else if (er != null && ar != null) compare(msg + " repeat", er, ar)?.let { failures += it }
                } catch (e: Throwable) {
                    failures += "$msg: $e"
                }
                if (failures.size > 40) break
            }
        }
        if (failures.isNotEmpty()) fail(failures.take(40).joinToString("\n"))
        assertEquals(Protocols.canonical.size * 300, compared)
    }

    /** The comparison must be able to fail: a deliberately wrong reference is detected. */
    @Test
    fun comparisonDetectsAWrongReference() {
        val p = mapOf("D" to 4L, "F" to 8L)
        val wrong = ReferenceEncoders.all.getValue("NEC2")(mapOf("D" to 4L, "S" to 4L, "F" to 8L), 0)
        val act = Encoders.default.encode(ProtocolCommand("NEC1", p), 0)
        org.junit.Assert.assertNotNull(compare("wrong", wrong.first, act.first))
        val right = ReferenceEncoders.all.getValue("NEC1")(p, 0)
        org.junit.Assert.assertNull(compare("right", right.first, act.first))
    }

    private fun compare(msg: String, expected: DoubleArray, actual: IntArray): String? {
        val e = expected.map { it.roundToInt() }
        val ok = e.size == actual.size && e.indices.all { abs(e[it] - actual[it]) <= 2 }
        return if (ok) null else "$msg\n  expected $e\n  actual   ${actual.toList()}"
    }
}
