package jai.novel.explainer.data.crawler

import android.content.Context
import androidx.room.withTransaction
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.BookEntity
import jai.novel.explainer.core.database.BookFormat
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.ReadingPositionEntity
import jai.novel.explainer.data.importer.CoverExtractor
import jai.novel.explainer.data.importer.PagePaginator
import jai.novel.explainer.data.importer.RawChapter
import jai.novel.explainer.data.importer.TextCleaner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Coordinates downloading selected chapters from a [NovelSource], paginating them
 * with [PagePaginator], caching the cover image, and importing the result directly
 * into the Room database so it works seamlessly with the Reader, Audio TTS, and AI Explainer.
 */
class NovelDownloadManager(
    private val context: Context,
    private val db: AppDatabase,
    private val http: CrawlerHttpClient,
    private val registry: NovelSourceRegistry
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(CrawlDownloadState())
    val state: StateFlow<CrawlDownloadState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun startDownload(
        detail: NovelDetail,
        selectedChapters: List<NovelChapterRef>
    ) {
        if (selectedChapters.isEmpty()) {
            _state.value = CrawlDownloadState(
                phase = DownloadPhase.FAILED,
                novelTitle = detail.title,
                novelUrl = detail.url,
                errorMessage = "Please select at least one chapter to download."
            )
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            val source = registry.byId(detail.sourceId)
            val orderedChapters = selectedChapters.sortedBy { it.index }
            _state.value = CrawlDownloadState(
                phase = DownloadPhase.DOWNLOADING,
                novelTitle = detail.title,
                novelUrl = detail.url,
                completedChapters = 0,
                totalChapters = orderedChapters.size,
                currentChapterTitle = orderedChapters.first().title
            )

            val rawChapters = mutableListOf<RawChapter>()
            val downloadedUrls = mutableListOf<String>()
            var consecutiveFailures = 0

            try {
                for ((i, ref) in orderedChapters.withIndex()) {
                    _state.value = _state.value.copy(
                        currentChapterTitle = ref.title
                    )
                    val crawled = runCatching { source.fetchChapter(ref) }.getOrNull()
                    if (crawled != null && crawled.paragraphs.isNotEmpty()) {
                        val resolvedTitle = crawled.title.ifBlank { ref.title }
                        val filteredParagraphs = TextCleaner.cleanChapterParagraphs(
                            rawParagraphs = crawled.paragraphs,
                            bookTitle = detail.title,
                            chapterTitle = resolvedTitle
                        )
                        if (filteredParagraphs.isNotEmpty() &&
                            !TextCleaner.isFrontOrBackMatterSection(
                                title = resolvedTitle,
                                paragraphs = filteredParagraphs,
                                bookTitle = detail.title,
                                author = detail.author
                            )
                        ) {
                            rawChapters += RawChapter(
                                index = i + 1,
                                title = resolvedTitle,
                                paragraphs = filteredParagraphs
                            )
                            downloadedUrls += ref.url
                            consecutiveFailures = 0
                        }
                    } else {
                        consecutiveFailures++
                        if (consecutiveFailures >= 5 && rawChapters.isEmpty()) {
                            throw IllegalStateException(
                                "Could not extract chapter text from ${source.name}. The site may be blocking requests or changed its layout."
                            )
                        }
                    }

                    _state.value = _state.value.copy(
                        completedChapters = i + 1
                    )

                    // Polite delay between requests to avoid rate-limiting
                    if (i < orderedChapters.lastIndex) {
                        delay(350L)
                    }
                }

                if (rawChapters.isEmpty()) {
                    throw IllegalStateException("No readable paragraphs found in the selected chapters.")
                }

                _state.value = _state.value.copy(
                    phase = DownloadPhase.SAVING,
                    currentChapterTitle = "Saving to library…"
                )

                val bookId = UUID.randomUUID().toString()
                val bookDir = File(context.filesDir, "books/$bookId").apply { mkdirs() }
                val metaFile = File(bookDir, "source.json")
                val now = System.currentTimeMillis()

                // Download cover into the exact cache location BookCoverImage reads
                if (!detail.coverUrl.isNullOrBlank()) {
                    val coverFile = CoverExtractor.coverFile(context, bookId)
                    runCatching {
                        http.downloadCoverToFile(
                            coverUrl = detail.coverUrl,
                            target = coverFile,
                            referer = detail.url
                        )
                    }
                }

                val meta = CrawledSourceMeta(
                    sourceId = detail.sourceId,
                    sourceUrl = detail.url,
                    coverUrl = detail.coverUrl,
                    downloadedChapterUrls = downloadedUrls,
                    totalChaptersAtDownload = detail.chapters.size,
                    downloadedAt = now
                )
                metaFile.writeText(json.encodeToString(meta))

                val paginated = PagePaginator.paginate(rawChapters)
                val totalPages = paginated.maxOfOrNull { it.pageNumber } ?: 1

                val bookEntity = BookEntity(
                    id = bookId,
                    title = detail.title,
                    author = detail.author?.ifBlank { null } ?: source.name,
                    format = BookFormat.EPUB,
                    sourcePath = metaFile.absolutePath,
                    totalChapters = rawChapters.size,
                    totalParagraphs = paginated.size,
                    totalPages = totalPages,
                    isSample = false,
                    importedAt = now
                )

                val paragraphEntities = paginated.map { p ->
                    ParagraphEntity(
                        id = "${bookId}_p${p.globalIndex}",
                        bookId = bookId,
                        chapterIndex = p.chapterIndex,
                        chapterTitle = p.chapterTitle,
                        globalIndex = p.globalIndex,
                        pageNumber = p.pageNumber,
                        text = p.text,
                        wordCount = p.wordCount,
                        isExplainable = p.isExplainable
                    )
                }

                val initialPos = ReadingPositionEntity(
                    bookId = bookId,
                    currentPage = 1,
                    currentSegmentId = null,
                    audioPositionMs = 0L,
                    updatedAt = now
                )

                db.withTransaction {
                    db.bookDao().upsert(bookEntity)
                    db.paragraphDao().insertAll(paragraphEntities)
                    db.readingPositionDao().upsert(initialPos)
                }

                _state.value = CrawlDownloadState(
                    phase = DownloadPhase.COMPLETED,
                    novelTitle = detail.title,
                    novelUrl = detail.url,
                    completedChapters = orderedChapters.size,
                    totalChapters = orderedChapters.size,
                    currentChapterTitle = "Added to Library",
                    savedBookId = bookId
                )
            } catch (_: CancellationException) {
                _state.value = _state.value.copy(
                    phase = DownloadPhase.CANCELLED,
                    currentChapterTitle = "Cancelled"
                )
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    phase = DownloadPhase.FAILED,
                    errorMessage = e.message ?: "Download failed."
                )
            }
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
    }

    fun clearCompletedOrError() {
        if (!_state.value.isActive) {
            _state.value = CrawlDownloadState()
        }
    }
}
