package jai.novel.explainer.ui.settings

import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.ExplanationPreset
import jai.novel.explainer.core.database.ReaderThemeMode
import jai.novel.explainer.core.database.VoiceEngineType
import jai.novel.explainer.core.prefs.ReaderSettings
import jai.novel.explainer.core.quota.QuotaSnapshot
import jai.novel.explainer.core.security.KeystoreSecretStore
import jai.novel.explainer.data.tts.KokoroDownloadStage
import jai.novel.explainer.data.tts.KokoroModelSpec
import jai.novel.explainer.data.tts.KokoroVoiceEngine
import jai.novel.explainer.data.tts.TtsBenchmarkResult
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
    val context = LocalContext.current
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
    var isPreviewing by remember { mutableStateOf(false) }
    var isPreviewingRemote by remember { mutableStateOf(false) }
    var pendingDeleteModel by remember { mutableStateOf<KokoroModelSpec?>(null) }
    var pendingCleanupBytes by remember { mutableStateOf<Long?>(null) }

    // Expandable sections so technical keys/endpoints stay tidy by default
    var expandGemini by remember { mutableStateOf(false) }
    var expandRemoteGpu by remember { mutableStateOf(false) }
    var expandChirp by remember { mutableStateOf(false) }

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
    // Keep KokoroModelManager synced with the saved model preference so READY vs Download never disagrees
    LaunchedEffect(settings.kokoroModelId) {
        withContext(Dispatchers.IO) {
            container.kokoroModelManager.selectModel(settings.kokoroModelId)
        }
    }
    // Apply saved pitch to active player controller
    LaunchedEffect(settings.playbackPitch) {
        container.playerController.setPitch(settings.playbackPitch)
    }

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = 80.dp)) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary
                ),
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ================================================================
            // 1. GENERAL (Everyday user settings at the top)
            // ================================================================
            item(key = "header_general") {
                CategoryHeader("GENERAL")
            }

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
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            item(key = "explanation_presets") {
                SectionCard(title = "Explanation Length") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExplanationPreset.entries.forEach { preset ->
                            val selected = settings.explanationPreset == preset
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
                                        scope.launch { container.preferences.setExplanationPreset(preset) }
                                    }
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.accent else palette.textPrimary,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = settings.explanationPreset.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }

            item(key = "voice_preferences") {
                SectionCard(title = "Voice & Pitch (Kokoro / On-Device)") {
                    var localSynthSpeed by remember(settings.synthesisSpeed) {
                        mutableFloatStateOf(settings.synthesisSpeed)
                    }
                    var localPitch by remember(settings.playbackPitch) {
                        mutableFloatStateOf(settings.playbackPitch)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Speaking speed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = palette.accentSoft
                        ) {
                            Text(
                                text = String.format("%.2fx", localSynthSpeed),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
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
                        text = "0.85x–0.92x gives a calmer, clearer storyteller pace.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.divider)
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Voice pitch (Kokoro & Piper)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (kotlin.math.abs(localPitch - 1.0f) > 0.01f) {
                                TextButton(
                                    onClick = {
                                        localPitch = 1.0f
                                        container.playerController.setPitch(1.0f)
                                        scope.launch { container.preferences.setPlaybackPitch(1.0f) }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Reset", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.accentSoft
                            ) {
                                Text(
                                    text = String.format("%.2fx", localPitch),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    Slider(
                        value = localPitch,
                        onValueChange = {
                            localPitch = it
                            container.playerController.setPitch(it)
                        },
                        onValueChangeFinished = {
                            scope.launch { container.preferences.setPlaybackPitch(localPitch) }
                        },
                        valueRange = 0.75f..1.35f,
                        steps = 11
                    )
                    Text(
                        text = "Lower feels deeper and warmer; higher feels lighter. Applies live to both Kokoro and Piper.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )

                    if (VoiceCatalog.supportsMultipleVoices(settings.kokoroModelId)) {
                        val isSupertonic = VoiceCatalog.isSupertonicModel(settings.kokoroModelId)
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = palette.divider)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (isSupertonic) "Supertonic Speaker Voice" else "Kokoro Speaker Voice",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        androidx.compose.runtime.key(settings.kokoroModelId) {
                            VoiceDropdownSelector(
                                voices = VoiceCatalog.voicesForModel(settings.kokoroModelId),
                                selectedVoiceId = if (isSupertonic) settings.supertonicVoiceId else settings.kokoroVoiceId,
                                onSelectVoice = { id ->
                                    scope.launch {
                                        if (isSupertonic) container.preferences.setSupertonicVoice(id)
                                        else container.preferences.setKokoroVoice(id)
                                    }
                                }
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${VoiceCatalog.modelById(settings.kokoroModelId).displayName} uses a single built-in voice.",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }
                }
            }

            // ================================================================
            // 2. OFFLINE VOICE MODELS (Dedicated section)
            // ================================================================
            item(key = "header_offline_models") {
                CategoryHeader("OFFLINE VOICE MODELS")
            }

            item(key = "offline_models_card") {
                SectionCard(title = "Downloadable Neural Models") {
                    var unusedModelsBytes by remember(kokoroState.installedModelIds) { mutableStateOf(0L) }
                    LaunchedEffect(kokoroState.installedModelIds) {
                        unusedModelsBytes = withContext(Dispatchers.IO) {
                            container.kokoroModelManager.getUnusedModelEntries().sumOf { it.second }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceCatalog.downloadableModels.forEach { spec ->
                            val isSelected = settings.kokoroModelId == spec.id
                            val isInstalled = spec.id in kokoroState.installedModelIds
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) palette.accentSoft else palette.surfaceElevated,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) palette.accent else palette.divider
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            container.preferences.setKokoroModel(spec.id)
                                            withContext(Dispatchers.IO) {
                                                container.kokoroModelManager.selectModel(spec.id)
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = spec.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) palette.accent else palette.textPrimary
                                        )
                                        Text(
                                            text = "${spec.description} • ${spec.approxSizeLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary
                                        )
                                    }
                                    if (isInstalled) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "READY",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = palette.success
                                            )
                                            IconButton(
                                                onClick = { pendingDeleteModel = spec },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete ${spec.displayName}",
                                                    tint = palette.danger,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (unusedModelsBytes > 0L) {
                            val unusedMb = unusedModelsBytes / (1024f * 1024f)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceElevated,
                                border = BorderStroke(1.dp, palette.divider),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Old unused model files",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = palette.textPrimary
                                        )
                                        Text(
                                            text = String.format("%.0f MB can be freed", unusedMb),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textMuted
                                        )
                                    }
                                    TextButton(
                                        onClick = { pendingCleanupBytes = unusedModelsBytes }
                                    ) {
                                        Text("Clean Up", color = palette.danger)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val selectedSpec = VoiceCatalog.modelById(settings.kokoroModelId)
                    val isBusy = kokoroState.stage == KokoroDownloadStage.DOWNLOADING ||
                        kokoroState.stage == KokoroDownloadStage.EXTRACTING
                    val isSelectedReady = !isBusy && (
                        selectedSpec.id in kokoroState.installedModelIds ||
                            (kokoroState.activeModelId == selectedSpec.id && kokoroState.stage == KokoroDownloadStage.READY)
                        )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedSpec.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                val badgeColor = when {
                                    isSelectedReady -> palette.success
                                    kokoroState.stage == KokoroDownloadStage.ERROR -> palette.danger
                                    isBusy -> palette.accent
                                    else -> palette.textMuted
                                }
                                Text(
                                    text = when {
                                        isSelectedReady -> "READY"
                                        kokoroState.stage == KokoroDownloadStage.DOWNLOADING -> "DOWNLOADING"
                                        kokoroState.stage == KokoroDownloadStage.EXTRACTING -> "EXTRACTING"
                                        kokoroState.stage == KokoroDownloadStage.ERROR -> "ERROR"
                                        else -> "NOT INSTALLED"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor
                                )
                            }

                            Text(
                                text = if (isSelectedReady) {
                                    "${selectedSpec.displayName} is installed and ready for offline narration."
                                } else {
                                    kokoroState.statusMessage
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!isSelectedReady && kokoroState.stage == KokoroDownloadStage.ERROR) palette.danger else palette.textSecondary
                            )

                            if (isBusy) {
                                if (kokoroState.totalBytes > 0L && kokoroState.stage == KokoroDownloadStage.DOWNLOADING) {
                                    LinearProgressIndicator(
                                        progress = { kokoroState.progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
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
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textPrimary
                                        )
                                        if (kokoroState.speedBytesPerSec > 0L) {
                                            Text(
                                                text = String.format("%.1f MB/s", kokoroState.speedMbPerSec),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.textMuted
                                            )
                                        }
                                    }
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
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
                            } else if (isSelectedReady) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = !isPreviewing,
                                        onClick = {
                                            isPreviewing = true
                                            scope.launch {
                                                val previewFile = File(context.cacheDir, "voice_preview.wav")
                                                val engine = container.voiceEngine(VoiceEngineType.KOKORO_ON_DEVICE, settings)
                                                val previewVoiceId = when {
                                                    VoiceCatalog.isSupertonicModel(settings.kokoroModelId) -> settings.supertonicVoiceId
                                                    VoiceCatalog.supportsMultipleVoices(settings.kokoroModelId) -> settings.kokoroVoiceId
                                                    else -> null
                                                }
                                                val sampleText = "Rain tapped gently against the leaded window of Harrow and Sons."
                                                engine.synthesize(sampleText, previewFile, previewVoiceId)
                                                    .onSuccess { res ->
                                                        runCatching {
                                                            MediaPlayer().apply {
                                                                setDataSource(res.audioFile.absolutePath)
                                                                setOnCompletionListener { it.release() }
                                                                setOnErrorListener { mp, _, _ ->
                                                                    mp.release()
                                                                    true
                                                                }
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
                                        onClick = { pendingDeleteModel = selectedSpec }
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
                }
            }

            item(key = "tts_performance_tuning") {
                TtsPerformanceCard(
                    container = container,
                    settings = settings,
                    isModelReady = kokoroState.installedModelIds.contains(settings.kokoroModelId)
                )
            }

            // ================================================================
            // 3. API KEYS, ENDPOINTS & QUOTAS (Bottom — collapsible list)
            // ================================================================
            item(key = "header_keys_endpoints") {
                CategoryHeader("ADVANCED: CLOUD ENGINES, KEYS & QUOTAS")
            }

            item(key = "advanced_voice_engine_selector") {
                val missingRemoteUrl = settings.voiceEngineType == VoiceEngineType.REMOTE_GPU &&
                    kokoroUrlInput.isBlank()
                val missingChirpKey = settings.voiceEngineType == VoiceEngineType.CHIRP_3_HD &&
                    !hasChirpKey

                SectionCard(title = "Active Voice Engine") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        VoiceEngineType.entries.forEach { engine ->
                            val selected = settings.voiceEngineType == engine
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        scope.launch {
                                            container.preferences.setVoiceEngine(engine)
                                            when (engine) {
                                                VoiceEngineType.REMOTE_GPU -> if (kokoroUrlInput.isBlank()) {
                                                    expandRemoteGpu = true
                                                    snackbarHostState.showSnackbar("Warning: Add a Remote GPU URL below before generating audio.")
                                                }
                                                VoiceEngineType.CHIRP_3_HD -> if (!hasChirpKey) {
                                                    expandChirp = true
                                                    snackbarHostState.showSnackbar("Warning: Add a Google Cloud TTS API key below before generating audio.")
                                                }
                                                else -> Unit
                                            }
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        scope.launch {
                                            container.preferences.setVoiceEngine(engine)
                                            when (engine) {
                                                VoiceEngineType.REMOTE_GPU -> if (kokoroUrlInput.isBlank()) {
                                                    expandRemoteGpu = true
                                                    snackbarHostState.showSnackbar("Warning: Add a Remote GPU URL below before generating audio.")
                                                }
                                                VoiceEngineType.CHIRP_3_HD -> if (!hasChirpKey) {
                                                    expandChirp = true
                                                    snackbarHostState.showSnackbar("Warning: Add a Google Cloud TTS API key below before generating audio.")
                                                }
                                                else -> Unit
                                            }
                                        }
                                    },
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
                    if (missingRemoteUrl || missingChirpKey) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.warning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (missingRemoteUrl) {
                                    "Warning: Remote GPU is selected, but no Endpoint URL is configured. Enter it below or switch back to Kokoro On-Device."
                                } else {
                                    "Warning: Chirp 3: HD is selected, but no Google Cloud TTS API key is saved. Enter it below or switch back to Kokoro On-Device."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.warning,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            item(key = "quota_guards") {
                SectionCard(title = "Free-Tier Quota Guards") {
                    QuotaMeter(
                        label = "Gemini requests today",
                        used = quota.geminiRequestsToday,
                        limit = quota.geminiDailyCap.toLong(),
                        unit = "reqs"
                    )
                    Spacer(Modifier.height(10.dp))
                    QuotaMeter(
                        label = "Chirp 3: HD chars this month",
                        used = quota.chirpCharsThisMonth,
                        limit = quota.chirpMonthlyHardStop,
                        unit = "chars"
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Finished explanations and audio are cached and never regenerated.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }

            item(key = "keys_endpoints_list") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        // Row 1: Gemini API Key & Model
                        ExpandableConfigRow(
                            icon = Icons.Outlined.Key,
                            title = "Gemini API Key & Model",
                            statusText = if (hasGeminiKey) "Configured" else "Not set",
                            statusOk = hasGeminiKey,
                            expanded = expandGemini,
                            onToggle = { expandGemini = !expandGemini }
                        ) {
                            Text(
                                text = "Encrypted with Android Keystore. Free-tier prompts may be used by Google to improve its products.",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.warning
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = geminiKeyInput,
                                onValueChange = { geminiKeyInput = it },
                                label = {
                                    Text(if (hasGeminiKey) "Gemini API Key (Saved • replace)" else "Gemini API Key")
                                },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = modelInput,
                                onValueChange = { modelInput = it },
                                label = { Text("Model ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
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

                        HorizontalDivider(color = palette.divider)

                        // Row 2: Remote GPU / Kokoro Endpoint URL
                        ExpandableConfigRow(
                            icon = Icons.Outlined.Memory,
                            title = "Endpoint URL (Kokoro / Remote GPU)",
                            statusText = if (kokoroUrlInput.isNotBlank()) "Configured" else "Optional",
                            statusOk = kokoroUrlInput.isNotBlank(),
                            expanded = expandRemoteGpu,
                            onToggle = { expandRemoteGpu = !expandRemoteGpu }
                        ) {
                            Text(
                                text = "Connect to your self-hosted Kokoro or Kaggle GPU notebook via Cloudflare Tunnel.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = kokoroUrlInput,
                                onValueChange = { kokoroUrlInput = it },
                                label = { Text("Endpoint / Tunnel URL") },
                                placeholder = { Text("https://xxxx.trycloudflare.com") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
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
                            Spacer(Modifier.height(10.dp))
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
                                            ) as KokoroVoiceEngine
                                            remoteEngine.testConnection()
                                                .onSuccess { ms -> remoteStatusText = "Connected in ${ms}ms" }
                                                .onFailure { err -> remoteStatusText = err.message ?: "Connection failed." }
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
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (status.startsWith("Connected")) palette.success else palette.danger
                                )
                            }
                        }

                        HorizontalDivider(color = palette.divider)

                        // Row 3: Chirp 3: HD API Key
                        ExpandableConfigRow(
                            icon = Icons.Outlined.Cloud,
                            title = "Chirp 3: HD API Key",
                            statusText = if (hasChirpKey) "Configured" else "Optional",
                            statusOk = hasChirpKey,
                            expanded = expandChirp,
                            onToggle = { expandChirp = !expandChirp }
                        ) {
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
                            Spacer(Modifier.height(8.dp))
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
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
    pendingDeleteModel?.let { spec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Delete ${spec.displayName}?",
                    color = palette.textPrimary
                )
            },
            text = {
                Text(
                    text = "This removes ${spec.approxSizeLabel} from your device. You can download it again anytime.",
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toDelete = spec
                        pendingDeleteModel = null
                        scope.launch {
                            container.sherpaLocalEngine.releaseIfModel(toDelete.id)
                            withContext(Dispatchers.IO) {
                                container.kokoroModelManager.deleteModel(toDelete.id)
                            }
                            snackbarHostState.showSnackbar("Deleted ${toDelete.displayName}.")
                        }
                    }
                ) {
                    Text("Delete", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    pendingCleanupBytes?.let { bytes ->
        AlertDialog(
            onDismissRequest = { pendingCleanupBytes = null },
            containerColor = palette.surface,
            title = {
                Text(
                    text = "Delete old unused models?",
                    color = palette.textPrimary
                )
            },
            text = {
                Text(
                    text = String.format(
                        "This permanently removes leftover model files and frees %.0f MB.",
                        bytes / (1024f * 1024f)
                    ),
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCleanupBytes = null
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                container.kokoroModelManager.deleteUnusedModelEntries()
                            }
                            snackbarHostState.showSnackbar(
                                String.format("Freed %.0f MB of old model files.", freed / (1024f * 1024f))
                            )
                        }
                    }
                ) {
                    Text("Delete", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleanupBytes = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun CategoryHeader(text: String) {
    val palette = LocalReaderPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp
        ),
        color = palette.textMuted,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun ExpandableConfigRow(
    icon: ImageVector,
    title: String,
    statusText: String,
    statusOk: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalReaderPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = palette.textPrimary
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (statusOk) palette.success else palette.textMuted
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = palette.textSecondary
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceDropdownSelector(
    voices: List<jai.novel.explainer.data.tts.VoiceOption>,
    selectedVoiceId: String,
    onSelectVoice: (String) -> Unit
) {
    val palette = LocalReaderPalette.current
    var showSheet by remember { mutableStateOf(false) }
    val selectedVoice = remember(voices, selectedVoiceId) {
        voices.firstOrNull { it.id.equals(selectedVoiceId, ignoreCase = true) } ?: voices.first()
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showSheet = true }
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
                    text = "${selectedVoice.accent} • ${selectedVoice.gender} • ${selectedVoice.style}",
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

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Choose Speaker Voice (${voices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(voices, key = { it.id }) { voice ->
                        val isSelected = voice.id == selectedVoice.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) palette.accentSoft else palette.surfaceElevated,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) palette.accent else palette.divider
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSheet = false
                                    onSelectVoice(voice.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${voice.displayName} (${voice.accent} • ${voice.gender})",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (isSelected) palette.accent else palette.textPrimary
                                    )
                                    Text(
                                        text = voice.style,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = palette.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TtsPerformanceCard(
    container: AppContainer,
    settings: ReaderSettings,
    isModelReady: Boolean
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val threadOptions = remember { listOf(1, 2, 3, 4, 6, 8) }
    val providerOptions = remember { listOf("cpu" to "CPU", "nnapi" to "NNAPI") }

    var isBenchmarking by remember { mutableStateOf(false) }
    var benchmarkStatus by remember { mutableStateOf<String?>(null) }
    var benchmarkResults by remember(settings.kokoroModelId) { mutableStateOf<List<TtsBenchmarkResult>>(emptyList()) }
    var benchmarkError by remember(settings.kokoroModelId) { mutableStateOf<String?>(null) }

    SectionCard(title = "Performance & Thread Tuning") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "CPU Threads (${settings.ttsThreads})",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                threadOptions.forEach { count ->
                    val selected = settings.ttsThreads == count
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) palette.accentSoft else palette.surfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) palette.accent else palette.divider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = !isBenchmarking) {
                                scope.launch { container.preferences.setTtsThreads(count) }
                            }
                    ) {
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) palette.accent else palette.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                }
            }

            Text(
                text = "Execution Provider",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                providerOptions.forEach { (id, label) ->
                    val selected = settings.ttsProvider == id
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) palette.accentSoft else palette.surfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) palette.accent else palette.divider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = !isBenchmarking) {
                                scope.launch { container.preferences.setTtsProvider(id) }
                            }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) palette.accent else palette.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                }
            }

            Text(
                text = "On Snapdragon 8-core phones, 2–5 threads usually beat 8 (less thermal throttling). NNAPI automatically falls back to CPU if unsupported by a model.",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted
            )

            Button(
                onClick = {
                    if (!isModelReady) {
                        benchmarkError = "Download a neural voice model above first."
                        return@Button
                    }
                    isBenchmarking = true
                    benchmarkError = null
                    benchmarkResults = emptyList()
                    scope.launch {
                        benchmarkStatus = "Auto-tuning best CPU threads…"
                        val res = container.sherpaLocalEngine.autoTuneCpuThreads(
                            candidates = listOf(1, 2, 4),
                            onProgress = { msg -> benchmarkStatus = msg }
                        )
                        res.onSuccess { sorted ->
                            benchmarkResults = sorted
                            val best = sorted.firstOrNull()
                            if (best != null) {
                                container.preferences.setTtsThreads(best.threads)
                                container.preferences.setTtsProvider("cpu")
                            }
                        }.onFailure { err ->
                            benchmarkError = err.message ?: "Auto-tune failed."
                        }
                        benchmarkStatus = null
                        isBenchmarking = false
                    }
                },
                enabled = !isBenchmarking,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                if (isBenchmarking && benchmarkStatus?.startsWith("Auto-tuning") == true) {
                    CircularProgressIndicator(
                        color = palette.surface,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(benchmarkStatus ?: "Auto-tuning…", color = palette.surface)
                } else {
                    Text("Auto-Tune Best Threads for This Phone", color = palette.surface)
                }
            }

            OutlinedButton(
                onClick = {
                    if (!isModelReady) {
                        benchmarkError = "Download a neural voice model above first."
                        return@OutlinedButton
                    }
                    isBenchmarking = true
                    benchmarkError = null
                    benchmarkResults = emptyList()
                    scope.launch {
                        val configs = listOf(
                            2 to "cpu",
                            4 to "cpu",
                            6 to "cpu",
                            settings.ttsThreads to "nnapi"
                        ).distinct()
                        val results = mutableListOf<TtsBenchmarkResult>()
                        for ((idx, pair) in configs.withIndex()) {
                            val (t, p) = pair
                            benchmarkStatus = "Testing ${p.uppercase()} • $t threads (${idx + 1}/${configs.size})…"
                            val res = container.sherpaLocalEngine.benchmark(threads = t, provider = p)
                            res.onSuccess { results.add(it) }
                                .onFailure { benchmarkError = it.message ?: "Benchmark failed." }
                            benchmarkResults = results.toList()
                        }
                        benchmarkStatus = null
                        isBenchmarking = false
                    }
                },
                enabled = !isBenchmarking,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isBenchmarking) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(benchmarkStatus ?: "Benchmarking…")
                } else {
                    Text("Run Speed Benchmark (2 / 4 / 6 CPU + NNAPI)")
                }
            }

            benchmarkError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.danger
                )
            }

            if (benchmarkResults.isNotEmpty()) {
                val fastest = benchmarkResults.minByOrNull { it.rtf }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    benchmarkResults.sortedBy { it.rtf }.forEach { res ->
                        val isFastest = res == fastest
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isFastest) palette.accentSoft else palette.surfaceElevated,
                            border = BorderStroke(
                                width = if (isFastest) 1.5.dp else 1.dp,
                                color = if (isFastest) palette.accent else palette.divider
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        container.preferences.setTtsThreads(res.threads)
                                        container.preferences.setTtsProvider(res.providerUsed)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val usedLabel = if (res.providerRequested != res.providerUsed) {
                                        "${res.providerRequested.uppercase()}→${res.providerUsed.uppercase()}"
                                    } else {
                                        res.providerUsed.uppercase()
                                    }
                                    Text(
                                        text = "$usedLabel • ${res.threads} threads" + if (isFastest) "  (Fastest)" else "",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isFastest) palette.accent else palette.textPrimary
                                    )
                                    Text(
                                        text = "Load ${res.loadMs}ms • TTFA ${res.ttfaMs}ms • Total ${res.totalMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted
                                    )
                                }
                                Text(
                                    text = "RTF ${String.format("%.2f", res.rtf)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (res.rtf < 1.0f) palette.success else palette.danger
                                )
                            }
                        }
                    }
                    Text(
                        text = "Tap any result above to apply it. RTF < 1.0 means faster than real-time.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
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
                fontWeight = FontWeight.SemiBold,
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
