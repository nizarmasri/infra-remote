package app.infra.remote.ui.settings

/*
 * Parsers for the credits raw texts (res/raw/credits_sources.txt, credits_licences.txt). Pure Kotlin so
 * the JVM tests can check the bundled files against the data pipelines' ATTRIBUTION.md.
 */

/** A block of the "Where the codes come from" page. */
sealed interface CreditBlock {
    /** "## " small uppercase section label. */
    data class Section(val text: String) : CreditBlock

    /** "# " source name. */
    data class Heading(val text: String) : CreditBlock

    /** Body paragraph (soft-wrapped lines joined). */
    data class Paragraph(val text: String) : CreditBlock
}

/** One "Open-source licences" entry: full text from a raw resource ([raw]) or inline ([inline]). */
data class LicenceEntry(val name: String, val summary: String, val raw: String?, val inline: String?)

object CreditsText {

    private fun contentLines(text: String): List<String> =
        text.lines().map { it.trimEnd() }.filterNot { it.trimStart().startsWith("//") }

    fun parseSources(text: String): List<CreditBlock> {
        val out = ArrayList<CreditBlock>()
        val para = StringBuilder()
        fun flush() {
            if (para.isNotEmpty()) out += CreditBlock.Paragraph(para.toString())
            para.clear()
        }
        for (line in contentLines(text)) {
            when {
                line.isBlank() -> flush()
                line.startsWith("## ") -> { flush(); out += CreditBlock.Section(line.removePrefix("## ").trim()) }
                line.startsWith("# ") -> { flush(); out += CreditBlock.Heading(line.removePrefix("# ").trim()) }
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(line.trim())
                }
            }
        }
        flush()
        return out
    }

    fun parseLicences(text: String): List<LicenceEntry> {
        val out = ArrayList<LicenceEntry>()
        var name: String? = null
        var summary: String? = null
        var raw: String? = null
        val inline = StringBuilder()
        var hasInline = false
        fun flush() {
            val n = name ?: return
            out += LicenceEntry(n, summary.orEmpty(), raw, if (hasInline) inline.toString().trimEnd() else null)
            name = null; summary = null; raw = null; inline.clear(); hasInline = false
        }
        for (line in contentLines(text)) {
            when {
                line.startsWith("# ") -> { flush(); name = line.removePrefix("# ").trim() }
                name == null || line.isBlank() -> {}
                line.startsWith("@") -> raw = line.removePrefix("@").trim()
                line.startsWith("~") -> { hasInline = true; inline.append(line.removePrefix("~")).append('\n') }
                summary == null -> summary = line.trim()
            }
        }
        flush()
        return out
    }

    /**
     * Licence texts are hard-wrapped at ~72 columns; on a phone that leaves ragged lines. Reflow: blank
     * lines separate paragraphs, lines inside a paragraph are joined, indentation is dropped.
     */
    fun reflow(text: String): List<String> {
        val out = ArrayList<String>()
        val para = StringBuilder()
        for (line in text.lines()) {
            val t = line.trim()
            if (t.isEmpty()) {
                if (para.isNotEmpty()) out += para.toString()
                para.clear()
            } else {
                if (para.isNotEmpty()) para.append(' ')
                para.append(t)
            }
        }
        if (para.isNotEmpty()) out += para.toString()
        return out
    }

    private val url = Regex("""https?://[^\s)\]>,]+""")

    /** Character ranges of URLs in [text] (trailing sentence punctuation excluded). */
    fun links(text: String): List<IntRange> = url.findAll(text).map { m ->
        var end = m.range.last
        while (end > m.range.first && text[end] in ".;:!?'\"") end--
        m.range.first..end
    }.toList()
}
