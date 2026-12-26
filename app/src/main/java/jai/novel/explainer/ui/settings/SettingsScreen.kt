package jai.novel.explainer.ui.settings

import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.ExplanationPreset
import jai.novel.explainer.core.database.ReaderThemeMode
import jai.novel.explainer.core.database.VoiceEngineType
import jai.novel.explainer.core.prefs.ReaderSettings
import jai.novel.explainer.core.quota.QuotaSnapshot
import jai.novel.explainer.core.security.KeystoreSecretStore
import jai.novel.explainer.data.tts.KokoroDownloadStage
import jai.novel.explainer.data.tts.VoiceCatalog
import jai.novel.explainer.ui.theme.LocalReaderPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by container.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
    val kokoroState by container.kokoroModelManager.state.collectAsState()
    val quotaFlow = remember(container) {
        container.quotaManager.observeSnapshot(
            container.preferences.settingsFlow
                .map { it.dailyGeminiCap }
                .distinctUntilChanged()
        )
    }
    val quota by quotaFlow.collectAsState(
        initial = QuotaSnapshot(0L, 400, 0L, 0L)
    )

    var geminiKeyInput by remember { mutableStateOf("") }
    var hasGeminiKey by remember { mutableStateOf(false) }
    var chirpKeyInput by remember { mutableStateOf("") }
    var hasChirpKey by remember { mutableStateOf(false) }
    var kokoroUrlInput by remember { mutableStateOf("") }
    var remoteTokenInput by remember { mutableStateOf("") }
    var hasRemoteToken by remember { mutableStateOf(false) }
    var remoteStatusText by remember { mutableStateOf<String?>(null) }
    var remoteTesting by remember { mutableStateOf(false) }
    var modelInput by remember { mutableStateOf(settings.geminiModel) }

    LaunchedEffect(Unit) {
        val (gKey, cKey, rToken, kUrl) = withContext(Dispatchers.IO) {
            listOf(
                container.secretStore.hasSecret(KeystoreSecretStore.KEY_GEMINI_API),
                container.secretStore.hasSecret(KeystoreSecretStore.KEY_CHIRP_API),
                container.secretStore.hasSecret(KeystoreSecretStore.KEY_REMOTE_GPU_TOKEN),
                container.secretStore.getSecret(KeystoreSecretStore.KEY_KOKORO_ENDPOINT).orEmpty()
            )
        }
        hasGeminiKey = gKey as Boolean
        hasChirpKey = cKey as Boolean
        hasRemoteToken = rToken as Boolean
        kokoroUrlInput = kUrl as String
    }
    LaunchedEffect(settings.geminiModel) {
        if (modelInput != settings.geminiModel) modelInput = settings.geminiModel
    }

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                },
                title = { Text("Settings & Quotas", style = MaterialTheme.typography.headlineSmall) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Theme selector (Dark soft-black/purple default, Light, Sepia)
            item(key = "theme_picker") {
                SectionCard(title = "Theme") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ReaderThemeMode.DARK to "Soft Dark",
                            ReaderThemeMode.LIGHT to "Light",
                            ReaderThemeMode.SEPIA to "Sepia"
                        ).forEach { (mode, label) ->
                            val selected = settings.themeMode == mode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) palette.accentSoft else palette.surfaceElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) palette.accent else palette.divider
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        scope.launch { container.preferences.setThemeMode(mode) }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.accent else palette.textPrimary,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // Free-tier quota card
            item(key = "quota_guards") {
                SectionCard(title = "Free-Tier Quota Guards") {
                    QuotaMeter(
                        label = "Gemini requests today",
                        used = quota.geminiRequestsToday,
                        limit = quota.geminiDailyCap.toLong(),
                        unit = "reqs"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    QuotaMeter(
                        label = "Chirp 3: HD chars this month (hard stop)",
                        used = quota.chirpCharsThisMonth,
                        limit = quota.chirpMonthlyHardStop,
                        unit = "chars"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Finished explanations and audio are saved immediately and never regenerated. HTTP 429 cooldowns persist across restarts.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted
                    )
                }
            }

            // Explanation length presets
            item(key = "explanation_presets") {
                SectionCard(title = "Explanation Length Preset") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExplanationPreset.entries.forEach { preset ->
                            val selected = settings.explanationPreset == preset
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) palette.accentSoft else palette.surfaceElevated,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 0.dp,
                                    color = if (selected) palette.accent else palette.surfaceElevated
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch { container.preferences.setExplanationPreset(preset) }
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (selected) palette.accent else palette.textPrimary
                                    )
                                    Text(
                                        text = preset.description,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Gemini API key (encrypted with Android Keystore)
            item(key = "gemini_settings") {
                SectionCard(title = "Gemini Flash-Lite (Keystore Encrypted)") {
                    Text(
                        text = "Note: Free-tier Gemini prompts may be used by Google to improve its products.",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.warning
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        label = {
                            Text(if (hasGeminiKey) "Gemini API Key (Saved • enter to replace)" else "Gemini API Key")
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = modelInput,
                        onValueChange = { modelInput = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                if (geminiKeyInput.isNotBlank()) {
                                    container.secretStore.putSecret(KeystoreSecretStore.KEY_GEMINI_API, geminiKeyInput)
                                    geminiKeyInput = ""
                                    hasGeminiKey = true
                                }
                                container.preferences.setGeminiModel(modelInput)
                                snackbarHostState.showSnackbar("Saved Gemini settings securely.")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.surface
                        )
                    ) {
                        Text("Save Gemini Settings")
                    }
                }
            }

            // Voice Engine selector (natural neural only)
            item(key = "voice_engine_selector") {
                SectionCard(title = "Natural Voice Engine (No Robotic TTS)") {
                    // Native neural speaking speed (local state during drag; persist once on release)
                    var localSynthSpeed by remember(settings.synthesisSpeed) {
                        androidx.compose.runtime.mutableFloatStateOf(settings.synthesisSpeed)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Speaking speed (for new audio)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                            Text(
                                text = String.format("%.2fx", localSynthSpeed),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent
                            )
                        }
                        Slider(
                            value = localSynthSpeed,
                            onValueChange = { localSynthSpeed = it },
                            onValueChangeFinished = {
                                scope.launch { container.preferences.setSynthesisSpeed(localSynthSpeed) }
                            },
                            valueRange = 0.70f..1.30f,
                            steps = 11
                        )
                        Text(
                            text = "0.85x–0.92x gives a calmer, clearer storyteller pace naturally inside Kokoro & Chirp 3: HD.",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        VoiceEngineType.entries.forEach { engine ->
                            val selected = settings.voiceEngineType == engine
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        scope.launch { container.preferences.setVoiceEngine(engine) }
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { scope.launch { container.preferences.setVoiceEngine(engine) } },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = palette.accent,
                                        unselectedColor = palette.textMuted
                                    )
                                )
                                Text(
                                    text = engine.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) palette.textPrimary else palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            item(key = "voice_engine_details") {
                SectionCard(
                    title = when (settings.voiceEngineType) {
                        VoiceEngineType.KOKORO_ON_DEVICE -> "On-Device Model & Voices"
                        VoiceEngineType.REMOTE_GPU -> "Remote GPU Server"
                        VoiceEngineType.CHIRP_3_HD -> "Chirp 3: HD Configuration"
                    }
                ) {

                    if (settings.voiceEngineType == VoiceEngineType.KOKORO_ON_DEVICE) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        var isPreviewing by remember { mutableStateOf(false) }

                        // Selectable downloadable neural models
                        Text(
                            text = "Choose Neural Model",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoiceCatalog.downloadableModels.forEach { spec ->
                                val isSelected = settings.kokoroModelId == spec.id
                                val isInstalled = spec.id in kokoroState.installedModelIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) palette.accentSoft else palette.surfaceElevated,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = if (isSelected) palette.accent else palette.surfaceElevated
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                container.preferences.setKokoroModel(spec.id)
                                                container.kokoroModelManager.selectModel(spec.id)
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = spec.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (isSelected) palette.accent else palette.textPrimary
                                            )
                                            Text(
                                                text = "${spec.description} • ${spec.approxSizeLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = palette.textSecondary
                                            )
                                        }
                                        if (isInstalled) {
                                            Text(
                                                text = "READY",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = palette.success
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // In-app model downloader with live progress
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val selectedSpec = VoiceCatalog.modelById(settings.kokoroModelId)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = selectedSpec.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.textPrimary
                                    )
                                    val badgeColor = when (kokoroState.stage) {
                                        KokoroDownloadStage.READY -> palette.success
                                        KokoroDownloadStage.ERROR -> palette.danger
                                        KokoroDownloadStage.DOWNLOADING,
                                        KokoroDownloadStage.EXTRACTING -> palette.accent
                                        KokoroDownloadStage.NOT_DOWNLOADED -> palette.textMuted
                                    }
                                    Text(
                                        text = when (kokoroState.stage) {
                                            KokoroDownloadStage.READY -> "READY"
                                            KokoroDownloadStage.DOWNLOADING -> "DOWNLOADING"
                                            KokoroDownloadStage.EXTRACTING -> "EXTRACTING"
                                            KokoroDownloadStage.ERROR -> "ERROR"
                                            KokoroDownloadStage.NOT_DOWNLOADED -> "NOT INSTALLED"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = badgeColor
                                    )
                                }

                                Text(
                                    text = kokoroState.statusMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (kokoroState.stage == KokoroDownloadStage.ERROR) palette.danger else palette.textSecondary
                                )

                                if (kokoroState.stage == KokoroDownloadStage.DOWNLOADING ||
                                    kokoroState.stage == KokoroDownloadStage.EXTRACTING
                                ) {
                                    if (kokoroState.totalBytes > 0L && kokoroState.stage == KokoroDownloadStage.DOWNLOADING) {
                                        LinearProgressIndicator(
                                            progress = { kokoroState.progressFraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            color = palette.accent,
                                            trackColor = palette.divider
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = String.format(
                                                    "%.1f / %.1f MB (%.0f%%)",
                                                    kokoroState.downloadedMb,
                                                    kokoroState.totalMb,
                                                    kokoroState.progressFraction * 100f
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = palette.textPrimary
                                            )
                                            if (kokoroState.speedBytesPerSec > 0L) {
                                                Text(
                                                    text = String.format("%.1f MB/s", kokoroState.speedMbPerSec),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = palette.textMuted
                                                )
                                            }
                                        }
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            color = palette.accent,
                                            trackColor = palette.divider
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { container.kokoroModelManager.cancelDownload() },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Cancel Download")
                                    }
                                } else if (kokoroState.stage == KokoroDownloadStage.READY) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            enabled = !isPreviewing,
                                            onClick = {
                                                isPreviewing = true
                                                scope.launch {
                                                    val previewFile = File(context.cacheDir, "voice_preview.wav")
                                                    val engine = container.voiceEngine(VoiceEngineType.KOKORO_ON_DEVICE, settings)
                                                    val sampleText = "Rain tapped gently against the leaded window of Harrow and Sons."
                                                    engine.synthesize(sampleText, previewFile, settings.kokoroVoiceId)
                                                        .onSuccess { res ->
                                                            runCatching {
                                                                val mp = MediaPlayer().apply {
                                                                    setDataSource(res.audioFile.absolutePath)
                                                                    setOnCompletionListener { it.release() }
                                                                    prepare()
                                                                    start()
                                                                }
                                                            }
                                                        }
                                                        .onFailure { err ->
                                                            snackbarHostState.showSnackbar(err.message ?: "Preview failed.")
                                                        }
                                                    isPreviewing = false
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.accent,
                                                contentColor = palette.surface
                                            )
                                        ) {
                                            Text(if (isPreviewing) "Generating…" else "Preview Voice")
                                        }
                                        TextButton(
                                            onClick = {
                                                container.kokoroModelManager.deleteModel(settings.kokoroModelId)
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Model removed.")
                                                }
                                            }
                                        ) {
                                            Text("Remove", color = palette.danger)
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                container.kokoroModelManager.downloadAndInstall(settings.kokoroModelId)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accent,
                                            contentColor = palette.surface
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            if (kokoroState.stage == KokoroDownloadStage.ERROR) {
                                                "Retry Download ${selectedSpec.displayName}"
                                            } else {
                                                "Download ${selectedSpec.displayName} (${selectedSpec.approxSizeLabel})"
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Kokoro 11-speaker picker
                        if (settings.kokoroModelId.startsWith("kokoro")) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Choose Speaker Voice (11 Built-in)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            VoiceDropdownSelector(
                                selectedVoiceId = settings.kokoroVoiceId,
                                onSelectVoice = { id -> scope.launch { container.preferences.setKokoroVoice(id) } }
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Optional: self-hosted Kokoro server endpoint",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = kokoroUrlInput,
                            onValueChange = { kokoroUrlInput = it },
                            label = { Text("Kokoro Endpoint URL (optional)") },
                            placeholder = { Text("http://192.168.1.10:8880/v1/audio/speech") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    container.secretStore.putSecret(KeystoreSecretStore.KEY_KOKORO_ENDPOINT, kokoroUrlInput)
                                    snackbarHostState.showSnackbar("Saved Kokoro neural endpoint.")
                                }
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Save Endpoint URL")
                        }
                    } else if (settings.voiceEngineType == VoiceEngineType.REMOTE_GPU) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        var isPreviewingRemote by remember { mutableStateOf(false) }

                        Text(
                            text = "Connect to your Kaggle T4/P100 GPU notebook running Kokoro (or any OpenAI-compatible /v1/audio/speech server) via Cloudflare Tunnel.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = kokoroUrlInput,
                            onValueChange = { kokoroUrlInput = it },
                            label = { Text("Cloudflare Tunnel URL") },
                            placeholder = { Text("https://xxxx.trycloudflare.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = remoteTokenInput,
                            onValueChange = { remoteTokenInput = it },
                            label = {
                                Text(if (hasRemoteToken) "Bearer Token (Saved • optional)" else "Bearer Token (optional)")
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !remoteTesting,
                                onClick = {
                                    remoteTesting = true
                                    remoteStatusText = "Testing connection…"
                                    scope.launch {
                                        container.secretStore.putSecret(
                                            KeystoreSecretStore.KEY_KOKORO_ENDPOINT,
                                            kokoroUrlInput
                                        )
                                        if (remoteTokenInput.isNotBlank()) {
                                            container.secretStore.putSecret(
                                                KeystoreSecretStore.KEY_REMOTE_GPU_TOKEN,
                                                remoteTokenInput
                                            )
                                            remoteTokenInput = ""
                                            hasRemoteToken = true
                                        }
                                        val remoteEngine = container.voiceEngine(
                                            VoiceEngineType.REMOTE_GPU,
                                            settings
                                        ) as jai.novel.explainer.data.tts.KokoroVoiceEngine
                                        remoteEngine.testConnection()
                                            .onSuccess { ms ->
                                                remoteStatusText = "Connected in ${ms}ms"
                                            }
                                            .onFailure { err ->
                                                remoteStatusText = err.message ?: "Connection failed."
                                            }
                                        remoteTesting = false
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.surface
                                )
                            ) {
                                Text(if (remoteTesting) "Testing…" else "Save & Test")
                            }

                            OutlinedButton(
                                enabled = !isPreviewingRemote,
                                onClick = {
                                    isPreviewingRemote = true
                                    scope.launch {
                                        container.secretStore.putSecret(
                                            KeystoreSecretStore.KEY_KOKORO_ENDPOINT,
                                            kokoroUrlInput
                                        )
                                        val previewFile = File(context.cacheDir, "remote_preview.wav")
                                        val engine = container.voiceEngine(VoiceEngineType.REMOTE_GPU, settings)
                                        engine.synthesize(
                                            "Rain tapped gently against the leaded window of Harrow and Sons.",
                                            previewFile,
                                            settings.kokoroVoiceId
                                        ).onSuccess { res ->
                                            runCatching {
                                                MediaPlayer().apply {
                                                    setDataSource(res.audioFile.absolutePath)
                                                    setOnCompletionListener { it.release() }
                                                    prepare()
                                                    start()
                                                }
                                            }
                                        }.onFailure { err ->
                                            snackbarHostState.showSnackbar(err.message ?: "Preview failed.")
                                        }
                                        isPreviewingRemote = false
                                    }
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(if (isPreviewingRemote) "Loading…" else "Preview")
                            }
                        }

                        remoteStatusText?.let { status ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = status,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (status.startsWith("Connected")) palette.success else palette.danger
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Speaker Voice (synced with Kaggle server)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        VoiceDropdownSelector(
                            selectedVoiceId = settings.kokoroVoiceId,
                            onSelectVoice = { id -> scope.launch { container.preferences.setKokoroVoice(id) } }
                        )
                    } else {
                        OutlinedTextField(
                            value = chirpKeyInput,
                            onValueChange = { chirpKeyInput = it },
                            label = {
                                Text(if (hasChirpKey) "Google Cloud TTS Key (Saved • replace)" else "Google Cloud TTS API Key")
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    if (chirpKeyInput.isNotBlank()) {
                                        container.secretStore.putSecret(KeystoreSecretStore.KEY_CHIRP_API, chirpKeyInput)
                                        chirpKeyInput = ""
                                        hasChirpKey = true
                                        snackbarHostState.showSnackbar("Saved Chirp 3: HD key securely.")
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.surface
                            )
                        ) {
                            Text("Save Chirp Key")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun VoiceDropdownSelector(
    selectedVoiceId: String,
    onSelectVoice: (String) -> Unit
) {
    val palette = LocalReaderPalette.current
    var expanded by remember { mutableStateOf(false) }
    val selectedVoice = remember(selectedVoiceId) {
        VoiceCatalog.kokoroVoices.firstOrNull { it.id == selectedVoiceId }
            ?: VoiceCatalog.kokoroVoices.first()
    }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.surfaceElevated,
            border = BorderStroke(1.dp, palette.divider),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedVoice.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "${selectedVoice.accent} • ${selectedVoice.gender}",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Choose voice",
                    tint = palette.textSecondary
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.surface
        ) {
            VoiceCatalog.kokoroVoices.forEach { voice ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = voice.displayName,
                                color = if (voice.id == selectedVoiceId) palette.accent else palette.textPrimary,
                                fontWeight = if (voice.id == selectedVoiceId) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                text = "${voice.accent} • ${voice.gender}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textMuted
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectVoice(voice.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun QuotaMeter(
    label: String,
    used: Long,
    limit: Long,
    unit: String
) {
    val palette = LocalReaderPalette.current
    val ratio = if (limit > 0L) (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
            Text(
                text = "$used / $limit $unit",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (ratio > 0.85f) palette.danger else palette.textPrimary
            )
        }
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = if (ratio > 0.85f) palette.danger else palette.accent,
            trackColor = palette.surfaceElevated
        )
    }
}
