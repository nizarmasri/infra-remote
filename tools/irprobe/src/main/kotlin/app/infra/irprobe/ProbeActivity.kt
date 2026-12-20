package app.infra.irprobe

import android.app.Activity
import android.hardware.ConsumerIrManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView

/**
 * Sends harmless, non-command burst trains (no remote-control header, so no appliance reacts) and
 * records what the phone's IR stack accepts: total duration, entry count, odd/even length,
 * trailing gap handling, carriers and per-call latency. Results go to logcat tag IrProbe.
 */
class ProbeActivity : Activity() {
    private lateinit var text: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        text = TextView(this).apply { textSize = 11f; setPadding(24, 96, 24, 24) }
        setContentView(ScrollView(this).apply { addView(text) })
        Thread({ run() }, "ir-probe").start()
    }

    private fun out(line: String) {
        Log.i("IrProbe", line)
        runOnUiThread { text.append(line + "\n") }
    }

    private fun pattern(entries: Int, sliceUs: Int): IntArray = IntArray(entries) { sliceUs }

    private fun send(ir: ConsumerIrManager, label: String, carrier: Int, p: IntArray) {
        val total = p.sumOf { it.toLong() }
        val t0 = SystemClock.elapsedRealtimeNanos()
        val result = try {
            ir.transmit(carrier, p)
            "OK"
        } catch (e: Throwable) {
            "THROW ${e.javaClass.simpleName}: ${e.message}"
        }
        val elapsedUs = (SystemClock.elapsedRealtimeNanos() - t0) / 1000
        out("$label carrier=$carrier entries=${p.size} totalUs=$total elapsedUs=$elapsedUs -> $result")
        SystemClock.sleep(250)
    }

    private fun run() {
        val ir = getSystemService(ConsumerIrManager::class.java)
        if (ir == null) { out("NO MANAGER"); out("DONE"); return }
        out("hasIrEmitter=${ir.hasIrEmitter()}")
        val ranges = try { ir.carrierFrequencies } catch (e: Throwable) { out("ranges THROW $e"); null }
        out("ranges=" + (ranges?.joinToString { "${it.minFrequency}-${it.maxFrequency}" } ?: "null"))
        if (!ir.hasIrEmitter()) { out("DONE"); return }

        // A. Total duration sweep (4 ms slices, odd length so the call ends on an ON pulse).
        for (ms in intArrayOf(50, 100, 200, 300, 400, 450, 480, 500, 520, 600, 800, 1000, 1500, 1900)) {
            val n = (ms * 1000 / 4000) or 1
            send(ir, "A.duration ${ms}ms", 38000, pattern(n, 4000))
        }
        // B. Entry count sweep (100 us slices keep the total under 450 ms).
        for (n in intArrayOf(201, 501, 801, 999, 1001, 1023, 1025, 1201, 1501, 2001, 4001)) {
            send(ir, "B.count $n", 38000, pattern(n, 100))
        }
        // C. Odd versus even length, short patterns.
        send(ir, "C.odd9", 38000, pattern(9, 600))
        send(ir, "C.even10", 38000, pattern(10, 600))
        // D. Trailing gap: does the call block for the final OFF period?
        send(ir, "D.trail100ms", 38000, intArrayOf(9000, 4500, 560, 100000))
        send(ir, "D.notrail", 38000, intArrayOf(9000, 4500, 560))
        // E. Long internal gap and long single mark.
        send(ir, "E.gap200ms", 38000, intArrayOf(2000, 200000, 2000))
        send(ir, "E.mark50ms", 38000, intArrayOf(50000, 5000, 600))
        // F. Carriers.
        for (c in intArrayOf(30000, 33000, 36000, 36700, 38000, 38400, 40000, 56000, 57600, 60000, 25000, 20000, 70000)) {
            send(ir, "F.carrier", c, pattern(21, 600))
        }
        // G. Per-call latency: 20 back-to-back 10.2 ms patterns.
        val small = pattern(17, 600)
        val t0 = SystemClock.elapsedRealtimeNanos()
        val each = LongArray(20)
        var failed = 0
        for (i in 0 until 20) {
            val s = SystemClock.elapsedRealtimeNanos()
            try { ir.transmit(38000, small) } catch (e: Throwable) { failed++ }
            each[i] = (SystemClock.elapsedRealtimeNanos() - s) / 1000
        }
        val totalUs = (SystemClock.elapsedRealtimeNanos() - t0) / 1000
        out("G.latency patternUs=${small.sumOf { it.toLong() }} calls=20 failed=$failed totalUs=$totalUs perCallUs=${each.joinToString(",")}")
        // H. A realistic NEC-style frame followed by repeat frames, each as its own call, paced by the clock.
        val nec = IntArray(67) { i -> when { i == 0 -> 9000; i == 1 -> 4500; i % 2 == 0 -> 560; else -> if ((i / 2) % 3 == 0) 1690 else 560 } }
        send(ir, "H.frame67", 38000, nec)
        out("DONE")
    }
}
