package jai.novel.explainer.data.crawler

import jai.novel.explainer.data.importer.TextCleaner
import org.jsoup.nodes.Element

/**
 * Extracts clean narrative paragraphs from a Jsoup content container element,
 * stripping scripts, styles, hidden elements, and common web-novel ad blocks.
 */
object HtmlParagraphExtractor {
    private val REMOVE_SELECTORS = listOf(
        "script", "style", "noscript", "iframe", "form", "button",
        "nav", "header", "footer", "aside", "ins", ".ads", ".ad",
        "[class*=advert]", "[id*=advert]", ".sharedaddy", ".jp-relatedposts",
        ".chapter-nav", ".btn-group", ".author-note", ".translator-note",
        ".copyright", ".credits", ".watermark"
    )

    fun extractParagraphs(
        container: Element?,
        bookTitle: String? = null,
        chapterTitle: String? = null
    ): List<String> {
        if (container == null) return emptyList()
        val working = container.clone()
        for (selector in REMOVE_SELECTORS) {
            working.select(selector).remove()
        }
        // Remove hidden elements commonly used as anti-scraper watermarks
        working.select("[style]").forEach { el ->
            val style = el.attr("style").replace(" ", "").lowercase()
            if (style.contains("display:none") || style.contains("visibility:hidden") || style.contains("opacity:0")) {
                el.remove()
            }
        }

        val pElements = working.select("p")
        val rawParagraphs = if (pElements.size >= 2) {
            pElements.map { it.text() }
        } else {
            // Convert <br> tags to newlines when chapters use <br><br> instead of <p>
            working.select("br").append("\\n")
            working.text()
                .replace("\\n", "\n")
                .split(Regex("\n+"))
        }

        val cleaned = TextCleaner.cleanChapterParagraphs(
            rawParagraphs = rawParagraphs,
            bookTitle = bookTitle,
            chapterTitle = chapterTitle
        ).filter { it.length > 1 }

        // Merge orphaned 1-2 word fragments that don't end with sentence/quote punctuation
        // (common artifact when web novels split a sentence across broken <p> or <br> tags).
        val merged = mutableListOf<String>()
        val sentenceEnders = setOf('.', '!', '?', '…', '"', '\'', '”', '’', ':', ']')
        var i = 0
        while (i < cleaned.size) {
            var current = cleaned[i]
            while (i + 1 < cleaned.size &&
                TextCleaner.countWords(current) <= 2 &&
                current.lastOrNull() !in sentenceEnders &&
                !current.startsWith("Chapter ", ignoreCase = true)
            ) {
                i++
                current = "$current ${cleaned[i]}"
            }
            merged += current
            i++
        }
        return merged
    }
}
