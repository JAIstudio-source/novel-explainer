package jai.novel.explainer.data.tts

import android.media.MediaMetadataRetriever
import android.util.Base64
import jai.novel.explainer.core.quota.UsageQuotaManager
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
private data class ChirpRequest(
    val input: ChirpInput,
    val voice: ChirpVoice,
    val audioConfig: ChirpAudioConfig
)

@Serializable
private data class ChirpInput(val text: String)

@Serializable
private data class ChirpVoice(
    val languageCode: String = "en-US",
    val name: String
)

@Serializable
private data class ChirpAudioConfig(
    val audioEncoding: String = "MP3",
    val speakingRate: Double = 1.0
)

@Serializable
private data class ChirpResponse(
    val audioContent: String? = null
)

/**
 * Google Cloud Text-to-Speech Chirp 3: HD engine.
 * Enforces the hard 900,000 characters/month persisted stop (below the 1M free tier).
 */
class Chirp3HdVoiceEngine(
    private val apiKeyProvider: suspend () -> String?,
    private val quotaManager: UsageQuotaManager,
    private val defaultVoiceName: String = "en-US-Chirp3-HD-Aoede",
    private val synthesisSpeedProvider: suspend () -> Float = { 0.90f },
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) : VoiceEngine {

    override val engineId: String = "chirp3_hd"
    override val displayName: String = "Chirp 3: HD (Google Cloud)"
    override val fileExtension: String = "mp3"
    override val monthlyCharacterLimit: Long = UsageQuotaManager.CHIRP_HARD_STOP_CHARS

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String?
    ): Result<SynthesisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = apiKeyProvider()?.trim()
            if (apiKey.isNullOrBlank()) {
                throw IllegalStateException("Chirp 3: HD API key not set. Add it in Settings.")
            }

            val cleanText = text.trim()
            require(cleanText.isNotEmpty()) { "Cannot synthesize empty explanation text." }

            quotaManager.checkChirpAllowed(cleanText.length)

            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceName
            val languageCode = selectedVoice.split('-').take(2).joinToString("-")
                .ifBlank { "en-US" }

            val speakingRate = synthesisSpeedProvider().coerceIn(0.70f, 1.30f).toDouble()
            val payload = ChirpRequest(
                input = ChirpInput(text = cleanText),
                voice = ChirpVoice(languageCode = languageCode, name = selectedVoice),
                audioConfig = ChirpAudioConfig(audioEncoding = "MP3", speakingRate = speakingRate)
            )
            val body = json.encodeToString(ChirpRequest.serializer(), payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val url = "https://texttospeech.googleapis.com/v1/text:synthesize?key=$apiKey"
            val request = Request.Builder().url(url).post(body).build()

            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Chirp 3: HD error (${response.code}): ${raw.take(240)}")
                }
                val parsed = json.decodeFromString(ChirpResponse.serializer(), raw)
                val b64 = parsed.audioContent
                    ?: throw IOException("Chirp 3: HD returned no audio content.")
                val audioBytes = Base64.decode(b64, Base64.DEFAULT)

                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(audioBytes)
                quotaManager.recordChirpChars(cleanText.length)

                val durationMs = readDurationMs(outputFile)
                SynthesisResult(
                    audioFile = outputFile,
                    mimeType = "audio/mpeg",
                    durationMs = durationMs,
                    charactersBilled = cleanText.length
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
