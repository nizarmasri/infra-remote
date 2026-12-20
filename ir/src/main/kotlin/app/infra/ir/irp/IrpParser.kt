package app.infra.ir.irp

/*
 * A compact parser for the subset of IRP notation (IrpTransmogrifier dialect) that the protocols in
 * IrpDefinitions.kt use:
 *
 *   {general spec} <bitspec> (irstream) {definitions} [parameter specs]
 *
 * Supported: frequency/unit/msb/lsb/duty general spec items; durations with u/m/p suffixes and
 * extents (^); bitspecs with 2, 4 or 16 symbols, nested bitspecs; finite bitfields with complement,
 * reversed width and chop (~D:8, F:-6, F:4:4, (D^S^F):8) and infinite bitfields (x::4) in expressions;
 * assignments; variations ([a][b][c]); repeat markers (*, +, n, n+); the IRP expression operators;
 * definitions; parameter specs with ranges, defaults and the @ memory marker. Comments are skipped.
 */

internal class IrpSyntaxException(message: String) : IllegalArgumentException(message)

// ---------------------------------------------------------------- AST

internal sealed interface Expr {
    data class Num(val v: Long) : Expr
    data class Name(val name: String) : Expr
    data class Unary(val op: String, val e: Expr) : Expr
    data class Binary(val op: String, val a: Expr, val b: Expr) : Expr
    /** `~data:width:chop` (finite) or, when [width] is null, `~data::chop` (infinite). */
    data class BitField(
        val complement: Boolean,
        val data: Expr,
        val width: Expr?,
        val reverse: Boolean,
        val chop: Expr,
    ) : Expr
}

internal enum class DurUnit { UNITS, MICROS, MILLIS, PERIODS }

internal sealed interface Item {
    data class Flash(val value: Double, val unit: DurUnit) : Item
    data class Gap(val value: Double, val unit: DurUnit) : Item
    data class Extent(val value: Double, val unit: DurUnit) : Item
    data class Field(val bf: Expr.BitField) : Item
    data class Assign(val name: String, val e: Expr) : Item
    data class Variation(val alternatives: List<List<Item>>) : Item
    /** An irstream. [min] copies are sent; [infinite] marks the part repeated while a key is held. */
    class Stream(val items: List<Item>, val min: Int, val infinite: Boolean) : Item
    class BitspecStream(val bitspec: Bitspec, val stream: Stream) : Item
}

internal class Bitspec(val symbols: List<List<Item>>) {
    val bitsPerSymbol: Int = when (symbols.size) {
        2 -> 1
        4 -> 2
        8 -> 3
        16 -> 4
        else -> throw IrpSyntaxException("bitspec must have 2, 4, 8 or 16 symbols, has ${symbols.size}")
    }
}

internal class ParamSpec(val name: String, val memory: Boolean, val min: Long, val max: Long, val default: Expr?)

internal class GeneralSpec(val frequencyHz: Double, val unitMicros: Double, val msb: Boolean)

internal class IrpProtocol(
    val general: GeneralSpec,
    val bitspec: Bitspec,
    val stream: Item.Stream,
    val definitions: Map<String, Expr>,
    val params: List<ParamSpec>,
)

// ---------------------------------------------------------------- lexer

private enum class TT { NUM, NAME, SYM, EOF }

private class Tok(val type: TT, val text: String, val num: Double = 0.0, val unit: Char? = null, val pos: Int = 0) {
    val isInteger: Boolean get() = type == TT.NUM && unit == null && num == Math.floor(num) && !text.contains('.')
    override fun toString() = text
}

private val TWO_CHAR = setOf("**", "<<", ">>", "<=", ">=", "==", "!=", "&&", "||", "::", "..")
private const val ONE_CHAR = "{}<>()[],:|-+*/%^&~#=!?@"

private fun lex(src: String): List<Tok> {
    val out = ArrayList<Tok>()
    var i = 0
    val n = src.length
    while (i < n) {
        val c = src[i]
        when {
            c.isWhitespace() -> i++
            c == '/' && i + 1 < n && src[i + 1] == '*' -> {
                val end = src.indexOf("*/", i + 2)
                if (end < 0) throw IrpSyntaxException("unterminated comment")
                i = end + 2
            }
            c.isDigit() || (c == '.' && i + 1 < n && src[i + 1].isDigit()) -> {
                val start = i
                if (c == '0' && i + 1 < n && (src[i + 1] == 'x' || src[i + 1] == 'X')) {
                    i += 2
                    while (i < n && (src[i].isDigit() || src[i].lowercaseChar() in 'a'..'f')) i++
                    val v = java.lang.Long.parseUnsignedLong(src.substring(start + 2, i), 16)
                    out += Tok(TT.NUM, src.substring(start, i), v.toDouble().let { if (v < 0) Double.NaN else it }, null, start)
                    // Values above 2^53 lose precision as Double; keep the exact text for integers.
                    continue
                }
                while (i < n && src[i].isDigit()) i++
                if (i + 1 < n && src[i] == '.' && src[i + 1].isDigit()) {
                    i++
                    while (i < n && src[i].isDigit()) i++
                }
                val text = src.substring(start, i)
                var unit: Char? = null
                if (i < n && src[i] in "umpk" && (i + 1 >= n || !(src[i + 1].isLetterOrDigit() || src[i + 1] == '_'))) {
                    unit = src[i]
                    i++
                }
                out += Tok(TT.NUM, text, text.toDouble(), unit, start)
            }
            c.isLetter() || c == '_' -> {
                val start = i
                while (i < n && (src[i].isLetterOrDigit() || src[i] == '_')) i++
                out += Tok(TT.NAME, src.substring(start, i), pos = start)
            }
            else -> {
                if (i + 1 < n && src.substring(i, i + 2) in TWO_CHAR) {
                    out += Tok(TT.SYM, src.substring(i, i + 2), pos = i)
                    i += 2
                } else if (c in ONE_CHAR) {
                    out += Tok(TT.SYM, c.toString(), pos = i)
                    i++
                } else {
                    throw IrpSyntaxException("unexpected character '$c' at $i")
                }
            }
        }
    }
    out += Tok(TT.EOF, "<end>", pos = n)
    return out
}

private fun Tok.longValue(): Long {
    if (type != TT.NUM || unit != null || text.contains('.')) throw IrpSyntaxException("integer expected, got '$text'")
    return if (text.startsWith("0x") || text.startsWith("0X")) java.lang.Long.parseUnsignedLong(text.substring(2), 16) else text.toLong()
}

// ---------------------------------------------------------------- parser

internal class IrpParser private constructor(private val src: String) {
    private val toks = lex(src)
    private var pos = 0

    companion object {
        fun parse(irp: String): IrpProtocol = IrpParser(irp).protocol()
    }

    private fun peek(o: Int = 0): Tok = toks[minOf(pos + o, toks.size - 1)]
    private fun isSym(s: String, o: Int = 0) = peek(o).type == TT.SYM && peek(o).text == s
    private fun next(): Tok = toks[pos].also { if (pos < toks.size - 1) pos++ }
    private fun accept(s: String): Boolean = if (isSym(s)) { pos++; true } else false
    private fun expect(s: String) {
        if (!accept(s)) fail("'$s' expected")
    }
    private fun fail(msg: String): Nothing = throw IrpSyntaxException("$msg at '${peek().text}' (offset ${peek().pos}) in $src")

    private fun protocol(): IrpProtocol {
        val gs = generalSpec()
        val bs = bitspec()
        val stream = irStream()
        val defs = LinkedHashMap<String, Expr>()
        while (isSym("{")) definitions(defs)
        val params = if (isSym("[")) paramSpecs() else emptyList()
        if (peek().type != TT.EOF) fail("end expected")
        return IrpProtocol(gs, bs, stream, defs, params)
    }

    private fun generalSpec(): GeneralSpec {
        expect("{")
        var freq = 38000.0
        var unit = 1.0
        var unitInPeriods = false
        var msb = false
        if (!isSym("}")) {
            do {
                val t = next()
                when {
                    t.type == TT.NAME && t.text == "msb" -> msb = true
                    t.type == TT.NAME && t.text == "lsb" -> msb = false
                    t.type == TT.NUM && t.unit == 'k' -> freq = t.num * 1000.0
                    t.type == TT.NUM && isSym("%") -> next() // duty cycle: informational
                    t.type == TT.NUM && t.unit == 'p' -> { unit = t.num; unitInPeriods = true }
                    t.type == TT.NUM && (t.unit == null || t.unit == 'u') -> unit = t.num
                    else -> fail("bad general spec item '${t.text}'")
                }
            } while (accept(","))
        }
        expect("}")
        if (unitInPeriods) {
            if (freq <= 0) fail("unit in periods needs a carrier")
            unit = unit * 1_000_000.0 / freq
        }
        return GeneralSpec(freq, unit, msb)
    }

    private fun bitspec(): Bitspec {
        expect("<")
        val symbols = ArrayList<List<Item>>()
        do {
            symbols += bareItems(setOf("|", ">"))
        } while (accept("|"))
        expect(">")
        return Bitspec(symbols)
    }

    private fun bareItems(terminators: Set<String>): List<Item> {
        val items = ArrayList<Item>()
        if (peek().type == TT.SYM && peek().text in terminators) return items
        do {
            items += item()
        } while (accept(","))
        return items
    }

    private fun irStream(): Item.Stream {
        expect("(")
        val items = bareItems(setOf(")"))
        expect(")")
        var min = 1
        var infinite = false
        when {
            accept("*") -> { min = 0; infinite = true }
            accept("+") -> { min = 1; infinite = true }
            peek().isInteger -> {
                min = next().longValue().toInt()
                if (accept("+")) infinite = true
            }
        }
        return Item.Stream(items, min, infinite)
    }

    private fun durationUnit(t: Tok): DurUnit = when (t.unit) {
        null -> DurUnit.UNITS
        'u' -> DurUnit.MICROS
        'm' -> DurUnit.MILLIS
        'p' -> DurUnit.PERIODS
        else -> fail("bad duration unit '${t.unit}'")
    }

    private fun item(): Item {
        val t = peek()
        if (t.type == TT.SYM) {
            when (t.text) {
                "(" -> return tryParenBitField() ?: irStream()
                "<" -> {
                    val bs = bitspec()
                    return Item.BitspecStream(bs, irStream())
                }
                "[" -> {
                    val alts = ArrayList<List<Item>>()
                    while (accept("[")) {
                        alts += bareItems(setOf("]"))
                        expect("]")
                    }
                    return Item.Variation(alts)
                }
                "^" -> {
                    next()
                    val d = next()
                    if (d.type != TT.NUM) fail("extent value expected")
                    return Item.Extent(d.num, durationUnit(d))
                }
                "-" -> {
                    next()
                    val d = next()
                    if (d.type != TT.NUM) fail("gap value expected")
                    return Item.Gap(d.num, durationUnit(d))
                }
                "~" -> return Item.Field(streamBitField())
            }
            fail("unexpected symbol")
        }
        if (t.type == TT.NUM) {
            if (isSym(":", 1)) return Item.Field(streamBitField())
            next()
            return Item.Flash(t.num, durationUnit(t))
        }
        if (t.type == TT.NAME) {
            if (isSym("=", 1)) {
                next(); next()
                return Item.Assign(t.text, expression())
            }
            if (isSym(":", 1)) return Item.Field(streamBitField())
            fail("bitfield or assignment expected")
        }
        fail("item expected")
    }

    /** `(expr):width...` inside an irstream; null (and no tokens consumed) if this is not one. */
    private fun tryParenBitField(): Item.Field? {
        val save = pos
        return try {
            expect("(")
            val e = expression()
            expect(")")
            if (!isSym(":")) {
                pos = save
                null
            } else {
                next()
                val reverse = accept("-")
                val width = primary()
                val chop = if (accept(":")) primary() else Expr.Num(0)
                Item.Field(Expr.BitField(false, e, width, reverse, chop))
            }
        } catch (e: IrpSyntaxException) {
            pos = save
            null
        }
    }

    private fun streamBitField(): Expr.BitField {
        val complement = accept("~")
        val data = primary()
        expect(":")
        val reverse = accept("-")
        val width = primary()
        val chop = if (accept(":")) primary() else Expr.Num(0)
        return Expr.BitField(complement, data, width, reverse, chop)
    }

    private fun primary(): Expr {
        val t = next()
        return when {
            t.type == TT.NUM -> {
                if (t.unit != null || t.text.contains('.')) fail("integer expected")
                Expr.Num(t.longValue())
            }
            t.type == TT.NAME -> Expr.Name(t.text)
            t.type == TT.SYM && t.text == "(" -> expression().also { expect(")") }
            else -> {
                pos--
                fail("expression expected")
            }
        }
    }

    // Expression grammar, lowest to highest precedence (IrpTransmogrifier order).
    private fun expression(): Expr = binaryLevel(0)

    private val levels: List<Set<String>> = listOf(
        setOf("||"), setOf("&&"), setOf("|"), setOf("^"), setOf("&"),
        setOf("==", "!="), setOf("<", ">", "<=", ">="), setOf("<<", ">>"),
        setOf("+", "-"), setOf("*", "/", "%"),
    )

    private fun binaryLevel(level: Int): Expr {
        if (level == levels.size) return power()
        var left = binaryLevel(level + 1)
        while (peek().type == TT.SYM && peek().text in levels[level]) {
            val op = next().text
            left = Expr.Binary(op, left, binaryLevel(level + 1))
        }
        return left
    }

    private fun power(): Expr {
        val base = unary()
        return if (accept("**")) Expr.Binary("**", base, power()) else base
    }

    private fun unary(): Expr {
        if (peek().type == TT.SYM) {
            when (peek().text) {
                "-", "!", "#" -> {
                    val op = next().text
                    return Expr.Unary(op, unary())
                }
                "~" -> {
                    next()
                    return bitFieldOrPrimary(complement = true)
                }
            }
        }
        return bitFieldOrPrimary(complement = false)
    }

    private fun bitFieldOrPrimary(complement: Boolean): Expr {
        val p = primary()
        if (accept(":")) {
            val reverse = accept("-")
            val width = primary()
            val chop = if (accept(":")) primary() else Expr.Num(0)
            return Expr.BitField(complement, p, width, reverse, chop)
        }
        if (accept("::")) return Expr.BitField(complement, p, null, false, primary())
        return if (complement) Expr.Unary("~", p) else p
    }

    private fun definitions(into: MutableMap<String, Expr>) {
        expect("{")
        if (!isSym("}")) {
            do {
                val name = next()
                if (name.type != TT.NAME) fail("definition name expected")
                expect("=")
                into[name.text] = expression()
            } while (accept(","))
        }
        expect("}")
    }

    private fun paramSpecs(): List<ParamSpec> {
        expect("[")
        val list = ArrayList<ParamSpec>()
        do {
            val name = next()
            if (name.type != TT.NAME) fail("parameter name expected")
            val memory = accept("@")
            expect(":")
            val min = next().longValue()
            expect("..")
            val max = next().longValue()
            val def = if (accept("=")) expression() else null
            list += ParamSpec(name.text, memory, min, max, def)
        } while (accept(","))
        expect("]")
        return list
    }
}
