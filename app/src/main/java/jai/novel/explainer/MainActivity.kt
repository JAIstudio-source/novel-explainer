package jai.novel.explainer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import jai.novel.explainer.core.prefs.ReaderSettings
import jai.novel.explainer.ui.navigation.AppNavHost
import jai.novel.explainer.ui.splash.SplashScreen
import jai.novel.explainer.ui.theme.NovelExplainerTheme
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* User choice honored quietly */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        val container = (application as NovelExplainerApp).container
        container.playerController.connect()

        setContent {
            val settings by container.preferences.settingsFlow.collectAsState(
                initial = ReaderSettings()
            )
            var settingsReady by remember { mutableStateOf(false) }
            var libraryReady by remember { mutableStateOf(false) }
            var showSplash by remember { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                container.preferences.settingsFlow.first()
                settingsReady = true
            }
            LaunchedEffect(Unit) {
                container.database.bookDao().observeAll().first()
                libraryReady = true
            }

            NovelExplainerTheme(themeMode = settings.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AppNavHost(container = container)

                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = 350))
                    ) {
                        SplashScreen(
                            isAppReady = settingsReady && libraryReady,
                            onFinished = { showSplash = false }
                        )
                    }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            (application as NovelExplainerApp).container.playerController.release()
        }
    }
}
