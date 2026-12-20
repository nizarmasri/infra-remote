package app.infra.ir

/** Monotonic time source for [DefaultIrSender]; replaceable in tests. */
fun interface IrClock {
    fun nanoTime(): Long

    companion object {
        val SYSTEM: IrClock = IrClock { System.nanoTime() }
    }
}

/**
 * Tunables of [DefaultIrSender]. Defaults follow docs/research/consumerir-notes.md section 7: lirc
 * based kernels (Xiaomi/POCO/MediaTek) may reject a single `transmit()` above 500 ms or 1024 entries
 * even though ConsumerIrService allows 2 s, and HALs may drop a pattern's trailing gap.
 */
data class SenderConfig(
    /**
     * Longest signal (trailing gap excluded) passed to one `transmit()` call. 480 ms: the kernel checks
     * the exact sum of the values passed (<= 500 ms), and a HAL that rounds every entry to whole carrier
     * periods adds at most ~13 ms on 1000 entries. Fits three-frame Gree states (~453 ms) in one call.
     */
    val maxCallUs: Int = 480_000,
    /** Most entries passed to one `transmit()` call. */
    val maxCallEntries: Int = 1000,
    /** OFF gaps at least this long are where a pattern that exceeds the call budget is split. */
    val minSplitGapUs: Int = 10_000,
    /**
     * A part over [maxCallUs] with no gap of at least [minSplitGapUs] is one frame (its gaps are data
     * or header spaces): it is sent whole if its signal is at most this long (and within
     * [maxCallEntries]) rather than cut inside the frame. 490 ms keeps the HAL-rounding margin below
     * the 500 ms kernel limit. 0 disables.
     */
    val wholeFrameMaxUs: Int = 490_000,
    /**
     * Safety net for longer over-budget patterns without any [minSplitGapUs] gap (captures of one
     * frame repeated with ~5-9 ms gaps): they are split at their longest gaps down to this floor.
     * Only a burst without any such gap is sent whole.
     */
    val fallbackSplitGapUs: Int = 3_000,
    /**
     * Drop each call's final OFF gap (calls then end on an ON pulse) and time it with the engine's
     * clock instead, so HALs that drop or keep a trailing gap behave the same.
     */
    val trimTrailingGap: Boolean = true,
    /** Hold-to-repeat: repeat frames are grouped into calls of about this length (at least one frame). */
    val holdCallTargetUs: Int = 110_000,
    /** Hold-to-repeat: never group more than this much signal into one call (release latency bound). */
    val holdCallMaxUs: Int = 220_000,
    /**
     * A held command without a repeat part resends `first` (a full frame, which receivers such as
     * air conditioners act on every time). The first resend waits this long from the start of the
     * first send, so an ordinary tap of 130-300 ms never sends twice (the design's 400 ms hold delay).
     */
    val firstResendDelayUs: Int = 400_000,
    /** After that, start-to-start interval of the resends (at least the frame's own duration). */
    val resendIntervalUs: Int = 150_000,
    /** Silence added after the end of one request before the next request (tap or press) starts. */
    val interCommandGapUs: Int = 50_000,
    /** Pending (not yet started) requests kept; when full, the oldest pending request is dropped. */
    val maxPending: Int = 4,
    /**
     * Carrier outside every reported range: use the nearest range bound or listed value whose window of
     * this fraction (of that value) contains it; if none does, the carrier is passed through unchanged.
     */
    val carrierTolerance: Double = 0.15,
) {
    init {
        require(maxCallUs in 1..2_000_000) { "maxCallUs must be in 1..2000000" }
        require(maxCallEntries >= 1) { "maxCallEntries must be >= 1" }
        require(minSplitGapUs >= 1) { "minSplitGapUs must be >= 1" }
        require(wholeFrameMaxUs in 0..2_000_000) { "wholeFrameMaxUs must be in 0..2000000" }
        require(fallbackSplitGapUs in 1..minSplitGapUs) { "fallbackSplitGapUs must be in 1..minSplitGapUs" }
        require(firstResendDelayUs >= 0 && resendIntervalUs >= 1) { "bad resend timing" }
        require(holdCallTargetUs >= 1 && holdCallMaxUs >= holdCallTargetUs) { "bad hold call sizes" }
        require(maxPending >= 1) { "maxPending must be >= 1" }
        require(carrierTolerance >= 0.0) { "carrierTolerance must be >= 0" }
    }
}

internal object Carrier {
    /**
     * The carrier to send for [hz] given the emitter's [ranges]; the only carrier policy of the product.
     * - no ranges reported, or [hz] inside a range: [hz] unchanged;
     * - else the range bound (or single listed value) nearest to [hz] among those within [tolerance] of
     *   themselves, checking the neighbours on both sides (ties: the lower value);
     * - else [hz] unchanged: the engine never refuses a carrier; a HAL that does throws from
     *   `transmit()` and the failure is reported.
     *
     * POCO X8 Pro Max (30/33/36/38/40/56 kHz): 38.4k -> 38000, 36.7k -> 36000, 57.6k -> 56000,
     * 40.244k -> 40000, 35k -> 36000, 26k -> 30000, 47k -> 47000 (outside 40k's and 56k's windows).
     */
    fun resolve(hz: Int, ranges: List<IntRange>, tolerance: Double): Int {
        if (ranges.isEmpty() || ranges.any { hz in it }) return hz
        var best = -1
        var bestDistance = Long.MAX_VALUE
        for (r in ranges) {
            for (candidate in intArrayOf(r.first, r.last)) {
                val distance = Math.abs(candidate.toLong() - hz)
                if (distance > candidate * tolerance) continue
                if (distance < bestDistance || (distance == bestDistance && candidate < best)) {
                    best = candidate
                    bestDistance = distance
                }
            }
        }
        return if (best >= 0) best else hz
    }
}

/** One `transmit()` call: [pattern] starts [offsetUs] after the start of its logical pattern. */
internal class Call(val pattern: IntArray, val offsetUs: Long)

internal object CallPlanner {
    /** Gaps within this fraction of the longest candidate gap count as "the longest gaps" of a part. */
    private const val GAP_CLASS = 0.7

    /**
     * Cuts one logical pattern (ON first, OFF last) into `transmit()` calls.
     *
     * A pattern within the budget is one call. A longer one is cut at its longest OFF gaps: the
     * candidates are gaps of at least [SenderConfig.minSplitGapUs]. A part with none is one frame: it is
     * sent whole up to [SenderConfig.wholeFrameMaxUs], and only a longer one is cut at gaps of at least
     * [SenderConfig.fallbackSplitGapUs]. Of the candidates, only gaps at least 70 % as long as the
     * longest are used (inter-frame gaps, never a frame's own shorter header spaces), and the part is
     * packed greedily into as few calls as fit. A piece still over budget is cut again the same way at
     * its own longest gaps. A burst with no usable gap is sent whole (never cut inside a burst) and may
     * be rejected by the device. With [SenderConfig.trimTrailingGap] each call ends on its last ON.
     */
    fun plan(pattern: IntArray, cfg: SenderConfig): List<Call> {
        require(pattern.isNotEmpty() && pattern.size % 2 == 0) { "pattern must be non-empty and even" }
        val prefix = LongArray(pattern.size + 1)
        for (i in pattern.indices) prefix[i + 1] = prefix[i] + pattern[i]
        val ranges = ArrayList<IntRange>()
        split(pattern, prefix, 0, pattern.size, cfg, ranges)
        return ranges.map { r ->
            val end = if (cfg.trimTrailingGap) r.last else r.last + 1 // r.last is the part's final OFF index
            Call(pattern.copyOfRange(r.first, end), prefix[r.first])
        }
    }

    /** True if [a, b) (b - 1 being its final OFF) fits one call. */
    private fun fits(prefix: LongArray, a: Int, b: Int, cfg: SenderConfig): Boolean {
        val signalUs = prefix[b - 1] - prefix[a] // without the part's final gap
        val entries = if (cfg.trimTrailingGap) b - a - 1 else b - a
        return signalUs <= cfg.maxCallUs && entries <= cfg.maxCallEntries
    }

    private fun split(p: IntArray, prefix: LongArray, a: Int, b: Int, cfg: SenderConfig, out: MutableList<IntRange>) {
        if (fits(prefix, a, b, cfg)) {
            out += a until b
            return
        }
        // OFF entries strictly inside the part (the part starts with ON at an even index).
        var candidates = (a + 1 until b - 1 step 2).filter { p[it] >= cfg.minSplitGapUs }
        if (candidates.isEmpty()) {
            // One frame (no inter-frame gap): never cut it at its data spaces if it can go whole.
            val signalUs = prefix[b - 1] - prefix[a]
            val entries = if (cfg.trimTrailingGap) b - a - 1 else b - a
            if (signalUs <= cfg.wholeFrameMaxUs && entries <= cfg.maxCallEntries) {
                out += a until b
                return
            }
            candidates = (a + 1 until b - 1 step 2).filter { p[it] >= cfg.fallbackSplitGapUs }
        }
        if (candidates.isEmpty()) {
            out += a until b
            return
        }
        val longest = candidates.maxOf { p[it] }
        val cuts = candidates.filter { p[it] >= longest * GAP_CLASS }
        // Greedy packing: from each start, cut at the furthest class gap that still fits the budget.
        val pieces = ArrayList<IntRange>()
        var start = a
        while (true) {
            if (fits(prefix, start, b, cfg)) {
                pieces += start until b
                break
            }
            var cut = -1
            for (g in cuts) {
                if (g <= start) continue
                if (fits(prefix, start, g + 1, cfg)) cut = g else break
            }
            if (cut < 0) cut = cuts.firstOrNull { it > start } ?: -1 // one section over budget: keep it whole
            if (cut < 0) {
                pieces += start until b
                break
            }
            pieces += start..cut
            start = cut + 1
        }
        for (piece in pieces) {
            if (piece.first == a && piece.last == b - 1) out += piece // no progress possible
            else split(p, prefix, piece.first, piece.last + 1, cfg, out)
        }
    }
}
