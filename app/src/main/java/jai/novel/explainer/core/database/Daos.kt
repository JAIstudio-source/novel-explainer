package jai.novel.explainer.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeById(bookId: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getById(bookId: String): BookEntity?

    @Query("SELECT COUNT(*) FROM books WHERE isSample = 1")
    suspend fun countSampleBooks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Query(
        "UPDATE books SET analysisStatus = :status, analysisChunksDone = :done, " +
            "analysisChunksTotal = :total, lastError = :error WHERE id = :bookId"
    )
    suspend fun updateAnalysisProgress(
        bookId: String,
        status: AnalysisStatus,
        done: Int,
        total: Int,
        error: String? = null
    )

    @Query("UPDATE books SET downloadAll = :downloadAll WHERE id = :bookId")
    suspend fun setDownloadAll(bookId: String, downloadAll: Boolean)

    @Query("UPDATE books SET totalParagraphs = :count WHERE id = :bookId")
    suspend fun updateParagraphCount(bookId: String, count: Int)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: String)
}

@Dao
interface ParagraphDao {
    @Query("SELECT * FROM paragraphs WHERE bookId = :bookId ORDER BY globalIndex ASC")
    fun observeByBook(bookId: String): Flow<List<ParagraphEntity>>

    @Query("SELECT * FROM paragraphs WHERE bookId = :bookId ORDER BY globalIndex ASC")
    suspend fun getAllByBook(bookId: String): List<ParagraphEntity>

    @Query(
        "SELECT * FROM paragraphs WHERE bookId = :bookId " +
            "AND pageNumber BETWEEN :startPage AND :endPage ORDER BY globalIndex ASC"
    )
    suspend fun getRange(bookId: String, startPage: Int, endPage: Int): List<ParagraphEntity>

    @Query("SELECT DISTINCT pageNumber FROM paragraphs WHERE bookId = :bookId ORDER BY pageNumber ASC")
    suspend fun getAllPageNumbers(bookId: String): List<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(paragraphs: List<ParagraphEntity>)

    @Query("UPDATE paragraphs SET text = :text, wordCount = :wordCount WHERE id = :id")
    suspend fun updateText(id: String, text: String, wordCount: Int)

    @Query("DELETE FROM paragraphs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM paragraphs WHERE bookId = :bookId AND chapterIndex = :chapterIndex")
    suspend fun deleteByChapter(bookId: String, chapterIndex: Int)

    @Query("SELECT COUNT(*) FROM paragraphs WHERE bookId = :bookId")
    suspend fun countByBook(bookId: String): Int
}

@Dao
interface StoryBibleDao {
    @Query("SELECT * FROM story_bible_entries WHERE bookId = :bookId ORDER BY firstAppearancePage ASC, category ASC")
    fun observeByBook(bookId: String): Flow<List<StoryBibleEntryEntity>>

    @Query(
        "SELECT * FROM story_bible_entries WHERE bookId = :bookId " +
            "AND firstAppearancePage <= :upToPage ORDER BY firstAppearancePage ASC, category ASC"
    )
    suspend fun getUpToPage(bookId: String, upToPage: Int): List<StoryBibleEntryEntity>

    @Query("SELECT * FROM story_bible_entries WHERE bookId = :bookId ORDER BY firstAppearancePage ASC, category ASC")
    suspend fun getAllByBook(bookId: String): List<StoryBibleEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<StoryBibleEntryEntity>)

    @Query("DELETE FROM story_bible_entries WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: String)
}

data class BookCardStats(
    val explainedPages: Int = 0,
    val explainAudioPages: Int = 0,
    val readAloudAudioPages: Int = 0,
    val totalAudioDurationMs: Long = 0L
)

@Dao
interface SegmentDao {
    @Query("SELECT * FROM segments WHERE bookId = :bookId AND mode = :mode ORDER BY pageNumber ASC, orderInPage ASC")
    fun observeByBook(bookId: String, mode: SegmentMode = SegmentMode.EXPLAIN): Flow<List<SegmentEntity>>

    @Query(
        "SELECT " +
            "COUNT(DISTINCT CASE WHEN mode = 'EXPLAIN' THEN pageNumber END) AS explainedPages, " +
            "COUNT(DISTINCT CASE WHEN mode = 'EXPLAIN' AND status = 'AUDIO_READY' AND audioPath IS NOT NULL THEN pageNumber END) AS explainAudioPages, " +
            "COUNT(DISTINCT CASE WHEN mode = 'READ_ALOUD' AND status = 'AUDIO_READY' AND audioPath IS NOT NULL THEN pageNumber END) AS readAloudAudioPages, " +
            "COALESCE(SUM(CASE WHEN status = 'AUDIO_READY' AND audioPath IS NOT NULL THEN audioDurationMs ELSE 0 END), 0) AS totalAudioDurationMs " +
            "FROM segments WHERE bookId = :bookId"
    )
    fun observeBookCardStats(bookId: String): Flow<BookCardStats>

    @Query("SELECT * FROM segments WHERE bookId = :bookId AND mode = :mode ORDER BY pageNumber ASC, orderInPage ASC")
    suspend fun getAllByBook(bookId: String, mode: SegmentMode = SegmentMode.EXPLAIN): List<SegmentEntity>

    @Query(
        "SELECT * FROM segments WHERE bookId = :bookId AND mode = :mode " +
            "AND pageNumber BETWEEN :startPage AND :endPage ORDER BY pageNumber ASC, orderInPage ASC"
    )
    suspend fun getInPageRange(
        bookId: String,
        startPage: Int,
        endPage: Int,
        mode: SegmentMode = SegmentMode.EXPLAIN
    ): List<SegmentEntity>

    @Query(
        "SELECT * FROM segments WHERE bookId = :bookId AND mode = :mode " +
            "AND status IN ('TEXT_READY', 'FAILED') ORDER BY pageNumber ASC, orderInPage ASC LIMIT :limit"
    )
    suspend fun getPendingAudio(
        bookId: String,
        limit: Int,
        mode: SegmentMode = SegmentMode.EXPLAIN
    ): List<SegmentEntity>

    @Query(
        "SELECT * FROM segments WHERE bookId = :bookId AND mode = :mode " +
            "AND pageNumber BETWEEN :startPage AND :endPage " +
            "AND status IN ('TEXT_READY', 'FAILED') ORDER BY pageNumber ASC, orderInPage ASC LIMIT :limit"
    )
    suspend fun getPendingAudioInRange(
        bookId: String,
        startPage: Int,
        endPage: Int,
        limit: Int,
        mode: SegmentMode = SegmentMode.EXPLAIN
    ): List<SegmentEntity>

    @Query(
        "SELECT COALESCE(SUM(audioDurationMs), 0) FROM segments " +
            "WHERE bookId = :bookId AND mode = :mode AND status = 'AUDIO_READY' AND audioPath IS NOT NULL"
    )
    fun observeTotalAudioDurationMs(bookId: String, mode: SegmentMode = SegmentMode.READ_ALOUD): Flow<Long>

    @Query("SELECT * FROM segments WHERE id = :id")
    suspend fun getById(id: String): SegmentEntity?

    @Query("SELECT DISTINCT pageNumber FROM segments WHERE bookId = :bookId AND mode = :mode ORDER BY pageNumber ASC")
    suspend fun getExplainedPages(bookId: String, mode: SegmentMode = SegmentMode.EXPLAIN): List<Int>

    @Query(
        "SELECT COUNT(DISTINCT pageNumber) FROM segments " +
            "WHERE bookId = :bookId AND mode = :mode AND status = 'AUDIO_READY' AND audioPath IS NOT NULL"
    )
    fun observeAudioReadyPageCount(bookId: String, mode: SegmentMode = SegmentMode.EXPLAIN): Flow<Int>

    @Query("SELECT COUNT(DISTINCT pageNumber) FROM segments WHERE bookId = :bookId AND mode = :mode")
    fun observeExplainedPageCount(bookId: String, mode: SegmentMode = SegmentMode.EXPLAIN): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(segments: List<SegmentEntity>)

    @Query(
        "UPDATE segments SET status = :status, audioPath = :audioPath, " +
            "audioDurationMs = :durationMs, voiceEngineId = :voiceEngineId WHERE id = :segmentId"
    )
    suspend fun updateAudio(
        segmentId: String,
        status: SegmentStatus,
        audioPath: String?,
        durationMs: Long,
        voiceEngineId: String?
    )

    @Query("UPDATE segments SET status = :status WHERE id = :segmentId")
    suspend fun updateStatus(segmentId: String, status: SegmentStatus)
}

@Dao
interface BatchSummaryDao {
    @Query(
        "SELECT * FROM batch_summaries WHERE bookId = :bookId " +
            "AND endPage < :beforePage ORDER BY endPage DESC LIMIT 1"
    )
    suspend fun getPreviousSummary(bookId: String, beforePage: Int): BatchSummaryEntity?

    @Query("SELECT * FROM batch_summaries WHERE bookId = :bookId ORDER BY startPage ASC")
    suspend fun getAllByBook(bookId: String): List<BatchSummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(summary: BatchSummaryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(summaries: List<BatchSummaryEntity>)
}

@Dao
interface ReadingPositionDao {
    @Query("SELECT * FROM reading_positions WHERE bookId = :bookId")
    fun observe(bookId: String): Flow<ReadingPositionEntity?>

    @Query("SELECT * FROM reading_positions WHERE bookId = :bookId")
    suspend fun get(bookId: String): ReadingPositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: ReadingPositionEntity)
}

@Dao
interface UsageCounterDao {
    @Query("SELECT * FROM usage_counters WHERE bucketKey = :key")
    suspend fun get(key: String): UsageCounterEntity?

    @Query("SELECT * FROM usage_counters WHERE bucketKey = :key")
    fun observe(key: String): Flow<UsageCounterEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(counter: UsageCounterEntity)

    @Transaction
    suspend fun increment(key: String, delta: Long, now: Long): Long {
        val current = get(key)?.count ?: 0L
        val updated = current + delta
        upsert(UsageCounterEntity(key, updated, now))
        return updated
    }
}

@Dao
interface QueueRequestDao {
    @Query("SELECT * FROM queue_requests WHERE bookId = :bookId ORDER BY priority ASC, createdAt DESC LIMIT 1")
    suspend fun popCandidate(bookId: String): QueueRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(request: QueueRequestEntity)

    @Query("DELETE FROM queue_requests WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM queue_requests WHERE bookId = :bookId AND startPage = :startPage")
    suspend fun deleteByPage(bookId: String, startPage: Int)
}
