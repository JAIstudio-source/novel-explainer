package jai.novel.explainer.data.tts

import android.os.Process
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Real on-device neural TTS inference powered by sherpa-onnx 1.12.40 (with built-in espeak-ng).
 * Reuses a single cached OfflineTts instance and uses 4 CPU threads (verified optimal sweet spot
 * on 8-core Snapdragon devices — cool, fast, and leaves headroom for smooth UI).
 */
class SherpaLocalVoiceEngine(
    private val modelManager: KokoroModelManager,
    private val modelIdProvider: suspend () -> String,
    private val defaultVoiceIdProvider: suspend () -> String,
    private val synthesisSpeedProvider: suspend () -> Float = { 0.90f },
    private val threadsProvider: suspend () -> Int = { DEFAULT_THREADS }
) : VoiceEngine {

    companion object {
        const val DEFAULT_THREADS = 4
    }

    override val engineId: String = "kokoro_local"
    override val displayName: String = "On-Device Neural (Kokoro / Piper)"
    override val fileExtension: String = "wav"
    override val monthlyCharacterLimit: Long? = null

    private val mutex = Mutex()
    private var loadedModelId: String? = null
    private var loadedThreads: Int = -1
    private var cachedTts: OfflineTts? = null
    private val resolvedConfigCache = mutableMapOf<String, OfflineTtsModelConfig>()

    override suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String?
    ): Result<SynthesisResult> = withContext(Dispatchers.IO) {
        // Yield CPU smoothly to Compose UI / RenderThread so even low-end phones stay responsive
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        runCatching {
            val cleanText = text.trim()
            require(cleanText.isNotEmpty()) { "Cannot synthesize empty text." }

            val activeModelId = modelIdProvider()
            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceIdProvider()
            val numThreads = threadsProvider().coerceIn(1, 8)
            val speakerId = if (activeModelId.startsWith("kokoro")) {
                VoiceCatalog.kokoroSpeakerId(selectedVoice)
            } else {
                0
            }

            mutex.withLock {
                val tts = getOrLoadTts(activeModelId, numThreads)
                val safeSid = speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
                val targetSpeed = synthesisSpeedProvider().coerceIn(0.70f, 1.30f)

                val audio = tts.generate(
                    text = cleanText,
                    sid = safeSid,
                    speed = targetSpeed
                )

                val samples = audio.samples
                val sampleRate = audio.sampleRate
                if (samples.isEmpty() || sampleRate <= 0) {
                    throw IOException("On-device TTS generated empty audio.")
                }

                outputFile.parentFile?.mkdirs()
                // Write atomically via .tmp so ExoPlayer never reads a half-written WAV file
                val tmpFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
                if (tmpFile.exists()) tmpFile.delete()
                val saved = audio.save(tmpFile.absolutePath)
                if (!saved || !tmpFile.exists() || tmpFile.length() == 0L) {
                    tmpFile.delete()
                    throw IOException("Failed to save generated WAV audio to ${outputFile.name}.")
                }
                if (outputFile.exists()) outputFile.delete()
                if (!tmpFile.renameTo(outputFile)) {
                    tmpFile.copyTo(outputFile, overwrite = true)
                    tmpFile.delete()
                }

                val durationMs = (samples.size.toLong() * 1000L) / sampleRate.toLong()
                SynthesisResult(
                    audioFile = outputFile,
                    mimeType = "audio/wav",
                    durationMs = durationMs,
                    charactersBilled = 0
                )
            }
        }
    }

    private fun getOrLoadTts(modelId: String, numThreads: Int): OfflineTts {
        if (loadedModelId == modelId && loadedThreads == numThreads && cachedTts != null) {
            return cachedTts!!
        }

        releaseLocked()

        val dir = modelManager.getModelDir(modelId)
            ?: throw IllegalStateException(
                "${VoiceCatalog.modelById(modelId).displayName} is not downloaded yet. " +
                    "Open Settings → Download model."
            )

        val modelConfig = if (modelId.startsWith("kokoro")) {
            buildKokoroModelConfig(dir, numThreads)
        } else {
            buildVitsModelConfig(dir, numThreads)
        }
        val tts = OfflineTts(assetManager = null, config = OfflineTtsConfig(model = modelConfig))
        cachedTts = tts
        loadedModelId = modelId
        loadedThreads = numThreads
        return tts
    }

    private fun buildKokoroModelConfig(dir: File, numThreads: Int): OfflineTtsModelConfig {
        val cacheKey = "${dir.absolutePath}:$numThreads"
        resolvedConfigCache[cacheKey]?.let { return it }

        val topFiles = dir.listFiles().orEmpty().toList()
        val allFiles = if (topFiles.any { it.name.endsWith(".onnx", ignoreCase = true) }) {
            topFiles
        } else {
            dir.walkTopDown().filter { it.isFile }.toList()
        }
        val onnxFile = allFiles.firstOrNull { it.name == "model.int8.onnx" }
            ?: allFiles.firstOrNull { it.name == "model.onnx" }
            ?: allFiles.firstOrNull { it.name.endsWith(".onnx", ignoreCase = true) }
            ?: throw IllegalStateException("Missing .onnx model file in ${dir.name}")
        val voicesFile = allFiles.firstOrNull { it.name == "voices.bin" }
            ?: throw IllegalStateException("Missing voices.bin in ${dir.name}")
        val tokensFile = allFiles.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("Missing tokens.txt in ${dir.name}")
        val espeakDir = File(dir, "espeak-ng-data").takeIf { it.isDirectory }
            ?: dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val lexiconFile = allFiles.firstOrNull { it.name.startsWith("lexicon") && it.name.endsWith(".txt") }

        val kokoro = OfflineTtsKokoroModelConfig(
            model = onnxFile.absolutePath,
            voices = voicesFile.absolutePath,
            tokens = tokensFile.absolutePath,
            dataDir = espeakDir?.absolutePath.orEmpty(),
            lexicon = lexiconFile?.absolutePath.orEmpty(),
            lang = "en-us",
            dictDir = "",
            lengthScale = 1.0f
        )

        return OfflineTtsModelConfig(
            kokoro = kokoro,
            numThreads = numThreads,
            debug = false,
            provider = "cpu"
        ).also { resolvedConfigCache[cacheKey] = it }
    }

    private fun buildVitsModelConfig(dir: File, numThreads: Int): OfflineTtsModelConfig {
        val allFiles = dir.walkTopDown().filter { it.isFile }.toList()
        val onnxFile = allFiles.firstOrNull { it.name.endsWith(".onnx", ignoreCase = true) }
            ?: throw IllegalStateException("Missing .onnx model file in ${dir.name}")
        val tokensFile = allFiles.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("Missing tokens.txt in ${dir.name}")
        val espeakDir = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val lexiconFile = allFiles.firstOrNull { it.name.startsWith("lexicon") && it.name.endsWith(".txt") }

        val vits = OfflineTtsVitsModelConfig(
            model = onnxFile.absolutePath,
            lexicon = lexiconFile?.absolutePath.orEmpty(),
            tokens = tokensFile.absolutePath,
            dataDir = espeakDir?.absolutePath.orEmpty(),
            dictDir = "",
            noiseScale = 0.667f,
            noiseScaleW = 0.8f,
            lengthScale = 1.0f
        )

        return OfflineTtsModelConfig(
            vits = vits,
            numThreads = numThreads,
            debug = false,
            provider = "cpu"
        )
    }

    private fun releaseLocked() {
        runCatching { cachedTts?.release() }
        cachedTts = null
        loadedModelId = null
        loadedThreads = -1
    }

    fun release() {
        releaseLocked()
    }
}
