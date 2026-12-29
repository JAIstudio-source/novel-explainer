package jai.novel.explainer.data.importer

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import jai.novel.explainer.core.database.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PdfImporter(
    private val context: Context
) : BookImporter {

    companion object {
        @Volatile
        private var resourceLoaderInitialized = false

        private val chapterHeadingRegex = Regex(
            pattern = "^\\s*(?:chapter\\s+(?:\\d+|[ivxlcdm]+)|prologue|epilogue|interlude|afterword|preface|introduction|part\\s+(?:\\d+|[ivxlcdm]+))(?:\\s*[:\\-–—.]\\s*.+)?\\s*$",
            option = RegexOption.IGNORE_CASE
        )

        private val sentenceEndRegex = Regex("[.!?\"'”’)\\]]\\s*$")
        private val startsWithUpperOrQuoteRegex = Regex("^\\s*[\"“‘'(\\[]?[A-Z0-9]")
    }

    override suspend fun importBook(
        bookId: String,
        sourcePath: String,
        fallbackTitle: String
    ): ImportedBook = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()

        val file = File(sourcePath)
        require(file.exists()) { "PDF file not found: $sourcePath" }

        PDDocument.load(file).use { document ->
            val pageCount = document.numberOfPages
            if (pageCount <= 0) {
                throw IllegalArgumentException("This PDF contains no pages.")
            }

            val info = document.documentInformation
            val title = info?.title?.trim()?.takeIf { it.isNotBlank() && !it.equals("untitled", ignoreCase = true) }
                ?: fallbackTitle
            val author = info?.author?.trim()?.takeIf { it.isNotBlank() }

            val stripper = PDFTextStripper().apply {
                sortByPosition = true
                paragraphStart = "\n\n"
                paragraphEnd = "\n\n"
            }

            // First pass: extract raw non-blank lines per page so we can strip repeating headers/footers
            val rawPageLines = ArrayList<List<String>>(pageCount)
            for (pageIndex in 1..pageCount) {
                stripper.startPage = pageIndex
                stripper.endPage = pageIndex
                val rawText = stripper.getText(document).orEmpty()
                val lines = rawText
                    .split('\n')
                    .map { it.trimEnd('\r') }
                rawPageLines += lines
            }

            val repeatingBoilerplate = detectRepeatingHeadersFooters(rawPageLines)

            val paragraphs = mutableListOf<ImportedParagraph>()
            var globalIndex = 1
            var chapterIndex = 0
            var currentChapterTitle: String? = "Chapter 1"
            var totalWords = 0
            var maxSeenPage = 1

            for ((zeroIdx, lines) in rawPageLines.withIndex()) {
                val pdfPageNumber = zeroIdx + 1
                val cleanedLines = lines.filterIndexed { lineIdx, line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) return@filterIndexed true // keep blank lines for paragraph breaks
                    val normalized = TextCleaner.normalizeForComparison(TextCleaner.stripDynamicPageNumber(trimmed))
                    if (normalized.isNotEmpty() && normalized in repeatingBoilerplate &&
                        (lineIdx <= 3 || lineIdx >= lines.lastIndex - 3)
                    ) {
                        return@filterIndexed false
                    }
                    true
                }

                val pageParagraphs = splitIntoParagraphs(cleanedLines)
                // Skip pure front-matter / copyright / title / TOC / credits pages.
                if (TextCleaner.isFrontOrBackMatterSection(null, pageParagraphs, bookTitle = title, author = author)) {
                    continue
                }

                val finalParagraphs = TextCleaner.cleanChapterParagraphs(
                    rawParagraphs = pageParagraphs,
                    bookTitle = title,
                    chapterTitle = currentChapterTitle
                )

                for (text in finalParagraphs) {
                    val wordCount = TextCleaner.countWords(text)
                    if (wordCount == 0) continue

                    val isHeading = text.length <= 80 && chapterHeadingRegex.matches(text)
                    if (isHeading) {
                        if (paragraphs.isNotEmpty()) {
                            chapterIndex++
                        }
                        currentChapterTitle = text
                        // Do not add the heading itself as a body paragraph — ReaderScreen renders ChapterHeading.
                        continue
                    }

                    paragraphs += ImportedParagraph(
                        chapterIndex = chapterIndex,
                        chapterTitle = currentChapterTitle,
                        globalIndex = globalIndex++,
                        pageNumber = pdfPageNumber,
                        text = text,
                        wordCount = wordCount,
                        isExplainable = wordCount >= 1
                    )
                    totalWords += wordCount
                    maxSeenPage = pdfPageNumber
                }
            }

            val avgWordsPerPage = if (pageCount > 0) totalWords.toFloat() / pageCount else 0f
            if (paragraphs.isEmpty() || totalWords < 30 || (pageCount >= 3 && avgWordsPerPage < 15f)) {
                throw IllegalArgumentException(
                    "This PDF looks like a scanned image PDF (no extractable text found). On-device OCR isn't added yet."
                )
            }

            ImportedBook(
                id = bookId,
                title = title,
                author = author,
                format = BookFormat.PDF_TEXT,
                sourcePath = sourcePath,
                totalChapters = (chapterIndex + 1).coerceAtLeast(1),
                totalPages = maxSeenPage.coerceAtLeast(1),
                paragraphs = paragraphs
            )
        }
    }

    private fun ensurePdfBoxInitialized() {
        if (!resourceLoaderInitialized) {
            synchronized(this) {
                if (!resourceLoaderInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    resourceLoaderInitialized = true
                }
            }
        }
    }

    /**
     * Finds short lines that repeatedly show up at the top or bottom of many pages
     * (typical running headers/footers like book titles or author names, even with
     * changing page numbers such as "Book Title | 14").
     */
    private fun detectRepeatingHeadersFooters(pages: List<List<String>>): Set<String> {
        if (pages.size < 3) return emptySet()
        val counts = mutableMapOf<String, Int>()
        for (lines in pages) {
            val nonBlank = lines.map { it.trim() }.filter { it.isNotEmpty() }
            if (nonBlank.isEmpty()) continue
            val candidates = buildSet {
                nonBlank.take(2).forEach { add(it) }
                nonBlank.takeLast(2).forEach { add(it) }
            }
            val seenOnPage = mutableSetOf<String>()
            for (candidate in candidates) {
                if (candidate.length in 3..90) {
                    val key = TextCleaner.normalizeForComparison(TextCleaner.stripDynamicPageNumber(candidate))
                    if (key.length >= 3 && seenOnPage.add(key)) {
                        counts[key] = (counts[key] ?: 0) + 1
                    }
                }
            }
        }
        val threshold = (pages.size * 0.35f).toInt().coerceAtLeast(3)
        return counts.filterValues { it >= threshold }.keys
    }

    private fun splitIntoParagraphs(lines: List<String>): List<String> {
        val result = mutableListOf<String>()
        val buffer = StringBuilder()

        fun flush() {
            if (buffer.isNotEmpty()) {
                val cleaned = TextCleaner.cleanParagraph(buffer.toString())
                if (cleaned.isNotEmpty()) {
                    result += cleaned
                }
                buffer.clear()
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flush()
                continue
            }

            if (trimmed.length <= 80 && chapterHeadingRegex.matches(trimmed)) {
                flush()
                result += trimmed
                continue
            }

            if (buffer.isEmpty()) {
                buffer.append(trimmed)
            } else {
                val prev = buffer.toString()
                val looksLikeNewParagraph =
                    sentenceEndRegex.containsMatchIn(prev) &&
                        startsWithUpperOrQuoteRegex.containsMatchIn(trimmed) &&
                        rawLine.startsWith("  ")
                if (looksLikeNewParagraph) {
                    flush()
                    buffer.append(trimmed)
                } else {
                    buffer.append('\n').append(trimmed)
                }
            }
        }
        flush()
        return result
    }
}
