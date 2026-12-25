package jai.novel.explainer.core.quota

import jai.novel.explainer.core.database.UsageCounterDao
import jai.novel.explainer.core.database.UsageCounterEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

data class QuotaSnapshot(
    val geminiRequestsToday: Long,
    val geminiDailyCap: Int,
    val geminiBackoffUntilMs: Long,
    val chirpCharsThisMonth: Long,
    val chirpMonthlyHardStop: Long = UsageQuotaManager.CHIRP_HARD_STOP_CHARS
) {
    val geminiRemainingToday: Long
        get() = (geminiDailyCap - geminiRequestsToday).coerceAtLeast(0L)

    val isGeminiOverLimit: Boolean
        get() = geminiRequestsToday >= geminiDailyCap

    val isChirpOverLimit: Boolean
        get() = chirpCharsThisMonth >= chirpMonthlyHardStop
}

class QuotaExceededException(message: String) : Exception(message)
class RateLimitCooldownException(val retryAfterMs: Long, message: String) : Exception(message)

/**
 * Persisted quota tracker to guarantee free-tier API limits are never exceeded:
 * - Gemini Flash-Lite daily request ceiling (configurable, default 400 / 500)
 * - Gemini persisted 429 Retry-After cooldown deadline
 * - Gemini minimum spacing between consecutive requests (TPM protection)
 * - Chirp 3: HD monthly hard stop at 900,000 characters (below 1M free tier)
 */
class UsageQuotaManager(
    private val dao: UsageCounterDao,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val todayKeyProvider: () -> String = { "gemini_req_${LocalDate.now(ZoneOffset.UTC)}" },
    private val monthKeyProvider: () -> String = { "chirp_chars_${YearMonth.now(ZoneOffset.UTC)}" }
) {
    companion object {
        const val DEFAULT_GEMINI_DAILY_CAP = 400
        const val CHIRP_HARD_STOP_CHARS = 900_000L
        const val MIN_GEMINI_REQUEST_SPACING_MS = 1_500L
        private const val KEY_GEMINI_BACKOFF_UNTIL = "gemini_backoff_until_ms"
        private const val KEY_GEMINI_LAST_REQ_AT = "gemini_last_req_at_ms"
    }

    fun observeSnapshot(dailyCapFlow: Flow<Int>): Flow<QuotaSnapshot> {
        val geminiKey = todayKeyProvider()
        val chirpKey = monthKeyProvider()
        return combine(
            dao.observe(geminiKey),
            dao.observe(chirpKey),
            dao.observe(KEY_GEMINI_BACKOFF_UNTIL),
            dailyCapFlow
        ) { geminiCounter, chirpCounter, backoffCounter, cap ->
            QuotaSnapshot(
                geminiRequestsToday = geminiCounter?.count ?: 0L,
                geminiDailyCap = cap,
                geminiBackoffUntilMs = backoffCounter?.count ?: 0L,
                chirpCharsThisMonth = chirpCounter?.count ?: 0L
            )
        }
    }

    suspend fun checkGeminiAllowed(dailyCap: Int): Long {
        val now = clockMs()
        val backoffUntil = dao.get(KEY_GEMINI_BACKOFF_UNTIL)?.count ?: 0L
        if (backoffUntil > now) {
            val waitMs = backoffUntil - now
            throw RateLimitCooldownException(
                retryAfterMs = waitMs,
                message = "Gemini free-tier cooldown active. Resuming in ${(waitMs / 1000L) + 1}s."
            )
        }

        val usedToday = dao.get(todayKeyProvider())?.count ?: 0L
        if (usedToday >= dailyCap) {
            throw QuotaExceededException(
                "Daily Gemini request cap reached ($usedToday/$dailyCap). " +
                    "All finished work is saved; try again tomorrow."
            )
        }

        val lastReq = dao.get(KEY_GEMINI_LAST_REQ_AT)?.count ?: 0L
        val elapsed = now - lastReq
        return if (lastReq > 0L && elapsed < MIN_GEMINI_REQUEST_SPACING_MS) {
            MIN_GEMINI_REQUEST_SPACING_MS - elapsed
        } else {
            0L
        }
    }

    suspend fun recordGeminiRequest() {
        val now = clockMs()
        dao.increment(todayKeyProvider(), 1L, now)
        dao.upsert(UsageCounterEntity(KEY_GEMINI_LAST_REQ_AT, now, now))
    }

    suspend fun recordGeminiRateLimit(retryAfterSeconds: Long) {
        val now = clockMs()
        val safeSeconds = retryAfterSeconds.coerceIn(5L, 3600L)
        val deadline = now + safeSeconds * 1000L
        dao.upsert(UsageCounterEntity(KEY_GEMINI_BACKOFF_UNTIL, deadline, now))
    }

    suspend fun checkChirpAllowed(charsToSynthesize: Int) {
        val used = dao.get(monthKeyProvider())?.count ?: 0L
        if (used + charsToSynthesize > CHIRP_HARD_STOP_CHARS) {
            throw QuotaExceededException(
                "Chirp 3: HD monthly free-tier safety stop reached ($used / $CHIRP_HARD_STOP_CHARS chars). " +
                    "Switch to Kokoro on-device neural TTS to continue free."
            )
        }
    }

    suspend fun recordChirpChars(chars: Int) {
        if (chars <= 0) return
        dao.increment(monthKeyProvider(), chars.toLong(), clockMs())
    }
}
