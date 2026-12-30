package jai.novel.explainer.data.tts

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Build
import android.util.Log
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.ui.reader.SentenceSplitter
import jai.novel.explainer.ui.reader.TextSpanRange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RealTimeTtsState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val bookId: String? = null,
    val activeParagraphGlobalIndex: Int = -1,
    val activePageNumber: Int = 1,
    val activeSentenceSpan: TextSpanRange? = null,
    val speed: Float = 1.0f,
    val lastTtfaMs: Long = 0L,
    val error: String? = null
)

private data class StreamChunk(
    val paragraphGlobalIndex: Int,
    val pageNumber: Int,
    val sentenceSpan: TextSpanRange,
    val pcm16: ShortArray,
    val sampleRate: Int,
    val trailingSilenceMs: Int
)

/**
 * Low-latency, low-memory producer-consumer sentence-streaming TTS player backed directly by
 * Android's AudioTrack (MODE_STREAM).
 *
 * - Zero WorkManager scheduling overhead.
 * - Zero WAV disk write before playback starts.
 * - Synthesizes sentence 1 first, plays it immediately, and prefetches 2 sentences ahead.
 * - Automatically trims Supertonic denoising steps on low-RAM devices (4 steps vs 6 steps).
 * - Immediate pause/resume/stop via AudioTrack.pause() / flush().
 */
class RealTimeTtsStreamer(
    private val context: Context,
    private val engine: SherpaLocalVoiceEngine
) {
    companion object {
        private const val TAG = "RealTimeTTS"
        private const val PREFETCH_CAPACITY = 2
        private const val SENTENCE_PAUSE_MS = 140
        private const val PARAGRAPH_PAUSE_MS = 320
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var streamJob: Job? = null

    @Volatile
    private var audioTrack: AudioTrack? = null
    private var trackSampleRate: Int = -1

    @Volatile
    private var isPaused: Boolean = false

    @Volatile
    private var currentSpeed: Float = 1.0f

    private var activeBookId: String? = null
    private var activeParagraphs: List<ParagraphEntity> = emptyList()
    private var currentListIndex: Int = 0

    private val isLowEndDevice: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am == null) false
        else {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            am.isLowRamDevice || info.totalMem <= 4_500_000_000L
        }
    }

    private val _state = MutableStateFlow(RealTimeTtsState())
    val state: StateFlow<RealTimeTtsState> = _state.asStateFlow()

    fun start(
        bookId: String,
        paragraphs: List<ParagraphEntity>,
        startListIndex: Int,
        speed: Float = 1.0f
    ) {
        if (paragraphs.isEmpty()) return
        stopInternal(clearBook = false)

        activeBookId = bookId
        activeParagraphs = paragraphs
        currentListIndex = startListIndex.coerceIn(0, paragraphs.lastIndex)
        currentSpeed = speed.coerceIn(0.75f, 2.0f)
        isPaused = false

        val startParagraph = paragraphs[currentListIndex]
        _state.value = RealTimeTtsState(
            isActive = true,
            isPlaying = false,
            isBuffering = true,
            bookId = bookId,
            activeParagraphGlobalIndex = startParagraph.globalIndex,
            activePageNumber = startParagraph.pageNumber,
            speed = currentSpeed
        )

        if (!requestAudioFocus()) {
            Log.w(TAG, "Audio focus not granted; continuing playback best-effort.")
        }

        val supertonicSteps = if (isLowEndDevice) 4 else SherpaLocalVoiceEngine.SUPERTONIC_NUM_STEPS
        val startNs = System.nanoTime()
        val channel = Channel<StreamChunk>(capacity = PREFETCH_CAPACITY)

        streamJob = scope.launch {
            // Producer coroutine: splits sentences & stays PREFETCH_CAPACITY chunks ahead
            val producer = launch {
                try {
                    for (pIdx in currentListIndex..paragraphs.lastIndex) {
                        if (!isActive) break
                        val paragraph = paragraphs[pIdx]
                        if (FictionTextNormalizer.isPureSceneBreak(paragraph.text)) continue

                        val spans = SentenceSplitter.split(paragraph.text)
                            .ifEmpty { listOf(TextSpanRange(0, paragraph.text.length, paragraph.text)) }

                        for ((sIdx, span) in spans.withIndex()) {
                            if (!isActive) break
                            val sentenceText = span.text.trim()
                            if (sentenceText.none { it.isLetterOrDigit() }) continue

                            val res = engine.synthesizePcm(
                                text = sentenceText,
                                speedOverride = null, // Keep neural prosody natural; apply speed live on AudioTrack
                                supertonicSteps = supertonicSteps
                            )
                            val pcmAudio = res.getOrElse { err ->
                                _state.value = _state.value.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    error = err.message ?: "Voice synthesis failed."
                                )
                                return@launch
                            }
                            if (pcmAudio.samples.isEmpty() || pcmAudio.sampleRate <= 0) continue

                            val pcm16 = floatToShortPcm(pcmAudio.samples)
                            val isLastInPara = sIdx == spans.lastIndex
                            val silenceMs = if (isLastInPara) PARAGRAPH_PAUSE_MS else SENTENCE_PAUSE_MS
                            channel.send(
                                StreamChunk(
                                    paragraphGlobalIndex = paragraph.globalIndex,
                                    pageNumber = paragraph.pageNumber,
                                    sentenceSpan = span,
                                    pcm16 = pcm16,
                                    sampleRate = pcmAudio.sampleRate,
                                    trailingSilenceMs = silenceMs
                                )
                            )
                        }
                    }
                } catch (_: CancellationException) {
                    // Normal stop/skip
                } finally {
                    channel.close()
                }
            }

            // Consumer coroutine: plays each PCM chunk straight into AudioTrack MODE_STREAM
            var firstChunk = true
            try {
                for (chunk in channel) {
                    while (isPaused && isActive) {
                        kotlinx.coroutines.delay(60L)
                    }
                    if (!isActive) break

                    val track = ensureAudioTrack(chunk.sampleRate)
                    applySpeedToTrack(track, currentSpeed)
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                        track.play()
                    }

                    if (firstChunk) {
                        val ttfaMs = (System.nanoTime() - startNs) / 1_000_000L
                        Log.i(TAG, "[TTS_STREAM] TTFA=${ttfaMs}ms lowEnd=$isLowEndDevice steps=$supertonicSteps sr=${chunk.sampleRate}")
                        firstChunk = false
                        _state.value = _state.value.copy(lastTtfaMs = ttfaMs)
                    }

                    val pIndexInList = paragraphs.indexOfFirst { it.globalIndex == chunk.paragraphGlobalIndex }
                    if (pIndexInList >= 0) currentListIndex = pIndexInList

                    _state.value = _state.value.copy(
                        isActive = true,
                        isPlaying = !isPaused,
                        isBuffering = false,
                        activeParagraphGlobalIndex = chunk.paragraphGlobalIndex,
                        activePageNumber = chunk.pageNumber,
                        activeSentenceSpan = chunk.sentenceSpan,
                        error = null
                    )

                    writeAllPcm(track, chunk.pcm16)
                    if (!isActive) break
                    if (chunk.trailingSilenceMs > 0) {
                        val silenceSamples = (chunk.sampleRate * chunk.trailingSilenceMs) / 1000
                        if (silenceSamples > 0) {
                            writeAllPcm(track, ShortArray(silenceSamples))
                        }
                    }
                }
                if (isActive) {
                    _state.value = _state.value.copy(
                        isActive = false,
                        isPlaying = false,
                        isBuffering = false,
                        activeSentenceSpan = null
                    )
                }
            } catch (_: CancellationException) {
                // Normal stop/skip
            } finally {
                producer.cancel()
                channel.cancel()
                runCatching {
                    audioTrack?.pause()
                    audioTrack?.flush()
                }
                abandonAudioFocus()
            }
        }
    }

    fun togglePlayPause() {
        val st = _state.value
        if (!st.isActive) return
        if (isPaused) {
            isPaused = false
            runCatching { audioTrack?.play() }
            _state.value = st.copy(isPlaying = true)
        } else {
            isPaused = true
            runCatching { audioTrack?.pause() }
            _state.value = st.copy(isPlaying = false)
        }
    }

    fun pause() {
        if (!_state.value.isActive) return
        isPaused = true
        runCatching { audioTrack?.pause() }
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun nextParagraph() {
        val bid = activeBookId ?: return
        if (activeParagraphs.isEmpty()) return
        val next = (currentListIndex + 1).coerceAtMost(activeParagraphs.lastIndex)
        start(bid, activeParagraphs, next, currentSpeed)
    }

    fun previousParagraph() {
        val bid = activeBookId ?: return
        if (activeParagraphs.isEmpty()) return
        val prev = (currentListIndex - 1).coerceAtLeast(0)
        start(bid, activeParagraphs, prev, currentSpeed)
    }

    fun setSpeed(speed: Float) {
        val safe = speed.coerceIn(0.75f, 2.0f)
        currentSpeed = safe
        audioTrack?.let { applySpeedToTrack(it, safe) }
        _state.value = _state.value.copy(speed = safe)
    }

    fun stop() {
        stopInternal(clearBook = true)
    }

    private fun stopInternal(clearBook: Boolean) {
        streamJob?.cancel()
        streamJob = null
        isPaused = false
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
        }
        abandonAudioFocus()
        if (clearBook) {
            activeBookId = null
            activeParagraphs = emptyList()
            _state.value = RealTimeTtsState(speed = currentSpeed)
        }
    }

    fun release() {
        stopInternal(clearBook = true)
        runCatching { audioTrack?.release() }
        audioTrack = null
        trackSampleRate = -1
    }

    private fun ensureAudioTrack(sampleRate: Int): AudioTrack {
        val existing = audioTrack
        if (existing != null && trackSampleRate == sampleRate && existing.state == AudioTrack.STATE_INITIALIZED) {
            return existing
        }
        runCatching { existing?.release() }
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 3)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = created
        trackSampleRate = sampleRate
        return created
    }

    private fun applySpeedToTrack(track: AudioTrack, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = PlaybackParams().setSpeed(speed.coerceIn(0.75f, 2.0f))
                track.playbackParams = params
            }
        }
    }

    private suspend fun writeAllPcm(track: AudioTrack, data: ShortArray) {
        var offset = 0
        val chunkSize = 2048
        while (offset < data.size) {
            if (streamJob?.isActive != true) return
            while (isPaused && streamJob?.isActive == true) {
                kotlinx.coroutines.delay(50L)
            }
            val count = (data.size - offset).coerceAtMost(chunkSize)
            val written = track.write(data, offset, count)
            if (written <= 0) return
            offset += written
        }
    }

    private fun floatToShortPcm(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val s = (samples[i] * 32767.0f).toInt()
            out[i] = s.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun requestAudioFocus(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            pause()
                        }
                    }
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                true
            }
        }.getOrDefault(true)
    }

    private fun abandonAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                focusRequest = null
            }
        }
    }
}
