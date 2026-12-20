package app.infra.lib.buttons

import app.infra.core.DeviceCategory
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Random

class RobustnessTest {

    private fun exercise(lib: ButtonLibrary, rnd: Random) {
        for (c in lib.categories) {
            val brands = lib.brands(c)
            for (b in brands.shuffled(rnd).take(12)) {
                for (s in lib.codesets(c, b.id).take(3)) {
                    lib.load(c, s.ref)
                    lib.restore(c, lib.snapshot(c, s.ref))
                }
            }
        }
    }

    private inline fun expectCleanFailure(what: String, block: () -> Unit) {
        try {
            block()
        } catch (_: CorruptPackException) {
        } catch (_: NoSuchElementException) {
        } catch (e: Throwable) {
            fail("$what: unexpected ${e::class.java.name}: ${e.message}")
        }
    }

    @Test fun truncatedPacksFailCleanly() {
        val bytes = TestPack.bytes
        for (len in listOf(0, 7, 23, 24, 100, 1000, bytes.size / 3, bytes.size - 1)) {
            expectCleanFailure("truncated to $len") {
                exercise(ButtonLibrary(ByteBuffer.wrap(bytes.copyOf(len))), Random(len.toLong()))
            }
        }
    }

    @Test fun mutatedPacksNeverCrashOrHang() {
        val original = TestPack.bytes
        val rnd = Random(42)
        val start = System.nanoTime()
        repeat(300) { round ->
            val b = original.copyOf()
            // the header and section table are mutated often, the rest at random positions
            repeat(1 + rnd.nextInt(8)) {
                val pos = if (rnd.nextInt(3) == 0) rnd.nextInt(400) else rnd.nextInt(b.size)
                b[pos] = rnd.nextInt(256).toByte()
            }
            expectCleanFailure("round $round") { exercise(ButtonLibrary(ByteBuffer.wrap(b)), Random(round.toLong())) }
        }
        assertTrue("fuzzing took too long", System.nanoTime() - start < 120_000_000_000L)
    }

    @Test fun corruptSnapshotsAreRejected() {
        val lib = TestPack.library
        val info = lib.codesets(DeviceCategory.TV, "samsung").first()
        val snap = lib.snapshot(DeviceCategory.TV, info.ref)
        val rnd = Random(7)
        for (len in listOf(0, 3, 4, snap.size / 2, snap.size - 1)) {
            try {
                lib.restore(DeviceCategory.TV, snap.copyOf(len))
                fail("truncated snapshot ($len) accepted")
            } catch (_: IllegalArgumentException) {
            }
        }
        repeat(500) {
            val b = snap.copyOf()
            b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte()
            try {
                lib.restore(DeviceCategory.TV, b)
            } catch (_: IllegalArgumentException) {
            } catch (e: Throwable) {
                fail("unexpected ${e::class.java.name}: ${e.message}")
            }
        }
    }

    @Test fun performanceBudgets() {
        // Warm up class loading and the JIT once, then time a fresh instance as the app would see it.
        ButtonLibrary(TestPack.buffer).let { warm -> warm.categories.forEach { warm.brands(it) } }
        val t0 = System.nanoTime()
        val lib = ButtonLibrary(TestPack.buffer)
        val construct = (System.nanoTime() - t0) / 1e6
        assertTrue("construction took $construct ms", construct < 20)
        val largest = lib.categories.maxByOrNull { lib.brands(it).size }!!
        val fresh = ButtonLibrary(TestPack.buffer)
        val t1 = System.nanoTime()
        val brands = fresh.brands(largest)
        val brandsMs = (System.nanoTime() - t1) / 1e6
        assertTrue("brands($largest) took $brandsMs ms", brandsMs < 50)
        val t2 = System.nanoTime()
        fresh.brands(largest)
        assertTrue("cached brands() too slow", (System.nanoTime() - t2) / 1e6 < 2)
        var worstCodesets = 0.0
        var worstLoad = 0.0
        for (b in brands.take(50)) {
            val t3 = System.nanoTime()
            val sets = fresh.codesets(largest, b.id)
            worstCodesets = maxOf(worstCodesets, (System.nanoTime() - t3) / 1e6)
            for (s in sets) {
                val t4 = System.nanoTime()
                fresh.load(largest, s.ref)
                worstLoad = maxOf(worstLoad, (System.nanoTime() - t4) / 1e6)
            }
        }
        assertTrue("codesets() took $worstCodesets ms", worstCodesets < 10)
        assertTrue("load() took $worstLoad ms", worstLoad < 10)
        println("perf: construct=${"%.2f".format(construct)}ms brands($largest)=${"%.2f".format(brandsMs)}ms " +
            "worst codesets=${"%.2f".format(worstCodesets)}ms worst load=${"%.2f".format(worstLoad)}ms")
    }
}
