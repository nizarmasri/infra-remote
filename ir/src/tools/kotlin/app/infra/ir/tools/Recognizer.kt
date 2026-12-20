package app.infra.ir.tools

import app.infra.core.ProtocolCommand
import app.infra.ir.Encoders
import app.infra.ir.FrameParts
import app.infra.ir.IrpEncoder
import app.infra.ir.Protocols
import kotlin.random.Random

/** A recognised capture. The split fields say how the capture's entries were explained. */
class Recognition(
    val protocol: String,
    val params: Map<String, Long>,
    /** Press parity whose toggle value reproduced the capture (0 for protocols without a toggle). */
    val press: Int,
    /** Entries of the capture forming the first frame, including the gap after it when present. */
    val firstEntries: Int,
    /** Entries of each repeat frame matched after the first frame (0 if none). */
    val repeatEntries: Int,
    /** Number of repeat frames matched after the first frame. */
    val repeats: Int,
    /** Trailing entries of the capture that no frame explained. */
    val unmatchedEntries: Int,
)

/**
 * Build-time raw-capture recognizer: given carrier + microsecond pattern, finds the supported
 * protocol and parameters that reproduce it. Not shipped in the app.
 *
 * How it works ("probe-learned layouts", no per-protocol decoder code): for every protocol (and
 * toggle value) the production encoder renders frames with single parameter bits flipped against a
 * few backgrounds. That tells, for every position of the frame (a duration for fixed-structure
 * protocols, a half-bit level for bi-phase / pulse-position ones), which bits can change it.
 * Positions influenced by the same small set of bits form a group; a capture is decoded by choosing,
 * per group, the bit combination whose rendered values best fit all of the group's positions
 * (multi-bit symbols, complemented copies and pulse-position slots are thus decoded jointly).
 *
 * Nothing is reported unless it is **verified**: the decoded parameters are re-encoded with the
 * production encoder and every duration of the captured first frame except its final gap must lie
 * within max([relTolerance], [absToleranceUs]) of the rendering (tightened to 45 % of the spacing
 * between alternative values where symbols are close, e.g. XMP nibbles), the carrier must be within
 * [carrierTolerance] (skipped when the capture's carrier is unknown, <= 0), the capture must not
 * continue the frame with a short gap (no prefix matches), and a capture with no matched repeat may
 * not carry a substantial unexplained tail. When several protocols reproduce a capture (NEC1 vs
 * NEC1-f16 vs Apple...), the one explaining the most entries (repeats included) wins, then a clearly
 * nearer carrier, then irdb popularity.
 */
class Recognizer(
    val relTolerance: Double = 0.20,
    val absToleranceUs: Int = 150,
    val carrierTolerance: Double = 0.10,
    protocols: Collection<String> = Protocols.canonical,
) {
    private val encoder = Encoders.default as IrpEncoder

    /** Protocols for which no complete model could be built (reported by tests and the CLI). */
    val unsupported: List<String>

    private val models: List<Model>

    init {
        val ms = ArrayList<Model>()
        val bad = ArrayList<String>()
        for (p in protocols) {
            val built = try { buildModels(p) } catch (e: Exception) { null }
            if (built.isNullOrEmpty()) bad += p else ms += built
        }
        models = ms
        unsupported = bad
    }

    // ------------------------------------------------------------------ model

    private class Bit(val param: String, val index: Int)

    /**
     * [bits] influence every one of [positions] (and nothing else does); [values] holds, per bit
     * combination (mask over [bits]), the rendered value at each position. [assigned] are the bits
     * whose value is taken from this group.
     */
    private class Group(val bits: IntArray, val positions: IntArray, val values: Array<IntArray>, val assigned: IntArray)

    private class Model(
        val protocol: String,
        val fixed: Map<String, Long>,
        val freeParams: List<String>,
        val bits: List<Bit>,
        val press: Int,
        val withRepeat: Boolean,
        /** False if some parameter bit could not be located in the frame. */
        val complete: Boolean,
        val carrier: Int,
        val timeline: Boolean,
        val quantum: Double,
        val frameLen: Int,
        val repLen: Int,
        val leadUs: Int,
        val groups: List<Group>,
        val caps: IntArray?,
        val prefixUs: IntArray,
        val priority: Int,
    )

    /**
     * Renders single frames. With [withRepeat] the model's "frame" is the intro followed by one repeat
     * body: for protocols whose intro carries no parameters (NRC17's start frame).
     */
    private fun render(protocol: String, params: Map<String, Long>, press: Int, withRepeat: Boolean = false): FrameParts? = try {
        val fp = encoder.renderFrames(ProtocolCommand(protocol, params), press)
        val r = fp.repeat
        if (withRepeat && r != null) FrameParts(fp.carrierHz, fp.unitUs, fp.frame + r, r, fp.ending) else fp
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun levels(p: IntArray, quantum: Double, limit: Int, prefixUs: IntArray = IntArray(0)): IntArray {
        val out = ArrayList<Int>()
        for ((i, d) in p.withIndex()) {
            val guide = prefixUs.getOrNull(i)
            val n = if (guide != null && Math.abs(d - guide) <= tol(guide, Int.MAX_VALUE)) Math.round(guide / quantum).toInt()
            else Math.round(d / quantum).toInt()
            for (k in 0 until n) {
                if (out.size >= limit) return out.toIntArray()
                out += if (i % 2 == 0) 1 else 0
            }
        }
        return out.toIntArray()
    }

    private fun bitLength(max: Long) = 64 - java.lang.Long.numberOfLeadingZeros(max)

    private fun buildModels(protocol: String): List<Model> {
        val params = Protocols.parameters(protocol) ?: return emptyList()
        val hasToggle = params.any { it.toggle }
        val free = params.filter { !it.toggle && it.min == 0L && it.max > 0 }
        val enumerated = params.filter { !it.toggle && it !in free }
        if (enumerated.any { it.max - it.min > 15 }) return emptyList()
        var combos = listOf(emptyMap<String, Long>())
        for (e in enumerated) combos = combos.flatMap { c -> (e.min..e.max).map { v -> c + (e.name to v) } }
        val out = ArrayList<Model>()
        for (fixed in combos) for (press in if (hasToggle) 0..1 else 0..0) {
            val f = free.map { it.name to it.max }
            val plain = buildModel(protocol, fixed, f, press, false)
            val model = if (plain != null && plain.complete) plain
            else buildModel(protocol, fixed, f, press, true)?.takeIf { it.complete } ?: plain
            out += model ?: return emptyList()
        }
        return out
    }

    private fun buildModel(protocol: String, fixed: Map<String, Long>, free: List<Pair<String, Long>>, press: Int, withRepeat: Boolean): Model? {
        fun render(protocol: String, params: Map<String, Long>, press: Int) = this.render(protocol, params, press, withRepeat)
        val bits = free.flatMap { (name, max) -> (0 until bitLength(max)).map { Bit(name, it) } }
        val base: Map<String, Long> = fixed + free.associate { it.first to 0L }
        fun flipped(bg: Map<String, Long>, b: Int): Map<String, Long> {
            val m = HashMap(bg)
            m[bits[b].param] = m.getValue(bits[b].param) xor (1L shl bits[b].index)
            return m
        }
        fun withMask(group: IntArray, mask: Int): Map<String, Long> {
            val m = HashMap(base)
            for ((k, b) in group.withIndex()) if ((mask shr k) and 1 == 1) m[bits[b].param] = m.getValue(bits[b].param) or (1L shl bits[b].index)
            return m
        }
        val f0 = render(protocol, base, press) ?: return null
        val allFrames = ArrayList<IntArray>()
        allFrames += f0.frame
        val baseProbes = bits.indices.map { render(protocol, flipped(base, it), press) }
        baseProbes.forEach { pr -> pr?.let { allFrames += it.frame } }
        val timeline = baseProbes.any { it != null && it.frame.size != f0.frame.size }
        val quantum = f0.unitUs
        if (timeline && quantum < 50) return null
        fun rep(f: IntArray): IntArray =
            if (timeline) levels(f.copyOf(f.size - 1), quantum, 1 shl 14) else f.copyOf(f.size - 1)
        fun differs(a: Int, b: Int) = if (timeline) a != b else Math.abs(a - b) > 3
        val repLen = rep(f0.frame).size

        // Which bits can change each position, over several backgrounds: zeros, ones, alternating bit
        // patterns (so every 2-bit symbol context is seen, which pulse-position codes need) and random.
        val involved = HashMap<Int, MutableSet<Int>>()
        val rnd = Random(protocol.hashCode() * 31 + press)
        val backgrounds = ArrayList<Pair<Map<String, Long>, FrameParts>>()
        backgrounds += base to f0
        val patterns = listOf(-1L, 0x5555555555555555L, -0x5555555555555556L, 0x3333333333333333L, -0x3333333333333334L)
        for (pat in patterns) {
            val bg = base + free.associate { (name, max) -> name to (pat and ((1L shl bitLength(max)) - 1)).coerceAtMost(max) }
            render(protocol, bg, press)?.let { backgrounds += bg to it }
        }
        var tries = 0
        while (backgrounds.size < patterns.size + 3 && tries++ < 20) {
            val bg = base + free.associate { (name, max) -> name to (rnd.nextLong() and ((1L shl bitLength(max)) - 1)).coerceAtMost(max) }
            render(protocol, bg, press)?.let { backgrounds += bg to it }
        }
        for ((bi, pair) in backgrounds.withIndex()) {
            val (bg, fb) = pair
            val rb = rep(fb.frame)
            for (b in bits.indices) {
                val fr = (if (bi == 0) baseProbes[b] else render(protocol, flipped(bg, b), press)) ?: continue
                if (bi != 0) allFrames += fr.frame
                val r = rep(fr.frame)
                for (p in 0 until minOf(r.size, rb.size, repLen)) if (differs(r[p], rb[p])) involved.getOrPut(p) { HashSet() } += b
            }
        }
        // Groups: positions sharing the same influencing bit set.
        val bySet = HashMap<Set<Int>, MutableList<Int>>()
        for ((p, set) in involved) bySet.getOrPut(set) { ArrayList() } += p
        val usable = bySet.filterKeys { it.size <= 8 }
        val assignedTo = HashMap<Set<Int>, MutableList<Int>>()
        var complete = true
        for (b in bits.indices) {
            val key = usable.keys.filter { b in it }
                .minWithOrNull(compareBy<Set<Int>>({ it.size }, { -usable.getValue(it).size }))
                ?: if (involved.values.none { b in it }) { complete = false; continue } else return null // unreadable bit
            assignedTo.getOrPut(key) { ArrayList() } += b
        }
        val groups = ArrayList<Group>()
        for ((key, assigned) in assignedTo) {
            val gb = key.sorted().toIntArray()
            val positions = usable.getValue(key).sorted().toIntArray()
            val values = Array(1 shl gb.size) { mask ->
                val fr = render(protocol, withMask(gb, mask), press)
                fr?.let { allFrames += it.frame }
                val r = fr?.let { rep(it.frame) }
                IntArray(positions.size) { i -> if (r == null || r.size <= positions[i]) Int.MIN_VALUE else r[positions[i]] }
            }
            groups += Group(gb, positions, values, assigned.toIntArray())
        }
        // Decode order: smaller groups first, so bits a group shares with others are already known.
        groups.sortWith(compareBy<Group>({ it.bits.size }, { it.bits.size - it.assigned.size }))
        // Tolerance caps where a position takes 3+ distinct values (multi-level symbols such as XMP
        // nibbles, checksum nibbles): 45 % of the spacing between them (values within 3 us are one value),
        // so a capture can only verify against the value it is closest to. Binary positions are
        // decided jointly with the other positions of their group and keep the plain tolerance.
        val caps = if (timeline) null else IntArray(f0.frame.size) { i ->
            val distinct = ArrayList<Int>()
            for (v in allFrames.mapNotNull { it.getOrNull(i) }.toSortedSet()) if (distinct.isEmpty() || v - distinct.last() > 3) distinct += v
            var minGap = Int.MAX_VALUE
            for (k in 1 until distinct.size) minGap = minOf(minGap, distinct[k] - distinct[k - 1])
            when {
                i == f0.frame.size - 1 -> Int.MAX_VALUE
                distinct.size >= 3 -> (minGap * 0.45).toInt()
                else -> Int.MAX_VALUE
            }
        }
        // Timeline protocols: constant entries before the first data-dependent one (lead-ins) are
        // quantised against the baseline so their timing noise cannot shift the grid.
        var prefix = 0
        if (timeline) {
            while (prefix < f0.frame.size - 1 && allFrames.all { it.size > prefix && it[prefix] == f0.frame[prefix] }) prefix++
        }
        val leadConstant = !timeline && allFrames.all { it[0] == f0.frame[0] }
        return Model(
            protocol = protocol,
            fixed = fixed,
            freeParams = free.map { it.first },
            bits = bits,
            press = press,
            withRepeat = withRepeat,
            complete = complete,
            carrier = f0.carrierHz,
            timeline = timeline,
            quantum = quantum,
            frameLen = f0.frame.size,
            repLen = repLen,
            leadUs = if (leadConstant) f0.frame[0] else -1,
            groups = groups,
            caps = caps,
            prefixUs = f0.frame.copyOf(prefix),
            priority = PRIORITY.indexOf(protocol).let { if (it < 0) PRIORITY.size else it },
        )
    }

    // ------------------------------------------------------------------ recognition

    private fun tol(expected: Int, cap: Int): Int =
        minOf(maxOf((expected * relTolerance).toInt(), absToleranceUs), cap)

    /**
     * Matches [frame] against [c] at [offset]. Returns the number of capture entries consumed (the
     * frame plus the gap after it, or the frame without its final gap if the capture ends there), or -1.
     */
    private fun matchFrame(frame: IntArray, c: IntArray, offset: Int, caps: IntArray?): Int {
        val n = frame.size
        if (c.size - offset < n - 1) return -1
        for (i in 0 until n - 1) {
            val cap = caps?.getOrNull(i) ?: Int.MAX_VALUE
            if (Math.abs(c[offset + i] - frame[i]) > tol(frame[i], cap)) return -1
        }
        if (c.size - offset == n - 1) return n - 1
        val gap = c[offset + n - 1]
        return if (gap >= minOf(frame[n - 1] / 2, 10_000)) n else -1
    }

    /**
     * A capture that ends in the middle of a multi-frame repeat part (Sharp/Denon: the inverted half
     * without the following normal half): the rest of the capture must equal the leading sub-frames
     * of [frame], ending at one of its long internal gaps (>= 5 ms). Returns entries consumed or -1.
     */
    private fun matchLeadingPart(frame: IntArray, c: IntArray, offset: Int): Int {
        val r = c.size - offset
        if (r < 4 || r >= frame.size - 1) return -1
        val cut = if (r % 2 == 0) r - 1 else r // index of the frame gap the capture stops at
        if (cut >= frame.size || frame[cut] < 5000) return -1
        for (i in 0 until cut) if (Math.abs(c[offset + i] - frame[i]) > tol(frame[i], Int.MAX_VALUE)) return -1
        if (r % 2 == 0 && c[offset + cut] < minOf(frame[cut] / 2, 10_000)) return -1
        return r
    }

    private class Candidate(val model: Model, val params: Map<String, Long>, val first: Int,
                            val repEntries: Int, val repeats: Int, val explained: Int)

    /** Recognises a capture, or returns null ("unknown" is always an acceptable answer). */
    fun recognize(carrierHz: Int, pattern: IntArray): Recognition? {
        val c = normalize(pattern)
        if (c.size < 4) return null
        var best: Candidate? = null
        for (m in models) {
            val cand = tryModel(m, c, carrierHz) ?: continue
            if (best == null || better(cand, best, carrierHz)) best = cand
        }
        val b = best ?: return null
        return Recognition(b.model.protocol, b.params, b.model.press, b.first, b.repEntries, b.repeats, c.size - b.explained)
    }

    private fun tryModel(m: Model, c: IntArray, carrierHz: Int): Candidate? {
        if (carrierHz > 0 && Math.abs(carrierHz - m.carrier) > m.carrier * carrierTolerance) return null
        if (m.leadUs >= 0 && Math.abs(c[0] - m.leadUs) > tol(m.leadUs, Int.MAX_VALUE)) return null
        if (!m.timeline && c.size < m.frameLen - 1) return null
        val repC = if (m.timeline) levels(c, m.quantum, m.repLen + 64, m.prefixUs) else c
        if (repC.size < m.repLen) return null
        val params = decode(m, repC)
        val fp = render(m.protocol, params, m.press, m.withRepeat) ?: return null
        val first = matchFrame(fp.frame, c, 0, m.caps)
        if (first < 0) return null
        // After the first frame: repeat frames, then the ending (if any); a capture holding several
        // presses repeats that block, so whole first frames are matched again.
        var offset = first
        var repeats = 0
        val rep = fp.repeat ?: fp.frame
        val end = fp.ending
        if (first == fp.frame.size) {
            var guard = 0
            while (offset < c.size && guard++ < 1000) {
                while (offset < c.size) {
                    val k = matchFrame(rep, c, offset, null).let { if (it < 0) matchLeadingPart(rep, c, offset) else it }
                    if (k < 0) break
                    offset += k
                    repeats++
                    if (k < rep.size) break
                }
                if (end != null && offset < c.size) {
                    val k = matchFrame(end, c, offset, null)
                    if (k > 0) offset += k
                }
                if (offset >= c.size) break
                val k = matchFrame(fp.frame, c, offset, null)
                if (k < 0) break
                offset += k
                repeats++
                if (k < fp.frame.size) break
            }
        }
        val unmatched = c.size - offset
        // A single frame followed by more unexplained signal is not trusted (prefix of something else).
        if (repeats == 0 && unmatched >= maxOf(4, first / 4)) return null
        return Candidate(m, params, first, if (repeats > 0) rep.size else 0, repeats, offset)
    }

    private fun better(a: Candidate, b: Candidate, carrier: Int): Boolean {
        if (a.explained != b.explained) return a.explained > b.explained
        if (carrier > 0) {
            // Only a clearly nearer carrier decides (38.0k vs 38.4k is measurement noise; 40k vs 38.4k is not).
            val da = Math.abs(a.model.carrier - carrier)
            val db = Math.abs(b.model.carrier - carrier)
            if (Math.abs(da - db) > carrier * 0.03) return da < db
        }
        return a.model.priority < b.model.priority
    }

    private fun decode(m: Model, repC: IntArray): Map<String, Long> {
        val known = IntArray(m.bits.size)
        for (g in m.groups) {
            // Bits of the group decoded elsewhere keep their value; only the assigned bits are searched.
            var fixedMask = 0
            val free = ArrayList<Int>()
            for ((k, b) in g.bits.withIndex()) if (b in g.assigned) free += k else if (known[b] == 1) fixedMask = fixedMask or (1 shl k)
            var bestMask = fixedMask
            var bestDist = Long.MAX_VALUE
            for (combo in 0 until (1 shl free.size)) {
                var mask = fixedMask
                for ((j, k) in free.withIndex()) if ((combo shr j) and 1 == 1) mask = mask or (1 shl k)
                val vals = g.values[mask]
                var d = 0L
                for (i in vals.indices) {
                    val v = vals[i]
                    if (v == Int.MIN_VALUE) { d = Long.MAX_VALUE; break }
                    val t = repC[g.positions[i]]
                    d += if (m.timeline) (if (v == t) 0L else 1L) else Math.abs(v.toLong() - t)
                }
                if (d < bestDist) { bestDist = d; bestMask = mask }
            }
            for (b in g.assigned) known[b] = (bestMask shr g.bits.indexOf(b)) and 1
        }
        val out = LinkedHashMap<String, Long>(m.fixed)
        for (name in m.freeParams) out[name] = 0L
        for ((b, bit) in m.bits.withIndex()) if (known[b] == 1) out[bit.param] = out.getValue(bit.param) or (1L shl bit.index)
        return out
    }

    /** Diagnostics for tests: what each model decodes from a capture. */
    internal fun debug(carrierHz: Int, pattern: IntArray): String {
        val c = normalize(pattern)
        val sb = StringBuilder()
        for (m in models) {
            val repC = if (m.timeline) levels(c, m.quantum, m.repLen + 64, m.prefixUs) else c
            val params = if (repC.size >= m.repLen) decode(m, repC) else null
            sb.append("${m.protocol} ${m.fixed} press=${m.press} timeline=${m.timeline} groups=${m.groups.size} decoded=$params\n")
            if (m.timeline) sb.append("  capture levels ${repC.joinToString("")}\n")
            for (g in m.groups) sb.append("  group bits=${g.bits.map { m.bits[it].param + m.bits[it].index }} assigned=${g.assigned.map { m.bits[it].param + m.bits[it].index }} positions=${g.positions.toList()}\n")
            if (params != null) render(m.protocol, params, m.press)?.let { fp ->
                sb.append("  frame ${fp.frame.toList()} match=${matchFrame(fp.frame, c, 0, m.caps)}\n")
            }
        }
        return sb.toString()
    }

    companion object {
        /** Absolute values, zero durations merged away, leading gap dropped. */
        fun normalize(pattern: IntArray): IntArray {
            val out = ArrayList<Int>(pattern.size)
            var on = true
            for (raw in pattern) {
                val v = Math.abs(raw)
                if (v > 0) {
                    when {
                        out.isEmpty() && !on -> {}
                        (out.size % 2 == 0) == on -> out += v
                        else -> out[out.size - 1] += v
                    }
                }
                on = !on
            }
            return out.toIntArray()
        }

        /**
         * Tie-break order: irdb row counts per canonical protocol (protocol-reference.md section 6,
         * aliases folded in), then protocols absent from irdb.
         */
        val PRIORITY: List<String> = listOf(
            "NEC1", "RC5", "NEC2", "JVC", "Sony12", "Mitsubishi", "Aiwa", "MCE", "RC6", "Denon", "Panasonic", "NECx2",
            "Sony20", "Sony15", "Pioneer", "RECS80", "NEC1-Yamaha", "G.I.Cable", "Dish_Network", "NECx1", "Proton",
            "DirecTV_P3", "Tivo", "Denon-K", "Sharp", "RCA", "Panasonic_Old", "Nokia32", "NEC1-f16", "Fujitsu", "RCA-38",
            "Akai", "XMP-1", "XMP-2", "Dgtec", "Velleman", "Emerson", "Blaupunkt", "NEC2-f16", "Zenith", "RCA(Old)",
            "Thomson", "Kathrein", "RC5-7F", "Nokia", "Replay", "RC6-6-20", "StreamZap", "JVC-48", "Apple", "Sejin-1-56",
            "CanalSat", "Nokia12", "Konka", "ScAtl-6", "NRC17", "48-NEC2", "PaceMSS", "RCA-38(Old)", "48-NEC1",
            "Panasonic2", "Logitech", "SharpDVD", "Zaptor-56", "Dishplayer", "Samsung36", "Teac-K", "F12", "G.I.4DTV",
            "NRC16", "GXB", "Bose", "Lumagen", "Grundig16-30", "Samsung20", "Sejin-1-38", "XMP", "NEC1-rnc", "Grundig16",
            "Thomson7", "NECx1-f16", "NECx2-f16", "Kaseikyo", "JVC-56", "Kaseikyo56", "Mitsubishi-K", "Pioneer-2Part",
            "Roku", "Proton-40", "Aiwa2", "RC5x", "RC6-M-16", "RC6-M-24", "RC6-M-32", "Sony8", "Xiaomi", "Zaptor-36",
            "DirecTV_P0", "DirecTV_P1", "DirecTV_P2", "DirecTV_P4", "DirecTV_P5",
        )
    }
}
