package jai.novel.explainer.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.BookEntity
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.ReadingPositionEntity
import jai.novel.explainer.data.importer.BookImporter
import jai.novel.explainer.data.importer.CoverExtractor
import jai.novel.explainer.data.importer.EpubImporter
import jai.novel.explainer.data.importer.PdfImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class BookRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val epubImporter: EpubImporter = EpubImporter(),
    private val pdfImporter: PdfImporter = PdfImporter(context)
) {
    companion object {
        const val SAMPLE_ASSET_NAME = "sample_short_story.epub"
    }

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { mkdirs() }

    /**
     * Unified importer that detects EPUB vs PDF from MIME type or filename extension.
     */
    suspend fun importBookFromUri(uri: Uri): BookEntity = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri)
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val isPdf = mimeType.equals("application/pdf", ignoreCase = true) ||
            displayName?.endsWith(".pdf", ignoreCase = true) == true

        if (isPdf) {
            importPdfFromUri(uri)
        } else {
            importEpubFromUri(uri)
        }
    }

    suspend fun importEpubFromUri(uri: Uri): BookEntity = withContext(Dispatchers.IO) {
        importFromUriInternal(uri, extension = "epub", importer = epubImporter)
    }

    suspend fun importPdfFromUri(uri: Uri): BookEntity = withContext(Dispatchers.IO) {
        importFromUriInternal(uri, extension = "pdf", importer = pdfImporter)
    }

    private suspend fun importFromUriInternal(
        uri: Uri,
        extension: String,
        importer: BookImporter
    ): BookEntity {
        val bookId = UUID.randomUUID().toString()
        val targetDir = File(booksDir, bookId).apply { mkdirs() }
        val targetFile = File(targetDir, "source.$extension")

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalArgumentException("Could not open selected file.")

            val fallbackTitle = resolveDisplayName(uri)
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: "Imported Novel"

            return importAndSave(bookId, targetFile, fallbackTitle, isSample = false, importer = importer)
        } catch (e: Throwable) {
            targetDir.deleteRecursively()
            throw e
        }
    }

    suspend fun importBundledSampleStory(): BookEntity = withContext(Dispatchers.IO) {
        val bookId = "sample_clockmaker_key"
        val existing = db.bookDao().getById(bookId)
        if (existing != null) return@withContext existing

        val targetDir = File(booksDir, bookId).apply { mkdirs() }
        val targetFile = File(targetDir, "source.epub")

        context.assets.open(SAMPLE_ASSET_NAME).use { input ->
            targetFile.outputStream().use { output -> input.copyTo(output) }
        }

        importAndSave(bookId, targetFile, "The Clockmaker's Second Key", isSample = true, importer = epubImporter)
    }

    suspend fun deleteBook(bookId: String) = withContext(Dispatchers.IO) {
        db.bookDao().deleteById(bookId)
        File(booksDir, bookId).deleteRecursively()
        File(context.filesDir, "audio/$bookId").deleteRecursively()
    }

    private suspend fun importAndSave(
        bookId: String,
        sourceFile: File,
        fallbackTitle: String,
        isSample: Boolean,
        importer: BookImporter
    ): BookEntity {
        val imported = importer.importBook(
            bookId = bookId,
            sourcePath = sourceFile.absolutePath,
            fallbackTitle = fallbackTitle
        )
        val now = System.currentTimeMillis()
        val bookEntity = BookEntity(
            id = imported.id,
            title = imported.title,
            author = imported.author,
            format = imported.format,
            sourcePath = imported.sourcePath,
            totalChapters = imported.totalChapters,
            totalParagraphs = imported.paragraphs.size,
            totalPages = imported.totalPages,
            isSample = isSample,
            importedAt = now
        )
        val paragraphEntities = imported.paragraphs.map { p ->
            ParagraphEntity(
                id = "${imported.id}_p${p.globalIndex}",
                bookId = imported.id,
                chapterIndex = p.chapterIndex,
                chapterTitle = p.chapterTitle,
                globalIndex = p.globalIndex,
                pageNumber = p.pageNumber,
                text = p.text,
                wordCount = p.wordCount,
                isExplainable = p.isExplainable
            )
        }
        val initialPos = ReadingPositionEntity(
            bookId = imported.id,
            currentPage = 1,
            currentSegmentId = null,
            audioPositionMs = 0L,
            updatedAt = now
        )

        db.withTransaction {
            db.bookDao().upsert(bookEntity)
            db.paragraphDao().insertAll(paragraphEntities)
            db.readingPositionDao().upsert(initialPos)
        }
        // Best-effort cover extraction (EPUB cover image or PDF page 1 thumbnail)
        runCatching {
            CoverExtractor.extractIfMissing(
                context = context,
                bookId = imported.id,
                sourcePath = imported.sourcePath,
                format = imported.format
            )
        }
        return bookEntity
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
