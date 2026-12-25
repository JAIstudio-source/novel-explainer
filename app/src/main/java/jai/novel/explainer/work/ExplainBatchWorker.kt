package jai.novel.explainer.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import jai.novel.explainer.NovelExplainerApp
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.quota.QuotaExceededException
import jai.novel.explainer.core.quota.RateLimitCooldownException
import jai.novel.explainer.core.security.KeystoreSecretStore
import jai.novel.explainer.data.ai.NovelAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class ExplainBatchWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val bookId = inputData.getString(PreparationScheduler.KEY_BOOK_ID) ?: return Result.failure()
        val container = (applicationContext as NovelExplainerApp).container
        val book = container.database.bookDao().getById(bookId) ?: return Result.failure()
        val apiKey = container.secretStore.getSecret(KeystoreSecretStore.KEY_GEMINI_API)
        if (apiKey.isNullOrBlank()) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = "Add your Gemini API key in Settings to generate explanations.",
                    isActive = false,
                    error = "Missing Gemini API key"
                )
            )
            return Result.failure()
        }
        val settings = container.preferences.settingsFlow.first()

        val requestedStart = inputData.getInt(PreparationScheduler.KEY_START_PAGE, -1)
        val requestedEnd = inputData.getInt(PreparationScheduler.KEY_END_PAGE, -1)

        return try {
            val startPage: Int
            val endPage: Int
            if (requestedStart > 0) {
                startPage = requestedStart.coerceIn(1, book.totalPages)
                endPage = if (requestedEnd >= startPage) {
                    requestedEnd.coerceAtMost(book.totalPages)
                } else {
                    (startPage + NovelAnalyzer.STANDARD_BATCH_PAGES - 1).coerceAtMost(book.totalPages)
                }
            } else {
                val priorityReq = container.database.queueRequestDao().popCandidate(bookId)
                if (priorityReq != null) {
                    startPage = priorityReq.startPage
                    endPage = priorityReq.endPage
                    container.database.queueRequestDao().delete(priorityReq.id)
                } else {
                    val explainedPages = container.database.segmentDao()
                        .getExplainedPages(bookId, SegmentMode.EXPLAIN).toSet()
                    val firstUnexplained = (1..book.totalPages).firstOrNull { it !in explainedPages }
                        ?: return Result.success()
                    val batchSize = if (explainedPages.isEmpty()) {
                        NovelAnalyzer.FIRST_BATCH_PAGES
                    } else {
                        NovelAnalyzer.STANDARD_BATCH_PAGES
                    }
                    startPage = firstUnexplained
                    endPage = (firstUnexplained + batchSize - 1).coerceAtMost(book.totalPages)
                }
            }

            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.EXPLAINING_TEXT,
                    current = (startPage - 1).coerceAtLeast(0),
                    total = book.totalPages,
                    detail = "Writing explanations for pages $startPage–$endPage of ${book.totalPages}…",
                    isActive = true
                )
            )

            container.novelAnalyzer.explainBatch(
                bookId = bookId,
                startPage = startPage,
                endPage = endPage,
                preset = settings.explanationPreset,
                apiKey = apiKey,
                model = settings.geminiModel,
                dailyCap = settings.dailyGeminiCap
            )

            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.GENERATING_VOICEOVER,
                    current = endPage,
                    total = book.totalPages,
                    detail = "Explanations saved for pages $startPage–$endPage. Queueing voiceover…",
                    isActive = true
                )
            )
            Result.success()
        } catch (e: CancellationException) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = "Cancelled.",
                    isActive = false
                )
            )
            throw e
        } catch (e: RateLimitCooldownException) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = e.message ?: "Gemini 429 cooldown active.",
                    isActive = false,
                    error = e.message
                )
            )
            Result.retry()
        } catch (e: QuotaExceededException) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = e.message ?: "Daily Gemini request cap reached.",
                    isActive = false,
                    error = e.message
                )
            )
            Result.failure()
        } catch (e: Exception) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = e.message ?: "Explanation batch failed.",
                    isActive = false,
                    error = e.message
                )
            )
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}
