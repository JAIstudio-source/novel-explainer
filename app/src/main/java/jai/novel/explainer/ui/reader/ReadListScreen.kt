package jai.novel.explainer.ui.reader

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
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.BookCardStats
import jai.novel.explainer.core.database.BookEntity
import jai.novel.explainer.core.database.BookFormat
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.ui.components.BookCoverImage
import jai.novel.explainer.ui.theme.LocalReaderPalette
import jai.novel.explainer.ui.theme.pressScale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadListScreen(
    container: AppContainer,
    onOpenBook: (String) -> Unit
) {
    val palette = LocalReaderPalette.current
    val books by container.database.bookDao().observeAll().collectAsState(initial = emptyList())

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = "Ready to Read",
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary
                        )
                        Text(
                            text = if (books.isEmpty()) "Import a novel from Library to begin"
                            else "${books.size} novel${if (books.size == 1) "" else "s"} on your shelf",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        if (books.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No novels ready yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Head to the Library tab and import an EPUB or text PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(books, key = { it.id }) { book ->
                    val stats by container.database.segmentDao()
                        .observeBookCardStats(book.id)
                        .collectAsState(initial = BookCardStats())
                    val readProgress = remember(book.id) {
                        container.readingProgressStore.getModeProgress(book.id, SegmentMode.READ_ALOUD)
                    }
                    val explainProgress = remember(book.id) {
                        container.readingProgressStore.getModeProgress(book.id, SegmentMode.EXPLAIN)
                    }
                    val bookmarkCount = remember(book.id) {
                        container.readingProgressStore.getBookmarks(book.id).size
                    }

                    ReadyBookRow(
                        book = book,
                        audioReadyPages = maxOf(stats.readAloudAudioPages, stats.explainAudioPages),
                        explainedPages = stats.explainedPages,
                        lastReadPage = readProgress?.page ?: explainProgress?.page ?: 1,
                        bookmarkCount = bookmarkCount,
                        onOpen = { onOpenBook(book.id) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadyBookRow(
    book: BookEntity,
    audioReadyPages: Int,
    explainedPages: Int,
    lastReadPage: Int,
    bookmarkCount: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val interaction = remember { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider),
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interaction, pressedScale = 0.98f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onOpen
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
                title = book.title,
                sourcePath = book.sourcePath,
                format = book.format,
                width = 58.dp,
                height = 82.dp,
                cornerRadius = 10.dp
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Text(
                    text = book.author ?: "Unknown Author",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusChip(
                        text = if (book.format == BookFormat.PDF_TEXT) "PDF" else "EPUB",
                        highlighted = false
                    )
                    StatusChip(
                        text = "p.$lastReadPage/${book.totalPages}",
                        highlighted = lastReadPage > 1
                    )
                    if (audioReadyPages > 0) {
                        StatusChip(
                            text = "$audioReadyPages audio",
                            highlighted = true
                        )
                    } else if (explainedPages > 0) {
                        StatusChip(
                            text = "$explainedPages exp",
                            highlighted = true
                        )
                    }
                    if (bookmarkCount > 0) {
                        Icon(
                            imageVector = Icons.Outlined.Bookmark,
                            contentDescription = "Bookmarked",
                            tint = palette.accent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(palette.accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Open novel",
                    tint = palette.background,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    highlighted: Boolean
) {
    val palette = LocalReaderPalette.current
    Box(
        modifier = Modifier
            .background(
                color = if (highlighted) palette.accentSoft else palette.surfaceElevated,
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = if (highlighted) palette.accent else palette.textMuted,
            maxLines = 1
        )
    }
}
