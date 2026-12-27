package jai.novel.explainer.data.importer

/**
 * Paginates EPUB chapters into app pages of approximately [targetWordsPerPage] words,
 * always breaking cleanly at a paragraph boundary.
 */
object PagePaginator {
    const val DEFAULT_WORDS_PER_PAGE = 300

    fun paginate(
        chapters: List<RawChapter>,
        targetWordsPerPage: Int = DEFAULT_WORDS_PER_PAGE
    ): List<ImportedParagraph> {
        require(targetWordsPerPage > 0) { "targetWordsPerPage must be positive" }

        val result = mutableListOf<ImportedParagraph>()
        var globalIndex = 1
        var currentPage = 1
        var wordsOnCurrentPage = 0

        for (chapter in chapters) {
            for (paragraphText in chapter.paragraphs) {
                val words = TextCleaner.countWords(paragraphText)
                if (words == 0) continue

                if (wordsOnCurrentPage > 0 && wordsOnCurrentPage + words > targetWordsPerPage) {
                    currentPage++
                    wordsOnCurrentPage = 0
                }

                result += ImportedParagraph(
                    chapterIndex = chapter.index,
                    chapterTitle = chapter.title,
                    globalIndex = globalIndex++,
                    pageNumber = currentPage,
                    text = paragraphText,
                    wordCount = words,
                    isExplainable = words >= 1
                )
                wordsOnCurrentPage += words
            }
        }

        return result
    }
}
