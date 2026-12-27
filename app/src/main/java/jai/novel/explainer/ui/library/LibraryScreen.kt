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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.AnalysisStatus
import jai.novel.explainer.core.database.BookCardStats
import jai.novel.explainer.core.database.BookEntity
import jai.novel.explainer.core.database.BookFormat
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.ui.components.BookCoverImage
import jai.novel.explainer.ui.theme.LocalReaderPalette
import jai.novel.explainer.ui.theme.MotionTokens
import jai.novel.explainer.ui.theme.pressScale
import jai.novel.explainer.work.BookPreparationProgress
import jai.novel.explainer.work.PrepPhase
import jai.novel.explainer.work.PreparationScheduler
import kotlinx.coroutines.launch
import java.util.Calendar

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

    var isGridView by rememberSaveable { mutableStateOf(true) }
    var sortMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Recently added, 1 = Title A-Z, 2 = Longest
    var showSortMenu by remember { mutableStateOf(false) }
    var bookPendingDelete by remember { mutableStateOf<BookEntity?>(null) }

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val openBookPicker: () -> Unit = {
        if (isImporting) {
            scope.launch {
                snackbarHostState.showSnackbar("Please wait — a book import is already in progress.")
            }
        } else {
            bookPicker.launch(
                arrayOf(
                    "application/epub+zip",
                    "application/pdf",
                    "application/octet-stream"
                )
            )
        }
    }

    bookPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { bookPendingDelete = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("Delete Book?") },
            text = {
                Text(
                    "Remove \"${target.title}\" and its saved reading progress, explanations, and downloaded audio from your device?",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        bookPendingDelete = null
                        scope.launch {
                            container.bookRepository.deleteBook(target.id)
                            snackbarHostState.showSnackbar("Deleted \"${target.title}\"")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.danger)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingDelete = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    val filteredBooks = remember(books, selectedFilter, sortMode) {
        val base = books.filter { book ->
            val isWebNovel = book.sourcePath.endsWith("source.json", ignoreCase = true)
            when (selectedFilter) {
                1 -> isWebNovel
                2 -> !isWebNovel
                3 -> container.readingProgressStore.getBookmarks(book.id).isNotEmpty()
                else -> true
            }
        }
        when (sortMode) {
            1 -> base.sortedBy { it.title.lowercase() }
            2 -> base.sortedByDescending { it.totalPages }
            else -> base.sortedByDescending { it.importedAt }
        }
    }

    val heroBook = books.firstOrNull()
    val heroPosition by (heroBook?.let {
        container.database.readingPositionDao().observe(it.id)
    } ?: remember { kotlinx.coroutines.flow.flowOf(null) }).collectAsState(initial = null)

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = 80.dp)) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = openBookPicker,
                shape = RoundedCornerShape(18.dp),
                containerColor = palette.accent,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp
                ),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add book",
                        modifier = Modifier.size(22.dp)
                    )
                },
                text = {
                    Text(
                        text = if (isImporting) "Adding…" else "Add",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                modifier = Modifier.padding(bottom = 78.dp)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Greeting + Your Library header
            item(key = "library_header") {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Your Library",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }
            }

            // Continue Reading hero card
            if (heroBook != null) {
                item(key = "continue_reading_${heroBook.id}") {
                    val savedModePage = container.readingProgressStore
                        .getModeProgress(heroBook.id, SegmentMode.READ_ALOUD)?.page
                        ?: container.readingProgressStore.getModeProgress(heroBook.id, SegmentMode.EXPLAIN)?.page
                        ?: heroPosition?.currentPage
                        ?: 1
                    ContinueReadingHeroCard(
                        book = heroBook,
                        currentPage = savedModePage.coerceIn(1, heroBook.totalPages.coerceAtLeast(1)),
                        onClick = { onOpenBook(heroBook.id) }
                    )
                }
            }

            // Count + Sort + Grid/List toggle bar
            item(key = "toolbar_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${filteredBooks.size} ${if (filteredBooks.size == 1) "book" else "books"}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showSortMenu = true }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Sort",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = when (sortMode) {
                                        1 -> "Title A–Z"
                                        2 -> "Longest"
                                        else -> "Recently added"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textSecondary
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                containerColor = palette.surface
                            ) {
                                listOf(
                                    0 to "Recently added",
                                    1 to "Title A–Z",
                                    2 to "Longest"
                                ).forEach { (idx, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = label,
                                                color = if (sortMode == idx) palette.accent else palette.textPrimary,
                                                fontWeight = if (sortMode == idx) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            sortMode = idx
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { isGridView = !isGridView },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }

            // Pill filter chips
            item(key = "filter_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chips = listOf(
                        Triple(0, "All", null),
                        Triple(1, "Web Novels", Icons.Outlined.Public),
                        Triple(2, "Imported", Icons.Outlined.DownloadDone),
                        Triple(3, "Bookmarked", Icons.Outlined.BookmarkBorder)
                    )
                    items(chips, key = { it.first }) { (idx, label, icon) ->
                        val selected = selectedFilter == idx
                        Surface(
                            onClick = { selectedFilter = idx },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentSoft else palette.surface,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) palette.accent else palette.divider
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (icon != null) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) palette.accent else palette.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (filteredBooks.isEmpty()) {
                item {
                    EmptyLibraryCard()
                }
                if (books.none { it.isSample }) {
                    item {
                        ActionHeaderCard(
                            isImporting = isImporting,
                            hasSample = false,
                            onImportBook = openBookPicker,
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
                }
            } else if (isGridView) {
                val rows = filteredBooks.chunked(3)
                items(rows, key = { row -> row.joinToString("_") { it.id } }) { rowBooks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowBooks.forEach { book ->
                            val savedPage = container.readingProgressStore
                                .getModeProgress(book.id, SegmentMode.READ_ALOUD)?.page
                                ?: container.readingProgressStore.getModeProgress(book.id, SegmentMode.EXPLAIN)?.page
                                ?: 0
                            LibraryGridBookCard(
                                book = book,
                                savedPage = savedPage,
                                modifier = Modifier.weight(1f),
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
                                onDelete = {
                                    bookPendingDelete = book
                                }
                            )
                        }
                        repeat(3 - rowBooks.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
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
                            bookPendingDelete = book
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: BookEntity,
    currentPage: Int,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val interaction = remember { MutableInteractionSource() }
    val total = book.totalPages.coerceAtLeast(1)
    val progress = (currentPage.toFloat() / total.toFloat()).coerceIn(0.04f, 1f)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, pressedScale = 0.985f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverImage(
                bookId = book.id,
                sourcePath = book.sourcePath,
                format = book.format,
                title = book.title,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CONTINUE READING",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = palette.accent
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    color = palette.accent,
                    trackColor = palette.surfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "Page $currentPage of $total",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Continue reading",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun LibraryGridBookCard(
    book: BookEntity,
    savedPage: Int,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onImportBackup: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val interaction = remember { MutableInteractionSource() }
    var menuExpanded by remember { mutableStateOf(false) }

    val badgeText = when {
        book.sourcePath.endsWith("source.json", ignoreCase = true) -> "WEB"
        book.format == BookFormat.EPUB -> "EPUB"
        else -> "PDF"
    }
    val progress = if (savedPage > 1 && book.totalPages > 0) {
        (savedPage.toFloat() / book.totalPages.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.96f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onOpen
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceElevated)
        ) {
            BookCoverImage(
                bookId = book.id,
                sourcePath = book.sourcePath,
                format = book.format,
                title = book.title,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle format pill at bottom-left
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.68f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            // Subtle overflow menu trigger at top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                Surface(
                    onClick = { menuExpanded = true },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Book options",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.surface
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit text", color = palette.textPrimary) },
                        onClick = { menuExpanded = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("Export backup", color = palette.textPrimary) },
                        onClick = { menuExpanded = false; onExport() }
                    )
                    DropdownMenuItem(
                        text = { Text("Import backup", color = palette.textPrimary) },
                        onClick = { menuExpanded = false; onImportBackup() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = palette.danger) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
            // Thin reading progress bar along bottom edge of cover
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.35f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(palette.accent)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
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
