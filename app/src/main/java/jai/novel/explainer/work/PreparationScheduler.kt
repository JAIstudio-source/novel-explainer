package jai.novel.explainer.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.QueueRequestEntity
import jai.novel.explainer.core.database.SegmentMode
import java.util.UUID
import java.util.concurrent.TimeUnit

object PreparationScheduler {
    const val KEY_BOOK_ID = "book_id"
    const val KEY_START_PAGE = "start_page"
    const val KEY_END_PAGE = "end_page"
    const val KEY_MODE = "segment_mode"

    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueueBookPreparation(context: Context, bookId: String) {
        val tag = bookTag(bookId)
        val analyzeReq = OneTimeWorkRequestBuilder<AnalyzeBookWorker>()
            .setConstraints(networkConstraints)
            .addTag(tag)
            .setInputData(workDataOf(KEY_BOOK_ID to bookId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        val explainReq = OneTimeWorkRequestBuilder<ExplainBatchWorker>()
            .setConstraints(networkConstraints)
            .addTag(tag)
            .setInputData(workDataOf(KEY_BOOK_ID to bookId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        val ttsReq = OneTimeWorkRequestBuilder<SynthesizeAudioWorker>()
            .setConstraints(networkConstraints)
            .addTag(tag)
            .setInputData(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_MODE to SegmentMode.EXPLAIN.name
                )
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .beginUniqueWork("prep_$bookId", ExistingWorkPolicy.REPLACE, analyzeReq)
            .then(explainReq)
            .then(ttsReq)
            .enqueue()
    }

    /**
     * Generates verbatim paragraph-by-paragraph voiceovers for the book (or a specific page range)
     * without using ANY Gemini API quota.
     */
    fun enqueueReadAloudVoiceover(
        context: Context,
        bookId: String,
        startPage: Int = 1,
        endPage: Int = Int.MAX_VALUE
    ) {
        val ttsReq = OneTimeWorkRequestBuilder<SynthesizeAudioWorker>()
            .addTag(bookTag(bookId))
            .addTag(batchTag(bookId, startPage))
            .setInputData(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_MODE to SegmentMode.READ_ALOUD.name,
                    KEY_START_PAGE to startPage,
                    KEY_END_PAGE to endPage
                )
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork("read_aloud_$bookId", ExistingWorkPolicy.REPLACE, ttsReq)
    }

    fun enqueueLookaheadOrJump(
        context: Context,
        bookId: String,
        startPage: Int,
        endPage: Int
    ) {
        val tag = bookTag(bookId)
        val bTag = batchTag(bookId, startPage)
        val explainReq = OneTimeWorkRequestBuilder<ExplainBatchWorker>()
            .setConstraints(networkConstraints)
            .addTag(tag)
            .addTag(bTag)
            .setInputData(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_START_PAGE to startPage,
                    KEY_END_PAGE to endPage
                )
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        val ttsReq = OneTimeWorkRequestBuilder<SynthesizeAudioWorker>()
            .addTag(tag)
            .addTag(bTag)
            .setInputData(
                workDataOf(
                    KEY_BOOK_ID to bookId,
                    KEY_MODE to SegmentMode.EXPLAIN.name
                )
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .beginUniqueWork("batch_${bookId}_$startPage", ExistingWorkPolicy.REPLACE, explainReq)
            .then(ttsReq)
            .enqueue()
    }

    /**
     * Records a high-priority jump-to-front request in Room so ExplainBatchWorker
     * processes the requested page range ahead of sequential background batches.
     */
    suspend fun prioritizePage(
        context: Context,
        db: AppDatabase,
        bookId: String,
        startPage: Int,
        endPage: Int = startPage + 2,
        priority: Int = 0
    ) {
        val safeStart = startPage.coerceAtLeast(1)
        val safeEnd = endPage.coerceAtLeast(safeStart)
        db.queueRequestDao().deleteByPage(bookId, safeStart)
        db.queueRequestDao().upsert(
            QueueRequestEntity(
                id = UUID.randomUUID().toString(),
                bookId = bookId,
                startPage = safeStart,
                endPage = safeEnd,
                priority = priority,
                createdAt = System.currentTimeMillis()
            )
        )
        enqueueLookaheadOrJump(context, bookId, safeStart, safeEnd)
    }

    fun cancelBookWork(context: Context, bookId: String) {
        val wm = WorkManager.getInstance(context)
        wm.cancelAllWorkByTag(bookTag(bookId))
        wm.cancelUniqueWork("prep_$bookId")
        wm.cancelUniqueWork("read_aloud_$bookId")
    }

    fun cancelBatchWork(context: Context, bookId: String, startPage: Int) {
        val wm = WorkManager.getInstance(context)
        wm.cancelAllWorkByTag(batchTag(bookId, startPage))
        wm.cancelUniqueWork("batch_${bookId}_$startPage")
    }

    fun cancelAllWork(context: Context) {
        WorkManager.getInstance(context).cancelAllWork()
    }

    private fun bookTag(bookId: String) = "book_$bookId"
    private fun batchTag(bookId: String, startPage: Int) = "batch_${bookId}_$startPage"
}
