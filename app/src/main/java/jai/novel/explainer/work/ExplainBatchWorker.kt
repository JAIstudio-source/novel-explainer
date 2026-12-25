package jai.novel.explainer.work

import android.content.Context
import android.util.Log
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

    companion object {
        private const val TAG = "ExplainBatchWorker"
    }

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
            val explainedPages = container.database.segmentDao()
                .getExplainedPages(bookId, SegmentMode.EXPLAIN).toSet()

            // IMPORTANT: Skip cover / illustration / blank pages that have zero explainable paragraphs!
            // Previously, selecting page 1 when it was an illustration caused ExplainBatchWorker
            // to return emptyList() in 40ms and stop forever without progressing.
            val explainablePages = container.database.paragraphDao()
                .getAllByBook(bookId)
                .filter { it.isExplainable }
                .map { it.pageNumber }
                .distinct()
                .sorted()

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
                    val firstUnexplained = explainablePages.firstOrNull { it !in explainedPages }
                    if (firstUnexplained == null) {
                        Log.d(TAG, "All explainable pages already explained for $bookId")
                        container.progressStore.update(
                            BookPreparationProgress(
                                bookId = bookId,
                                mode = SegmentMode.EXPLAIN,
                                phase = PrepPhase.COMPLETED,
                                current = explainablePages.size,
                                total = explainablePages.size,
                                detail = "All ${explainablePages.size} explainable pages are ready.",
                                isActive = false
                            )
                        )
                        return Result.success()
                    }
                    val batchSize = if (explainedPages.isEmpty()) {
                        NovelAnalyzer.FIRST_BATCH_PAGES
                    } else {
                        NovelAnalyzer.STANDARD_BATCH_PAGES
                    }
                    startPage = firstUnexplained
                    endPage = (firstUnexplained + batchSize - 1).coerceAtMost(book.totalPages)
                }
            }

            Log.d(TAG, "Explaining pages $startPage..$endPage for $bookId (already explained=${explainedPages.size}/${explainablePages.size})")
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.EXPLAINING_TEXT,
                    current = explainedPages.size,
                    total = explainablePages.size.coerceAtLeast(1),
                    detail = "Writing explanations for pages $startPage–$endPage of ${book.totalPages}…",
                    isActive = true
                )
            )

            val saved = container.novelAnalyzer.explainBatch(
                bookId = bookId,
                startPage = startPage,
                endPage = endPage,
                preset = settings.explanationPreset,
                apiKey = apiKey,
                model = settings.geminiModel,
                dailyCap = settings.dailyGeminiCap
            )

            Log.d(TAG, "Saved ${saved.size} explanation segments for pages $startPage..$endPage")
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.GENERATING_VOICEOVER,
                    current = (explainedPages.size + (endPage - startPage + 1)).coerceAtMost(explainablePages.size),
                    total = explainablePages.size.coerceAtLeast(1),
                    detail = "Saved ${saved.size} explanations for pages $startPage–$endPage. Queueing voiceover…",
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
                    detail = "Stopped.",
                    isActive = false
                )
            )
            throw e
        } catch (e: RateLimitCooldownException) {
            Log.w(TAG, "Rate limit cooldown: ${e.message}")
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = e.message ?: "Gemini 429 cooldown active. Will retry automatically.",
                    isActive = false,
                    error = e.message
                )
            )
            Result.retry()
        } catch (e: QuotaExceededException) {
            Log.w(TAG, "Quota exceeded: ${e.message}")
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
            Log.e(TAG, "Explain batch failed (attempt $runAttemptCount): ${e.message}", e)
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = "${e.message ?: "Explanation batch failed."} (retrying…)",
                    isActive = false,
                    error = e.message
                )
            )
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
