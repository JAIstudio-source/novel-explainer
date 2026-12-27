package jai.novel.explainer.media

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import jai.novel.explainer.core.database.SegmentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val ended: Boolean = false,
    val activeBookId: String? = null,
    val activeBookTitle: String? = null,
    val activeSegmentId: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f
)

class PlayerController(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var currentBookTitle: String = ""

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(
                isPlaying = isPlaying,
                ended = if (isPlaying) false else _state.value.ended
            )
            if (isPlaying) startProgressLoop() else stopProgressLoop()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                _state.value = _state.value.copy(isPlaying = false, ended = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _state.value = _state.value.copy(
                activeSegmentId = mediaItem?.mediaId,
                positionMs = 0L,
                durationMs = controller?.duration?.coerceAtLeast(0L) ?: 0L,
                ended = false
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            // Auto-recover if a single clip is corrupt/missing instead of stalling dead
            val mc = controller ?: return
            if (mc.hasNextMediaItem()) {
                mc.seekToNextMediaItem()
                mc.prepare()
                mc.play()
            } else {
                _state.value = _state.value.copy(isPlaying = false, ended = true)
            }
        }
    }

    fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.onSuccess { mc ->
                controller = mc
                mc.addListener(listener)
                _state.value = _state.value.copy(
                    isConnected = true,
                    isPlaying = mc.isPlaying,
                    activeSegmentId = mc.currentMediaItem?.mediaId,
                    durationMs = mc.duration.coerceAtLeast(0L)
                )
                if (mc.isPlaying) startProgressLoop()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun loadQueueAndPlay(
        bookTitle: String,
        segments: List<SegmentEntity>,
        startSegmentId: String?,
        speed: Float,
        startPositionMs: Long = 0L
    ) {
        currentBookTitle = bookTitle
        val playable = segments.filter { seg ->
            val path = seg.audioPath
            !path.isNullOrBlank() && File(path).exists()
        }
        if (playable.isEmpty()) return

        val mediaItems = playable.map { toMediaItem(bookTitle, it) }
        val startIndex = playable.indexOfFirst { it.id == startSegmentId }.coerceAtLeast(0)
        val mc = controller ?: return
        mc.setMediaItems(mediaItems, startIndex, startPositionMs.coerceAtLeast(0L))
        val safeSpeed = speed.coerceIn(0.75f, 2.0f)
        val safePitch = _state.value.pitch.coerceIn(0.75f, 1.35f)
        mc.playbackParameters = PlaybackParameters(safeSpeed, safePitch)
        mc.prepare()
        mc.play()
        _state.value = _state.value.copy(
            activeBookId = playable[startIndex].bookId,
            activeBookTitle = bookTitle,
            activeSegmentId = playable[startIndex].id,
            positionMs = startPositionMs.coerceAtLeast(0L),
            ended = false,
            speed = safeSpeed
        )
    }

    /**
     * Appends newly-generated audio segments to the live ExoPlayer playlist without interrupting
     * playback. If playback had already hit STATE_ENDED waiting for the next paragraph,
     * it automatically seeks to the new segment and resumes seamlessly!
     */
    fun appendNewSegmentsAndAutoResume(
        bookTitle: String,
        readySegments: List<SegmentEntity>,
        waitingToContinue: Boolean
    ) {
        val mc = controller ?: return
        val existingIds = buildSet {
            for (i in 0 until mc.mediaItemCount) add(mc.getMediaItemAt(i).mediaId)
        }
        val additions = readySegments.filter { seg ->
            seg.id !in existingIds && !seg.audioPath.isNullOrBlank() && File(seg.audioPath).exists()
        }
        if (additions.isEmpty()) return

        val firstNewIndex = mc.mediaItemCount
        mc.addMediaItems(additions.map { toMediaItem(bookTitle, it) })
        if (mc.playbackState == Player.STATE_ENDED || (waitingToContinue && _state.value.ended)) {
            mc.seekTo(firstNewIndex, 0L)
            mc.prepare()
            mc.play()
            _state.value = _state.value.copy(
                activeSegmentId = additions.first().id,
                ended = false,
                isPlaying = true
            )
        }
    }

    private fun toMediaItem(bookTitle: String, seg: SegmentEntity): MediaItem {
        return MediaItem.Builder()
            .setMediaId(seg.id)
            .setUri(Uri.fromFile(File(seg.audioPath!!)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(bookTitle)
                    .setSubtitle("Page ${seg.pageNumber}")
                    .build()
            )
            .build()
    }

    fun clearAndStop() {
        stopProgressLoop()
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = _state.value.copy(
            isPlaying = false,
            activeSegmentId = null,
            positionMs = 0L,
            durationMs = 0L
        )
    }

    fun seekBy(deltaMs: Long) {
        val mc = controller ?: return
        val duration = mc.duration.coerceAtLeast(0L)
        val target = (mc.currentPosition + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        mc.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun pause() {
        controller?.pause()
    }

    fun next() {
        controller?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.takeIf { it.hasPreviousMediaItem() }?.seekToPreviousMediaItem()
    }

    fun setSpeed(speed: Float) {
        val safe = speed.coerceIn(0.75f, 2.0f)
        val currentPitch = _state.value.pitch.coerceIn(0.75f, 1.35f)
        controller?.playbackParameters = PlaybackParameters(safe, currentPitch)
        _state.value = _state.value.copy(speed = safe)
    }

    fun setPitch(pitch: Float) {
        val safePitch = pitch.coerceIn(0.75f, 1.35f)
        val currentSpeed = _state.value.speed.coerceIn(0.75f, 2.0f)
        controller?.playbackParameters = PlaybackParameters(currentSpeed, safePitch)
        _state.value = _state.value.copy(pitch = safePitch)
    }

    fun jumpToSegment(segmentId: String): Boolean {
        val mc = controller ?: return false
        for (i in 0 until mc.mediaItemCount) {
            if (mc.getMediaItemAt(i).mediaId == segmentId) {
                mc.seekTo(i, 0L)
                mc.play()
                return true
            }
        }
        return false
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                val mc = controller ?: break
                if (mc.isPlaying) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(0L)
                    val cur = _state.value
                    if (pos != cur.positionMs || dur != cur.durationMs) {
                        _state.value = cur.copy(positionMs = pos, durationMs = dur)
                    }
                }
                delay(180L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    fun stopAndClear() {
        stopProgressLoop()
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = _state.value.copy(
            isPlaying = false,
            ended = false,
            activeBookId = null,
            activeBookTitle = null,
            activeSegmentId = null,
            positionMs = 0L,
            durationMs = 0L
        )
    }

    fun release() {
        stopProgressLoop()
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }
}
