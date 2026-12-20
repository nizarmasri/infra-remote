package app.infra.ir.irp

/**
 * The three parts an IRP protocol renders into, as raw durations in microseconds (alternating
 * ON/OFF, starting with ON, ending with OFF; empty if the part has no durations).
 */
internal class RenderedParts(val intro: DoubleArray, val repeat: DoubleArray, val ending: DoubleArray, val hasRepeat: Boolean)

/**
 * Evaluates a parsed [IrpProtocol] for one set of parameter values.
 *
 * Semantics follow IrpTransmogrifier: the single infinitely repeating irstream ("R", marked `*` or
 * `+`) splits the signal into an intro (everything up to R, plus R's minimum number of copies), a
 * repeat (one copy of R's body) and an ending (an extra copy of R's body if a variation has a third
 * alternative, then everything after R). Variations pick their alternative by pass. Extents (`^`)
 * pad to a total duration measured from the start of the part or the previous extent. A leading gap
 * in a part is moved to the end of that part so the part still starts with ON and keeps its period.
 * Definitions are macros, re-evaluated at every use; assignments change the environment, which
 * carries over from intro to repeat to ending.
 */
internal class IrpRenderer(private val p: IrpProtocol) {

    private enum class Pass { INTRO, REPEAT, ENDING }
    private enum class Mode { NORMAL, SKIP_TO_R, STOPPED }

    private val repeatStream: Item.Stream?
    private val repeatStack: List<Bitspec>

    init {
        val found = ArrayList<Pair<Item.Stream, List<Bitspec>>>()
        collectRepeating(p.stream, listOf(p.bitspec), found)
        if (found.size > 1) throw IrpSyntaxException("more than one repeating irstream")
        repeatStream = found.firstOrNull()?.first
        repeatStack = found.firstOrNull()?.second ?: emptyList()
    }

    private fun collectRepeating(s: Item.Stream, stack: List<Bitspec>, acc: MutableList<Pair<Item.Stream, List<Bitspec>>>) {
        if (s.infinite) acc += s to stack
        collectRepeating(s.items, stack, acc)
    }

    private fun collectRepeating(items: List<Item>, stack: List<Bitspec>, acc: MutableList<Pair<Item.Stream, List<Bitspec>>>) {
        for (it in items) when (it) {
            is Item.Stream -> collectRepeating(it, stack, acc)
            is Item.BitspecStream -> collectRepeating(it.stream, stack + it.bitspec, acc)
            is Item.Variation -> it.alternatives.forEach { alt -> collectRepeating(alt, stack, acc) }
            else -> {}
        }
    }

    private val endingVariation: Boolean = repeatStream?.let { hasThirdAlternative(it.items) } ?: false

    private fun hasThirdAlternative(items: List<Item>): Boolean = items.any {
        when (it) {
            is Item.Variation -> it.alternatives.size >= 3 && it.alternatives[2].isNotEmpty()
            is Item.Stream -> !it.infinite && hasThirdAlternative(it.items)
            is Item.BitspecStream -> hasThirdAlternative(it.stream.items)
            else -> false
        }
    }

    /** Evaluates [e] (a parameter default, say) against [env] and the protocol's definitions. */
    fun evaluate(e: Expr, env: MutableMap<String, Long>): Long = Ctx(env).eval(e)

    /** @param env initial names (parameters with defaults applied); modified in place. */
    fun render(env: MutableMap<String, Long>): RenderedParts {
        val ctx = Ctx(env)
        val intro = Seq()
        ctx.pass = Pass.INTRO
        ctx.mode = Mode.NORMAL
        renderStream(ctx, intro, p.stream, listOf(p.bitspec))
        val r = repeatStream ?: return RenderedParts(intro.finish(), DoubleArray(0), DoubleArray(0), false)

        val rep = Seq()
        ctx.pass = Pass.REPEAT
        ctx.mode = Mode.NORMAL
        renderItems(ctx, rep, r.items, repeatStack)

        val end = Seq()
        ctx.pass = Pass.ENDING
        ctx.mode = Mode.SKIP_TO_R
        renderStream(ctx, end, p.stream, listOf(p.bitspec))
        return RenderedParts(intro.finish(), rep.finish(), end.finish(), true)
    }

    private inner class Ctx(val env: MutableMap<String, Long>) {
        var pass = Pass.INTRO
        var mode = Mode.NORMAL
        val evaluating = HashSet<String>()
        val pendingBits = ArrayList<Int>()
        var pendingBitspec: Bitspec? = null

        fun lookup(name: String): Long {
            p.definitions[name]?.let { def ->
                if (!evaluating.add(name)) throw IllegalArgumentException("circular definition of $name")
                try {
                    return eval(def)
                } finally {
                    evaluating.remove(name)
                }
            }
            return env[name] ?: throw IllegalArgumentException("parameter $name is required")
        }

        fun eval(e: Expr): Long = when (e) {
            is Expr.Num -> e.v
            is Expr.Name -> lookup(e.name)
            is Expr.Unary -> {
                val v = eval(e.e)
                when (e.op) {
                    "-" -> -v
                    "~" -> v.inv()
                    "!" -> if (v == 0L) 1L else 0L
                    "#" -> java.lang.Long.bitCount(v).toLong()
                    else -> throw IllegalStateException(e.op)
                }
            }
            is Expr.Binary -> binary(e.op, eval(e.a), eval(e.b))
            is Expr.BitField -> bitFieldValue(e)
        }

        fun bitFieldValue(bf: Expr.BitField): Long {
            val chop = eval(bf.chop)
            require(chop in 0..63) { "bad bitfield chop $chop" }
            var x = eval(bf.data) shr chop.toInt()
            if (bf.complement) x = x.inv()
            if (bf.width == null) return x
            return x and mask(widthOf(bf))
        }

        fun widthOf(bf: Expr.BitField): Int {
            val w = eval(bf.width!!)
            require(w in 0..64) { "bad bitfield width $w" }
            return w.toInt()
        }
    }

    private fun binary(op: String, a: Long, b: Long): Long = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*" -> a * b
        "/" -> { require(b != 0L) { "division by zero" }; a / b }
        "%" -> { require(b != 0L) { "division by zero" }; a % b }
        "**" -> { var r = 1L; repeat(b.toInt().coerceAtLeast(0)) { r *= a }; r }
        "<<" -> a shl b.toInt()
        ">>" -> a shr b.toInt()
        "&" -> a and b
        "|" -> a or b
        "^" -> a xor b
        "==" -> if (a == b) 1 else 0
        "!=" -> if (a != b) 1 else 0
        "<" -> if (a < b) 1 else 0
        ">" -> if (a > b) 1 else 0
        "<=" -> if (a <= b) 1 else 0
        ">=" -> if (a >= b) 1 else 0
        "&&" -> if (a != 0L && b != 0L) 1 else 0
        "||" -> if (a != 0L || b != 0L) 1 else 0
        else -> throw IllegalStateException(op)
    }

    private fun mask(w: Int): Long = if (w >= 64) -1L else (1L shl w) - 1

    private fun micros(value: Double, unit: DurUnit): Double = when (unit) {
        DurUnit.UNITS -> value * p.general.unitMicros
        DurUnit.MICROS -> value
        DurUnit.MILLIS -> value * 1000.0
        DurUnit.PERIODS -> {
            require(p.general.frequencyHz > 0) { "duration in periods needs a carrier" }
            value * 1_000_000.0 / p.general.frequencyHz
        }
    }

    private fun renderStream(ctx: Ctx, out: Seq, s: Item.Stream, stack: List<Bitspec>) {
        if (ctx.mode == Mode.STOPPED) return
        if (s === repeatStream) {
            if (ctx.mode == Mode.NORMAL) { // intro pass reaches R
                repeat(s.min) { renderItems(ctx, out, s.items, stack) }
                ctx.mode = Mode.STOPPED
            } else if (ctx.mode == Mode.SKIP_TO_R) { // ending pass reaches R
                ctx.mode = Mode.NORMAL
                if (endingVariation) renderItems(ctx, out, s.items, stack)
            }
            return
        }
        if (ctx.mode == Mode.SKIP_TO_R) {
            renderItems(ctx, out, s.items, stack)
            return
        }
        repeat(s.min) {
            if (ctx.mode == Mode.STOPPED) return
            renderItems(ctx, out, s.items, stack)
        }
    }

    private fun renderItems(ctx: Ctx, out: Seq, items: List<Item>, stack: List<Bitspec>) {
        for (item in items) {
            if (ctx.mode == Mode.STOPPED) return
            if (ctx.mode == Mode.SKIP_TO_R && item !is Item.Stream && item !is Item.BitspecStream) continue
            if (item !is Item.Field && item !is Item.Assign) {
                require(ctx.pendingBits.isEmpty()) { "bitfields do not fill a whole multi-bit symbol" }
            }
            when (item) {
                is Item.Flash -> out.flash(micros(item.value, item.unit))
                is Item.Gap -> out.gap(micros(item.value, item.unit))
                is Item.Extent -> out.extent(micros(item.value, item.unit))
                is Item.Assign -> ctx.env[item.name] = ctx.eval(item.e)
                is Item.Field -> renderBitField(ctx, out, item.bf, stack)
                is Item.Variation -> {
                    val alt = item.alternatives.getOrNull(ctx.pass.ordinal) ?: emptyList()
                    renderItems(ctx, out, alt, stack)
                }
                is Item.Stream -> renderStream(ctx, out, item, stack)
                is Item.BitspecStream -> renderStream(ctx, out, item.stream, stack + item.bitspec)
            }
        }
    }

    private fun renderBitField(ctx: Ctx, out: Seq, bf: Expr.BitField, stack: List<Bitspec>) {
        require(stack.isNotEmpty()) { "bitfield outside any bitspec" }
        val bitspec = stack.last()
        val outer = stack.subList(0, stack.size - 1)
        val width = ctx.widthOf(bf)
        val value = ctx.bitFieldValue(bf)
        val k = bitspec.bitsPerSymbol
        val msbFirst = p.general.msb xor bf.reverse
        if (k == 1) {
            for (i in 0 until width) {
                val bit = if (msbFirst) (value shr (width - 1 - i)) and 1L else (value shr i) and 1L
                renderItems(ctx, out, bitspec.symbols[bit.toInt()], outer)
            }
            return
        }
        // Multi-bit symbols: consecutive bitfields form one bit stream (Grundig16 sends T:1,F:8,D:7
        // as eight 2-bit symbols), cut into symbols whose first bit is the most significant.
        if (ctx.pendingBitspec !== bitspec) {
            require(ctx.pendingBits.isEmpty()) { "unfinished multi-bit symbol" }
            ctx.pendingBitspec = bitspec
        }
        for (i in 0 until width) {
            val bit = if (msbFirst) (value shr (width - 1 - i)) and 1L else (value shr i) and 1L
            ctx.pendingBits += bit.toInt()
            if (ctx.pendingBits.size == k) {
                var symbol = 0
                for (b in ctx.pendingBits) symbol = (symbol shl 1) or b
                ctx.pendingBits.clear()
                renderItems(ctx, out, bitspec.symbols[symbol], outer)
            }
        }
    }

    private fun reverseBits(v: Long, width: Int): Long {
        var r = 0L
        for (i in 0 until width) if ((v shr i) and 1L == 1L) r = r or (1L shl (width - 1 - i))
        return r
    }
}

/** Accumulates alternating durations, merging equal polarities and tracking extents. */
internal class Seq {
    private val d = ArrayList<Double>()
    private var leadingGap = 0.0
    private var sinceExtent = 0.0

    fun flash(us: Double) {
        require(us > 0) { "non-positive flash" }
        if (d.size % 2 == 0) d += us else d[d.size - 1] += us
        sinceExtent += us
    }

    fun gap(us: Double) {
        require(us > 0) { "non-positive gap" }
        when {
            d.isEmpty() -> leadingGap += us
            d.size % 2 == 1 -> d += us
            else -> d[d.size - 1] += us
        }
        sinceExtent += us
    }

    fun extent(totalUs: Double) {
        val g = totalUs - sinceExtent
        require(g > 0) { "frame longer than its extent (${sinceExtent.toInt()} > ${totalUs.toInt()} us)" }
        gap(g)
        sinceExtent = 0.0
    }

    /** Durations, ON first, ending with OFF (a missing final gap becomes [DEFAULT_LEADOUT_US]). */
    fun finish(): DoubleArray {
        if (d.isEmpty()) return DoubleArray(0)
        if (d.size % 2 == 1) d += DEFAULT_LEADOUT_US
        d[d.size - 1] += leadingGap
        leadingGap = 0.0
        return d.toDoubleArray()
    }

    companion object {
        const val DEFAULT_LEADOUT_US = 20_000.0
    }
}
