package jai.novel.explainer.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import jai.novel.explainer.AppContainer
import jai.novel.explainer.core.database.BookFormat
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.ReaderThemeMode
import jai.novel.explainer.core.database.ReadingPositionEntity
import jai.novel.explainer.core.database.SegmentEntity
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.database.SegmentStatus
import jai.novel.explainer.core.prefs.ReaderSettings
import jai.novel.explainer.data.importer.TextCleaner
import jai.novel.explainer.data.tts.VoiceCatalog
import jai.novel.explainer.ui.theme.LocalReaderPalette
import jai.novel.explainer.ui.theme.MotionTokens
import jai.novel.explainer.ui.theme.ReaderFontChoice
import jai.novel.explainer.ui.theme.pressScale
import jai.novel.explainer.ui.theme.paletteFor
import jai.novel.explainer.work.BookPreparationProgress
import jai.novel.explainer.work.PrepPhase
import jai.novel.explainer.work.PreparationScheduler
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: String,
    container: AppContainer,
    onBack: () -> Unit,
    onEditBook: () -> Unit,
    onOpenStoryBible: (Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true } }

    // Default to Read Aloud (Story mode) and keep it first
    var activeMode by remember { mutableStateOf(SegmentMode.READ_ALOUD) }
    val book by container.database.bookDao().observeById(bookId).collectAsState(initial = null)
    val paragraphs by container.database.paragraphDao().observeByBook(bookId).collectAsState(initial = emptyList())
    val segments by container.database.segmentDao().observeByBook(bookId, activeMode).collectAsState(initial = emptyList())
    val totalModeAudioMs by container.database.segmentDao()
        .observeTotalAudioDurationMs(bookId, activeMode)
        .collectAsState(initial = 0L)
    val savedPosition by container.database.readingPositionDao().observe(bookId).collectAsState(initial = null)
    val settings by container.preferences.settingsFlow.collectAsState(initial = ReaderSettings())
    val playback by container.playerController.state.collectAsState()
    val realTimeState by container.realTimeTtsStreamer.state.collectAsState()
    val liveProgress by container.progressStore.observe(bookId).collectAsState(initial = null)
    val useRealTimeStream = activeMode == SegmentMode.READ_ALOUD &&
        settings.voiceEngineType == jai.novel.explainer.core.database.VoiceEngineType.KOKORO_ON_DEVICE
    val isStreamForThisBook = realTimeState.isActive && realTimeState.bookId == bookId

    var didRestoreBookmark by remember { mutableStateOf(false) }
    var isWaitingForNextAudio by remember { mutableStateOf(false) }
    var showOriginalPdf by remember { mutableStateOf(false) }
    var bookmarks by remember(bookId) {
        mutableStateOf(container.readingProgressStore.getBookmarks(bookId))
    }
    var chaptersSheetTab by remember { mutableStateOf(0) } // 0 = Chapters, 1 = Bookmarks
    var pendingRestoreMode by remember { mutableStateOf<SegmentMode?>(null) }

    val paragraphsByIndex = remember(paragraphs) {
        paragraphs.associateBy { it.globalIndex }
    }
    val segmentByParagraph = remember(segments) {
        buildMap<Int, SegmentEntity> {
            for (seg in segments) {
                val indices = runCatching {
                    json.decodeFromString<List<Int>>(seg.paragraphIndicesJson)
                }.getOrDefault(emptyList())
                for (i in indices) put(i, seg)
            }
        }
    }

    var selectedSegmentId by remember { mutableStateOf<String?>(null) }
    var explanationExpanded by remember { mutableStateOf(true) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showAudioControls by remember {
        mutableStateOf(playback.activeBookId == bookId && playback.activeSegmentId != null)
    }
    var showVoiceDownloadDialog by remember { mutableStateOf(false) }

    // Keep audio controls visible whenever returning to a book that has active audio
    LaunchedEffect(playback.activeBookId, playback.activeSegmentId, bookId) {
        if (playback.activeBookId == bookId && playback.activeSegmentId != null) {
            showAudioControls = true
        }
    }
    var sleepTimerMinutes by remember { mutableStateOf(0) }
    var autoScrollPaused by remember { mutableStateOf(false) }
    var isFullScreen by remember { mutableStateOf(false) }

    // Real in-Reader sleep timer
    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes > 0) {
            kotlinx.coroutines.delay(sleepTimerMinutes * 60_000L)
            container.playerController.pause()
            sleepTimerMinutes = 0
            snackbarHostState.showSnackbar("Sleep timer paused playback.")
        }
    }

    val activeFontFamily = remember(settings.readerFontId) {
        ReaderFontChoice.fromId(settings.readerFontId).fontFamily()
    }

    // Distinct chapter index for instant TOC drawer jumps (game-changer for 350+ page novels)
    val chapterEntries = remember(paragraphs) {
        paragraphs
            .groupBy { it.chapterIndex }
            .entries
            .sortedBy { it.key }
            .map { (chIdx, list) ->
                val first = list.first()
                Triple(
                    chIdx,
                    first.chapterTitle ?: "Chapter ${chIdx + 1}",
                    Triple(first.pageNumber, paragraphs.indexOfFirst { it.id == first.id }.coerceAtLeast(0), list.size)
                )
            }
    }

    // Hide/show Android system bars cleanly when toggling immersive full-screen mode
    val view = LocalView.current
    DisposableEffect(isFullScreen) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullScreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val activeSegment = remember(playback.activeSegmentId, selectedSegmentId, segments) {
        segments.firstOrNull { it.id == playback.activeSegmentId }
            ?: segments.firstOrNull { it.id == selectedSegmentId }
            ?: segments.firstOrNull()
    }

    // Surface any real-time TTS errors cleanly
    LaunchedEffect(realTimeState.error) {
        realTimeState.error?.let { err ->
            snackbarHostState.showSnackbar(err)
        }
    }
    // Stop real-time Read Aloud stream if switching to Explain mode
    LaunchedEffect(activeMode) {
        if (activeMode != SegmentMode.READ_ALOUD && realTimeState.isActive) {
            container.realTimeTtsStreamer.stop()
        }
    }

    val activeParagraphIndices = remember(activeSegment, isStreamForThisBook, realTimeState.activeParagraphGlobalIndex) {
        if (isStreamForThisBook && realTimeState.activeParagraphGlobalIndex >= 0) {
            setOf(realTimeState.activeParagraphGlobalIndex)
        } else {
            activeSegment?.let { seg ->
                runCatching { json.decodeFromString<List<Int>>(seg.paragraphIndicesJson) }
                    .getOrDefault(emptyList())
                    .toSet()
            } ?: emptySet()
        }
    }

    val listState = rememberLazyListState()

    // Restore saved reading & voice position once when opening the book (preferring per-mode store)
    LaunchedEffect(paragraphs.size, segments.size) {
        if (!didRestoreBookmark && paragraphs.isNotEmpty()) {
            val modeProgress = container.readingProgressStore.getModeProgress(bookId, activeMode)
            val targetPage = modeProgress?.page ?: savedPosition?.currentPage
            val targetSegId = modeProgress?.segmentId ?: savedPosition?.currentSegmentId
            val savedIdx = modeProgress?.scrollIndex ?: 0
            if (!targetSegId.isNullOrBlank()) {
                selectedSegmentId = targetSegId
            }
            if (activeMode == SegmentMode.READ_ALOUD) {
                val targetIdx = when {
                    savedIdx > 0 && savedIdx in paragraphs.indices -> savedIdx
                    targetPage != null && targetPage > 1 -> paragraphs.indexOfFirst { it.pageNumber >= targetPage }
                    else -> -1
                }
                if (targetIdx >= 0) {
                    listState.scrollToItem(targetIdx.coerceIn(0, paragraphs.lastIndex))
                }
                didRestoreBookmark = true
            } else if (segments.isNotEmpty()) {
                val targetIdx = when {
                    savedIdx > 0 && savedIdx in segments.indices -> savedIdx
                    !targetSegId.isNullOrBlank() -> segments.indexOfFirst { it.id == targetSegId }
                    targetPage != null && targetPage > 1 -> segments.indexOfFirst { it.pageNumber >= targetPage }
                    else -> -1
                }
                if (targetIdx >= 0) {
                    listState.scrollToItem(targetIdx.coerceIn(0, segments.lastIndex))
                }
                didRestoreBookmark = true
            }
        }
    }

    // Restore per-mode scroll & segment position whenever switching Read Aloud <-> Explain
    LaunchedEffect(pendingRestoreMode, paragraphs.size, segments.size) {
        val targetMode = pendingRestoreMode ?: return@LaunchedEffect
        if (targetMode != activeMode) return@LaunchedEffect
        val saved = container.readingProgressStore.getModeProgress(bookId, targetMode)
        if (targetMode == SegmentMode.EXPLAIN) {
            if (segments.isEmpty()) return@LaunchedEffect
            val targetIdx = when {
                saved != null && saved.scrollIndex > 0 && saved.scrollIndex in segments.indices -> saved.scrollIndex
                !saved?.segmentId.isNullOrBlank() -> segments.indexOfFirst { it.id == saved?.segmentId }
                saved != null -> segments.indexOfFirst { it.pageNumber >= saved.page }
                else -> -1
            }
            if (targetIdx >= 0) {
                selectedSegmentId = segments[targetIdx].id
                listState.scrollToItem(targetIdx)
            }
            pendingRestoreMode = null
        } else {
            if (paragraphs.isEmpty()) return@LaunchedEffect
            if (!saved?.segmentId.isNullOrBlank()) {
                selectedSegmentId = saved?.segmentId
            }
            val targetIdx = when {
                saved != null && saved.scrollIndex > 0 && saved.scrollIndex in paragraphs.indices -> saved.scrollIndex
                saved != null -> paragraphs.indexOfFirst { it.pageNumber >= saved.page }
                else -> -1
            }
            if (targetIdx >= 0) {
                listState.scrollToItem(targetIdx)
            }
            pendingRestoreMode = null
        }
    }

    // Live queue appending & auto-play: as soon as newly generated audio files arrive in Room,
    // either start playback immediately (first tap!) or append to the active ExoPlayer queue.
    val readySegments = remember(segments) {
        segments.filter { it.status == SegmentStatus.AUDIO_READY && !it.audioPath.isNullOrBlank() }
    }
    LaunchedEffect(readySegments.size, activeMode, book?.title, isWaitingForNextAudio) {
        if (readySegments.isNotEmpty() && (playback.isPlaying || playback.activeSegmentId != null || isWaitingForNextAudio)) {
            if (playback.activeSegmentId == null && isWaitingForNextAudio) {
                val resumeMs = if (savedPosition?.currentSegmentId == activeSegment?.id) {
                    savedPosition?.audioPositionMs ?: 0L
                } else 0L
                container.playerController.loadQueueAndPlay(
                    bookTitle = book?.title ?: "Novel",
                    segments = readySegments,
                    startSegmentId = activeSegment?.id ?: readySegments.first().id,
                    speed = settings.playbackSpeed,
                    startPositionMs = resumeMs
                )
                isWaitingForNextAudio = false
            } else {
                val shouldResume = isWaitingForNextAudio || playback.ended
                container.playerController.appendNewSegmentsAndAutoResume(
                    bookTitle = book?.title ?: "Novel",
                    readySegments = readySegments,
                    waitingToContinue = shouldResume
                )
                if (shouldResume) isWaitingForNextAudio = false
            }
        }
    }
    LaunchedEffect(playback.ended, readySegments.size, segments.size) {
        if (playback.ended && readySegments.size < segments.size) {
            isWaitingForNextAudio = true
        }
    }

    // Periodically save exact audio timestamp ONLY after initial/mode restore finishes
    LaunchedEffect(playback.isPlaying, playback.activeSegmentId, activeMode, didRestoreBookmark, pendingRestoreMode) {
        if (!didRestoreBookmark || pendingRestoreMode != null) return@LaunchedEffect
        if (playback.activeSegmentId != null && activeSegment != null) {
            container.readingProgressStore.saveModeProgress(
                bookId = bookId,
                mode = activeMode,
                page = activeSegment.pageNumber,
                segmentId = activeSegment.id,
                scrollIndex = listState.firstVisibleItemIndex,
                audioPositionMs = playback.positionMs
            )
            container.database.readingPositionDao().upsert(
                ReadingPositionEntity(
                    bookId = bookId,
                    currentPage = activeSegment.pageNumber,
                    currentSegmentId = activeSegment.id,
                    audioPositionMs = playback.positionMs,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    // Only pause auto-scroll when the USER physically drags — never when auto-scroll itself moves!
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                autoScrollPaused = true
            }
        }
    }

    // Fixed auto-scroll: check the BOTTOM of the active paragraph (offset + size > 70% viewport)
    // and anchor it smoothly at the top or 2nd-from-top so upcoming text is always visible!
    val activeSentenceIdx by remember(activeSegment?.id, playback.positionMs, playback.durationMs) {
        derivedStateOf {
            val text = if (activeMode == SegmentMode.EXPLAIN) {
                activeSegment?.explanation
            } else {
                paragraphs.firstOrNull { it.globalIndex in activeParagraphIndices }?.text
            } ?: return@derivedStateOf -1
            val span = SentenceSplitter.activeSentenceAt(text, playback.positionMs, playback.durationMs)
            span?.start ?: -1
        }
    }

    // Top-anchored auto-scroll: always brings the active paragraph or explanation card cleanly
    // to the TOP (1st visible position) whenever its top edge drops below 25% of the viewport
    // or scrolls out above 0. Never leaves active text stranded at the bottom of the screen!
    LaunchedEffect(activeSegment?.id, activeSentenceIdx, paragraphs.size, segments.size, activeMode) {
        if (!autoScrollPaused && activeSegment != null) {
            if (activeMode == SegmentMode.EXPLAIN && segments.isNotEmpty()) {
                val targetIndex = segments.indexOfFirst { it.id == activeSegment.id }
                if (targetIndex >= 0) {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val targetVisible = visible.firstOrNull { it.index == targetIndex }
                    val viewportHeight = (listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset)
                    val needsScroll = targetVisible == null ||
                        targetVisible.offset < 0 ||
                        targetVisible.offset > (viewportHeight * 0.25f)
                    if (needsScroll) {
                        listState.animateScrollToItem(index = targetIndex, scrollOffset = -24)
                    }
                }
            } else if (activeParagraphIndices.isNotEmpty() && paragraphs.isNotEmpty()) {
                val targetIndex = paragraphs.indexOfFirst { it.globalIndex in activeParagraphIndices }
                if (targetIndex >= 0) {
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val targetVisible = visible.firstOrNull { it.index == targetIndex }
                    val viewportHeight = (listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset)
                    val needsScroll = targetVisible == null ||
                        targetVisible.offset < 0 ||
                        targetVisible.offset > (viewportHeight * 0.25f)
                    if (needsScroll) {
                        listState.animateScrollToItem(index = targetIndex, scrollOffset = -24)
                    }
                }
            }
        }
        // Persist reading position only when segment/page changes (not on every sentence tick!)
    }

    // Never overwrite saved progress before restore finishes!
    LaunchedEffect(activeSegment?.id, activeMode, didRestoreBookmark, pendingRestoreMode) {
        if (!didRestoreBookmark || pendingRestoreMode != null) return@LaunchedEffect
        if (activeSegment != null && book != null && playback.activeSegmentId != null) {
            container.readingProgressStore.saveModeProgress(
                bookId = bookId,
                mode = activeMode,
                page = activeSegment.pageNumber,
                segmentId = activeSegment.id,
                scrollIndex = listState.firstVisibleItemIndex,
                audioPositionMs = playback.positionMs
            )
            container.database.readingPositionDao().upsert(
                ReadingPositionEntity(
                    bookId = bookId,
                    currentPage = activeSegment.pageNumber,
                    currentSegmentId = activeSegment.id,
                    audioPositionMs = playback.positionMs,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    // Pre-warm on-device TTS engine silently when opening Reader so tapping Play has 0 model-load delay
    LaunchedEffect(bookId, settings.voiceEngineType, settings.kokoroModelId, settings.kokoroVoiceId) {
        if (settings.voiceEngineType == jai.novel.explainer.core.database.VoiceEngineType.KOKORO_ON_DEVICE &&
            container.kokoroModelManager.isModelReady(settings.kokoroModelId)
        ) {
            container.sherpaLocalEngine.warmUp()
        }
    }

    // Auto-scroll smoothly for real-time sentence streaming too
    LaunchedEffect(isStreamForThisBook, realTimeState.activeParagraphGlobalIndex, realTimeState.activeSentenceSpan) {
        if (isStreamForThisBook && !autoScrollPaused && realTimeState.activeParagraphGlobalIndex >= 0) {
            val targetIndex = paragraphs.indexOfFirst { it.globalIndex == realTimeState.activeParagraphGlobalIndex }
            if (targetIndex >= 0) {
                val visible = listState.layoutInfo.visibleItemsInfo
                val targetVisible = visible.firstOrNull { it.index == targetIndex }
                val viewportHeight = (listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset)
                val needsScroll = targetVisible == null ||
                    targetVisible.offset < 0 ||
                    targetVisible.offset > (viewportHeight * 0.30f)
                if (needsScroll) {
                    listState.animateScrollToItem(index = targetIndex, scrollOffset = -24)
                }
            }
        }
    }

    val currentVisiblePage by remember(activeMode, paragraphs, segments) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            if (activeMode == SegmentMode.EXPLAIN) {
                segments.getOrNull(first)?.pageNumber ?: activeSegment?.pageNumber ?: 1
            } else {
                paragraphs.getOrNull(first)?.pageNumber ?: activeSegment?.pageNumber ?: 1
            }
        }
    }

    // Persist exact scroll position when leaving the Reader screen
    DisposableEffect(bookId, activeMode) {
        onDispose {
            if (didRestoreBookmark && pendingRestoreMode == null && paragraphs.isNotEmpty()) {
                container.readingProgressStore.saveModeProgress(
                    bookId = bookId,
                    mode = activeMode,
                    page = currentVisiblePage,
                    segmentId = activeSegment?.id,
                    scrollIndex = listState.firstVisibleItemIndex,
                    audioPositionMs = playback.positionMs
                )
            }
        }
    }

    // Also save silently whenever the user scrolls to a new page after restore completes
    LaunchedEffect(currentVisiblePage, activeMode, didRestoreBookmark, pendingRestoreMode) {
        if (!didRestoreBookmark || pendingRestoreMode != null) return@LaunchedEffect
        if (paragraphs.isNotEmpty()) {
            container.readingProgressStore.saveModeProgress(
                bookId = bookId,
                mode = activeMode,
                page = currentVisiblePage,
                segmentId = activeSegment?.id,
                scrollIndex = listState.firstVisibleItemIndex,
                audioPositionMs = playback.positionMs
            )
        }
    }

    // Only show "Back to voice" when audio is actually PLAYING and user dragged away
    val showBackToVoicePill = playback.isPlaying && autoScrollPaused && activeParagraphIndices.isNotEmpty()

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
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
                                text = book?.title ?: "Reader",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = palette.textPrimary
                            )
                            val audioLabel = if (totalModeAudioMs > 0L) {
                                val totalSec = totalModeAudioMs / 1000L
                                val h = totalSec / 3600L
                                val m = (totalSec % 3600L) / 60L
                                val s = totalSec % 60L
                                " • " + if (h > 0L) "${h}h ${m}m" else if (m > 0L) "${m}m ${s}s" else "${s}s"
                            } else ""
                            Text(
                                text = "Page $currentVisiblePage of ${book?.totalPages ?: 1}$audioLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textMuted
                            )
                        }
                    },
                    actions = {
                        val isBookmarked = bookmarks.any { it.page == currentVisiblePage }
                        IconButton(
                            onClick = {
                                val chapterLabel = paragraphs.firstOrNull { it.pageNumber == currentVisiblePage }
                                    ?.chapterTitle?.takeIf { it.isNotBlank() }
                                    ?: "Page $currentVisiblePage"
                                val (added, updated) = container.readingProgressStore.toggleBookmark(
                                    bookId = bookId,
                                    page = currentVisiblePage,
                                    mode = activeMode,
                                    label = chapterLabel,
                                    segmentId = activeSegment?.id
                                )
                                bookmarks = updated
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (added) "Saved bookmark on page $currentVisiblePage (Chapters → Bookmarks)"
                                        else "Removed bookmark on page $currentVisiblePage."
                                    )
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Bookmark position",
                                tint = if (isBookmarked) palette.accent else palette.textPrimary
                            )
                        }
                        if (book?.format == BookFormat.PDF_TEXT && !book?.sourcePath.isNullOrBlank()) {
                            IconButton(onClick = { showOriginalPdf = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.PictureAsPdf,
                                    contentDescription = "Original PDF page",
                                    tint = palette.textPrimary
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .navigationBarsPadding()
            ) {
                // Audio controls stay visible once opened (stopping/pausing audio does NOT hide them immediately)
                AnimatedVisibility(
                    visible = showAudioControls,
                    enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = palette.divider)
                        val effectivePlaying = if (useRealTimeStream) (isStreamForThisBook && realTimeState.isPlaying) else playback.isPlaying
                        val effectiveBuffering = if (useRealTimeStream) {
                            isStreamForThisBook && realTimeState.isBuffering
                        } else {
                            isWaitingForNextAudio && !playback.isPlaying && (liveProgress?.isActive == true)
                        }
                        val effectiveHasAudio = if (useRealTimeStream) {
                            paragraphs.isNotEmpty()
                        } else {
                            segments.any { it.status == SegmentStatus.AUDIO_READY && !it.audioPath.isNullOrBlank() }
                        }
                        val effectiveSpeed = if (useRealTimeStream) realTimeState.speed else playback.speed
                        val effectiveProgress = if (useRealTimeStream) {
                            if (isStreamForThisBook && paragraphs.isNotEmpty()) {
                                val pIdx = paragraphs.indexOfFirst { it.globalIndex == realTimeState.activeParagraphGlobalIndex }.coerceAtLeast(0)
                                pIdx.toFloat() / paragraphs.size.toFloat()
                            } else 0f
                        } else if (playback.durationMs > 0L) {
                            playback.positionMs.toFloat() / playback.durationMs
                        } else 0f

                        SlimPlayerBar(
                            isPlaying = effectivePlaying,
                            isBuffering = effectiveBuffering,
                            hasAudio = effectiveHasAudio,
                            speed = effectiveSpeed,
                            progress = effectiveProgress,
                            onRewind5s = {
                                if (useRealTimeStream) container.realTimeTtsStreamer.previousParagraph()
                                else container.playerController.seekBy(-5_000L)
                            },
                            onForward5s = {
                                if (useRealTimeStream) container.realTimeTtsStreamer.nextParagraph()
                                else container.playerController.seekBy(5_000L)
                            },
                            onPrevious = {
                                if (useRealTimeStream) {
                                    container.realTimeTtsStreamer.previousParagraph()
                                    autoScrollPaused = false
                                } else if (!playback.isPlaying && activeSegment != null) {
                                    val idx = segments.indexOfFirst { it.id == activeSegment.id }
                                    if (idx > 0) selectedSegmentId = segments[idx - 1].id
                                    autoScrollPaused = false
                                } else {
                                    container.playerController.previous()
                                }
                            },
                            onPlayPause = {
                                showAudioControls = true
                                if (useRealTimeStream) {
                                    val needsOnDeviceModel = container.kokoroModelManager.getInstalledModelIds().isEmpty()
                                    if (needsOnDeviceModel) {
                                        showVoiceDownloadDialog = true
                                    } else if (isStreamForThisBook) {
                                        container.realTimeTtsStreamer.togglePlayPause()
                                    } else {
                                        container.playerController.pause()
                                        autoScrollPaused = false
                                        val startIdx = listState.firstVisibleItemIndex.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
                                        container.realTimeTtsStreamer.start(
                                            bookId = bookId,
                                            paragraphs = paragraphs,
                                            startListIndex = startIdx,
                                            speed = settings.playbackSpeed
                                        )
                                    }
                                } else {
                                    val readySegments = segments.filter { it.status == SegmentStatus.AUDIO_READY && !it.audioPath.isNullOrBlank() }
                                    if (readySegments.isEmpty()) {
                                        val needsOnDeviceModel = settings.voiceEngineType == jai.novel.explainer.core.database.VoiceEngineType.KOKORO_ON_DEVICE &&
                                            container.kokoroModelManager.getInstalledModelIds().isEmpty()
                                        if (needsOnDeviceModel) {
                                            showVoiceDownloadDialog = true
                                        } else {
                                            isWaitingForNextAudio = true
                                            PreparationScheduler.enqueueBookPreparation(context, bookId)
                                        }
                                    } else if (playback.activeSegmentId !in readySegments.map { it.id }) {
                                        val resumeMs = if (savedPosition?.currentSegmentId == activeSegment?.id) {
                                            savedPosition?.audioPositionMs ?: 0L
                                        } else 0L
                                        container.playerController.loadQueueAndPlay(
                                            bookTitle = book?.title ?: "Novel",
                                            segments = readySegments,
                                            startSegmentId = activeSegment?.id,
                                            speed = settings.playbackSpeed,
                                            startPositionMs = resumeMs
                                        )
                                    } else {
                                        container.playerController.togglePlayPause()
                                    }
                                }
                            },
                            onNext = {
                                if (useRealTimeStream) {
                                    container.realTimeTtsStreamer.nextParagraph()
                                    autoScrollPaused = false
                                } else if (!playback.isPlaying && activeSegment != null) {
                                    val idx = segments.indexOfFirst { it.id == activeSegment.id }
                                    if (idx in 0 until segments.lastIndex) selectedSegmentId = segments[idx + 1].id
                                    autoScrollPaused = false
                                } else {
                                    container.playerController.next()
                                }
                            },
                            onSelectSpeed = { newSpeed ->
                                if (useRealTimeStream) {
                                    container.realTimeTtsStreamer.setSpeed(newSpeed)
                                } else {
                                    container.playerController.setSpeed(newSpeed)
                                }
                                scope.launch { container.preferences.setPlaybackSpeed(newSpeed) }
                            }
                        )
                    }
                }

                // Clean, minimal reading scrubber (hidden while audio controls are open)
                HorizontalDivider(color = palette.divider)
                val totalPagesSafe = (book?.totalPages ?: 1).coerceAtLeast(1)
                val pct = ((currentVisiblePage.toFloat() / totalPagesSafe) * 100f).toInt().coerceIn(0, 100)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    AnimatedVisibility(
                        visible = !showAudioControls,
                        enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$currentVisiblePage / $totalPagesSafe",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted
                                )
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted
                                )
                            }
                            Slider(
                                value = currentVisiblePage.toFloat().coerceIn(1f, totalPagesSafe.toFloat()),
                                onValueChange = { target ->
                                    val targetPage = target.toInt().coerceIn(1, totalPagesSafe)
                                    val targetIdx = paragraphs.indexOfFirst { it.pageNumber >= targetPage }
                                    if (targetIdx >= 0) {
                                        scope.launch { listState.scrollToItem(targetIdx) }
                                    }
                                },
                                valueRange = 1f..totalPagesSafe.toFloat().coerceAtLeast(2f),
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.accent,
                                    activeTrackColor = palette.accent,
                                    inactiveTrackColor = palette.surfaceElevated
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderBottomAction(
                            icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                            label = "Chapters",
                            active = false,
                            onClick = { showChaptersSheet = true }
                        )
                        ReaderBottomAction(
                            icon = Icons.Outlined.Headphones,
                            label = "Audio",
                            active = showAudioControls || playback.isPlaying || (isStreamForThisBook && realTimeState.isPlaying),
                            onClick = {
                                val opening = !showAudioControls
                                showAudioControls = opening
                                if (opening) {
                                    if (useRealTimeStream) {
                                        val needsOnDeviceModel = container.kokoroModelManager.getInstalledModelIds().isEmpty()
                                        if (needsOnDeviceModel) {
                                            showVoiceDownloadDialog = true
                                        } else if (!isStreamForThisBook && paragraphs.isNotEmpty()) {
                                            container.playerController.pause()
                                            autoScrollPaused = false
                                            val startIdx = listState.firstVisibleItemIndex.coerceIn(0, paragraphs.lastIndex)
                                            container.realTimeTtsStreamer.start(
                                                bookId = bookId,
                                                paragraphs = paragraphs,
                                                startListIndex = startIdx,
                                                speed = settings.playbackSpeed
                                            )
                                        }
                                    } else if (readySegments.isEmpty() && liveProgress?.isActive != true) {
                                        val needsOnDeviceModel = settings.voiceEngineType == jai.novel.explainer.core.database.VoiceEngineType.KOKORO_ON_DEVICE &&
                                            container.kokoroModelManager.getInstalledModelIds().isEmpty()
                                        if (needsOnDeviceModel) {
                                            showVoiceDownloadDialog = true
                                        } else {
                                            isWaitingForNextAudio = true
                                            PreparationScheduler.enqueueBookPreparation(context, bookId)
                                        }
                                    }
                                }
                            }
                        )
                        ReaderBottomAction(
                            icon = Icons.Outlined.Fullscreen,
                            label = "Focus",
                            active = false,
                            onClick = { isFullScreen = true }
                        )
                        ReaderBottomAction(
                            icon = Icons.Outlined.TextFields,
                            label = "Display",
                            active = false,
                            onClick = { showAppearanceSheet = true }
                        )
                    }
                }
            }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sleek Explain | Read Aloud mode toggle (hidden in full-screen reading)
                AnimatedVisibility(
                    visible = !isFullScreen,
                    enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        SegmentMode.READ_ALOUD to "Read Aloud",
                        SegmentMode.EXPLAIN to "Explain"
                    ).forEach { (mode, label) ->
                        val selected = activeMode == mode
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) palette.surface else Color.Transparent,
                            shadowElevation = if (selected) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    if (activeMode != mode) {
                                        // Save current mode's exact position (including scroll index) BEFORE switching
                                        container.readingProgressStore.saveModeProgress(
                                            bookId = bookId,
                                            mode = activeMode,
                                            page = currentVisiblePage,
                                            segmentId = activeSegment?.id,
                                            scrollIndex = listState.firstVisibleItemIndex,
                                            audioPositionMs = playback.positionMs
                                        )
                                        container.playerController.clearAndStop()
                                        val savedTarget = container.readingProgressStore.getModeProgress(bookId, mode)
                                        selectedSegmentId = savedTarget?.segmentId
                                        pendingRestoreMode = mode
                                        activeMode = mode
                                        autoScrollPaused = false
                                    }
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.accent else palette.textSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                if (activeMode == SegmentMode.EXPLAIN && segments.isEmpty()) {
                    // Clean empty state when no explanations have been generated yet
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 36.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "No explanations yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Tap below to build the Story Bible and generate spoiler-free explanations for this book. Read Aloud is always available on the first tab.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        PreparationScheduler.enqueueBookPreparation(context, bookId)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Started building Story Bible & explanations…")
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = palette.surface
                                    )
                                ) {
                                    Text("Generate Explanations")
                                }
                            }
                        }
                    }
                } else if (activeMode == SegmentMode.EXPLAIN) {
                    // Dedicated Explanation Feed: shows the COMPLETE explanation separately from the story,
                    // with sentence-level highlighting and optional "View story" peek per card.
                    itemsIndexed(
                        items = segments,
                        key = { _, seg -> seg.id }
                    ) { idx, seg ->
                        val prev = segments.getOrNull(idx - 1)
                        if (prev == null || prev.pageNumber != seg.pageNumber) {
                            PageBreakDivider(pageNumber = seg.pageNumber)
                        }
                        val isSegActive = activeSegment?.id == seg.id
                        val linkedIndices = remember(seg.paragraphIndicesJson) {
                            runCatching { json.decodeFromString<List<Int>>(seg.paragraphIndicesJson) }
                                .getOrDefault(emptyList())
                        }
                        val storySnippet = remember(linkedIndices, paragraphsByIndex) {
                            linkedIndices.mapNotNull { paragraphsByIndex[it] }
                                .joinToString("\n\n") { "P${it.globalIndex} ${it.text}" }
                        }
                        val activeSentenceSpan = if (isSegActive) {
                            SentenceSplitter.activeSentenceAt(
                                paragraph = seg.explanation,
                                positionMs = playback.positionMs,
                                durationMs = playback.durationMs
                            )
                        } else null

                        ExplanationFeedCard(
                            segment = seg,
                            paragraphIndices = linkedIndices,
                            storyText = storySnippet,
                            isActive = isSegActive,
                            sentenceHighlight = activeSentenceSpan,
                            fontSizeSp = settings.fontSizeSp,
                            lineSpacingMultiplier = settings.lineSpacingMultiplier,
                            fontFamily = activeFontFamily,
                            onLongPress = { isFullScreen = !isFullScreen },
                            onTap = {
                                if (isFullScreen) {
                                    isFullScreen = false
                                    return@ExplanationFeedCard
                                }
                                selectedSegmentId = seg.id
                                autoScrollPaused = false
                                val jumped = container.playerController.jumpToSegment(seg.id)
                                if (!jumped && seg.status == SegmentStatus.AUDIO_READY) {
                                    container.playerController.loadQueueAndPlay(
                                        bookTitle = book?.title ?: "Novel",
                                        segments = segments,
                                        startSegmentId = seg.id,
                                        speed = settings.playbackSpeed
                                    )
                                }
                            }
                        )
                    }
                } else {
                itemsIndexed(
                    items = paragraphs,
                    key = { _, p -> p.id },
                    contentType = { _, _ -> "paragraph" }
                ) { idx, paragraph ->
                    val prev = paragraphs.getOrNull(idx - 1)
                    if (prev == null || prev.chapterIndex != paragraph.chapterIndex) {
                        ChapterHeading(title = paragraph.chapterTitle ?: "Chapter ${paragraph.chapterIndex + 1}")
                    } else if (prev.pageNumber != paragraph.pageNumber) {
                        PageBreakDivider(pageNumber = paragraph.pageNumber)
                    }

                    val isActive = paragraph.globalIndex in activeParagraphIndices
                    val linkedSegment = segmentByParagraph[paragraph.globalIndex]
                    val activeSentenceSpan = if (activeMode == SegmentMode.READ_ALOUD && isActive) {
                        if (isStreamForThisBook && paragraph.globalIndex == realTimeState.activeParagraphGlobalIndex) {
                            realTimeState.activeSentenceSpan
                        } else {
                            SentenceSplitter.activeSentenceAt(
                                paragraph = paragraph.text,
                                positionMs = playback.positionMs,
                                durationMs = playback.durationMs
                            )
                        }
                    } else null

                    val isHiddenBoilerplate = TextCleaner.isBoilerplateParagraph(paragraph.text) ||
                        TextCleaner.isTitleDuplicate(
                            text = paragraph.text,
                            bookTitle = book?.title,
                            chapterTitle = paragraph.chapterTitle
                        )
                    if (!isHiddenBoilerplate) {
                        HighlightedParagraphRow(
                            paragraph = paragraph,
                            isHighlighted = isActive && activeMode == SegmentMode.EXPLAIN,
                            sentenceHighlight = activeSentenceSpan,
                            hasExplanation = linkedSegment != null,
                            fontSizeSp = settings.fontSizeSp,
                            lineSpacingMultiplier = settings.lineSpacingMultiplier,
                            fontFamily = activeFontFamily,
                            onLongPress = { isFullScreen = !isFullScreen },
                            onTap = {
                                if (isFullScreen) {
                                    isFullScreen = false
                                    return@HighlightedParagraphRow
                                }
                                if (linkedSegment != null) {
                                    selectedSegmentId = linkedSegment.id
                                    autoScrollPaused = false
                                    explanationExpanded = true
                                    val jumped = container.playerController.jumpToSegment(linkedSegment.id)
                                    if (!jumped && linkedSegment.status == SegmentStatus.AUDIO_READY) {
                                        container.playerController.loadQueueAndPlay(
                                            bookTitle = book?.title ?: "Novel",
                                            segments = segments,
                                            startSegmentId = linkedSegment.id,
                                            speed = settings.playbackSpeed
                                        )
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (activeMode == SegmentMode.READ_ALOUD) {
                                                "Page ${paragraph.pageNumber} has no voiceover yet. Tap Play or Library → Story Audio."
                                            } else {
                                                "Page ${paragraph.pageNumber} has no explanation yet."
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
                }

                item { Spacer(modifier = Modifier.height(56.dp)) }
                }
            }

            // Fast vertical scroll sidebar with floating Page bubble (for 350+ page novels)
            val totalListItems = if (activeMode == SegmentMode.EXPLAIN) segments.size else paragraphs.size
            if (!isFullScreen && totalListItems > 8) {
                ReaderFastScrollbar(
                    listState = listState,
                    totalItems = totalListItems,
                    currentPage = currentVisiblePage,
                    totalPages = book?.totalPages ?: 1,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(top = 54.dp, bottom = 16.dp, end = 2.dp)
                )
            }

            // Floating subtle exit full-screen pill (top right when immersed)
            AnimatedVisibility(
                visible = isFullScreen,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.surface.copy(alpha = 0.72f),
                    modifier = Modifier.clickable { isFullScreen = false }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FullscreenExit,
                        contentDescription = "Exit full screen",
                        tint = palette.textSecondary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
            }

            // Floating "Back to voice" pill when user scrolled manually away from active paragraph
            androidx.compose.animation.AnimatedVisibility(
                visible = showBackToVoicePill,
                enter = fadeIn(tween(180)) + expandVertically(),
                exit = fadeOut(tween(150)) + shrinkVertically(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.accent,
                    shadowElevation = 4.dp,
                    modifier = Modifier.clickable {
                        autoScrollPaused = false
                        scope.launch {
                            val targetIndex = paragraphs.indexOfFirst { it.globalIndex in activeParagraphIndices }
                            if (targetIndex >= 0) {
                                listState.animateScrollToItem((targetIndex - 1).coerceAtLeast(0))
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = palette.surface,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Back to voice",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.surface
                        )
                    }
                }
            }
        }
    }

    if (showChaptersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChaptersSheet = false },
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chapters",
                        style = MaterialTheme.typography.headlineSmall,
                        color = palette.textPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            showChaptersSheet = false
                            scope.launch {
                                PreparationScheduler.prioritizePage(
                                    context = context,
                                    db = container.database,
                                    bookId = bookId,
                                    startPage = currentVisiblePage,
                                    endPage = (currentVisiblePage + 2).coerceAtMost(book?.totalPages ?: currentVisiblePage)
                                )
                                snackbarHostState.showSnackbar("Prioritized page $currentVisiblePage for explanation.")
                            }
                        }) {
                            Text("Explain p.$currentVisiblePage", color = palette.accent, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = {
                            showChaptersSheet = false
                            onOpenStoryBible(currentVisiblePage)
                        }) {
                            Text("Bible", color = palette.accent, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = {
                            showChaptersSheet = false
                            onEditBook()
                        }) {
                            Text("Edit", color = palette.accent, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        0 to "Chapters (${chapterEntries.size})",
                        1 to "Bookmarks (${bookmarks.size})"
                    ).forEach { (tabIdx, label) ->
                        val selected = chaptersSheetTab == tabIdx
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) palette.surface else Color.Transparent,
                            shadowElevation = if (selected) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { chaptersSheetTab = tabIdx }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.accent else palette.textSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (chaptersSheetTab == 1) {
                    if (bookmarks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Outlined.BookmarkBorder,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No bookmarks yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Tap the bookmark icon at the top while reading to save a page.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            itemsIndexed(bookmarks, key = { _, bm -> "bm_${bm.page}" }) { _, bm ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            showChaptersSheet = false
                                            autoScrollPaused = true
                                            val targetMode = runCatching { SegmentMode.valueOf(bm.mode) }
                                                .getOrDefault(activeMode)
                                            scope.launch {
                                                if (activeMode != targetMode) {
                                                    container.readingProgressStore.saveModeProgress(
                                                        bookId = bookId,
                                                        mode = activeMode,
                                                        page = currentVisiblePage,
                                                        segmentId = activeSegment?.id,
                                                        scrollIndex = listState.firstVisibleItemIndex,
                                                        audioPositionMs = playback.positionMs
                                                    )
                                                    container.readingProgressStore.saveModeProgress(
                                                        bookId = bookId,
                                                        mode = targetMode,
                                                        page = bm.page,
                                                        segmentId = bm.segmentId,
                                                        scrollIndex = -1,
                                                        audioPositionMs = 0L
                                                    )
                                                    container.playerController.clearAndStop()
                                                    pendingRestoreMode = targetMode
                                                    activeMode = targetMode
                                                } else if (activeMode == SegmentMode.READ_ALOUD) {
                                                    val idx = paragraphs.indexOfFirst { it.pageNumber >= bm.page }
                                                    if (idx >= 0) listState.scrollToItem(idx)
                                                } else {
                                                    val idx = segments.indexOfFirst { it.pageNumber >= bm.page }
                                                    if (idx >= 0) {
                                                        selectedSegmentId = segments[idx].id
                                                        listState.scrollToItem(idx)
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Bookmark,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = bm.label,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = palette.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Page ${bm.page} • ${if (bm.mode == SegmentMode.EXPLAIN.name) "Explain" else "Read Aloud"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.textMuted
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            bookmarks = container.readingProgressStore.removeBookmark(bookId, bm.page)
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete bookmark",
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(chapterEntries, key = { _, item -> item.first }) { _, entry ->
                        val (_, title, meta) = entry
                        val (startPage, firstIdx, paraCount) = meta
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    showChaptersSheet = false
                                    autoScrollPaused = true
                                    scope.launch {
                                        if (activeMode == SegmentMode.READ_ALOUD) {
                                            listState.scrollToItem(firstIdx)
                                        } else {
                                            val segIdx = segments.indexOfFirst { it.pageNumber >= startPage }.coerceAtLeast(0)
                                            if (segments.isNotEmpty()) listState.scrollToItem(segIdx)
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$paraCount paragraphs",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textMuted
                                )
                            }
                            Text(
                                text = "p.$startPage",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    if (showVoiceDownloadDialog) {
        VoiceModelDownloadDialog(
            container = container,
            onDismiss = { showVoiceDownloadDialog = false },
            onModelReady = { _ ->
                showVoiceDownloadDialog = false
                if (useRealTimeStream && paragraphs.isNotEmpty()) {
                    autoScrollPaused = false
                    val startIdx = listState.firstVisibleItemIndex.coerceIn(0, paragraphs.lastIndex)
                    container.realTimeTtsStreamer.start(
                        bookId = bookId,
                        paragraphs = paragraphs,
                        startListIndex = startIdx,
                        speed = settings.playbackSpeed
                    )
                } else {
                    isWaitingForNextAudio = true
                    PreparationScheduler.enqueueBookPreparation(context, bookId)
                }
            }
        )
    }

    if (showOriginalPdf) {
        val pdfPath = book?.sourcePath
        if (!pdfPath.isNullOrBlank()) {
            PdfOriginalPageDialog(
                sourcePath = pdfPath,
                initialPage = currentVisiblePage,
                onDismiss = { showOriginalPdf = false }
            )
        }
    }

    if (showAudioSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAudioSheet = false },
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Voice & Sleep Timer",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.textPrimary
                )

                // Sleep timer chips
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (sleepTimerMinutes > 0) "Sleep timer (stops in ${sleepTimerMinutes}m)" else "Sleep timer",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                            val selected = sleepTimerMinutes == mins
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) palette.accent else palette.surfaceElevated,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        sleepTimerMinutes = mins
                                        if (mins > 0) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Sleep timer set for $mins minutes.")
                                            }
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) palette.surface else palette.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick voice picker shortcut (only for models with multiple voices)
                val supportsMultiVoice = jai.novel.explainer.data.tts.VoiceCatalog.supportsMultipleVoices(settings.kokoroModelId)
                if (supportsMultiVoice) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isSupertonic = jai.novel.explainer.data.tts.VoiceCatalog.isSupertonicModel(settings.kokoroModelId)
                        val availableVoices = jai.novel.explainer.data.tts.VoiceCatalog.voicesForModel(settings.kokoroModelId)
                        val activeVoiceId = if (isSupertonic) settings.supertonicVoiceId else settings.kokoroVoiceId
                        Text(
                            text = if (isSupertonic) "Narrator voice (Supertonic 3)" else "Narrator voice (Kokoro)",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary
                        )
                        LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            itemsIndexed(availableVoices, key = { _, v -> v.id }) { _, voice ->
                                val selected = activeVoiceId.equals(voice.id, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) palette.accentSoft else Color.Transparent)
                                        .clickable {
                                            scope.launch {
                                                if (isSupertonic) container.preferences.setSupertonicVoice(voice.id)
                                                else container.preferences.setKokoroVoice(voice.id)
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${voice.displayName} (${voice.accent} • ${voice.gender})",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (selected) palette.accent else palette.textPrimary
                                    )
                                    Text(
                                        text = voice.style,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textMuted
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "${jai.novel.explainer.data.tts.VoiceCatalog.modelById(settings.kokoroModelId).displayName} uses a single fixed voice.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showAppearanceSheet) {
        val appearanceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAppearanceSheet = false },
            sheetState = appearanceSheetState,
            containerColor = palette.surface
        ) {
            AppearanceControls(
                settings = settings,
                onThemeChange = { mode -> scope.launch { container.preferences.setThemeMode(mode) } },
                onFontSizeChange = { size -> scope.launch { container.preferences.setFontSize(size) } },
                onLineSpacingChange = { mult -> scope.launch { container.preferences.setLineSpacing(mult) } },
                onFontChoice = { choice -> scope.launch { container.preferences.setReaderFont(choice.id) } },
                onOpenAudioSheet = {
                    showAppearanceSheet = false
                    showAudioSheet = true
                }
            )
        }
    }
}

@Composable
private fun ChapterHeading(title: String) {
    val palette = LocalReaderPalette.current
    Column(modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) {
        Text(
            text = title,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            color = palette.textPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(modifier = Modifier.width(48.dp), thickness = 2.dp, color = palette.accent)
    }
}

@Composable
private fun PageBreakDivider(pageNumber: Int) {
    val palette = LocalReaderPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = palette.divider)
        Text(
            text = "PAGE $pageNumber",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textMuted
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = palette.divider)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExplanationFeedCard(
    segment: SegmentEntity,
    paragraphIndices: List<Int>,
    storyText: String,
    isActive: Boolean,
    sentenceHighlight: TextSpanRange?,
    fontSizeSp: Float,
    lineSpacingMultiplier: Float,
    fontFamily: FontFamily,
    onLongPress: () -> Unit,
    onTap: () -> Unit
) {
    val palette = LocalReaderPalette.current
    var showStoryPeek by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (isActive) palette.accent else palette.divider,
        animationSpec = tween(250),
        label = "explainCardBorder"
    )
    val annotatedExplanation = remember(segment.explanation, sentenceHighlight, palette.highlightFill, palette.textPrimary) {
        buildAnnotatedString {
            append(segment.explanation)
            if (sentenceHighlight != null) {
                val safeStart = sentenceHighlight.start.coerceIn(0, segment.explanation.length)
                val safeEnd = sentenceHighlight.end.coerceIn(safeStart, segment.explanation.length)
                addStyle(
                    style = SpanStyle(
                        background = palette.highlightFill,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    start = safeStart,
                    end = safeEnd
                )
            }
        }
    }

    val rangeLabel = when {
        paragraphIndices.isEmpty() -> "Page ${segment.pageNumber}"
        paragraphIndices.size == 1 -> "Page ${segment.pageNumber} • P${paragraphIndices.first()}"
        else -> "Page ${segment.pageNumber} • P${paragraphIndices.first()}–${paragraphIndices.last()}"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) palette.surface else palette.surface.copy(alpha = 0.78f),
        border = androidx.compose.foundation.BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = rangeLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isActive) palette.accent else palette.textMuted
                )
                if (storyText.isNotBlank()) {
                    Text(
                        text = if (showStoryPeek) "Hide story" else "View story",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        modifier = Modifier.clickable { showStoryPeek = !showStoryPeek }
                    )
                }
            }

            // Full, untruncated explanation text with sentence-level highlight when speaking
            Text(
                text = annotatedExplanation,
                fontFamily = fontFamily,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * lineSpacingMultiplier).sp,
                color = palette.textPrimary
            )

            AnimatedVisibility(visible = showStoryPeek) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = storyText,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = palette.textSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HighlightedParagraphRow(
    paragraph: ParagraphEntity,
    isHighlighted: Boolean,
    sentenceHighlight: TextSpanRange?,
    hasExplanation: Boolean,
    fontSizeSp: Float,
    lineSpacingMultiplier: Float,
    fontFamily: FontFamily,
    onLongPress: () -> Unit,
    onTap: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val bgColor by animateColorAsState(
        targetValue = if (isHighlighted) palette.highlightFill else Color.Transparent,
        animationSpec = tween(durationMillis = 320),
        label = "paragraphHighlightBg"
    )
    val barColor by animateColorAsState(
        targetValue = if (isHighlighted || sentenceHighlight != null) palette.highlightBar else Color.Transparent,
        animationSpec = tween(durationMillis = 280),
        label = "paragraphHighlightBar"
    )

    val annotatedText = remember(paragraph.text, sentenceHighlight, palette.highlightFill, palette.textPrimary) {
        buildAnnotatedString {
            append(paragraph.text)
            if (sentenceHighlight != null) {
                val safeStart = sentenceHighlight.start.coerceIn(0, paragraph.text.length)
                val safeEnd = sentenceHighlight.end.coerceIn(safeStart, paragraph.text.length)
                addStyle(
                    style = SpanStyle(
                        background = palette.highlightFill,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    start = safeStart,
                    end = safeEnd
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
                onLongClick = onLongPress
            )
            .padding(end = 10.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(barColor)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            // Fast path: skip buildAnnotatedString completely on non-active paragraphs (99% of rows!)
            if (sentenceHighlight == null) {
                Text(
                    text = paragraph.text,
                    fontFamily = fontFamily,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * lineSpacingMultiplier).sp,
                    color = palette.textPrimary
                )
            } else {
                Text(
                    text = annotatedText,
                    fontFamily = fontFamily,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * lineSpacingMultiplier).sp,
                    color = palette.textPrimary
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (hasExplanation) "P${paragraph.globalIndex}" else "P${paragraph.globalIndex} • tap to prepare",
                style = MaterialTheme.typography.labelMedium,
                color = if (isHighlighted || sentenceHighlight != null) palette.highlightBar else palette.textMuted.copy(alpha = 0.65f),
                fontSize = 10.5.sp
            )
        }
    }
}

@Composable
private fun LiveGenerationBanner(
    progress: BookPreparationProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val accentColor = when (progress.phase) {
        PrepPhase.COMPLETED -> palette.success
        PrepPhase.PAUSED_OR_ERROR -> palette.danger
        else -> palette.accent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceElevated)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (progress.isActive) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = accentColor
                    )
                }
                Text(
                    text = progress.detail,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress.isActive) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = "Stop",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.danger
                    )
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Hide", style = MaterialTheme.typography.labelMedium, color = palette.textMuted)
                }
            }
        }
        if (progress.isActive) {
            if (progress.total > 0) {
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = accentColor,
                    trackColor = palette.divider
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = accentColor,
                    trackColor = palette.divider
                )
            }
            if (progress.snippet.isNotBlank()) {
                Text(
                    text = "“${progress.snippet}…”",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ExplanationPanel(
    mode: SegmentMode,
    expanded: Boolean,
    onToggle: () -> Unit,
    activeSegment: SegmentEntity?,
    onPrepareBook: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalReaderPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (mode == SegmentMode.READ_ALOUD) {
                        if (activeSegment != null) "Read Aloud • Page ${activeSegment.pageNumber}" else "Full Story Voiceover"
                    } else {
                        if (activeSegment != null) "Explanation • Page ${activeSegment.pageNumber}" else "Explanation guide"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = palette.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
        ) {
            if (activeSegment != null) {
                Text(
                    text = activeSegment.explanation,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = palette.textSecondary,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (mode == SegmentMode.READ_ALOUD) {
                            "Generate verbatim voiceover for the full story (uses zero Gemini quota)."
                        } else {
                            "No explanations yet. Add your Gemini key in Settings, then prepare this book."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onPrepareBook,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.surface
                        )
                    ) {
                        Text(if (mode == SegmentMode.READ_ALOUD) "Generate" else "Prepare")
                    }
                    TextButton(onClick = onOpenSettings) {
                        Text("Voice", color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SlimPlayerBar(
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    hasAudio: Boolean,
    speed: Float,
    progress: Float,
    onRewind5s: () -> Unit,
    onForward5s: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSelectSpeed: (Float) -> Unit
) {
    val palette = LocalReaderPalette.current
    var showSpeedMenu by remember { mutableStateOf(false) }
    val speedOptions = remember { listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 1.75f, 2.0f) }

    Column(modifier = Modifier.fillMaxWidth()) {
        val animatedProgress by animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = MotionTokens.DURATION_FAST, easing = MotionTokens.EaseOutQuint),
            label = "audioProgress"
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp),
            color = palette.accent,
            trackColor = palette.surfaceElevated
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrevious, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous",
                        tint = palette.textPrimary
                    )
                }
                IconButton(onClick = onRewind5s, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Replay5,
                        contentDescription = "Rewind 5 seconds",
                        tint = palette.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                val playInteraction = remember { MutableInteractionSource() }
                Surface(
                    shape = CircleShape,
                    color = if (hasAudio) palette.accent else palette.surfaceElevated,
                    modifier = Modifier
                        .size(44.dp)
                        .pressScale(playInteraction, pressedScale = 0.90f)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = onPlayPause
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = if (hasAudio) palette.surface else palette.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(initialScale = 0.72f, animationSpec = tween(MotionTokens.DURATION_FAST)) +
                                        fadeIn(tween(MotionTokens.DURATION_FAST)))
                                        .togetherWith(
                                            scaleOut(targetScale = 0.72f, animationSpec = tween(120)) +
                                                fadeOut(tween(120))
                                        )
                                },
                                label = "playPauseMorph"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = if (hasAudio) palette.surface else palette.textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(2.dp))
                IconButton(onClick = onForward5s, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Forward5,
                        contentDescription = "Forward 5 seconds",
                        tint = palette.textPrimary
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Next",
                        tint = palette.textPrimary
                    )
                }
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    modifier = Modifier.clickable { showSpeedMenu = true }
                ) {
                    Text(
                        text = "${if (speed % 1f == 0f) speed.toInt() else speed}x",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                DropdownMenu(
                    expanded = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false }
                ) {
                    speedOptions.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "${if (option % 1f == 0f) option.toInt() else option}x" +
                                        if (option == 1.0f) " (Normal)" else "",
                                    fontWeight = if (option == speed) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == speed) palette.accent else palette.textPrimary
                                )
                            },
                            onClick = {
                                showSpeedMenu = false
                                onSelectSpeed(option)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceControls(
    settings: ReaderSettings,
    onThemeChange: (ReaderThemeMode) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onFontChoice: (ReaderFontChoice) -> Unit,
    onOpenAudioSheet: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val selectedFont = ReaderFontChoice.fromId(settings.readerFontId)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary
            )
            TextButton(onClick = onOpenAudioSheet) {
                Icon(Icons.Outlined.Tune, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Voice & Timer", color = palette.accent, style = MaterialTheme.typography.labelMedium)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ReaderThemeMode.entries.forEach { mode ->
                val p = paletteFor(mode)
                val selected = settings.themeMode == mode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = p.background,
                    tonalElevation = 0.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) palette.accent else p.divider
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onThemeChange(mode) }
                ) {
                    Text(
                        text = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = p.textPrimary,
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp)
                    )
                }
            }
        }

        // Local state during slider drag; live preview resizes at 120Hz while
        // the full book updates once smoothly on release (zero lag on 3,000+ paragraphs!)
        var localFontSize by remember(settings.fontSizeSp) {
            androidx.compose.runtime.mutableFloatStateOf(settings.fontSizeSp)
        }
        var localLineSpacing by remember(settings.lineSpacingMultiplier) {
            androidx.compose.runtime.mutableFloatStateOf(settings.lineSpacingMultiplier)
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.background,
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.divider),
            modifier = Modifier
                .fillMaxWidth()
                .height(98.dp)
        ) {
            Text(
                text = "Rain tapped gently against the window as Julian unlocked the brass bell above the door.",
                fontFamily = selectedFont.fontFamily(),
                fontSize = localFontSize.sp,
                lineHeight = (localFontSize * localLineSpacing).sp,
                color = palette.textPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(14.dp)
            )
        }

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Font size", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                Text("${localFontSize.toInt()} sp", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
            }
            Slider(
                value = localFontSize,
                onValueChange = { localFontSize = it },
                onValueChangeFinished = { onFontSizeChange(localFontSize) },
                valueRange = 14f..26f
            )
        }

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Line spacing", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                Text(String.format("%.2fx", localLineSpacing), style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
            }
            Slider(
                value = localLineSpacing,
                onValueChange = { localLineSpacing = it },
                onValueChangeFinished = { onLineSpacingChange(localLineSpacing) },
                valueRange = 1.25f..2.0f
            )
        }

        // Premium Google Fonts picker (Lora, Merriweather, Nunito, System)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReaderFontChoice.entries.forEach { choice ->
                val selected = selectedFont == choice
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) palette.accentSoft else palette.surfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(
                        width = if (selected) 1.5.dp else 0.dp,
                        color = if (selected) palette.accent else Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onFontChoice(choice) }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)) {
                        Text(
                            text = choice.label,
                            fontFamily = choice.fontFamily(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) palette.accent else palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ReaderFastScrollbar(
    listState: LazyListState,
    totalItems: Int,
    currentPage: Int,
    totalPages: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetY by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var pendingTargetIndex by remember { androidx.compose.runtime.mutableIntStateOf(-1) }

    val scrollFraction by remember(totalItems) {
        derivedStateOf {
            if (totalItems <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
        }
    }

    // Apply scroll requests smoothly without piling up coroutines during fast drags
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { pendingTargetIndex }
            .collect { target ->
                if (target >= 0) {
                    listState.scrollToItem(target)
                }
            }
    }

    BoxWithConstraints(
        modifier = modifier.width(34.dp)
    ) {
        val trackHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val thumbHeightDp = 48.dp
        val thumbHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { thumbHeightDp.toPx() }
        val usableHeight = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)

        // While dragging, thumb follows your finger 1:1 immediately!
        val activeThumbY = if (isDragging) {
            dragOffsetY.coerceIn(0f, usableHeight)
        } else {
            (scrollFraction * usableHeight).coerceIn(0f, usableHeight)
        }
        val activePagePreview = if (isDragging && totalPages > 1) {
            val frac = (activeThumbY / usableHeight).coerceIn(0f, 1f)
            ((frac * (totalPages - 1)).roundToInt() + 1).coerceIn(1, totalPages)
        } else {
            currentPage
        }

        // Full-height touch target for smooth drag-anywhere tracking
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(totalItems, usableHeight) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val clamped = (startOffset.y - thumbHeightPx / 2f).coerceIn(0f, usableHeight)
                            dragOffsetY = clamped
                            val frac = clamped / usableHeight
                            pendingTargetIndex = (frac * (totalItems - 1)).roundToInt()
                                .coerceIn(0, (totalItems - 1).coerceAtLeast(0))
                        },
                        onDragEnd = {
                            isDragging = false
                            pendingTargetIndex = -1
                        },
                        onDragCancel = {
                            isDragging = false
                            pendingTargetIndex = -1
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetY = (dragOffsetY + dragAmount).coerceIn(0f, usableHeight)
                            val frac = dragOffsetY / usableHeight
                            pendingTargetIndex = (frac * (totalItems - 1)).roundToInt()
                                .coerceIn(0, (totalItems - 1).coerceAtLeast(0))
                        }
                    )
                }
        ) {
            // Subtle track line
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.divider.copy(alpha = if (isDragging) 0.8f else 0.35f))
            )

            // Visible thumb tracking 1:1 with finger
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, activeThumbY.roundToInt()) }
                    .padding(end = 2.dp)
                    .size(width = if (isDragging) 11.dp else 6.dp, height = thumbHeightDp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (isDragging) palette.accent else palette.textMuted.copy(alpha = 0.65f))
            )

            // Floating Page X / N bubble while dragging
            if (isDragging) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.accent,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(-38, activeThumbY.roundToInt()) }
                ) {
                    Text(
                        text = "$activePagePreview",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.surface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderBottomAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalReaderPalette.current
    val tint = if (active) palette.accent else palette.textSecondary
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun VoiceModelDownloadDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onModelReady: (modelId: String) -> Unit
) {
    val palette = LocalReaderPalette.current
    val scope = rememberCoroutineScope()
    val modelState by container.kokoroModelManager.state.collectAsState()
    val isDownloading = modelState.stage == jai.novel.explainer.data.tts.KokoroDownloadStage.DOWNLOADING ||
        modelState.stage == jai.novel.explainer.data.tts.KokoroDownloadStage.EXTRACTING

    var chosenModelId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(modelState.stage, chosenModelId) {
        val target = chosenModelId
        if (target != null &&
            modelState.stage == jai.novel.explainer.data.tts.KokoroDownloadStage.READY &&
            modelState.activeModelId == target
        ) {
            container.preferences.setKokoroModel(target)
            onModelReady(target)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(
                text = if (isDownloading) "Downloading Voice…" else "Download an Offline Voice",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isDownloading) {
                    val activeSpec = jai.novel.explainer.data.tts.VoiceCatalog.modelById(modelState.activeModelId)
                    Text(
                        text = "${activeSpec.displayName} — ${modelState.statusMessage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    if (modelState.totalBytes > 0L && modelState.stage == jai.novel.explainer.data.tts.KokoroDownloadStage.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = { modelState.progressFraction },
                            color = palette.accent,
                            trackColor = palette.surfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(
                                    "%.1f / %.1f MB (%.0f%%)",
                                    modelState.downloadedMb,
                                    modelState.totalMb,
                                    modelState.progressFraction * 100f
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textPrimary
                            )
                            if (modelState.speedBytesPerSec > 0L) {
                                Text(
                                    text = String.format("%.1f MB/s", modelState.speedMbPerSec),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted
                                )
                            }
                        }
                    } else {
                        LinearProgressIndicator(
                            color = palette.accent,
                            trackColor = palette.surfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                } else {
                    Text(
                        text = "Choose a voice model to listen offline right from this page:",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    val options = listOf(
                        Triple(
                            VoiceCatalog.SUPERTONIC_V3_MODEL_ID,
                            "Supertonic 3 INT8 (~150 MB)",
                            "Fastest on phone • 10 expressive voices"
                        ),
                        Triple(
                            VoiceCatalog.DEFAULT_KOKORO_MODEL_ID,
                            "Kokoro v1.0 INT8 (~132 MB)",
                            "Best quality • 53 voices incl. Heart"
                        ),
                        Triple(
                            VoiceCatalog.PIPER_AMY_MODEL_ID,
                            "Piper Amy (~65 MB)",
                            "Low-end devices • single lightweight voice"
                        )
                    )
                    options.forEach { (id, title, subtitle) ->
                        Surface(
                            onClick = {
                                chosenModelId = id
                                scope.launch {
                                    container.preferences.setKokoroModel(id)
                                    container.kokoroModelManager.downloadAndInstall(id)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isDownloading) {
                TextButton(
                    onClick = {
                        container.kokoroModelManager.cancelDownload()
                        chosenModelId = null
                    }
                ) {
                    Text("Cancel", color = palette.danger)
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                TextButton(onClick = onDismiss) {
                    Text("Not now", color = palette.textSecondary)
                }
            }
        }
    )
}
