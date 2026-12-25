package jai.novel.explainer.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import jai.novel.explainer.NovelExplainerApp
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.quota.QuotaExceededException
import jai.novel.explainer.core.quota.RateLimitCooldownException
import jai.novel.explainer.core.security.KeystoreSecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class AnalyzeBookWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val bookId = inputData.getString(PreparationScheduler.KEY_BOOK_ID) ?: return Result.failure()
        val container = (applicationContext as NovelExplainerApp).container
        val apiKey = container.secretStore.getSecret(KeystoreSecretStore.KEY_GEMINI_API)
        if (apiKey.isNullOrBlank()) {
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.PAUSED_OR_ERROR,
                    detail = "Add your Gemini API key in Settings to build the Story Bible.",
                    isActive = false,
                    error = "Missing Gemini API key"
                )
            )
            return Result.failure()
        }
        val settings = container.preferences.settingsFlow.first()

        container.progressStore.update(
            BookPreparationProgress(
                bookId = bookId,
                mode = SegmentMode.EXPLAIN,
                phase = PrepPhase.BUILDING_STORY_BIBLE,
                current = 0,
                total = 1,
                detail = "Reading book to build spoiler-free Story Bible…",
                isActive = true
            )
        )

        return try {
            container.novelAnalyzer.analyzeBook(
                bookId = bookId,
                apiKey = apiKey,
                model = settings.geminiModel,
                dailyCap = settings.dailyGeminiCap
            )
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.EXPLAINING_TEXT,
                    current = 1,
                    total = 1,
                    detail = "Story Bible ready. Preparing explanations…",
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
                    detail = e.message ?: "Rate-limit cooldown active. Will retry automatically.",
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
                    detail = e.message ?: "Daily Gemini cap reached.",
                    isActive = false,
                    error = e.message
                )
            )
            Result.failure()
        } catch (e: Exception) {
            // Do not permanently block explanations if Story Bible analysis had a hiccup
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    phase = PrepPhase.EXPLAINING_TEXT,
                    detail = "Continuing to explanations… (${e.message?.take(60) ?: "Bible skipped"})",
                    isActive = true
                )
            )
            Result.success()
        }
    }
}
