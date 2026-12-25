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
    val voice: String = "af_heart",
    val response_format: String = "mp3"
)

/**
 * Kokoro Neural TTS engine (OpenAI-compatible `/v1/audio/speech` adapter for self-hosted
 * Kokoro-FastAPI or local neural server, and ready to swap in on-device ONNX runtime binary
 * without touching playback or WorkManager code).
 *
 * Zero cloud character limits; natural human-quality voice.
 */
class KokoroVoiceEngine(
    private val endpointProvider: suspend () -> String?,
    private val localModelReadyProvider: () -> Boolean = { false },
    private val defaultVoiceId: String = "af_heart",
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) : VoiceEngine {

    override val engineId: String = "kokoro_local"
    override val displayName: String = "Kokoro Neural (Free, High Quality)"
    override val fileExtension: String = "mp3"
    override val monthlyCharacterLimit: Long? = null

    private val json = Json { encodeDefaults = true }

    override suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String?
    ): Result<SynthesisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = endpointProvider()?.trim()?.trimEnd('/')
            if (baseUrl.isNullOrBlank()) {
                if (localModelReadyProvider()) {
                    throw IllegalStateException(
                        "Kokoro model files are downloaded on device! On-device ONNX inference runtime " +
                            "is next to wire, or add your Kokoro-FastAPI URL in Settings to synthesize now."
                    )
                } else {
                    throw IllegalStateException(
                        "Kokoro neural model is not installed yet. Open Settings → Download Kokoro Model " +
                            "(or set a self-hosted Kokoro URL), or switch to Chirp 3: HD."
                    )
                }
            }

            val url = if (baseUrl.endsWith("/audio/speech")) baseUrl else "$baseUrl/v1/audio/speech"
            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceId
            val payload = KokoroOpenAiSpeechRequest(
                input = text.trim(),
                voice = selectedVoice,
                response_format = "mp3"
            )
            val body = json.encodeToString(KokoroOpenAiSpeechRequest.serializer(), payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder().url(url).post(body).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string().orEmpty().take(240)
                    throw IOException("Kokoro TTS error (${response.code}): $err")
                }
                val bytes = response.body?.bytes()
                    ?: throw IOException("Kokoro TTS returned empty audio body.")

                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)

                SynthesisResult(
                    audioFile = outputFile,
                    mimeType = "audio/mpeg",
                    durationMs = readDurationMs(outputFile),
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
