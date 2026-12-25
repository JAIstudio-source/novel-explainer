package jai.novel.explainer.data.tts

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
private data class KokoroOpenAiSpeechRequest(
    val model: String = "kokoro",
    val input: String,
    val voice: String = "af_bella",
    val speed: Float = 1.0f,
    val response_format: String = "wav"
)

/**
 * OpenAI-compatible remote GPU TTS engine (`/v1/audio/speech`), designed to connect
 * seamlessly to a Kaggle T4/P100 GPU notebook exposed via Cloudflare Tunnel
 * (supports Kokoro-FastAPI, our bundled Kaggle script, or any compatible server).
 */
class KokoroVoiceEngine(
    private val endpointProvider: suspend () -> String?,
    private val tokenProvider: suspend () -> String? = { null },
    private val synthesisSpeedProvider: suspend () -> Float = { 0.90f },
    private val localModelReadyProvider: () -> Boolean = { false },
    private val defaultVoiceId: String = "af_bella",
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) : VoiceEngine {

    override val engineId: String = "remote_gpu"
    override val displayName: String = "Remote GPU Server (Kaggle / Cloudflare)"
    override val fileExtension: String = "wav"
    override val monthlyCharacterLimit: Long? = null

    private val json = Json { encodeDefaults = true }

    private fun resolveSpeechUrl(raw: String): String {
        val cleaned = raw.trim().trimEnd('/')
        return when {
            cleaned.endsWith("/audio/speech") -> cleaned
            cleaned.endsWith("/v1") -> "$cleaned/audio/speech"
            else -> "$cleaned/v1/audio/speech"
        }
    }

    private fun resolveHealthUrl(raw: String): String {
        val cleaned = raw.trim().trimEnd('/')
        val base = cleaned
            .removeSuffix("/v1/audio/speech")
            .removeSuffix("/audio/speech")
            .removeSuffix("/v1")
            .trimEnd('/')
        return "$base/health"
    }

    suspend fun testConnection(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val rawUrl = endpointProvider()?.trim().orEmpty()
            if (rawUrl.isBlank()) {
                throw IllegalStateException("Paste your Cloudflare Tunnel URL first.")
            }
            val token = tokenProvider()?.trim().orEmpty()
            val healthUrl = resolveHealthUrl(rawUrl)
            val reqBuilder = Request.Builder().url(healthUrl).get()
            if (token.isNotBlank()) reqBuilder.header("Authorization", "Bearer $token")

            val startNs = System.nanoTime()
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                if (!response.isSuccessful) {
                    throw IOException("Server responded HTTP ${response.code} at $healthUrl")
                }
                elapsedMs
            }
        }
    }

    override suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String?
    ): Result<SynthesisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rawUrl = endpointProvider()?.trim().orEmpty()
            if (rawUrl.isBlank()) {
                throw IllegalStateException(
                    "Remote GPU URL is not set. Paste your Cloudflare Tunnel URL in Settings → Remote GPU Server."
                )
            }

            val url = resolveSpeechUrl(rawUrl)
            val token = tokenProvider()?.trim().orEmpty()
            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceId
            val speed = synthesisSpeedProvider().coerceIn(0.70f, 1.30f)

            val payload = KokoroOpenAiSpeechRequest(
                input = text.trim(),
                voice = selectedVoice,
                speed = speed,
                response_format = "wav"
            )
            val body = json.encodeToString(KokoroOpenAiSpeechRequest.serializer(), payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val reqBuilder = Request.Builder().url(url).post(body)
            if (token.isNotBlank()) reqBuilder.header("Authorization", "Bearer $token")

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string().orEmpty().take(240)
                    throw IOException("Remote GPU TTS error (${response.code}): $err")
                }
                val bytes = response.body?.bytes()
                    ?: throw IOException("Remote GPU TTS returned empty audio body.")
                if (bytes.isEmpty()) {
                    throw IOException("Remote GPU TTS returned 0 bytes.")
                }

                outputFile.parentFile?.mkdirs()
                // Atomic write via .tmp so ExoPlayer never reads a half-written file
                val tmpFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
                tmpFile.writeBytes(bytes)
                if (outputFile.exists()) outputFile.delete()
                if (!tmpFile.renameTo(outputFile)) {
                    tmpFile.copyTo(outputFile, overwrite = true)
                    tmpFile.delete()
                }

                val durationMs = readDurationMs(outputFile)
                SynthesisResult(
                    audioFile = outputFile,
                    mimeType = if (bytes.size >= 4 && String(bytes, 0, 4) == "RIFF") "audio/wav" else "audio/mpeg",
                    durationMs = durationMs,
                    charactersBilled = 0
                )
            }
        }
    }

    private fun readDurationMs(file: File): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(file.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            retriever.release()
            ms
        }.getOrDefault(0L)
    }
}
