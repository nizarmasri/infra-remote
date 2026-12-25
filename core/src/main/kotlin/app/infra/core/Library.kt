package app.infra.core

/** Device types the app offers. TV and AC are the primary ones. */
enum class DeviceCategory(val id: String, val label: String) {
    TV("tv", "TV"),
    AC("ac", "Air conditioner"),

    /** Cable, satellite and streaming boxes, DVD / Blu-ray players. */
    MEDIA_BOX("box", "Set-top box & player"),
    PROJECTOR("projector", "Projector"),

    /** Soundbars, AV receivers, amplifiers, speakers. */
    AUDIO("audio", "Soundbar & audio"),
    FAN("fan", "Fan");

    companion object {
        fun fromId(id: String): DeviceCategory? = entries.firstOrNull { it.id == id }
    }
}

/**
 * @param id stable slug, unique within a category (e.g. "samsung").
 * @param popularity 0 = unranked; higher = better known. Used to put major brands first.
 */
data class Brand(val id: String, val name: String, val popularity: Int, val codesetCount: Int)

/**
 * One candidate remote ("code set") for a brand.
 *
 * @param ref opaque id, unique within its category and stable across library rebuilds as long as
 *   the code set's content does not change.
 * @param title short human label, e.g. "Samsung TV 1".
 * @param models known model / remote names this code set was seen on (may be empty; a hint only).
 * @param keyCount number of keys (button remotes) or of selectable states (stateful ACs).
 */
data class CodesetInfo(
    val ref: String,
    val title: String,
    val models: List<String>,
    val keyCount: Int,
    val stateful: Boolean,
)

/** What a saved remote can do. */
sealed interface RemoteDefinition

/** A remote made of independent keys: TVs and every other button-style device. */
class ButtonRemote(val buttons: List<RemoteButton>) : RemoteDefinition {
    private val byKey: Map<String, RemoteButton> =
        buttons.filter { it.key.isNotEmpty() }.associateBy { it.key }

    /** The button for a canonical [Keys] id, or null if this remote lacks it. */
    operator fun get(key: String): RemoteButton? = byKey[key]

    fun has(key: String): Boolean = key in byKey
}

/**
 * @param key canonical id from [Keys], or "" for a key that only has a [label].
 * @param label display label. For canonical keys this is the default label from [Keys]; for
 *   custom keys it is a cleaned-up version of the source name (e.g. "Eco mode").
 */
class RemoteButton(val key: String, val label: String, val command: IrCommand)

enum class AcMode(val id: String, val label: String) {
    COOL("cool", "Cool"),
    HEAT("heat", "Heat"),
    DRY("dry", "Dry"),
    FAN("fan", "Fan"),
    AUTO("auto", "Auto");

    companion object {
        fun fromId(id: String): AcMode? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The full state an air conditioner remote transmits on every press.
 *
 * @param fan one of [AcRemote.fans], or "" if the remote has no fan choice.
 * @param swing one of [AcRemote.swings], or "" if the remote has no swing choice.
 */
data class AcState(
    val power: Boolean,
    val mode: AcMode,
    val temperature: Float,
    val fan: String,
    val swing: String,
)

/**
 * A stateful air conditioner remote. Implemented by the `:lib-ac` module.
 *
 * Fan and swing options are lower-case tokens. Known tokens (use these whenever the source means
 * the same thing): fans "auto", "quiet", "low", "mid", "high", "turbo", or "1".."9" for numbered
 * speeds; swings "off", "on", "auto", "vertical", "horizontal", "both", or a position such as
 * "top", "middle", "bottom". Unknown tokens are shown to the user capitalised as they are.
 */
interface AcRemote : RemoteDefinition {
    /** True if temperatures are in Fahrenheit, false for Celsius. */
    val fahrenheit: Boolean
    val minTemperature: Float
    val maxTemperature: Float

    /** Usually 1, sometimes 0.5. */
    val temperatureStep: Float

    /** Supported modes in display order. Never empty. */
    val modes: List<AcMode>

    /** Fan options in display order (slow to fast, "auto" first). Empty if not selectable. */
    val fans: List<String>

    /** Swing options in display order. Empty if not selectable. */
    val swings: List<String>

    /** A sensible state to start from (power on), guaranteed to have a command. */
    val defaultState: AcState

    /**
     * The command for a state, or null if this exact combination does not exist for the device
     * (for example no temperature choice in fan mode). A state with `power = false` returns the
     * off command.
     */
    fun commandFor(state: AcState): IrCommand?

    /**
     * The command to send when the user presses the power key to switch the unit [on] or off;
     * [state] is the state the remote shows after the press. Most remotes transmit the complete
     * state including a power bit, so the default is `commandFor(state.copy(power = on))`.
     * Remotes whose power key sends a separate (often toggling) frame override this, because for
     * them the ordinary state frame does not switch the unit on. The UI must use this for power
     * presses (including the pairing test) and [commandFor] for every other change.
     */
    fun powerCommand(on: Boolean, state: AcState): IrCommand? = commandFor(state.copy(power = on))

    /**
     * The closest state that has a command: keeps [AcState.power] and [AcState.mode] where
     * possible and snaps temperature, fan and swing to available values.
     */
    fun nearestValid(state: AcState): AcState

    /**
     * The swing as a frame of its own. A few protocols (LG's 28-bit one) keep the louvre out of the
     * state frame: the remote sends a separate short frame when the swing changes. For such a remote
     * this is the frame that sets [swing], one of [swings], and [commandFor] ignores
     * [AcState.swing]. Null (the default) when the swing travels in the state frame like every
     * other setting, or [swing] is not one of [swings].
     *
     * These frames are absolute ("swing", "stop", "vane at the top"), never toggles, so sending one
     * twice is harmless. The UI sends it when the swing changes while the unit is on, and after the
     * state frame when it switches the unit on with a swing the unit may not have.
     */
    fun swingCommand(swing: String): IrCommand? = null

    /**
     * Keys this remote sends outside its state, with canonical [Keys] ids: commands the unit only
     * toggles or steps (a swing key that starts and stops the louvre), so no state can be shown for
     * them and each press is simply sent. Empty for most remotes.
     */
    val keys: List<RemoteButton> get() = emptyList()
}

/**
 * The bundled code library. All functions block (first use may read and index the bundled data),
 * so call them off the main thread. Implementations are thread safe.
 */
interface IrLibrary {
    /** Categories this library has data for. */
    val categories: List<DeviceCategory>

    /** Brands of a category: best-known first (popularity descending), then by name. */
    fun brands(category: DeviceCategory): List<Brand>

    /**
     * Candidate code sets for a brand, most likely first. This is the order the pairing test
     * tries them in.
     */
    fun codesets(category: DeviceCategory, brandId: String): List<CodesetInfo>

    /** Loads a code set. */
    fun load(category: DeviceCategory, ref: String): RemoteDefinition

    /**
     * Self-contained bytes for a code set. The app stores these with a saved remote so that the
     * remote keeps working, and opens instantly, without consulting the library index.
     */
    fun snapshot(category: DeviceCategory, ref: String): ByteArray

    /**
     * Rebuilds a remote from [snapshot] bytes. Must be fast (no index loading, no I/O) because it
     * runs during cold start, and must keep accepting snapshots written by older app versions.
     */
    fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition
}

/** Routes each category to the library that provides it. */
class CompositeLibrary(private val parts: List<IrLibrary>) : IrLibrary {
    override val categories: List<DeviceCategory>
        get() = DeviceCategory.entries.filter { c -> parts.any { c in it.categories } }

    private fun part(category: DeviceCategory): IrLibrary =
        parts.firstOrNull { category in it.categories }
            ?: throw NoSuchElementException("No library for ${category.id}")

    override fun brands(category: DeviceCategory): List<Brand> =
        parts.firstOrNull { category in it.categories }?.brands(category) ?: emptyList()

    override fun codesets(category: DeviceCategory, brandId: String): List<CodesetInfo> =
        part(category).codesets(category, brandId)

    override fun load(category: DeviceCategory, ref: String): RemoteDefinition =
        part(category).load(category, ref)

    override fun snapshot(category: DeviceCategory, ref: String): ByteArray =
        part(category).snapshot(category, ref)

    override fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition =
        part(category).restore(category, snapshot)
}
