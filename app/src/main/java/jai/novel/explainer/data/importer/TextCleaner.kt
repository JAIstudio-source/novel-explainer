package jai.novel.explainer.data.importer

object TextCleaner {
    private val pageNumberLine = Regex(
        pattern = "^\\s*(?:page\\s+\\d+(?:\\s+of\\s+\\d+)?|[-–—]?\\s*\\d{1,5}\\s*[-–—]?|\\[\\d{1,5}])\\s*$",
        option = RegexOption.IGNORE_CASE
    )
    private val leadingPageNumRegex = Regex("^\\s*\\d{1,5}\\s*[|•·\\-–—:]\\s*")
    private val trailingPageNumRegex = Regex("\\s*(?:[|•·\\-–—:]\\s*\\d{1,5}|page\\s+\\d+(?:\\s+of\\s+\\d+)?)\\s*$", RegexOption.IGNORE_CASE)
    private val hyphenatedLineBreak = Regex("([\\p{L}])[-‐‑]\\s*\\r?\\n\\s*([\\p{L}])")
    private val internalLineBreak = Regex("\\s*\\r?\\n\\s*")
    private val multiSpace = Regex("[ \\t\\u00A0]{2,}")
    private val zeroWidthChars = Regex("[\\u200B-\\u200D\\uFEFF]")
    private val wordRegex = Regex("\\S+")
    private val nonAlphaNumRegex = Regex("[^\\p{L}\\p{N}\\s]+")

    private val chapterPrefixRegex = Regex(
        pattern = "^(?:chapter|ch\\.?|episode|ep\\.?|part)\\s+(?:\\d+|[ivxlcdm]+)\\s*[:\\-–—.]\\s*",
        option = RegexOption.IGNORE_CASE
    )

    private val exactMetadataHeadings = setOf(
        "copyright",
        "copyright page",
        "title page",
        "half title",
        "half title page",
        "cover",
        "cover page",
        "credits",
        "colophon",
        "table of contents",
        "contents",
        "dedication",
        "acknowledgments",
        "acknowledgements",
        "about the author",
        "about the translator",
        "about the publisher",
        "also by",
        "also by this author",
        "imprint",
        "legal",
        "legal notice",
        "front matter",
        "back matter",
        "newsletter",
        "bonus content",
        "previous chapter",
        "next chapter",
        "prev chapter",
        "back to index",
        "return to index",
        "end of chapter",
        "advertisement",
        "sponsored",
        "all rights reserved"
    )

    private val legalBoilerplatePatterns = listOf(
        Regex("^\\s*(?:©|\\(c\\)|copyright\\b).{0,180}(?:\\b(?:19|20)\\d{2}\\b|all rights reserved|by\\s+.+)", RegexOption.IGNORE_CASE),
        Regex("\\ball rights reserved\\b", RegexOption.IGNORE_CASE),
        Regex("\\bisbn(?:[-\\s]?1[03])?\\s*[:#]?\\s*[0-9xX][0-9\\-\\s]{8,17}[0-9xX]\\b", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:first\\s+published|published\\s+by|printed\\s+in|distributed\\s+by|library\\s+of\\s+congress|cataloging[-\\s]in[-\\s]publication|this\\s+is\\s+a\\s+work\\s+of\\s+fiction|all\\s+characters\\s+appearing\\s+in\\s+this\\s+work|no\\s+part\\s+of\\s+this\\s+(?:book|publication)\\s+may\\s+be\\s+reproduced|e[-\\s]?book\\s+(?:isbn|edition|formatting)|digital\\s+edition)\\b", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:cover\\s+(?:art|design|illustration|image)|interior\\s+design|book\\s+design|typeset|typesetting|formatting|layout|edited|editor|translated|translation|proofread|proofreading|copyedit|copyedited|illustrated|illustrations|localization|lettering|quality\\s+check|raws?)\\s*(?:by|:)", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:tl|t/l|ed|e/d|pr|p/r|qc|cl|ts|tl/n|tln|tn|t/n|a/n|author'?s?\\s+note|translator'?s?\\s+note|editor'?s?\\s+note)\\s*[:\\-–—]", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:previous|prev)\\s*(?:chapter)?\\s*[|•/\\-–—]\\s*(?:(?:index|contents|toc)\\s*[|•/\\-–—]\\s*)?next\\s*(?:chapter)?\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:https?://\\S+|www\\.\\S+)\\s*$", RegexOption.IGNORE_CASE),
        Regex("\\b(?:read\\s+(?:the\\s+)?latest\\s+chapters?\\s+at|this\\s+chapter\\s+(?:is|was)\\s+updated\\s+by|if\\s+you\\s+find\\s+any\\s+errors\\s*\\(|please\\s+report\\s+(?:broken\\s+links|errors)|for\\s+(?:the\\s+)?best\\s+novel\\s+reading\\s+experience|this\\s+story\\s+has\\s+been\\s+taken\\s+without\\s+authorization|if\\s+you\\s+are\\s+reading\\s+this\\s+on\\s+(?:any\\s+other|an\\s+unauthorized)\\s+site|support\\s+(?:the\\s+)?(?:author|translator|us)\\s+on\\s+(?:patreon|ko-?fi|paypal)|join\\s+(?:our|my)\\s+discord|non-?standard\\s+content|report\\s+chapter|broken\\s+links?)\\b", RegexOption.IGNORE_CASE)
    )

    private val urlOnlyOrDomainPromo = Regex(
        pattern = "^\\s*(?:please\\s+)?(?:visit|read\\s+at|source\\s*:)\\s*(?:https?://)?[\\w.-]+\\.[a-z]{2,}(?:/\\S*)?\\s*$",
        option = RegexOption.IGNORE_CASE
    )

    /**
     * Cleans a single paragraph extracted from EPUB/PDF/web:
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
     * Normalizes text for loose equality checks (lowercased, punctuation collapsed).
     */
    fun normalizeForComparison(text: String): String {
        return text
            .lowercase()
            .replace(zeroWidthChars, "")
            .replace(nonAlphaNumRegex, " ")
            .replace(multiSpace, " ")
            .trim()
    }

    /**
     * Strips leading/trailing dynamic page numbers from running headers/footers
     * (e.g. "14 | The Clockmaker" or "The Clockmaker - 14").
     */
    fun stripDynamicPageNumber(text: String): String {
        return text
            .replace(leadingPageNumRegex, "")
            .replace(trailingPageNumRegex, "")
            .trim()
    }

    /**
     * Returns true if [text] is a duplicate of the book title or chapter title
     * (including common "Title - Author" or "Chapter N: Title" variations).
     */
    fun isTitleDuplicate(
        text: String,
        bookTitle: String? = null,
        chapterTitle: String? = null
    ): Boolean {
        val normText = normalizeForComparison(stripDynamicPageNumber(text))
        if (normText.isEmpty()) return false

        val normBook = bookTitle?.let { normalizeForComparison(it) }?.takeIf { it.length >= 2 }
        val normChapter = chapterTitle?.let { normalizeForComparison(it) }?.takeIf { it.length >= 2 }
        val normChapterNoPrefix = chapterTitle
            ?.replace(chapterPrefixRegex, "")
            ?.let { normalizeForComparison(it) }
            ?.takeIf { it.length >= 4 }

        if (normBook != null) {
            if (normText == normBook) return true
            if (text.length <= bookTitle.length + 50 && normText.startsWith("$normBook by ")) return true
        }
        if (normChapter != null) {
            if (normText == normChapter) return true
            val textNoPrefix = normalizeForComparison(stripDynamicPageNumber(text).replace(chapterPrefixRegex, ""))
            if (normChapterNoPrefix != null && textNoPrefix == normChapterNoPrefix) return true
        }
        if (normBook != null && normChapter != null) {
            if (normText == "$normBook $normChapter" || normText == "$normChapter $normBook") return true
        }
        return false
    }

    /**
     * Returns true when a paragraph looks like copyright, ISBN, publishing info,
     * credits, translator/editor notes, nav links, or site watermarks.
     * Deliberately ignores long narrative paragraphs (> 320 chars) and quoted dialogue.
     */
    fun isBoilerplateParagraph(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (pageNumberLine.matches(trimmed)) return true

        // Keep long narrative prose safe unless it's strictly a metadata/URL line.
        if (trimmed.length > 320) return false

        val norm = normalizeForComparison(trimmed)
        if (norm in exactMetadataHeadings) return true

        // Avoid stripping spoken dialogue that merely mentions words like "copyright" or "editor".
        val startsWithQuote = trimmed.first() in setOf('"', '“', '‘', '\'')
        if (startsWithQuote && !trimmed.contains("©") && !trimmed.contains("All rights reserved", ignoreCase = true)) {
            return false
        }

        if (urlOnlyOrDomainPromo.matches(trimmed)) return true
        return legalBoilerplatePatterns.any { it.containsMatchIn(trimmed) }
    }

    /**
     * Returns true if an entire section/page looks like front matter or back matter
     * (title page, copyright page, credits, TOC, dedication, acknowledgments, etc.).
     */
    fun isFrontOrBackMatterSection(
        title: String?,
        paragraphs: List<String>,
        bookTitle: String? = null,
        author: String? = null
    ): Boolean {
        val normTitle = title?.let { normalizeForComparison(it) }
        if (normTitle != null && normTitle in exactMetadataHeadings) return true

        val nonEmpty = paragraphs.map { it.trim() }.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return true

        val boilerplateCount = nonEmpty.count { p ->
            isBoilerplateParagraph(p) ||
                isTitleDuplicate(p, bookTitle = bookTitle, chapterTitle = title) ||
                (author != null && author.isNotBlank() && normalizeForComparison(p) == normalizeForComparison(author)) ||
                (author != null && author.isNotBlank() && normalizeForComparison(p) == "by ${normalizeForComparison(author)}")
        }

        // Pure title/cover/copyright page: short section where most lines are metadata/titles/author.
        if (nonEmpty.size <= 15 && boilerplateCount.toFloat() / nonEmpty.size >= 0.6f) {
            return true
        }
        return false
    }

    /**
     * Removes boilerplate headers/footers that match the book/chapter title,
     * page numbers, copyright, credits, watermarks, or translator notes.
     */
    fun cleanChapterParagraphs(
        rawParagraphs: List<String>,
        bookTitle: String? = null,
        chapterTitle: String? = null
    ): List<String> {
        return rawParagraphs.mapNotNull { raw ->
            val cleaned = cleanParagraph(raw)
            if (cleaned.isEmpty()) return@mapNotNull null
            if (isTitleDuplicate(cleaned, bookTitle = bookTitle, chapterTitle = chapterTitle)) return@mapNotNull null
            if (isBoilerplateParagraph(cleaned)) return@mapNotNull null
            cleaned
        }
    }

    fun countWords(text: String): Int = wordRegex.findAll(text).count()
}
