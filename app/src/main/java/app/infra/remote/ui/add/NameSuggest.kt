package app.infra.remote.ui.add

/**
 * Remote name suggestions for the Name step (DESIGN.md 6.13). Pure Kotlin.
 *
 * - default: "{Brand} {short type}" ("Samsung TV", "Gree AC"), without repeating a type the brand
 *   name already ends with;
 * - room chip: "{Room} {short type}" ("Living room TV").
 * Uniqueness (" 2", " 3") is applied at save time by the store.
 */
object NameSuggest {

    fun brandDefault(brandName: String, shortType: String): String {
        val brand = tidy(brandName)
        val type = tidy(shortType)
        if (brand.isEmpty()) return type
        if (type.isEmpty() || brand.endsWith(" $type", ignoreCase = true) || brand.equals(type, ignoreCase = true)) return brand
        return "$brand $type"
    }

    fun room(room: String, shortType: String): String {
        val r = tidy(room)
        val type = tidy(shortType)
        return if (type.isEmpty()) r else "$r $type"
    }

    /** True if [name] is what a room chip would produce (used to keep the chip selected). */
    fun matchesRoom(name: String, room: String, shortType: String): Boolean = tidy(name) == room(room, shortType)

    /** What the Save button stores: trimmed, inner whitespace collapsed. Empty = cannot save. */
    fun tidy(s: String): String = s.trim().replace(Regex("\\s+"), " ")
}
