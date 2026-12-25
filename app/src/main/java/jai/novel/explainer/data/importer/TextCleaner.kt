package jai.novel.explainer.data.importer

object TextCleaner {
    private val pageNumberLine = Regex(
        pattern = "^\\s*(?:page\\s+\\d+(?:\\s+of\\s+\\d+)?|[-–—]?\\s*\\d{1,5}\\s*[-–—]?|\\[\\d{1,5}])\\s*$",
        option = RegexOption.IGNORE_CASE
    )
    private val hyphenatedLineBreak = Regex("([\\p{L}])[-‐‑]\\s*\\r?\\n\\s*([\\p{L}])")
    private val internalLineBreak = Regex("\\s*\\r?\\n\\s*")
    private val multiSpace = Regex("[ \\t\\u00A0]{2,}")
    private val zeroWidthChars = Regex("[\\u200B-\\u200D\\uFEFF]")
    private val wordRegex = Regex("\\S+")

    /**
     * Cleans a single paragraph extracted from EPUB/PDF:
     * - Strips zero-width characters
     * - Rejoins hyphenated broken lines (e.g. "clock-\nmaker" -> "clockmaker")
     * - Collapses stray line breaks and duplicate spaces
     * - Drops standalone page-number lines
     */
    fun cleanParagraph(raw: String): String {
        val normalized = raw
            .replace(zeroWidthChars, "")
            .replace("\u00A0", " ")
            .replace(hyphenatedLineBreak, "$1$2")
            .replace(internalLineBreak, " ")
            .replace(multiSpace, " ")
            .trim()

        if (normalized.isBlank()) return ""
        if (pageNumberLine.matches(normalized)) return ""
        return normalized
    }

    /**
     * Removes boilerplate headers/footers that match the book/chapter title or page numbers.
     */
    fun cleanChapterParagraphs(
        rawParagraphs: List<String>,
        bookTitle: String? = null,
        chapterTitle: String? = null
    ): List<String> {
        val normalizedBook = bookTitle?.trim()?.lowercase()
        val normalizedChapter = chapterTitle?.trim()?.lowercase()

        return rawParagraphs.mapNotNull { raw ->
            val cleaned = cleanParagraph(raw)
            if (cleaned.isEmpty()) return@mapNotNull null

            val lower = cleaned.lowercase()
            if (normalizedBook != null && lower == normalizedBook) return@mapNotNull null
            if (normalizedChapter != null && lower == normalizedChapter) return@mapNotNull null

            cleaned
        }
    }

    fun countWords(text: String): Int = wordRegex.findAll(text).count()
}
