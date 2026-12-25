package jai.novel.explainer.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import jai.novel.explainer.core.database.AnalysisStatus
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.BatchSummaryEntity
import jai.novel.explainer.core.database.BibleCategory
import jai.novel.explainer.core.database.SegmentEntity
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.database.SegmentStatus
import jai.novel.explainer.core.database.StoryBibleEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ExportedExplanationBackup(
    val version: Int = 1,
    val bookTitle: String,
    val totalPages: Int,
    val exportedAt: Long,
    val storyBible: List<ExportedBibleEntry> = emptyList(),
    val batchSummaries: List<ExportedBatchSummary> = emptyList(),
    val segments: List<ExportedSegment> = emptyList()
)

@Serializable
data class ExportedBibleEntry(
    val id: String,
    val category: String,
    val key: String,
    val content: String,
    val firstAppearanceChapter: Int,
    val firstAppearancePage: Int
)

@Serializable
data class ExportedBatchSummary(
    val id: String,
    val startPage: Int,
    val endPage: Int,
    val summary: String
)

@Serializable
data class ExportedSegment(
    val id: String,
    val batchStartPage: Int,
    val batchEndPage: Int,
    val pageNumber: Int,
    val orderInPage: Int,
    val paragraphIndicesJson: String,
    val explanation: String
)

data class ImportBackupResult(
    val bibleEntriesImported: Int,
    val summariesImported: Int,
    val segmentsImported: Int,
    val skippedExistingWithAudio: Int
)

/**
 * Exports and imports generated Story Bible + Explanations as a portable JSON file so
 * progress is never lost and Gemini resumes strictly from the first missing page.
 */
class ExplanationBackupManager(
    private val context: Context,
    private val db: AppDatabase
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportExplanations(bookId: String, targetUri: Uri): Int = withContext(Dispatchers.IO) {
        val book = db.bookDao().getById(bookId)
            ?: throw IllegalArgumentException("Book not found.")
        val bible = db.storyBibleDao().getAllByBook(bookId)
        val summaries = db.batchSummaryDao().getAllByBook(bookId)
        val segments = db.segmentDao().getAllByBook(bookId, SegmentMode.EXPLAIN)

        val backup = ExportedExplanationBackup(
            bookTitle = book.title,
            totalPages = book.totalPages,
            exportedAt = System.currentTimeMillis(),
            storyBible = bible.map {
                ExportedBibleEntry(
                    id = it.id,
                    category = it.category.name,
                    key = it.key,
                    content = it.content,
                    firstAppearanceChapter = it.firstAppearanceChapter,
                    firstAppearancePage = it.firstAppearancePage
                )
            },
            batchSummaries = summaries.map {
                ExportedBatchSummary(it.id, it.startPage, it.endPage, it.summary)
            },
            segments = segments.map {
                ExportedSegment(
                    id = it.id,
                    batchStartPage = it.batchStartPage,
                    batchEndPage = it.batchEndPage,
                    pageNumber = it.pageNumber,
                    orderInPage = it.orderInPage,
                    paragraphIndicesJson = it.paragraphIndicesJson,
                    explanation = it.explanation
                )
            }
        )

        val encoded = json.encodeToString(backup)
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            out.write(encoded.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Could not open destination file for export.")

        segments.size
    }

    suspend fun importExplanations(bookId: String, sourceUri: Uri): ImportBackupResult = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(sourceUri)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }
            ?: throw IllegalStateException("Could not read selected backup file.")

        val backup = json.decodeFromString(ExportedExplanationBackup.serializer(), raw)
        val now = System.currentTimeMillis()
        var importedSegments = 0
        var skippedWithAudio = 0

        val bibleEntities = backup.storyBible.mapNotNull { e ->
            val cat = runCatching { BibleCategory.valueOf(e.category) }.getOrNull() ?: return@mapNotNull null
            StoryBibleEntryEntity(
                id = "${bookId}_imp_${e.id.substringAfterLast("_imp_")}",
                bookId = bookId,
                category = cat,
                key = e.key,
                content = e.content,
                firstAppearanceChapter = e.firstAppearanceChapter,
                firstAppearancePage = e.firstAppearancePage
            )
        }

        val summaryEntities = backup.batchSummaries.map { s ->
            BatchSummaryEntity(
                id = "${bookId}_b${s.startPage}_${s.endPage}",
                bookId = bookId,
                startPage = s.startPage,
                endPage = s.endPage,
                summary = s.summary
            )
        }

        val segmentEntities = mutableListOf<SegmentEntity>()
        for (seg in backup.segments) {
            val localId = "${bookId}_p${seg.pageNumber}_s${seg.orderInPage}"
            val existing = db.segmentDao().getById(localId)
            if (existing != null && existing.status == SegmentStatus.AUDIO_READY && !existing.audioPath.isNullOrBlank()) {
                skippedWithAudio++
                continue
            }
            segmentEntities += SegmentEntity(
                id = localId,
                bookId = bookId,
                mode = SegmentMode.EXPLAIN,
                batchStartPage = seg.batchStartPage,
                batchEndPage = seg.batchEndPage,
                pageNumber = seg.pageNumber,
                orderInPage = seg.orderInPage,
                paragraphIndicesJson = seg.paragraphIndicesJson,
                explanation = seg.explanation,
                status = SegmentStatus.TEXT_READY,
                createdAt = now
            )
            importedSegments++
        }

        db.withTransaction {
            if (bibleEntities.isNotEmpty()) {
                db.storyBibleDao().insertAll(bibleEntities)
                db.bookDao().updateAnalysisProgress(bookId, AnalysisStatus.READY, 1, 1, null)
            }
            if (summaryEntities.isNotEmpty()) {
                db.batchSummaryDao().insertAll(summaryEntities)
            }
            if (segmentEntities.isNotEmpty()) {
                db.segmentDao().insertAll(segmentEntities)
            }
        }

        ImportBackupResult(
            bibleEntriesImported = bibleEntities.size,
            summariesImported = summaryEntities.size,
            segmentsImported = importedSegments,
            skippedExistingWithAudio = skippedWithAudio
        )
    }
}
