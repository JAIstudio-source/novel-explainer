package jai.novel.explainer.data.tts

import android.os.Process
import android.system.Os
import android.util.Log
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class PcmAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val genMs: Long
)

data class TtsBenchmarkResult(
    val modelId: String,
    val providerRequested: String,
    val providerUsed: String,
    val threads: Int,
    val loadMs: Long,
    val ttfaMs: Long,
    val totalMs: Long,
    val audioDurationMs: Long
) {
    val rtf: Float
        get() = if (audioDurationMs > 0L) totalMs.toFloat() / audioDurationMs.toFloat() else 0f
}

/**
 * Real on-device neural TTS inference powered by sherpa-onnx 1.12.40.
 * Supports:
 * - Supertonic 3 INT8 (fast mobile flow-matching TTS, 10 voices, 31 languages)
 * - Kokoro v1.0 INT8 / FP32 & legacy v0.19 (with built-in espeak-ng, en-us / en-gb)
 * - Piper / VITS (lightweight fallback for older devices)
 */
class SherpaLocalVoiceEngine(
    private val modelManager: KokoroModelManager,
    private val modelIdProvider: suspend () -> String,
    private val defaultVoiceIdProvider: suspend () -> String,
    private val synthesisSpeedProvider: suspend () -> Float = { 1.0f },
    private val threadsProvider: suspend () -> Int = { DEFAULT_THREADS },
    private val providerProvider: suspend () -> String = { DEFAULT_PROVIDER }
) : VoiceEngine {

    companion object {
        const val TAG = "SherpaTTS"
        const val DEFAULT_THREADS = 2
        const val DEFAULT_PROVIDER = "cpu"
        const val SUPERTONIC_NUM_STEPS = 6
        const val BENCHMARK_TEXT =
            "\"Wait—don't open that door!\" Elena whispered. Outside, rain tapped softly against the glass as the old clock struck midnight."
        const val AUTOTUNE_TEXT =
            "Outside, rain tapped softly against the glass as the old clock struck midnight."
    }

    override val engineId: String = "kokoro_local"
    override val displayName: String = "On-Device Neural (Supertonic / Kokoro / Piper)"
    override val fileExtension: String = "wav"
    override val monthlyCharacterLimit: Long? = null

    private val mutex = Mutex()
    private val nativeLock = Any()
    private var loadedModelId: String? = null
    private var loadedThreads: Int = -1
    private var loadedLang: String? = null
    private var loadedProvider: String? = null
    private var cachedTts: OfflineTts? = null
    private val resolvedConfigCache = mutableMapOf<String, OfflineTtsModelConfig>()

    /**
     * Silently pre-loads the active model in the background so tapping Play in the Reader
     * skips cold initialization latency.
     */
    suspend fun warmUp(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        runCatching {
            val activeModelId = modelIdProvider()
            val selectedVoice = defaultVoiceIdProvider()
            val numThreads = threadsProvider().coerceIn(1, 8)
            val provider = providerProvider()
            // Always keep eSpeak-ng on "en-us" across OfflineTts instances: sherpa-onnx/espeak-ng keeps
            // global voice state and can SIGABRT ("Failed to set eSpeak-ng voice") when switching to
            // "en-gb" after "en-us". Kokoro's UK speaker embeddings still produce British accents,
            // AND switching speakers stays instant (0 ms reload).
            val targetLang = "en-us"
            mutex.withLock {
                val startNs = System.nanoTime()
                getOrLoadTts(activeModelId, numThreads, targetLang, provider)
                val loadMs = (System.nanoTime() - startNs) / 1_000_000L
                Log.i(TAG, "[TTS_BENCH] warmUp model=$activeModelId threads=$numThreads provider=$loadedProvider lang=$targetLang loadMs=$loadMs")
                loadMs
            }
        }
    }

    /**
     * Automatically benchmarks 1, 2, and 4 CPU threads on a short sentence for the active
     * model and returns the sorted results (fastest first).
     */
    suspend fun autoTuneCpuThreads(
        candidates: List<Int> = listOf(1, 2, 4),
        onProgress: ((String) -> Unit)? = null
    ): Result<List<TtsBenchmarkResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val results = mutableListOf<TtsBenchmarkResult>()
            for ((idx, t) in candidates.withIndex()) {
                onProgress?.invoke("Auto-tuning $t thread(s) (${idx + 1}/${candidates.size})…")
                val res = benchmark(threads = t, provider = "cpu", sampleText = AUTOTUNE_TEXT)
                res.onSuccess { results.add(it) }
                    .onFailure { throw it }
            }
            results.sortedBy { it.rtf }
        }
    }

    /**
     * Runs a real fiction passage benchmark for a specific thread count and execution provider,
     * measuring cold load latency, sentence-1 Time-To-First-Audio (TTFA), total inference time,
     * and Real-Time Factor (RTF = totalMs / audioDurationMs).
     */
    suspend fun benchmark(
        threads: Int,
        provider: String,
        sampleText: String = BENCHMARK_TEXT
    ): Result<TtsBenchmarkResult> = withContext(Dispatchers.IO) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        runCatching {
            val activeModelId = modelIdProvider()
            val selectedVoice = defaultVoiceIdProvider()
            val safeThreads = threads.coerceIn(1, 8)
            val isSupertonic = VoiceCatalog.isSupertonicModel(activeModelId)
            val targetLang = "en-us"
            val speakerId = resolveSpeakerId(activeModelId, selectedVoice)
            val cleanText = FictionTextNormalizer.normalize(sampleText)
            val targetSpeed = synthesisSpeedProvider().coerceIn(0.70f, 1.30f)

            mutex.withLock {
                // Force fresh load for fair per-config measurement
                releaseLocked()
                val loadStartNs = System.nanoTime()
                val tts = getOrLoadTts(activeModelId, safeThreads, targetLang, provider)
                val loadMs = (System.nanoTime() - loadStartNs) / 1_000_000L
                val actualProvider = loadedProvider ?: DEFAULT_PROVIDER
                val safeSid = speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))

                val sentences = cleanText
                    .split(Regex("""(?<=[.!?])\s+"""))
                    .filter { it.isNotBlank() }
                    .ifEmpty { listOf(cleanText) }

                val genStartNs = System.nanoTime()
                var ttfaMs = -1L
                var totalAudioSamples = 0L
                var sampleRate = 24000
                for ((index, sentence) in sentences.withIndex()) {
                    val audio = generateAudio(tts, sentence, safeSid, targetSpeed, isSupertonic)
                    if (index == 0) {
                        ttfaMs = (System.nanoTime() - genStartNs) / 1_000_000L
                    }
                    totalAudioSamples += audio.samples.size.toLong()
                    if (audio.sampleRate > 0) sampleRate = audio.sampleRate
                }
                val totalMs = (System.nanoTime() - genStartNs) / 1_000_000L
                val audioDurationMs = if (sampleRate > 0) {
                    (totalAudioSamples * 1000L) / sampleRate.toLong()
                } else 0L
                val result = TtsBenchmarkResult(
                    modelId = activeModelId,
                    providerRequested = provider,
                    providerUsed = actualProvider,
                    threads = safeThreads,
                    loadMs = loadMs,
                    ttfaMs = if (ttfaMs >= 0L) ttfaMs else totalMs,
                    totalMs = totalMs,
                    audioDurationMs = audioDurationMs
                )
                Log.i(
                    TAG,
                    "[TTS_BENCH] model=$activeModelId req=$provider used=$actualProvider threads=$safeThreads " +
                        "loadMs=$loadMs ttfaMs=${result.ttfaMs} totalMs=$totalMs audioMs=$audioDurationMs " +
                        "rtf=${String.format("%.2f", result.rtf)}"
                )
                result
            }
        }
    }

    override suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String?
    ): Result<SynthesisResult> = withContext(Dispatchers.IO) {
        // Keep normal priority so Android big.LITTLE schedulers keep active TTS on performance cores
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        runCatching {
            val cleanText = FictionTextNormalizer.normalize(text)
            require(cleanText.isNotEmpty()) { "Cannot synthesize empty text." }

            val activeModelId = modelIdProvider()
            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceIdProvider()
            val numThreads = threadsProvider().coerceIn(1, 8)
            val provider = providerProvider()
            val isSupertonic = VoiceCatalog.isSupertonicModel(activeModelId)
            val targetLang = "en-us"
            val speakerId = resolveSpeakerId(activeModelId, selectedVoice)

            mutex.withLock {
                val loadStartNs = System.nanoTime()
                val tts = getOrLoadTts(activeModelId, numThreads, targetLang, provider)
                val loadMs = (System.nanoTime() - loadStartNs) / 1_000_000L
                val safeSid = speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
                val targetSpeed = synthesisSpeedProvider().coerceIn(0.70f, 1.30f)

                val genStartNs = System.nanoTime()
                val audio = generateAudio(tts, cleanText, safeSid, targetSpeed, isSupertonic)
                val genMs = (System.nanoTime() - genStartNs) / 1_000_000L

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
                val rtf = if (durationMs > 0L) genMs.toFloat() / durationMs.toFloat() else 0f
                Log.i(
                    TAG,
                    "[TTS_BENCH] synth chars=${cleanText.length} model=$activeModelId provider=$loadedProvider " +
                        "threads=$numThreads loadMs=$loadMs genMs=$genMs audioMs=$durationMs rtf=${String.format("%.2f", rtf)}"
                )
                SynthesisResult(
                    audioFile = outputFile,
                    mimeType = "audio/wav",
                    durationMs = durationMs,
                    charactersBilled = 0
                )
            }
        }
    }

    private fun resolveSpeakerId(modelId: String, voiceId: String): Int = when {
        VoiceCatalog.isSupertonicModel(modelId) -> VoiceCatalog.supertonicSpeakerId(voiceId)
        modelId.startsWith("kokoro") -> VoiceCatalog.kokoroSpeakerId(voiceId)
        else -> 0
    }

    /**
     * Synthesizes a single sentence/chunk straight to in-memory float PCM without encoding
     * or writing a WAV file to disk. Used by [RealTimeTtsStreamer] for < 2s TTFA playback.
     */
    suspend fun synthesizePcm(
        text: String,
        speedOverride: Float? = null,
        supertonicSteps: Int = SUPERTONIC_NUM_STEPS,
        voiceId: String? = null
    ): Result<PcmAudio> = withContext(Dispatchers.IO) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        runCatching {
            val cleanText = FictionTextNormalizer.normalize(text)
            if (cleanText.isEmpty()) {
                return@runCatching PcmAudio(FloatArray(0), 24000, 0L)
            }

            val activeModelId = modelIdProvider()
            val selectedVoice = voiceId?.takeIf { it.isNotBlank() } ?: defaultVoiceIdProvider()
            val numThreads = threadsProvider().coerceIn(1, 8)
            val provider = providerProvider()
            val isSupertonic = VoiceCatalog.isSupertonicModel(activeModelId)
            val speakerId = resolveSpeakerId(activeModelId, selectedVoice)
            val targetSpeed = (speedOverride ?: synthesisSpeedProvider()).coerceIn(0.70f, 1.80f)

            mutex.withLock {
                val tts = getOrLoadTts(activeModelId, numThreads, "en-us", provider)
                val safeSid = speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
                val genStartNs = System.nanoTime()
                val audio = generateAudio(tts, cleanText, safeSid, targetSpeed, isSupertonic, supertonicSteps)
                val genMs = (System.nanoTime() - genStartNs) / 1_000_000L
                val durationMs = if (audio.sampleRate > 0) {
                    (audio.samples.size.toLong() * 1000L) / audio.sampleRate.toLong()
                } else 0L
                val rtf = if (durationMs > 0L) genMs.toFloat() / durationMs.toFloat() else 0f
                Log.i(
                    TAG,
                    "[TTS_STREAM] model=$activeModelId chars=${cleanText.length} genMs=$genMs audioMs=$durationMs rtf=${String.format("%.2f", rtf)}"
                )
                PcmAudio(audio.samples, audio.sampleRate, genMs)
            }
        }
    }

    private fun generateAudio(
        tts: OfflineTts,
        text: String,
        sid: Int,
        speed: Float,
        isSupertonic: Boolean,
        supertonicSteps: Int = SUPERTONIC_NUM_STEPS
    ): GeneratedAudio {
        return if (isSupertonic) {
            val genConfig = GenerationConfig(
                silenceScale = 0.2f,
                speed = speed,
                sid = sid,
                numSteps = supertonicSteps.coerceIn(4, 10),
                extra = mapOf("lang" to "en")
            )
            tts.generateWithConfig(text, genConfig)
        } else {
            tts.generate(text = text, sid = sid, speed = speed)
        }
    }

    private fun getOrLoadTts(
        modelId: String,
        numThreads: Int,
        lang: String,
        requestedProvider: String
    ): OfflineTts {
        val safeRequested = if (requestedProvider == "nnapi") "nnapi" else "cpu"
        if (loadedModelId == modelId &&
            loadedThreads == numThreads &&
            loadedLang == lang &&
            (loadedProvider == safeRequested || (safeRequested == "nnapi" && loadedProvider == "cpu")) &&
            cachedTts != null
        ) {
            return cachedTts!!
        }

        releaseLocked()

        val dir = modelManager.getModelDir(modelId)
            ?: throw IllegalStateException(
                "${VoiceCatalog.modelById(modelId).displayName} is not downloaded yet. " +
                    "Open Settings → Download model."
            )

        val candidates = if (safeRequested == "nnapi") listOf("nnapi", "cpu") else listOf("cpu")
        var lastError: Throwable? = null
        for (provider in candidates) {
            try {
                val modelConfig = when {
                    VoiceCatalog.isSupertonicModel(modelId) -> buildSupertonicModelConfig(dir, numThreads, provider)
                    modelId.startsWith("kokoro") -> buildKokoroModelConfig(dir, numThreads, lang, provider)
                    else -> buildVitsModelConfig(dir, numThreads, provider)
                }
                val config = OfflineTtsConfig(
                    model = modelConfig,
                    maxNumSentences = 1,
                    silenceScale = 0.2f
                )
                val tts = OfflineTts(assetManager = null, config = config)
                cachedTts = tts
                loadedModelId = modelId
                loadedThreads = numThreads
                loadedLang = lang
                loadedProvider = provider
                return tts
            } catch (err: Throwable) {
                lastError = err
                Log.w(TAG, "Failed to initialize OfflineTts with provider=$provider, trying fallback…", err)
            }
        }
        throw lastError ?: IllegalStateException("Failed to initialize on-device TTS engine.")
    }

    private fun buildSupertonicModelConfig(
        dir: File,
        numThreads: Int,
        provider: String
    ): OfflineTtsModelConfig {
        val cacheKey = "${dir.absolutePath}:$numThreads:$provider"
        resolvedConfigCache[cacheKey]?.let { return it }

        val allFiles = dir.walkTopDown().filter { it.isFile }.toList()
        fun findFile(prefix: String, ext: String): File {
            return allFiles.firstOrNull { it.name == "$prefix.int8.$ext" }
                ?: allFiles.firstOrNull { it.name == "$prefix.$ext" }
                ?: allFiles.firstOrNull { it.name.startsWith(prefix) && it.name.endsWith(".$ext", true) }
                ?: throw IllegalStateException("Missing $prefix.$ext in ${dir.name}")
        }

        val supertonic = OfflineTtsSupertonicModelConfig(
            durationPredictor = findFile("duration_predictor", "onnx").absolutePath,
            textEncoder = findFile("text_encoder", "onnx").absolutePath,
            vectorEstimator = findFile("vector_estimator", "onnx").absolutePath,
            vocoder = findFile("vocoder", "onnx").absolutePath,
            ttsJson = findFile("tts", "json").absolutePath,
            unicodeIndexer = findFile("unicode_indexer", "bin").absolutePath,
            voiceStyle = findFile("voice", "bin").absolutePath
        )

        return OfflineTtsModelConfig(
            supertonic = supertonic,
            numThreads = numThreads,
            debug = false,
            provider = provider
        ).also { resolvedConfigCache[cacheKey] = it }
    }

    private fun buildKokoroModelConfig(
        dir: File,
        numThreads: Int,
        lang: String,
        provider: String
    ): OfflineTtsModelConfig {
        val cacheKey = "${dir.absolutePath}:$numThreads:$lang:$provider"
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
        val dirEspeakDir = File(dir, "espeak-ng-data").takeIf { it.isDirectory }
            ?: dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val espeakDir = resolveStableEspeakDir(dirEspeakDir)
        runCatching {
            if (espeakDir != null) Os.setenv("ESPEAK_DATA_PATH", espeakDir.absolutePath, true)
        }
        // Skip the Chinese jieba dictDir for English voices to cut cold start time and memory usage
        val isEnglish = lang == "en-us" || lang == "en-gb"
        val dictDir = if (!isEnglish) {
            File(dir, "dict").takeIf { it.isDirectory }
                ?: dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "dict" }
        } else {
            null
        }
        val lexiconFile = allFiles.firstOrNull { it.name == "lexicon-us-en.txt" }
            ?: allFiles.firstOrNull { it.name.startsWith("lexicon") && it.name.endsWith(".txt") }

        val kokoro = OfflineTtsKokoroModelConfig(
            model = onnxFile.absolutePath,
            voices = voicesFile.absolutePath,
            tokens = tokensFile.absolutePath,
            dataDir = espeakDir?.absolutePath.orEmpty(),
            lexicon = lexiconFile?.absolutePath.orEmpty(),
            lang = lang,
            dictDir = dictDir?.absolutePath.orEmpty(),
            lengthScale = 1.0f
        )

        return OfflineTtsModelConfig(
            kokoro = kokoro,
            numThreads = numThreads,
            debug = false,
            provider = provider
        ).also { resolvedConfigCache[cacheKey] = it }
    }

    private fun buildVitsModelConfig(
        dir: File,
        numThreads: Int,
        provider: String
    ): OfflineTtsModelConfig {
        val allFiles = dir.walkTopDown().filter { it.isFile }.toList()
        val onnxFile = allFiles.firstOrNull { it.name.endsWith(".onnx", ignoreCase = true) }
            ?: throw IllegalStateException("Missing .onnx model file in ${dir.name}")
        val tokensFile = allFiles.firstOrNull { it.name == "tokens.txt" }
            ?: throw IllegalStateException("Missing tokens.txt in ${dir.name}")
        val dirEspeakDir = dir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
        val espeakDir = resolveStableEspeakDir(dirEspeakDir)
        runCatching {
            if (espeakDir != null) Os.setenv("ESPEAK_DATA_PATH", espeakDir.absolutePath, true)
        }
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
            provider = provider
        )
    }

    /**
     * espeak-ng stores its data directory in global native state across OfflineTts instances.
     * Always point to a single stable directory (`files/espeak-ng-data`) so switching between
     * Kokoro and Piper—or deleting one model—never leaves espeak-ng pointing to a missing path.
     */
    private fun resolveStableEspeakDir(modelEspeakDir: File?): File? {
        if (modelEspeakDir == null || !modelEspeakDir.isDirectory) return null
        val modelsParent = modelEspeakDir.parentFile?.parentFile ?: return modelEspeakDir
        val stableDir = File(modelsParent.parentFile ?: modelsParent, "espeak-ng-data")
        val sentinel = File(stableDir, "lang/gmw/en-US")
        if (!sentinel.exists()) {
            runCatching {
                stableDir.mkdirs()
                modelEspeakDir.copyRecursively(stableDir, overwrite = true)
            }.onFailure { err ->
                Log.w(TAG, "Failed to populate shared espeak-ng-data, falling back to model dir", err)
                return modelEspeakDir
            }
        }
        return if (sentinel.exists()) stableDir else modelEspeakDir
    }

    private fun releaseLocked() {
        synchronized(nativeLock) {
            runCatching { cachedTts?.release() }
            cachedTts = null
            loadedModelId = null
            loadedThreads = -1
            loadedLang = null
            loadedProvider = null
        }
    }

    /**
     * Safely releases the loaded engine if it belongs to [modelId] and clears its cached
     * file-path config so deleting or reinstalling a model never leaves dangling native state.
     */
    suspend fun releaseIfModel(modelId: String) {
        mutex.withLock {
            synchronized(nativeLock) {
                resolvedConfigCache.keys.removeAll { it.contains(modelId) }
                if (loadedModelId == modelId) {
                    runCatching { cachedTts?.release() }
                    cachedTts = null
                    loadedModelId = null
                    loadedThreads = -1
                    loadedLang = null
                    loadedProvider = null
                }
            }
        }
    }

    fun release() {
        releaseLocked()
    }
}
