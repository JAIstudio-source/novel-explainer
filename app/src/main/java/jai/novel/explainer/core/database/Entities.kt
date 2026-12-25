package jai.novel.explainer.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BookFormat {
    EPUB,
    PDF_TEXT,
    PDF_SCANNED
}

enum class AnalysisStatus {
    PENDING,
    ANALYZING,
    READY,
    FAILED
}

enum class BibleCategory {
    CHARACTER,
    RELATIONSHIP,
    TIMELINE,
    CHAPTER_SUMMARY,
    WORLD_TERM
}

enum class SegmentStatus {
    TEXT_READY,
    SYNTHESIZING,
    AUDIO_READY,
    FAILED
}

enum class SegmentMode {
    EXPLAIN,
    READ_ALOUD
}

enum class ReaderThemeMode {
    LIGHT,
    SEPIA,
    DARK
}

enum class ExplanationPreset(val label: String, val targetWords: Int, val description: String) {
    CONCISE("Concise", 80, "Quick takeaways (~80 words/page)"),
    STANDARD("Standard", 150, "Balanced clarity (~150 words/page)"),
    DETAILED("Detailed", 250, "Deep context & nuance (~250 words/page)")
}

enum class VoiceEngineType(val id: String, val displayName: String) {
    KOKORO_ON_DEVICE("kokoro_local", "Kokoro / Piper (On-Device, Offline)"),
    REMOTE_GPU("remote_gpu", "Remote GPU Server (Kaggle / Cloudflare)"),
    CHIRP_3_HD("chirp3_hd", "Chirp 3: HD (Google Cloud)")
}

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val sourcePath: String,
    val totalChapters: Int,
    val totalParagraphs: Int,
    val totalPages: Int,
    val analysisStatus: AnalysisStatus = AnalysisStatus.PENDING,
    val analysisChunksDone: Int = 0,
    val analysisChunksTotal: Int = 0,
    val downloadAll: Boolean = false,
    val isSample: Boolean = false,
    val importedAt: Long,
    val lastError: String? = null
)

@Entity(
    tableName = "paragraphs",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "globalIndex"], unique = true),
        Index(value = ["bookId", "pageNumber"])
    ]
)
data class ParagraphEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String?,
    val globalIndex: Int,
    val pageNumber: Int,
    val text: String,
    val wordCount: Int,
    val isExplainable: Boolean = true
)

@Entity(
    tableName = "story_bible_entries",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId", "firstAppearancePage"])]
)
data class StoryBibleEntryEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val category: BibleCategory,
    val key: String,
    val content: String,
    val firstAppearanceChapter: Int,
    val firstAppearancePage: Int
)

@Entity(
    tableName = "segments",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "mode", "pageNumber"]),
        Index(value = ["bookId", "mode", "status"])
    ]
)
data class SegmentEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val mode: SegmentMode = SegmentMode.EXPLAIN,
    val batchStartPage: Int,
    val batchEndPage: Int,
    val pageNumber: Int,
    val orderInPage: Int,
    val paragraphIndicesJson: String,
    val explanation: String,
    val audioPath: String? = null,
    val audioDurationMs: Long = 0L,
    val voiceEngineId: String? = null,
    val status: SegmentStatus = SegmentStatus.TEXT_READY,
    val createdAt: Long
)

@Entity(
    tableName = "batch_summaries",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId", "endPage"])]
)
data class BatchSummaryEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val startPage: Int,
    val endPage: Int,
    val summary: String
)

@Entity(
    tableName = "reading_positions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingPositionEntity(
    @PrimaryKey val bookId: String,
    val currentPage: Int,
    val currentSegmentId: String?,
    val audioPositionMs: Long,
    val updatedAt: Long
)

@Entity(tableName = "usage_counters")
data class UsageCounterEntity(
    @PrimaryKey val bucketKey: String,
    val count: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "queue_requests",
    indices = [Index(value = ["bookId", "priority", "startPage"])]
)
data class QueueRequestEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val startPage: Int,
    val endPage: Int,
    val priority: Int, // 0 = high (user jump), 1 = normal (lookahead/download all)
    val createdAt: Long
)
