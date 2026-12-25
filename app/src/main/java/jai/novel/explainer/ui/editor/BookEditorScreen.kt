package jai.novel.explainer.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.data.importer.TextCleaner
import jai.novel.explainer.ui.theme.LocalReaderPalette
import kotlinx.coroutines.launch

/**
 * In-app EPUB / text editor: edit any paragraph inline, delete extra junk paragraphs or
 * whole chapters (e.g. credits, ads, translator notes), and save directly to Room.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookEditorScreen(
    bookId: String,
    container: AppContainer,
    onBack: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val book by container.database.bookDao().observeById(bookId).collectAsState(initial = null)
    val paragraphs by container.database.paragraphDao().observeByBook(bookId).collectAsState(initial = emptyList())

    var editingParagraph by remember { mutableStateOf<ParagraphEntity?>(null) }
    var editBuffer by remember { mutableStateOf("") }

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
                title = {
                    Column {
                        Text(
                            text = "Edit Book Text",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "${book?.title ?: ""} • ${paragraphs.size} paragraphs",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            scope.launch {
                                val junk = paragraphs.filter {
                                    it.text.isBlank() || it.text.length <= 2 || it.text.all { ch -> !ch.isLetterOrDigit() }
                                }
                                junk.forEach { container.database.paragraphDao().deleteById(it.id) }
                                val remaining = container.database.paragraphDao().countByBook(bookId)
                                container.database.bookDao().updateParagraphCount(bookId, remaining)
                                snackbarHostState.showSnackbar("Removed ${junk.size} empty/junk lines.")
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CleaningServices,
                            contentDescription = "Clean junk lines",
                            tint = palette.accent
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(paragraphs, key = { _, p -> p.id }) { idx, p ->
                val prev = paragraphs.getOrNull(idx - 1)
                if (prev == null || prev.chapterIndex != p.chapterIndex) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = p.chapterTitle ?: "Chapter ${p.chapterIndex + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    container.database.paragraphDao().deleteByChapter(bookId, p.chapterIndex)
                                    val remaining = container.database.paragraphDao().countByBook(bookId)
                                    container.database.bookDao().updateParagraphCount(bookId, remaining)
                                    snackbarHostState.showSnackbar("Deleted chapter \"${p.chapterTitle ?: p.chapterIndex + 1}\".")
                                }
                            }
                        ) {
                            Text("Delete Ch.", color = palette.danger, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${p.pageNumber} • P${p.globalIndex} (${p.wordCount}w)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textMuted
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        editingParagraph = p
                                        editBuffer = p.text
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Edit paragraph",
                                        tint = palette.accent
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            container.database.paragraphDao().deleteById(p.id)
                                            val remaining = container.database.paragraphDao().countByBook(bookId)
                                            container.database.bookDao().updateParagraphCount(bookId, remaining)
                                            snackbarHostState.showSnackbar("Deleted P${p.globalIndex}.")
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete paragraph",
                                        tint = palette.danger
                                    )
                                }
                            }
                        }
                        Text(
                            text = p.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    editingParagraph?.let { target ->
        AlertDialog(
            onDismissRequest = { editingParagraph = null },
            containerColor = palette.surface,
            title = { Text("Edit P${target.globalIndex} (Page ${target.pageNumber})", color = palette.textPrimary) },
            text = {
                OutlinedTextField(
                    value = editBuffer,
                    onValueChange = { editBuffer = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val cleaned = TextCleaner.cleanParagraph(editBuffer)
                            if (cleaned.isEmpty()) {
                                container.database.paragraphDao().deleteById(target.id)
                            } else {
                                container.database.paragraphDao().updateText(
                                    id = target.id,
                                    text = cleaned,
                                    wordCount = TextCleaner.countWords(cleaned)
                                )
                            }
                            val remaining = container.database.paragraphDao().countByBook(bookId)
                            container.database.bookDao().updateParagraphCount(bookId, remaining)
                            editingParagraph = null
                            snackbarHostState.showSnackbar("Saved changes to P${target.globalIndex}.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.surface
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingParagraph = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}
