package app.infra.remote.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Keeps res/raw/credits_sources.txt honest: every notice the data pipelines require
 * (tools/pipeline/{buttons,ac}/out/ATTRIBUTION.md) must appear in it verbatim (whitespace aside).
 */
class CreditsTest {

    private fun file(vararg candidates: String): File? = candidates.map(::File).firstOrNull { it.isFile }

    private fun squash(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private val sourcesFile = file("src/main/res/raw/credits_sources.txt", "app/src/main/res/raw/credits_sources.txt")
    private val licencesFile = file("src/main/res/raw/credits_licences.txt", "app/src/main/res/raw/credits_licences.txt")

    /** Notices from the buttons attribution: fenced blocks under "## Notices to show in the app". */
    private fun buttonNotices(md: String): List<String> {
        val section = md.substringAfter("## Notices to show in the app", "").substringBefore("\n## ")
        return Regex("```\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).findAll(section).map { squash(it.groupValues[1]) }.toList()
    }

    /** Notices from the AC attribution: "- **notice**: …" lines. */
    private fun acNotices(md: String): List<String> =
        Regex("""- \*\*notice\*\*: (.+)""").findAll(md).map { squash(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()

    @Test
    fun everyRequiredNoticeIsShownVerbatim() {
        val credits = sourcesFile
        assertNotNull("credits_sources.txt missing", credits)
        val shown = squash(CreditsText.parseSources(credits!!.readText()).joinToString(" ") {
            when (it) {
                is CreditBlock.Paragraph -> it.text
                is CreditBlock.Heading -> it.text
                is CreditBlock.Section -> it.text
            }
        })
        val buttons = file("../tools/pipeline/buttons/out/ATTRIBUTION.md", "tools/pipeline/buttons/out/ATTRIBUTION.md")
        val ac = file("../tools/pipeline/ac/out/ATTRIBUTION.md", "tools/pipeline/ac/out/ATTRIBUTION.md")
        assumeTrue("attribution files missing", buttons != null || ac != null)
        val notices = buttons?.readText()?.let(::buttonNotices).orEmpty() + ac?.readText()?.let(::acNotices).orEmpty()
        assertTrue("no notices parsed", notices.isNotEmpty())
        val missing = notices.filter { it !in shown }
        assertTrue("credits_sources.txt lacks notices:\n" + missing.joinToString("\n"), missing.isEmpty())
        // The irdb licence requires its notice verbatim.
        assertTrue(
            "Contains/accesses irdb by Simon Peter and contributors, used under permission. For licensing details and " +
                "for information on how to contribute to the database, see https://github.com/probonopd/irdb" in shown,
        )
        // Never credit sources that are not bundled.
        assertFalse(shown.contains("Harmony", ignoreCase = true))
    }

    /**
     * Only bundled sources are credited: the paragraphs under "TVs and other devices" are exactly the
     * buttons notices, and those under "Air conditioners" are exactly the AC notices plus the
     * generated-protocols paragraph when the AC pack has generated code sets.
     */
    @Test
    fun nothingIsCreditedThatThePacksDoNotContain() {
        val credits = sourcesFile ?: return
        val buttons = file("../tools/pipeline/buttons/out/ATTRIBUTION.md", "tools/pipeline/buttons/out/ATTRIBUTION.md")
        val ac = file("../tools/pipeline/ac/out/ATTRIBUTION.md", "tools/pipeline/ac/out/ATTRIBUTION.md")
        assumeTrue("attribution files missing", buttons != null && ac != null)
        val bySection = LinkedHashMap<String, MutableList<String>>()
        var section = ""
        for (b in CreditsText.parseSources(credits.readText())) when (b) {
            is CreditBlock.Section -> section = b.text
            is CreditBlock.Paragraph -> bySection.getOrPut(section) { ArrayList() } += squash(b.text)
            is CreditBlock.Heading -> {}
        }
        assertEquals(buttonNotices(buttons!!.readText()).sorted(), bySection["TVs and other devices"].orEmpty().sorted())
        val acMd = ac!!.readText()
        val acShown = bySection["Air conditioners"].orEmpty()
        val generated = acShown.filter { it.contains("IRremoteESP8266") }
        assertEquals(acNotices(acMd).sorted(), (acShown - generated.toSet()).sorted())
        assertEquals(if (acMd.contains("Generated with reference to IRremoteESP8266")) 1 else 0, generated.size)
    }

    @Test
    fun parsesSourcesBlocks() {
        val blocks = CreditsText.parseSources(
            """
            // comment
            Intro line one
            continues here.

            ## Section
            # Heading
            Body with https://example.org/path.
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                CreditBlock.Paragraph("Intro line one continues here."),
                CreditBlock.Section("Section"),
                CreditBlock.Heading("Heading"),
                CreditBlock.Paragraph("Body with https://example.org/path."),
            ),
            blocks,
        )
        val p = (blocks.last() as CreditBlock.Paragraph).text
        val link = CreditsText.links(p).single()
        assertEquals("https://example.org/path", p.substring(link.first, link.last + 1))
    }

    @Test
    fun linksStopAtPunctuationAndParentheses() {
        val t = "IRext (https://irext.net, https://github.com/irext), MIT."
        val urls = CreditsText.links(t).map { t.substring(it.first, it.last + 1) }
        assertEquals(listOf("https://irext.net", "https://github.com/irext"), urls)
    }

    @Test
    fun licencesFileParsesAndReferencesKnownTexts() {
        val f = licencesFile
        assertNotNull(f)
        val entries = CreditsText.parseLicences(f!!.readText())
        val names = entries.map { it.name }
        assertTrue(names.containsAll(listOf("Host Grotesk", "Lucide icons", "IRext", "SmartIR")))
        for (e in entries) {
            assertTrue("${e.name}: needs a summary", e.summary.isNotEmpty())
            assertTrue("${e.name}: needs a text", e.raw != null || !e.inline.isNullOrBlank())
            e.raw?.let { assertTrue("${e.name}: unknown raw text $it", it in setOf("licence_ofl", "licence_lucide", "licence_apache")) }
        }
        val apache = file("src/main/res/raw/licence_apache.txt", "app/src/main/res/raw/licence_apache.txt")!!.readText()
        assertTrue(apache.contains("Apache License") && apache.contains("END OF TERMS AND CONDITIONS"))
    }

    @Test
    fun reflowJoinsHardWrappedParagraphs() {
        val text = "   1. Definitions.\n\n      \"License\" shall mean the terms\n      and conditions.\n"
        assertEquals(listOf("1. Definitions.", "\"License\" shall mean the terms and conditions."), CreditsText.reflow(text))
    }
}
