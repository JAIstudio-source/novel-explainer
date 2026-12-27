package jai.novel.explainer.ui.crawler

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.data.crawler.CrawlerCache
import jai.novel.explainer.data.crawler.DownloadPhase
import jai.novel.explainer.data.crawler.NovelDetail
import jai.novel.explainer.ui.theme.LocalReaderPalette
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NovelDetailScreen(
    sourceId: String,
    novelUrl: String,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenBook: (bookId: String) -> Unit
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val source = remember(sourceId, novelUrl) {
        if (sourceId.isNotBlank()) container.novelSourceRegistry.byId(sourceId)
        else container.novelSourceRegistry.matchUrl(novelUrl)
    }

    var detail by remember { mutableStateOf<NovelDetail?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var showBulkDownloadWarning by remember { mutableStateOf(false) }

    val downloadState by container.novelDownloadManager.state.collectAsState()
    val isThisNovelDownloading = downloadState.isActive && downloadState.novelUrl == novelUrl
    val isThisNovelCompleted = downloadState.phase == DownloadPhase.COMPLETED &&
        downloadState.novelUrl == novelUrl &&
        downloadState.savedBookId != null

    fun fetch(forceRefresh: Boolean = false) {
        if (!forceRefresh) {
            CrawlerCache.getDetail(novelUrl)?.let { cached ->
                detail = cached
                selectedIndices = cached.chapters.take(10).map { it.index }.toSet()
                isLoading = false
                errorMessage = null
                return
            }
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            runCatching { source.fetchDetail(novelUrl) }
                .onSuccess { fetched ->
                    CrawlerCache.putDetail(novelUrl, fetched)
                    detail = fetched
                    // Pre-select up to the first 10 chapters so the user can download immediately
                    selectedIndices = fetched.chapters.take(10).map { it.index }.toSet()
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Failed to load novel details."
                }
            isLoading = false
        }
    }

    LaunchedEffect(novelUrl) { fetch() }

    if (showBulkDownloadWarning && detail != null) {
        val loaded = detail!!
        val count = selectedIndices.size
        AlertDialog(
            onDismissRequest = { showBulkDownloadWarning = false },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = { Text("Large Batch Warning") },
            text = {
                Text(
                    "You selected $count chapters to download at once. Downloading more than 20 chapters in one batch may cause the source website to temporarily block or rate-limit requests.\n\nConsider downloading 15–20 chapters at a time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBulkDownloadWarning = false
                        val chosen = loaded.chapters.filter { it.index in selectedIndices }
                        container.novelDownloadManager.startDownload(loaded, chosen)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.warning)
                ) {
                    Text("Download Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDownloadWarning = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    Scaffold(
        containerColor = palette.background,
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
                title = {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                }
            )
        },
        bottomBar = {
            val loaded = detail
            if (loaded != null && loaded.chapters.isNotEmpty()) {
                Surface(
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (isThisNovelDownloading) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${downloadState.completedChapters}/${downloadState.totalChapters} · ${downloadState.currentChapterTitle}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { container.novelDownloadManager.cancelDownload() }) {
                                    Text("Cancel", color = palette.danger)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { downloadState.progress },
                                color = palette.accent,
                                trackColor = palette.surfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else if (isThisNovelCompleted) {
                            Button(
                                onClick = {
                                    val bookId = downloadState.savedBookId!!
                                    container.novelDownloadManager.clearCompletedOrError()
                                    onOpenBook(bookId)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.success),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Open in Reader", fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (selectedIndices.size > 20) {
                                        showBulkDownloadWarning = true
                                    } else {
                                        val chosen = loaded.chapters.filter { it.index in selectedIndices }
                                        container.novelDownloadManager.startDownload(loaded, chosen)
                                    }
                                },
                                enabled = selectedIndices.isNotEmpty() && !downloadState.isActive,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (selectedIndices.isEmpty()) {
                                        "Select chapters to download"
                                    } else {
                                        "Download ${selectedIndices.size} ${if (selectedIndices.size == 1) "chapter" else "chapters"}"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp)
                }
            }
            errorMessage != null || detail == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = errorMessage ?: "Novel not found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { fetch() },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
            else -> {
                val loaded = detail!!
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + 24.dp
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Header: Cover + Title + Author + Status
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            RemoteCoverImage(
                                url = loaded.coverUrl,
                                http = container.crawlerHttpClient,
                                contentDescription = loaded.title,
                                modifier = Modifier
                                    .width(104.dp)
                                    .aspectRatio(0.68f)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = loaded.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                if (!loaded.author.isNullOrBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = loaded.author,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textSecondary
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!loaded.status.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = palette.accentSoft
                                        ) {
                                            Text(
                                                text = loaded.status,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.accent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = palette.surfaceElevated
                                    ) {
                                        Text(
                                            text = "${loaded.chapters.size} chapters",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    // Synopsis
                    if (!loaded.synopsis.isNullOrBlank()) {
                        item {
                            Text(
                                text = loaded.synopsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { synopsisExpanded = !synopsisExpanded }
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (synopsisExpanded) "Show less" else "Read more",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                                modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded }
                            )
                            Spacer(Modifier.height(14.dp))
                        }
                    }

                    // Genres
                    if (loaded.genres.isNotEmpty()) {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                loaded.genres.take(8).forEach { genre ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.surface,
                                        border = BorderStroke(1.dp, palette.divider)
                                    ) {
                                        Text(
                                            text = genre,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }

                    // Quick selection controls
                    item {
                        Text(
                            text = "Chapters",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                SelectionChip("First 10") {
                                    selectedIndices = loaded.chapters.take(10).map { it.index }.toSet()
                                }
                            }
                            if (loaded.chapters.size > 10) {
                                item {
                                    SelectionChip("First 25") {
                                        selectedIndices = loaded.chapters.take(25).map { it.index }.toSet()
                                    }
                                }
                            }
                            if (loaded.chapters.size > 25) {
                                item {
                                    SelectionChip("First 50") {
                                        selectedIndices = loaded.chapters.take(50).map { it.index }.toSet()
                                    }
                                }
                            }
                            item {
                                SelectionChip("All (${loaded.chapters.size})") {
                                    selectedIndices = loaded.chapters.map { it.index }.toSet()
                                }
                            }
                            item {
                                SelectionChip("Clear") {
                                    selectedIndices = emptySet()
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = palette.divider)
                    }

                    // Chapter list
                    items(loaded.chapters, key = { it.index }) { chapter ->
                        val isSelected = chapter.index in selectedIndices
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIndices = if (isSelected) {
                                        selectedIndices - chapter.index
                                    } else {
                                        selectedIndices + chapter.index
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Outlined.CheckCircle
                                } else {
                                    Icons.Outlined.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (isSelected) palette.accent else palette.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isSelected) palette.textPrimary else palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionChip(label: String, onClick: () -> Unit) {
    val palette = LocalReaderPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
