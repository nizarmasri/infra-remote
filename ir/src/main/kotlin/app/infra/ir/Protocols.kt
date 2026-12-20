package app.infra.ir

import app.infra.ir.irp.IrpParser
import app.infra.ir.irp.IrpProtocol
import app.infra.ir.irp.IrpRenderer
import java.util.concurrent.ConcurrentHashMap

/** One parameter of a protocol, as declared by its IRP parameter specs. */
data class ParameterInfo(
    val name: String,
    val min: Long,
    val max: Long,
    /** IRP default expression (for example "255-D"), or null if the parameter is required. */
    val default: String?,
    /** True for the toggle `T`, which the encoder derives from the press counter. */
    val toggle: Boolean,
)

/**
 * The protocol table: canonical ids (IrpProtocols.xml names), accepted aliases, per-protocol send
 * policies and the lazily parsed IRP definitions.
 */
object Protocols {

    /** An alias: the canonical id it stands for plus parameters implied by the name. */
    class Alias(val canonical: String, val implied: Map<String, Long> = emptyMap())

    /**
     * Exact-match aliases. irdb spellings first, then IrpProtocols.xml `alt_name`s. `Samsung32` is
     * deliberately absent: Flipper's Samsung32 must be imported as NECx2 (see IMPORT_MAPPING.md).
     */
    val aliases: Map<String, Alias> = buildMap {
        // irdb: NEC without a captured repeat is NEC1; lower-case spellings.
        put("NEC", Alias("NEC1"))
        put("nec", Alias("NEC1"))
        put("nec1", Alias("NEC1"))
        // irdb: half-frame decodes of two-half protocols mean the full (robust) protocol.
        put("denon", Alias("Denon"))
        put("Denon{1}", Alias("Denon"))
        put("Denon{2}", Alias("Denon"))
        put("Sharp{1}", Alias("Sharp"))
        put("Sharp{2}", Alias("Sharp"))
        // irdb: JVC whose lead-in was not captured.
        put("JVC{2}", Alias("JVC"))
        // irdb: parameter encoded in the protocol name.
        for (y in 1..3) put("NEC1-y$y", Alias("NEC1-Yamaha", mapOf("Y" to y.toLong())))
        for (u in 0..9) put("Tivo unit=$u", Alias("Tivo", mapOf("U" to u.toLong())))
        // IrpProtocols.xml alt_name entries.
        put("DirecTV", Alias("DirecTV_P3"))
        put("GI Cable", Alias("G.I.Cable"))
        put("RC6-6-32", Alias("MCE"))
        put("RC6-6-24", Alias("Replay"))
        put("RC6A", Alias("Replay"))
        put("RCMM32", Alias("Nokia32"))
        put("Pace", Alias("PaceMSS"))
        put("Motorola", Alias("Blaupunkt"))
        put("ruwido r-step", Alias("CanalSat"))
        put("Pioneer-Mix", Alias("Pioneer-2Part"))
    }

    /** Canonical ids, in table order. */
    val canonical: Set<String> = IRP_DEFINITIONS.keys

    /** Every name [Encoders.default] accepts: canonical ids followed by aliases. */
    val accepted: Set<String> = LinkedHashSet<String>().apply {
        addAll(canonical)
        addAll(aliases.keys)
    }

    init {
        for ((name, alias) in aliases) {
            check(alias.canonical in canonical) { "alias $name -> unknown ${alias.canonical}" }
            check(name !in canonical) { "alias $name shadows a canonical id" }
        }
    }

    /**
     * How many frames a single press sends. [minFrames] applies when the IRP intro is empty (the
     * frame itself repeats) or the protocol has no repeat part; [extraRepeats] appends copies of the
     * repeat part after a non-empty intro.
     */
    internal class Policy(val minFrames: Int = 1, val extraRepeats: Int = 0)

    private val defaultPolicy = Policy()

    /**
     * Minimum frames per press, following docs/research/consumerir-notes.md section 7 item 9 and
     * the Flipper/Harmony/IRremoteESP8266 practice: NEC1-style protocols send the frame plus one
     * ditto, full-frame-repeat NEC variants and Pioneer two frames, RC5/RC6 two frames with the same
     * toggle, Sony three frames, two-half protocols both halves.
     */
    internal val policies: Map<String, Policy> = buildMap {
        for (n in listOf("NEC1", "NEC1-f16", "NEC1-rnc", "NEC1-Yamaha", "48-NEC1", "NECx1", "NECx1-f16", "Apple", "Dgtec")) {
            put(n, Policy(extraRepeats = 1))
        }
        for (n in listOf("NEC2", "NEC2-f16", "NECx2", "NECx2-f16", "48-NEC2", "Pioneer")) put(n, Policy(minFrames = 2))
        for (n in listOf("RC5", "RC5-7F", "RC5x", "StreamZap", "RC6", "RC6-6-20", "Replay", "MCE", "RC6-M-16", "RC6-M-24", "RC6-M-32")) {
            put(n, Policy(minFrames = 2))
        }
        for (n in listOf("Sony8", "Sony12", "Sony15", "Sony20")) put(n, Policy(minFrames = 3))
        // Two-half protocols: the intro is the normal half; one repeat adds the inverted half.
        put("Sharp", Policy(extraRepeats = 1))
        put("Denon", Policy(extraRepeats = 1))
        // NRC17's intro is a start frame and its command lives only in the repeat part.
        put("NRC17", Policy(extraRepeats = 1))
    }

    internal fun policy(canonical: String): Policy = policies[canonical] ?: defaultPolicy

    /**
     * Values for parameters the IRP declares without a default but that real data does not carry.
     * Apple: unpaired Apple devices accept any pair id, and irdb has none.
     */
    internal val extraDefaults: Map<String, Map<String, Long>> = mapOf(
        "Apple" to mapOf("PairID" to 0L),
    )

    /** Canonical id for [name] (itself if canonical), or null if the name is not accepted. */
    fun canonicalName(name: String): String? =
        if (name in canonical) name else aliases[name]?.canonical

    /** Parameters implied by an alias name (empty for canonical ids and plain aliases). */
    fun impliedParameters(name: String): Map<String, Long> = aliases[name]?.implied ?: emptyMap()

    /** The verbatim IRP definition of a canonical id or alias, or null. */
    fun irp(name: String): String? = canonicalName(name)?.let { IRP_DEFINITIONS[it] }

    /** Carrier frequency in Hz of a protocol, or null if [name] is not accepted. */
    fun carrierHz(name: String): Int? = canonicalName(name)?.let { Math.round(compiled(it).irp.general.frequencyHz).toInt() }

    /** Declared parameters of a protocol (excluding names an alias fixes), or null if unknown. */
    fun parameters(name: String): List<ParameterInfo>? {
        val c = canonicalName(name) ?: return null
        val implied = impliedParameters(name)
        val extra = extraDefaults[c] ?: emptyMap()
        return compiled(c).irp.params.filter { it.name !in implied }.map { spec ->
            ParameterInfo(
                name = spec.name,
                min = spec.min,
                max = spec.max,
                default = extra[spec.name]?.toString() ?: spec.default?.let { defaultText(c, spec.name) },
                toggle = spec.name == "T",
            )
        }
    }

    private fun defaultText(canonical: String, param: String): String? {
        // Recover the default's source text from the verbatim IRP: "[...,S:0..255=255-D,...]".
        val irp = IRP_DEFINITIONS.getValue(canonical)
        val specs = irp.substring(irp.lastIndexOf('[') + 1, irp.lastIndexOf(']'))
        return specs.split(',').map { it.trim() }
            .firstOrNull { it.substringBefore(':').removeSuffix("@").trim() == param }
            ?.substringAfter('=', "")?.trim()?.ifEmpty { null }
    }

    internal class Compiled(val irp: IrpProtocol, val renderer: IrpRenderer)

    private val cache = ConcurrentHashMap<String, Compiled>()

    internal fun isCompiled(canonical: String): Boolean = cache.containsKey(canonical)

    internal fun compiled(canonical: String): Compiled = cache.getOrPut(canonical) {
        val text = IRP_DEFINITIONS[canonical] ?: throw IllegalArgumentException("unknown protocol $canonical")
        val irp = IrpParser.parse(text)
        Compiled(irp, IrpRenderer(irp))
    }
}
