package jai.novel.explainer.data.importer

import jai.novel.explainer.core.database.BookFormat

data class ImportedParagraph(
    val chapterIndex: Int,
    val chapterTitle: String?,
    val globalIndex: Int,
    val pageNumber: Int,
    val text: String,
    val wordCount: Int,
    val isExplainable: Boolean = true
)

data class ImportedBook(
    val id: String,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val sourcePath: String,
    val totalChapters: Int,
    val totalPages: Int,
    val paragraphs: List<ImportedParagraph>
)

data class RawChapter(
    val index: Int,
    val title: String?,
    val paragraphs: List<String>
)

interface BookImporter {
    suspend fun importBook(
        bookId: String,
        sourcePath: String,
        fallbackTitle: String
    ): ImportedBook
}
