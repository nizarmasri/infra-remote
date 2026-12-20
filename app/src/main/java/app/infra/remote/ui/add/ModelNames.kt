package app.infra.remote.ui.add

/**
 * Which library model names are worth showing in "Fits models like …" (DESIGN.md 6.12.2). Library model
 * fields also hold remote part numbers ("MF59-00242B"), bare numbers and words ("test"); showing those
 * misleads, so only plausible device model names pass, and the caption hides when none does. Pure.
 */
object ModelNames {

    private val pattern = Regex("^[A-Z]{1,4}\\d{2}[A-Z0-9-]{2,}$")

    /** Remote-control part-number prefixes (Samsung AA59/BN59, MF59, LG AKB, generic RC, CT-). */
    private val remotePrefixes = listOf("AA59", "BN59", "MF59", "AKB", "RC", "CT-")

    private val words = listOf("TEST", "GENERIC", "UNIVERSAL", "REMOTE")

    fun plausible(model: String): Boolean {
        val m = model.trim().uppercase()
        if (!pattern.matches(m)) return false
        if (remotePrefixes.any { m.startsWith(it) }) return false
        return words.none { it in m }
    }

    /** Up to [max] plausible names from [models], in order, without duplicates. */
    fun shown(models: List<String>, max: Int = 2): List<String> =
        models.map { it.trim() }.filter(::plausible).distinctBy { it.uppercase() }.take(max)
}
