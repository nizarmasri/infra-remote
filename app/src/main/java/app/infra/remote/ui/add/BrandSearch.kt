package app.infra.remote.ui.add

import app.infra.core.Brand
import app.infra.core.DeviceCategory
import java.text.Normalizer

/*
 * Brand list model and search for the add flow's Brand step (DESIGN.md 6.11). Pure Kotlin (no Android
 * imports) so the JVM tests can exercise it with the real library packs.
 */

/**
 * A string normalised for matching: lowercase, diacritics stripped, `&` spelled "and", spaces and
 * punctuation dropped. [origin] maps every normalised char back to the index of the original char it
 * came from, so a match can be highlighted in the original name.
 */
class Normalized(val text: String, internal val origin: IntArray, internal val wordStarts: IntArray) {
    /** Original char range (inclusive start, exclusive end) covered by normalised [start] until [end]. */
    fun originalRange(start: Int, end: Int, original: String): IntRange? {
        if (start < 0 || end > text.length || start >= end) return null
        val from = origin[start]
        var to = origin[end - 1] + 1
        // A trailing expanded char ("&" → "and") maps to one original char; extend over a surrogate pair.
        if (to < original.length && Character.isLowSurrogate(original[to])) to++
        return from until to
    }
}

object BrandText {

    /** Letters that NFD does not decompose. */
    private val special = mapOf(
        'ß' to "ss", 'æ' to "ae", 'Æ' to "ae", 'ø' to "o", 'Ø' to "o", 'œ' to "oe", 'Œ' to "oe",
        'ł' to "l", 'Ł' to "l", 'đ' to "d", 'Đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
    )

    fun normalize(s: String): Normalized {
        val out = StringBuilder(s.length + 4)
        val origin = ArrayList<Int>(s.length + 4)
        val starts = ArrayList<Int>()
        var prevAlnum = false
        for (i in s.indices) {
            val c = s[i]
            if (c == '&') {
                starts += out.length
                repeat(3) { origin += i }
                out.append("and")
                prevAlnum = false
                continue
            }
            val piece: String = special[c]
                ?: if (c.code < 128) c.lowercaseChar().toString()
                else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                    .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
                    .lowercase()
            var wrote = false
            for (p in piece) {
                if (!p.isLetterOrDigit()) continue
                if (!wrote && !prevAlnum) starts += out.length
                out.append(p)
                origin += i
                wrote = true
            }
            // Only real separators end a word; diacritics that vanished keep the word going.
            prevAlnum = if (wrote) true else !(c.isWhitespace() || (!c.isLetterOrDigit() && Character.getType(c) != Character.NON_SPACING_MARK.toInt()))
        }
        return Normalized(out.toString(), origin.toIntArray(), starts.toIntArray())
    }

    /** The normalised form of a search query (no offsets needed). */
    fun query(s: String): String = normalize(s).text

    /** Section letter of the A–Z list: 'A'..'Z', or '#' for names starting with a digit or symbol. */
    fun letter(n: Normalized): Char {
        val c = n.text.firstOrNull() ?: return '#'
        return if (c in 'a'..'z') c.uppercaseChar() else '#'
    }
}

/**
 * Curated POPULAR brands per type (DESIGN.md 6.11) and a small alias map. Names are matched against the
 * library by normalised name; each curated entry may list fallbacks ("Mitsubishi Electric" → "Mitsubishi").
 */
object BrandCuration {

    const val POPULAR_SIZE = 8

    private fun list(vararg names: String): List<List<String>> = names.map { n ->
        n.split('|')
    }

    val popular: Map<DeviceCategory, List<List<String>>> = mapOf(
        DeviceCategory.TV to list("Samsung", "LG", "Sony", "TCL", "Hisense", "Philips", "Panasonic", "Xiaomi|Mi"),
        DeviceCategory.AC to list(
            "Gree", "Daikin", "Midea", "LG", "Samsung", "Mitsubishi Electric|Mitsubishi", "Carrier", "Haier",
        ),
        DeviceCategory.MEDIA_BOX to list(
            "Xiaomi|Mi", "Apple", "Amazon|Amazon Fire TV|Fire TV", "Google|Google Chromecast|Chromecast",
            "Nvidia|Nvidia Shield", "Roku", "Humax", "Sky",
        ),
        DeviceCategory.AUDIO to list("Samsung", "LG", "Sony", "Bose", "JBL", "Yamaha", "Philips", "Xiaomi|Mi"),
        DeviceCategory.PROJECTOR to list("Epson", "BenQ", "Optoma", "ViewSonic", "Xiaomi|Mi", "Sony", "LG", "Acer"),
        DeviceCategory.FAN to list("Dyson", "Xiaomi|Mi", "Midea", "Honeywell", "Vornado", "Lasko", "Rowenta", "Tefal"),
    )

    /**
     * Alias (what people type) → brand names it should find. Only aliases whose target exists in the
     * library are attached. Keep it small: OEM families belong in the data, not here.
     */
    val aliases: Map<String, List<String>> = mapOf(
        "mi" to listOf("Xiaomi"),
        "redmi" to listOf("Xiaomi"),
        "b&o" to listOf("Bang & Olufsen", "Bang Olufsen"),
        "bo" to listOf("Bang & Olufsen", "Bang Olufsen"),
        "lge" to listOf("LG"),
        "lg electronics" to listOf("LG"),
        "goldstar" to listOf("LG"),
        "ge" to listOf("General Electric"),
        "general electric" to listOf("GE"),
        "hp" to listOf("Hewlett-Packard", "Hewlett Packard"),
        "hewlett packard" to listOf("HP"),
        "fire tv" to listOf("Amazon"),
        "firestick" to listOf("Amazon"),
        "fire stick" to listOf("Amazon"),
        "chromecast" to listOf("Google"),
        "shield" to listOf("Nvidia"),
        "apple tv" to listOf("Apple"),
        "xbox" to listOf("Microsoft"),
        "playstation" to listOf("Sony"),
        "ps4" to listOf("Sony"),
        "ps5" to listOf("Sony"),
        "vidaa" to listOf("Hisense"),
        "o general" to listOf("O General", "Fujitsu General", "Fujitsu"),
        "fujitsu general" to listOf("Fujitsu"),
        "mitsubishi heavy" to listOf("Mitsubishi Heavy Industries", "Mitsubishi Heavy"),
        "mhi" to listOf("Mitsubishi Heavy Industries", "Mitsubishi Heavy"),
        "jvc kenwood" to listOf("JVC"),
        "comfee" to listOf("Midea"),
        "toshiba carrier" to listOf("Toshiba"),
        "skyworth coocaa" to listOf("Skyworth"),
        "coocaa" to listOf("Skyworth"),
    )
}

/** One brand prepared for the list and for search. */
class BrandEntry(
    val brand: Brand,
    /** Position in the curated POPULAR list, or -1. */
    val popularRank: Int,
    /** A–Z section letter ('#' for digits and symbols). */
    val letter: Char,
    internal val name: Normalized,
    /** Extra keys: the name without its "&" ("bangolufsen"), and aliases. No highlight mapping. */
    internal val extraKeys: List<String>,
) {
    val isPopular: Boolean get() = popularRank >= 0
}

/** A search result: [highlight] = original chars of [BrandEntry.brand]'s name to emphasise. */
class BrandHit(val entry: BrandEntry, val rank: Int, val highlight: IntRange?)

/**
 * The brand list of one category: alphabetical entries with A–Z letters, the POPULAR section and
 * search (DESIGN.md 6.11). Build it off the main thread (it normalises every name once).
 */
class BrandCatalog(brands: List<Brand>, category: DeviceCategory) {

    /** Every brand, A–Z by normalised name ('#' section last). */
    val entries: List<BrandEntry>

    /** The curated POPULAR brands that exist in this library, in curated order. */
    val popular: List<BrandEntry>

    /** Total number of brands. */
    val size: Int get() = entries.size

    private companion object {
        /** Below this many brands the POPULAR section would only repeat the A–Z list: no section. */
        const val POPULAR_MIN_LIBRARY = 12
    }

    init {
        val normalized = brands.map { it to BrandText.normalize(it.name) }
        val byNorm = HashMap<String, Brand>()
        for ((b, n) in normalized) byNorm.putIfAbsent(n.text, b)

        // Curated popular: the first fallback name that exists.
        val popularIds = LinkedHashMap<String, Int>()
        BrandCuration.popular[category].orEmpty().forEachIndexed { rank, names ->
            val hit = names.firstNotNullOfOrNull { byNorm[BrandText.query(it)] }
            if (hit != null && hit.id !in popularIds) popularIds[hit.id] = rank
        }
        // A library without some curated names still gets a full section: top up with its best-known
        // brands (brands() is ordered by popularity), only when the list is long enough to need it.
        if (brands.size > POPULAR_MIN_LIBRARY) {
            var next = BrandCuration.POPULAR_SIZE
            for (b in brands.sortedByDescending { it.popularity }) {
                if (popularIds.size >= BrandCuration.POPULAR_SIZE) break
                if (b.popularity <= 0 || b.id in popularIds) continue
                popularIds[b.id] = next++
            }
        } else {
            popularIds.clear()
        }

        // Aliases attach to their first existing target.
        val aliasKeys = HashMap<String, MutableList<String>>()
        for ((alias, targets) in BrandCuration.aliases) {
            val target = targets.firstNotNullOfOrNull { byNorm[BrandText.query(it)] } ?: continue
            aliasKeys.getOrPut(target.id) { ArrayList() } += BrandText.query(alias)
        }

        val all = normalized.map { (b, n) ->
            val extras = ArrayList<String>(2)
            if (b.name.contains('&')) extras += BrandText.query(b.name.replace("&", " "))
            aliasKeys[b.id]?.let { extras += it }
            BrandEntry(b, popularIds[b.id] ?: -1, BrandText.letter(n), n, extras)
        }
        entries = all.sortedWith(
            compareBy<BrandEntry>({ if (it.letter == '#') 1 else 0 }, { it.name.text }, { it.brand.name }),
        )
        popular = all.filter { it.isPopular }.sortedBy { it.popularRank }
    }

    /**
     * Brands matching [query], best first: name starts with the query (or an alias does) > a word of
     * the name starts with it > the name contains it; curated popular brands first within a rank, then
     * better-known brands (library popularity), then A–Z. Empty or symbol-only queries match nothing.
     */
    fun search(query: String): List<BrandHit> {
        val q = BrandText.query(query)
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<BrandHit>()
        for (e in entries) {
            val hit = match(e, q) ?: continue
            hits += hit
        }
        hits.sortWith(
            compareBy<BrandHit>(
                { it.rank },
                { if (it.entry.isPopular) it.entry.popularRank else Int.MAX_VALUE },
                { -it.entry.brand.popularity },
                { it.entry.name.text },
            ),
        )
        return hits
    }

    private fun match(e: BrandEntry, q: String): BrandHit? {
        val n = e.name
        val name = e.brand.name
        var rank = Int.MAX_VALUE
        var highlight: IntRange? = null
        val at = n.text.indexOf(q)
        if (at == 0) {
            rank = 0; highlight = n.originalRange(0, q.length, name)
        } else if (at > 0) {
            val word = n.wordStarts.firstOrNull { it > 0 && n.text.startsWith(q, it) }
            if (word != null) {
                rank = 1; highlight = n.originalRange(word, word + q.length, name)
            } else {
                rank = 2; highlight = n.originalRange(at, at + q.length, name)
            }
        }
        for (k in e.extraKeys) {
            val r = when {
                k.startsWith(q) -> 0
                k.contains(q) -> 2
                else -> continue
            }
            if (r < rank) {
                // Matched through a variant or alias: keep a literal highlight if there is one,
                // otherwise emphasise the whole name.
                if (highlight == null) highlight = name.indices
                rank = r
            }
        }
        return if (rank == Int.MAX_VALUE) null else BrandHit(e, rank, highlight)
    }
}
