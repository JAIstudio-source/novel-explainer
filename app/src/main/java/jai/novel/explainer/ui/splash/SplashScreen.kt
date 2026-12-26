package jai.novel.explainer.ui.splash

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import jai.novel.explainer.R
import kotlinx.coroutines.delay

private const val MIN_SPLASH_DURATION_MS = 1_000L
private const val MAX_SPLASH_WAIT_MS = 8_000L
private const val MAX_LOW_END_SPLASH_WAIT_MS = 12_000L

@Composable
fun SplashScreen(
    isAppReady: Boolean,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val startTimeMs = remember { SystemClock.elapsedRealtime() }
    val isLowEndDevice = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    var videoError by remember { mutableStateOf(false) }
    var hasFirstFrame by remember { mutableStateOf(false) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_OFF
            val uri = Uri.parse("android.resource://${context.packageName}/${R.raw.app_opening_animation}")
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasFirstFrame = true
            }

            override fun onPlayerError(error: PlaybackException) {
                videoError = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Adaptive dismissal:
    // - High-end devices: dismiss as soon as app is ready AND at least 1s has elapsed.
    // - Low-end devices: keep showing until app loading is actually complete (with a safety cap).
    LaunchedEffect(isAppReady) {
        val elapsed = SystemClock.elapsedRealtime() - startTimeMs
        val remainingMin = (MIN_SPLASH_DURATION_MS - elapsed).coerceAtLeast(0L)

        if (isAppReady) {
            if (remainingMin > 0L) {
                delay(remainingMin)
            }
            onFinished()
        } else {
            val maxWait = if (isLowEndDevice) MAX_LOW_END_SPLASH_WAIT_MS else MAX_SPLASH_WAIT_MS
            val remainingMax = (maxWait - elapsed).coerceAtLeast(0L)
            if (remainingMax > 0L) {
                delay(remainingMax)
                onFinished()
            } else {
                onFinished()
            }
        }
    }

    val signatureAlpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 500),
        label = "signatureAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (videoError) {
            // Graceful fallback for devices where hardware video decoding fails
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "App logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(220.dp)
                    .align(Alignment.Center)
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        exoPlayer.setVideoTextureView(this)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .aspectRatio(1f)
                    .align(Alignment.Center)
                    .alpha(if (hasFirstFrame) 1f else 0f)
            )
        }

        Text(
            text = "made with \u2764\uFE0F by Jai",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .alpha(signatureAlpha)
        )
    }
}
