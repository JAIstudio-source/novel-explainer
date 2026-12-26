package jai.novel.explainer.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.AnalysisStatus
import jai.novel.explainer.core.database.BookCardStats
import jai.novel.explainer.core.database.BookEntity
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.ui.components.BookCoverImage
import jai.novel.explainer.ui.theme.LocalReaderPalette
import jai.novel.explainer.ui.theme.MotionTokens
import jai.novel.explainer.ui.theme.pressScale
import jai.novel.explainer.work.BookPreparationProgress
import jai.novel.explainer.work.PrepPhase
import jai.novel.explainer.work.PreparationScheduler
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    container: AppContainer,
    onOpenBook: (String) -> Unit,
    onEditBook: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val books by container.database.bookDao().observeAll().collectAsState(initial = emptyList())
    var isImporting by remember { mutableStateOf(false) }
    var pendingBackupBookId by remember { mutableStateOf<String?>(null) }
    var selectedFilter by remember { mutableStateOf(0) } // 0 = All, 1 = Sample/PDF, 2 = Bookmarked

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val bookId = pendingBackupBookId
        if (uri != null && bookId != null) {
            scope.launch {
                runCatching { container.backupManager.exportExplanations(bookId, uri) }
                    .onSuccess { count ->
                        snackbarHostState.showSnackbar("Exported $count explanation segments.")
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Export failed.")
                    }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val bookId = pendingBackupBookId
        if (uri != null && bookId != null) {
            scope.launch {
                runCatching { container.backupManager.importExplanations(bookId, uri) }
                    .onSuccess { res ->
                        snackbarHostState.showSnackbar(
                            "Imported ${res.segmentsImported} segments & ${res.bibleEntriesImported} bible notes."
                        )
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Import failed.")
                    }
            }
        }
    }

    val bookPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            isImporting = true
            scope.launch {
                runCatching { container.bookRepository.importBookFromUri(uri) }
                    .onSuccess { book ->
                        snackbarHostState.showSnackbar("Imported \"${book.title}\" (${book.totalPages} pages)")
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Failed to import book.")
                    }
                isImporting = false
            }
        }
    }

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = 80.dp)) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    bookPicker.launch(
                        arrayOf(
                            "application/epub+zip",
                            "application/pdf",
                            "application/octet-stream"
                        )
                    )
                },
                shape = CircleShape,
                containerColor = palette.accent,
                contentColor = palette.background,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp
                ),
                modifier = Modifier
                    .padding(bottom = 84.dp)
                    .size(56.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Import EPUB or PDF",
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = "Novel Explainer",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Story-aware reading with natural voice",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = palette.textPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "filter_pills") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        0 to "All (${books.size})",
                        1 to "PDF / EPUB",
                        2 to "Bookmarked"
                    ).forEach { (idx, label) ->
                        val selected = selectedFilter == idx
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.accentSoft else palette.surfaceElevated.copy(alpha = 0.55f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) palette.accent else palette.divider
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedFilter = idx }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.accent else palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "action_header") {
                ActionHeaderCard(
                    isImporting = isImporting,
                    hasSample = books.any { it.isSample },
                    onImportBook = {
                        bookPicker.launch(
                            arrayOf(
                                "application/epub+zip",
                                "application/pdf",
                                "application/octet-stream"
                            )
                        )
                    },
                    onLoadSample = {
                        isImporting = true
                        scope.launch {
                            runCatching { container.bookRepository.importBundledSampleStory() }
                                .onSuccess { sample ->
                                    snackbarHostState.showSnackbar("Added \"${sample.title}\" to your shelf")
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar(err.message ?: "Could not load sample story.")
                                }
                            isImporting = false
                        }
                    }
                )
            }

            val filteredBooks = books.filter { book ->
                when (selectedFilter) {
                    2 -> container.readingProgressStore.getBookmarks(book.id).isNotEmpty()
                    else -> true
                }
            }

            if (filteredBooks.isEmpty()) {
                item {
                    EmptyLibraryCard()
                }
            } else {
                item {
                    Text(
                        text = if (selectedFilter == 2) "BOOKMARKED" else "YOUR SHELF",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                }
                items(filteredBooks, key = { it.id }) { book ->
                    val stats by container.database.segmentDao()
                        .observeBookCardStats(book.id)
                        .collectAsState(initial = BookCardStats())
                    val liveProgress by container.progressStore
                        .observe(book.id)
                        .collectAsState(initial = null)

                    BookCard(
                        book = book,
                        modifier = Modifier.animateItem(),
                        explainedPages = stats.explainedPages,
                        audioReadyPages = stats.explainAudioPages,
                        readAloudReadyPages = stats.readAloudAudioPages,
                        totalAudioDurationMs = stats.totalAudioDurationMs,
                        liveProgress = liveProgress,
                        onOpen = { onOpenBook(book.id) },
                        onEdit = { onEditBook(book.id) },
                        onExport = {
                            pendingBackupBookId = book.id
                            val safeName = book.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36)
                            exportLauncher.launch("${safeName}_explanations.json")
                        },
                        onImportBackup = {
                            pendingBackupBookId = book.id
                            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        onPrepareExplain = {
                            scope.launch {
                                // Explicit user action: explain through the real last page (Stop pauses anytime)
                                container.database.bookDao().setDownloadAll(book.id, true)
                                PreparationScheduler.enqueueBookPreparation(context, book.id)
                                snackbarHostState.showSnackbar("Explaining \"${book.title}\" through last page (tap Stop anytime)")
                            }
                        },
                        onPrepareReadAloud = {
                            PreparationScheduler.enqueueReadAloudVoiceover(context, book.id)
                            scope.launch {
                                snackbarHostState.showSnackbar("Queued full-story voiceover for \"${book.title}\" (0 Gemini quota)")
                            }
                        },
                        onCancelWork = {
                            scope.launch {
                                container.database.bookDao().setDownloadAll(book.id, false)
                            }
                            PreparationScheduler.cancelBookWork(context, book.id)
                            container.progressStore.update(
                                BookPreparationProgress(
                                    bookId = book.id,
                                    phase = PrepPhase.PAUSED_OR_ERROR,
                                    detail = "Stopped. Finished audio is saved.",
                                    isActive = false
                                )
                            )
                            scope.launch {
                                snackbarHostState.showSnackbar("Stopped generation for \"${book.title}\".")
                            }
                        },
                        onDelete = {
                            scope.launch {
                                container.bookRepository.deleteBook(book.id)
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ActionHeaderCard(
    isImporting: Boolean,
    hasSample: Boolean,
    onImportBook: () -> Unit,
    onLoadSample: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add a book to explain",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "EPUB & text PDF supported • OCR coming soon",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = palette.accent
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportBook,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.surface
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Book", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onLoadSample,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Book, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (hasSample) "Open Sample" else "Sample Story", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard() {
    val palette = LocalReaderPalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surfaceElevated.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "Your shelf is empty",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Text(
                text = "Tap \"Sample Story\" to load \"The Clockmaker's Second Key\" (3 pages) and test the Story Bible, highlights, and explanations right away.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
private fun BookCard(
    book: BookEntity,
    modifier: Modifier = Modifier,
    explainedPages: Int,
    audioReadyPages: Int,
    readAloudReadyPages: Int,
    totalAudioDurationMs: Long,
    liveProgress: BookPreparationProgress?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onImportBackup: () -> Unit,
    onPrepareExplain: () -> Unit,
    onPrepareReadAloud: () -> Unit,
    onCancelWork: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val cardInteraction = remember { MutableInteractionSource() }
    val rawProgress = when {
        liveProgress != null && liveProgress.isActive && liveProgress.total > 0 -> liveProgress.fraction
        book.totalPages > 0 -> maxOf(audioReadyPages, readAloudReadyPages).toFloat() / book.totalPages
        else -> 0f
    }
    val progress by animateFloatAsState(
        targetValue = rawProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = MotionTokens.DURATION_MEDIUM, easing = MotionTokens.EaseOutQuint),
        label = "bookProgress"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider),
        modifier = modifier
            .fillMaxWidth()
            .pressScale(cardInteraction, pressedScale = 0.98f)
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = onOpen
            )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                BookCoverImage(
                    bookId = book.id,
                    title = book.title,
                    sourcePath = book.sourcePath,
                    format = book.format,
                    width = 56.dp,
                    height = 80.dp,
                    cornerRadius = 10.dp
                )

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                            color = palette.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (book.isSample) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = palette.accentSoft
                            ) {
                                Text(
                                    text = "SAMPLE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = book.author ?: "Unknown Author",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val durationPart = if (totalAudioDurationMs > 0L) {
                        " • ${formatDuration(totalAudioDurationMs)} audio"
                    } else ""
                    Text(
                        text = "${book.totalChapters} ch • ${book.totalParagraphs} paras • ${book.totalPages} pages$durationPart",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted
                    )
                }
            }

            // Live background voiceover / explanation status
            if (liveProgress != null && liveProgress.phase != PrepPhase.IDLE) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = liveProgress.detail,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = when (liveProgress.phase) {
                                    PrepPhase.COMPLETED -> palette.success
                                    PrepPhase.PAUSED_OR_ERROR -> palette.danger
                                    else -> palette.accent
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (liveProgress.isActive) {
                                Spacer(modifier = Modifier.width(6.dp))
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                                TextButton(
                                    onClick = onCancelWork,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = "Stop",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.danger
                                    )
                                }
                            }
                        }
                        if (liveProgress.snippet.isNotBlank() && liveProgress.isActive) {
                            Text(
                                text = "“${liveProgress.snippet}…”",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusLabel = when (book.analysisStatus) {
                        AnalysisStatus.PENDING -> "Explain: $explainedPages/${book.totalPages} • Story audio: $readAloudReadyPages/${book.totalPages}"
                        AnalysisStatus.ANALYZING -> "Building Story Bible (${book.analysisChunksDone}/${book.analysisChunksTotal})…"
                        AnalysisStatus.READY -> "Explain audio: $audioReadyPages/${book.totalPages} • Story audio: $readAloudReadyPages/${book.totalPages}"
                        AnalysisStatus.FAILED -> book.lastError?.take(56) ?: "Analysis paused"
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = when (book.analysisStatus) {
                            AnalysisStatus.READY -> palette.success
                            AnalysisStatus.FAILED -> palette.danger
                            else -> palette.textSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = palette.accent,
                trackColor = palette.surfaceElevated
            )

            // Row 1: Primary reading & generation actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onOpen,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.surface
                    )
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Read")
                }

                OutlinedButton(
                    onClick = onPrepareExplain,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.DownloadForOffline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Explain")
                }

                OutlinedButton(
                    onClick = onPrepareReadAloud,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Story Audio", maxLines = 1)
                }
            }

            // Row 2: Book management actions (always fully visible on narrow screens)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onEdit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                    }
                    TextButton(
                        onClick = onExport,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Export", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                    }
                    TextButton(
                        onClick = onImportBackup,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                    }
                }

                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete novel",
                        tint = palette.danger,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("Delete", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.danger)
                }
            }
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0L -> "${hours}h ${mins}m"
        mins > 0L -> "${mins}m ${secs}s"
        else -> "${secs}s"
    }
}
