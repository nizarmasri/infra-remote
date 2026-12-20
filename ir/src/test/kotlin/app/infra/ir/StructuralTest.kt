package app.infra.ir

import app.infra.ir.TestUtil.total
import app.infra.core.ProtocolCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/** Structural properties of every supported protocol across randomised parameters. */
class StructuralTest {

    private fun checkPattern(name: String, p: IntArray) {
        assertTrue("$name: empty", p.isNotEmpty())
        assertEquals("$name: odd length", 0, p.size % 2)
        assertTrue("$name: non-positive duration ${p.toList()}", p.all { it > 0 })
        assertTrue("$name: too long ${p.total()}", p.total() <= IrpEncoder.MAX_PATTERN_US)
    }

    @Test
    fun everyAcceptedNameRendersWithRandomParameters() {
        val rnd = Random(1234)
        val failures = ArrayList<String>()
        for (name in Protocols.accepted) {
            repeat(200) { i ->
                val params = TestUtil.randomParams(name, rnd)
                try {
                    val t = Encoders.default.encode(ProtocolCommand(name, params), i)
                    checkPattern("$name$params", t.first)
                    t.repeat?.let { checkPattern("$name$params repeat", it) }
                    assertEquals(Protocols.carrierHz(name), t.carrierHz)
                } catch (e: Throwable) {
                    failures += "$name $params: $e"
                    return@repeat
                }
            }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }
}
