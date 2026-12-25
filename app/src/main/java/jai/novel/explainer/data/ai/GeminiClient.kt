package jai.novel.explainer.data.ai

import jai.novel.explainer.core.quota.QuotaExceededException
import jai.novel.explainer.core.quota.RateLimitCooldownException
import jai.novel.explainer.core.quota.UsageQuotaManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiApiException(val code: Int, message: String) : Exception(message)

@Serializable
private data class GeminiRequest(
    val contents: List<GeminiContent>,
    @SerialName("generationConfig")
    val generationConfig: GeminiGenerationConfig
)

@Serializable
private data class GeminiContent(
    val role: String = "user",
    val parts: List<GeminiPart>
)

@Serializable
private data class GeminiPart(
    val text: String
)

@Serializable
private data class GeminiGenerationConfig(
    val temperature: Float = 0.2f,
    @SerialName("maxOutputTokens")
    val maxOutputTokens: Int = 8192,
    @SerialName("responseMimeType")
    val responseMimeType: String = "application/json"
)

@Serializable
private data class GeminiResponse(
    val candidates: List<GeminiCandidate> = emptyList(),
    val error: GeminiErrorBody? = null
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null
)

@Serializable
private data class GeminiErrorBody(
    val code: Int? = null,
    val message: String? = null
)

class GeminiClient(
    private val quotaManager: UsageQuotaManager,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Calls Gemini Flash-Lite expecting JSON output, strictly guarded by [UsageQuotaManager].
     * Never burns extra retries on 4xx quota/auth failures.
     */
    suspend fun generateJson(
        apiKey: String,
        model: String,
        prompt: String,
        dailyCap: Int
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            throw IllegalStateException("Gemini API key is not configured. Add it in Settings.")
        }

        val spacingWaitMs = quotaManager.checkGeminiAllowed(dailyCap)
        if (spacingWaitMs > 0L) {
            delay(spacingWaitMs)
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent?key=${apiKey.trim()}"
        val payload = GeminiRequest(
            contents = listOf(GeminiContent(parts = listOf(GeminiPart(prompt)))),
            generationConfig = GeminiGenerationConfig(
                temperature = 0.2f,
                maxOutputTokens = 8192,
                responseMimeType = "application/json"
            )
        )
        val body = json.encodeToString(GeminiRequest.serializer(), payload)
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url(url)
            .post(body)
            .build()

        // Record the request right before sending so failed network attempts still protect quota conservatively.
        quotaManager.recordGeminiRequest()

        httpClient.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()

            if (response.code == 429) {
                val retryAfterSec = parseRetryAfterSeconds(response.header("Retry-After"), responseBody)
                quotaManager.recordGeminiRateLimit(retryAfterSec)
                throw RateLimitCooldownException(
                    retryAfterMs = retryAfterSec * 1000L,
                    message = "Gemini rate limit (429). Waiting ${retryAfterSec}s before retrying."
                )
            }

            if (!response.isSuccessful) {
                val errMsg = runCatching {
                    json.decodeFromString(GeminiResponse.serializer(), responseBody).error?.message
                }.getOrNull() ?: responseBody.take(240)
                throw GeminiApiException(
                    code = response.code,
                    message = "Gemini API error (${response.code}): $errMsg"
                )
            }

            val parsed = runCatching {
                json.decodeFromString(GeminiResponse.serializer(), responseBody)
            }.getOrElse {
                throw IOException("Could not parse Gemini response envelope.")
            }

            val text = parsed.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull()
                ?.text
                ?.trim()

            if (text.isNullOrBlank()) {
                throw IOException("Gemini returned an empty response.")
            }

            stripCodeFences(text)
        }
    }

    private fun parseRetryAfterSeconds(headerValue: String?, body: String): Long {
        headerValue?.trim()?.toLongOrNull()?.let { return it.coerceIn(5L, 3600L) }
        val regex = Regex("""retryDelay["']?\s*[:=]\s*["']?(\d+)""", RegexOption.IGNORE_CASE)
        regex.find(body)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let {
            return it.coerceIn(5L, 3600L)
        }
        return 60L
    }

    companion object {
        fun stripCodeFences(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("```")) {
                s = s.substringAfter('\n', s)
            }
            if (s.endsWith("```")) {
                s = s.substringBeforeLast("```")
            }
            return s.trim()
        }
    }
}
