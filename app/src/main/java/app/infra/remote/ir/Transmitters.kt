package app.infra.remote.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import android.os.SystemClock
import android.util.Log
import app.infra.core.IrTransmitter
import app.infra.remote.BuildConfig

const val IR_LOG_TAG = "InfraIr"

/**
 * The phone's IR blaster through [ConsumerIrManager], following the checklist in
 * docs/research/consumerir-notes.md section 7. [transmit] blocks for the pattern duration: call it
 * only from the sender's worker thread, never from the main thread. Patterns are passed through as
 * given (odd or even length; the sender already trimmed and split them).
 */
class ConsumerIrTransmitter(context: Context) : IrTransmitter {

    private val manager: ConsumerIrManager? =
        try { context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager } catch (_: Throwable) { null }

    override val hasEmitter: Boolean by lazy {
        try { manager?.hasIrEmitter() == true } catch (_: Throwable) { false }
    }

    /**
     * Read once; empty means unknown (treated as 30-60 kHz). Mapped as reported: a single-value range
     * (min == max, e.g. the POCO's 30/33/36/38/40/56 kHz) becomes `38000..38000`.
     */
    override val carrierRanges: List<IntRange> by lazy {
        try {
            manager?.carrierFrequencies?.map { it.minFrequency..it.maxFrequency }.orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Sends [carrierHz] exactly as the engine resolved it against [carrierRanges] (the engine's
     * carrier rule is the single policy, review 3 R3-IR3). HAL exceptions propagate unchanged, so a
     * failure reaches the "Couldn't send" snackbar.
     */
    override fun transmit(carrierHz: Int, pattern: IntArray) {
        val m = manager ?: throw UnsupportedOperationException("IR emitter not available")
        val start = if (BuildConfig.HARNESS) SystemClock.elapsedRealtimeNanos() else 0L
        m.transmit(carrierHz, pattern)
        if (BuildConfig.HARNESS) logTransmit("hw", carrierHz, pattern, (SystemClock.elapsedRealtimeNanos() - start) / 1000)
    }
}

/**
 * Debug/QA stand-in when the device has no emitter (the emulator): reports an emitter, sleeps for
 * the duration of the pattern it is given (odd lengths ending on ON are normal: the sender trims
 * trailing gaps and paces them itself), and logs one `InfraIr` line per call so tests can assert on
 * logcat.
 */
class LoggingIrTransmitter : IrTransmitter {
    override val hasEmitter: Boolean get() = true
    override val carrierRanges: List<IntRange> = listOf(30_000..60_000)

    override fun transmit(carrierHz: Int, pattern: IntArray) {
        require(pattern.isNotEmpty() && pattern.all { it > 0 }) { "Non-positive IR slice" }
        val total = pattern.sumOf { it.toLong() }
        require(total <= 2_000_000) { "IR pattern too long" }
        val start = SystemClock.elapsedRealtimeNanos()
        Thread.sleep(total / 1000, ((total % 1000) * 1000).toInt())
        logTransmit("fake", carrierHz, pattern, (SystemClock.elapsedRealtimeNanos() - start) / 1000)
    }
}

/** A transmitter that has no emitter (release builds on phones without a blaster; harness "noir"). */
object NoIrTransmitter : IrTransmitter {
    override val hasEmitter: Boolean get() = false
    override val carrierRanges: List<IntRange> get() = emptyList()
    override fun transmit(carrierHz: Int, pattern: IntArray) =
        throw UnsupportedOperationException("IR emitter not available")
}

internal fun logTransmit(kind: String, carrierHz: Int, pattern: IntArray, elapsedUs: Long) {
    val total = pattern.sumOf { it.toLong() }
    val hash = Integer.toHexString(pattern.contentHashCode())
    Log.i(IR_LOG_TAG, "tx $kind carrier=$carrierHz entries=${pattern.size} total=${total}us hash=$hash elapsed=${elapsedUs}us")
}
