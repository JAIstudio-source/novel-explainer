package jai.novel.explainer.media

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import jai.novel.explainer.NovelExplainerApp
import jai.novel.explainer.work.PreparationScheduler
import jai.novel.explainer.work.SynthesizeAudioWorker

/**
 * Media3 foreground playback service that keeps novel explanations playing
 * seamlessly with the screen off, AND cleanly stops all background playback &
 * WorkManager generation when the user removes the app from Recents.
 */
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player = exoPlayer
        mediaSession = MediaSession.Builder(this, exoPlayer).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Stop playback & cancel ALL background voiceover/AI work when swiped away from Recents
        player?.stop()
        player?.clearMediaItems()
        PreparationScheduler.cancelAllWork(this)
        (applicationContext as? NovelExplainerApp)?.container?.progressStore?.let { store ->
            store.allProgress.value.keys.forEach { store.clear(it) }
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(SynthesizeAudioWorker.NOTIFICATION_ID)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }
}
