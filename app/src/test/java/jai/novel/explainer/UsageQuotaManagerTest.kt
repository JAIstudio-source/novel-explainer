package jai.novel.explainer

import jai.novel.explainer.core.database.UsageCounterDao
import jai.novel.explainer.core.database.UsageCounterEntity
import jai.novel.explainer.core.quota.QuotaExceededException
import jai.novel.explainer.core.quota.RateLimitCooldownException
import jai.novel.explainer.core.quota.UsageQuotaManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeUsageCounterDao : UsageCounterDao {
    private val state = MutableStateFlow<Map<String, UsageCounterEntity>>(emptyMap())

    override suspend fun get(key: String): UsageCounterEntity? = state.value[key]

    override fun observe(key: String): Flow<UsageCounterEntity?> = state.map { it[key] }

    override suspend fun upsert(counter: UsageCounterEntity) {
        state.value = state.value + (counter.bucketKey to counter)
    }
}

class UsageQuotaManagerTest {

    @Test
    fun enforcesGeminiDailyCap() = runTest {
        val dao = FakeUsageCounterDao()
        var now = 10_000L
        val mgr = UsageQuotaManager(
            dao = dao,
            clockMs = { now },
            todayKeyProvider = { "gemini_day" },
            monthKeyProvider = { "chirp_month" }
        )

        mgr.recordGeminiRequest()
        now += 5_000L
        mgr.recordGeminiRequest()

        val thrown = runCatching { mgr.checkGeminiAllowed(dailyCap = 2) }.exceptionOrNull()
        assertTrue(thrown is QuotaExceededException)
    }

    @Test
    fun enforcesPersisted429Cooldown() = runTest {
        val dao = FakeUsageCounterDao()
        var now = 10_000L
        val mgr = UsageQuotaManager(
            dao = dao,
            clockMs = { now },
            todayKeyProvider = { "gemini_day" },
            monthKeyProvider = { "chirp_month" }
        )

        mgr.recordGeminiRateLimit(retryAfterSeconds = 30)
        val thrown = runCatching { mgr.checkGeminiAllowed(dailyCap = 400) }.exceptionOrNull()
        assertTrue(thrown is RateLimitCooldownException)

        now += 31_000L
        val waitMs = mgr.checkGeminiAllowed(dailyCap = 400)
        assertEquals(0L, waitMs)
    }

    @Test
    fun enforcesChirpHardStopAt900kChars() = runTest {
        val dao = FakeUsageCounterDao()
        val mgr = UsageQuotaManager(
            dao = dao,
            todayKeyProvider = { "gemini_day" },
            monthKeyProvider = { "chirp_month" }
        )

        mgr.recordChirpChars(899_500)
        val thrown = runCatching { mgr.checkChirpAllowed(charsToSynthesize = 1_000) }.exceptionOrNull()
        assertTrue(thrown is QuotaExceededException)
    }
}
