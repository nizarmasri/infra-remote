package app.infra.remote.ui.add

import app.infra.core.Brand
import app.infra.core.DeviceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandSearchTest {

    private fun b(name: String, popularity: Int = 0) =
        Brand(name.lowercase().replace(Regex("[^a-z0-9]+"), "-"), name, popularity, 3)

    private val tv = listOf(
        b("Samsung", 100), b("Sanyo", 40), b("Sansui", 30), b("Saba", 10), b("Salora", 5), b("Hisawa"),
        b("LG", 95), b("Sony", 90), b("TCL", 80), b("Hisense", 70), b("Philips", 60), b("Panasonic", 50),
        b("Xiaomi", 45), b("Bang & Olufsen", 20), b("Loewe"), b("Grundig"), b("Mitsubishi"), b("Šharp-ish"),
        b("Ölufsen Sound"), b("3M"), b("JVC"), b("Acer"), b("Admiral"), b("Telefunken"), b("Blaupunkt"),
    )
    private val catalog = BrandCatalog(tv, DeviceCategory.TV)

    private fun names(q: String) = catalog.search(q).map { it.entry.brand.name }

    private fun highlighted(q: String, name: String): String? {
        val hit = catalog.search(q).first { it.entry.brand.name == name }
        return hit.highlight?.let { name.substring(it.first, it.last + 1) }
    }

    @Test
    fun normalisationLowercasesStripsDiacriticsAndPunctuation() {
        assertEquals("bangandolufsen", BrandText.query("Bang & Olufsen"))
        assertEquals("olufsensound", BrandText.query("Ölufsen  Sound"))
        assertEquals("sharpish", BrandText.query("Šharp-ish"))
        assertEquals("strasse", BrandText.query("Straße"))
        assertEquals("", BrandText.query("  - . "))
        assertEquals("3m", BrandText.query("3M"))
    }

    @Test
    fun wordStartsAreFoundAfterSeparators() {
        val n = BrandText.normalize("Bang & Olufsen")
        // bang | and | olufsen
        assertEquals(listOf(0, 4, 7), n.wordStarts.toList())
        val m = BrandText.normalize("Ölufsen-Sound")
        assertEquals(listOf(0, 7), m.wordStarts.toList())
    }

    @Test
    fun prefixBeatsWordStartBeatsContains_popularFirstWithinRank() {
        val r = names("sa")
        // Prefix matches first: curated popular Samsung, then by library popularity, then the rest.
        assertEquals(listOf("Samsung", "Sanyo", "Sansui", "Saba", "Salora"), r.take(5))
        // "Hisawa" only contains "sa": last.
        assertEquals("Hisawa", r.last())
        assertEquals(0, catalog.search("sa").first().rank)
        assertEquals(2, catalog.search("sa").last().rank)
    }

    @Test
    fun wordStartRank() {
        val hits = catalog.search("olufsen")
        // "Ölufsen Sound" starts with it (rank 0), "Bang & Olufsen" has a word starting with it (rank 1).
        assertEquals(listOf("Ölufsen Sound", "Bang & Olufsen"), hits.map { it.entry.brand.name })
        assertEquals(listOf(0, 1), hits.map { it.rank })
        assertEquals("Olufsen", highlighted("olufsen", "Bang & Olufsen"))
        assertEquals("Ölufsen", highlighted("olufsen", "Ölufsen Sound"))
    }

    @Test
    fun highlightMapsBackThroughExpansionsAndDiacritics() {
        assertEquals("Sa", highlighted("sa", "Samsung"))
        assertEquals("sa", highlighted("sa", "Hisawa"))
        // "&" was expanded to "and": a query spanning it highlights the original "&".
        assertEquals("g & O", highlighted("gando", "Bang & Olufsen"))
        assertEquals("Šh", highlighted("sh", "Šharp-ish"))
        // Query with spaces/punctuation is normalised too.
        assertEquals("Bang & O", highlighted("bang&o", "Bang & Olufsen"))
    }

    @Test
    fun aliasesMatchAndRankAsPrefix() {
        // "mi": Mitsubishi starts with it; Xiaomi via the alias; both rank 0, curated popular Xiaomi first.
        val hits = catalog.search("mi")
        assertEquals("Xiaomi", hits[0].entry.brand.name)
        assertEquals(0, hits[0].rank)
        assertTrue(hits.any { it.entry.brand.name == "Mitsubishi" && it.rank == 0 })
        // Literal "mi" inside Xiaomi is still highlighted.
        assertEquals("mi", highlighted("mi", "Xiaomi"))
        // "b&o" → Bang & Olufsen through the alias: no literal span, so the whole name is emphasised.
        val bo = catalog.search("b&o")
        assertEquals("Bang & Olufsen", bo.first().entry.brand.name)
        assertEquals("Bang & Olufsen", highlighted("b&o", "Bang & Olufsen"))
        // Typing the name without the ampersand finds it as a prefix.
        assertEquals("Bang & Olufsen", names("bang olufsen").first())
        assertEquals(0, catalog.search("bang olufsen").first().rank)
    }

    @Test
    fun noResultsAndEmptyQueries() {
        assertTrue(names("zzzz").isEmpty())
        assertTrue(names("").isEmpty())
        assertTrue(names("   ").isEmpty())
        assertTrue(names("-.,").isEmpty())
    }

    @Test
    fun catalogSectionsAndPopular() {
        assertEquals(
            listOf("Samsung", "LG", "Sony", "TCL", "Hisense", "Philips", "Panasonic", "Xiaomi"),
            catalog.popular.map { it.brand.name },
        )
        // A–Z with digits in '#', last.
        assertEquals('#', catalog.entries.last().letter)
        assertEquals("3M", catalog.entries.last().brand.name)
        assertEquals("Acer", catalog.entries.first().brand.name)
        assertEquals('S', catalog.entries.first { it.brand.name == "Šharp-ish" }.letter)
        val letters = catalog.entries.map { it.letter }
        assertEquals(letters.sortedBy { if (it == '#') '~' else it }, letters)
    }

    @Test
    fun curatedFallbackNamesAndTopUp() {
        val filler = (1..12).map { b("Brand $it", popularity = it) } // Brand 12 is the best known
        val ac = BrandCatalog(listOf(b("Mitsubishi"), b("Gree", 50), b("Daikin", 40)) + filler, DeviceCategory.AC)
        // Curated first ("Mitsubishi Electric" falls back to "Mitsubishi"), then the best-known others.
        assertEquals(
            listOf("Gree", "Daikin", "Mitsubishi", "Brand 12", "Brand 11", "Brand 10", "Brand 9", "Brand 8"),
            ac.popular.map { it.brand.name },
        )
        // A tiny library gets no POPULAR section (it would repeat the A–Z list).
        val small = BrandCatalog(listOf(b("Mitsubishi"), b("Gree"), b("Daikin")), DeviceCategory.AC)
        assertTrue(small.popular.isEmpty())
        val none = BrandCatalog(emptyList(), DeviceCategory.FAN)
        assertTrue(none.popular.isEmpty())
        assertTrue(none.search("a").isEmpty())
    }

    @Test
    fun originalRangeGuards() {
        val n = BrandText.normalize("LG")
        assertNull(n.originalRange(1, 1, "LG"))
        assertNull(n.originalRange(0, 3, "LG"))
        assertEquals(0..1, n.originalRange(0, 2, "LG"))
    }
}
