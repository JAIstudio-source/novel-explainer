package jai.novel.explainer.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import jai.novel.explainer.NovelExplainerApp
import jai.novel.explainer.core.database.SegmentEntity
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.database.SegmentStatus
import jai.novel.explainer.core.database.VoiceEngineType
import jai.novel.explainer.core.quota.QuotaExceededException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class SynthesizeAudioWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val NOTIFICATION_ID = 4102
    }

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun doWork(): Result {
        val bookId = inputData.getString(PreparationScheduler.KEY_BOOK_ID) ?: return Result.failure()
        val mode = inputData.getString(PreparationScheduler.KEY_MODE)
            ?.let { runCatching { SegmentMode.valueOf(it) }.getOrNull() }
            ?: SegmentMode.EXPLAIN

        val container = (applicationContext as NovelExplainerApp).container
        val book = container.database.bookDao().getById(bookId) ?: return Result.failure()
        val settings = container.preferences.settingsFlow.first()
        val engine = container.voiceEngine(settings.voiceEngineType, settings)

        // If Read Aloud mode, materialize verbatim paragraph segments first (0 Gemini quota used!)
        val rawStart = inputData.getInt(PreparationScheduler.KEY_START_PAGE, -1)
        val rawEnd = inputData.getInt(PreparationScheduler.KEY_END_PAGE, -1)
        val isTargetedRange = rawStart > 0 && rawEnd >= rawStart && rawEnd < book.totalPages + 100

        if (mode == SegmentMode.READ_ALOUD) {
            val startPage = if (rawStart > 0) rawStart.coerceIn(1, book.totalPages) else 1
            val endPage = if (rawEnd >= startPage) rawEnd.coerceIn(startPage, book.totalPages) else book.totalPages
            ensureReadAloudSegments(container, bookId, startPage, endPage)
        }

        val audioDir = File(applicationContext.filesDir, "audio/$bookId").apply { mkdirs() }
        val batchLimit = if (book.downloadAll || mode == SegmentMode.READ_ALOUD) 500 else 30
        val allSegmentsForMode = container.database.segmentDao().getAllByBook(bookId, mode)
        val rawPending = if (isTargetedRange && !book.downloadAll) {
            // Only synthesize the requested page/paragraph range instead of the whole book!
            val safeStart = rawStart.coerceIn(1, book.totalPages)
            val safeEnd = rawEnd.coerceIn(safeStart, book.totalPages)
            container.database.segmentDao().getPendingAudioInRange(bookId, safeStart, safeEnd, batchLimit, mode)
        } else {
            container.database.segmentDao().getPendingAudio(bookId, batchLimit, mode)
        }
        // Prioritize paragraphs at or after the user's current page so playback starts right where they are
        val pending = if (rawStart > 0) {
            rawPending.sortedWith(compareBy({ if (it.pageNumber >= rawStart) 0 else 1 }, { it.pageNumber }, { it.orderInPage }))
        } else {
            rawPending
        }

        if (pending.isEmpty()) {
            val readyCount = allSegmentsForMode.count {
                it.status == SegmentStatus.AUDIO_READY && !it.audioPath.isNullOrBlank()
            }
            container.progressStore.update(
                BookPreparationProgress(
                    bookId = bookId,
                    mode = mode,
                    phase = PrepPhase.COMPLETED,
                    current = readyCount,
                    total = allSegmentsForMode.size.coerceAtLeast(readyCount),
                    detail = if (mode == SegmentMode.READ_ALOUD) {
                        "Full story voiceover ready ($readyCount paragraphs)."
                    } else {
                        "Voiceover ready ($readyCount segments)."
                    },
                    isActive = false
                )
            )
            return Result.success()
        }

        val totalForMode = allSegmentsForMode.size
        var alreadyDone = allSegmentsForMode.count {
            it.status == SegmentStatus.AUDIO_READY && !it.audioPath.isNullOrBlank()
        }
        val modeLabel = if (mode == SegmentMode.READ_ALOUD) "full story" else "explanation"

        // Promote to a foreground notification so synthesis keeps running smoothly
        // even when you switch apps or lock the screen.
        runCatching {
            setForeground(
                createForegroundInfo(
                    bookId = bookId,
                    title = "Generating $modeLabel voiceover",
                    text = "${book.title} • $alreadyDone/$totalForMode",
                    current = alreadyDone,
                    total = totalForMode
                )
            )
        }

        val alreadyDoneAtomic = AtomicInteger(alreadyDone)
        var lastNotificationUpdateMs = 0L
        val concurrency = if (settings.voiceEngineType == VoiceEngineType.REMOTE_GPU) 2 else 1

        for (chunk in pending.chunked(concurrency)) {
            if (isStopped) {
                val doneNow = alreadyDoneAtomic.get()
                container.progressStore.update(
                    BookPreparationProgress(
                        bookId = bookId,
                        mode = mode,
                        phase = PrepPhase.PAUSED_OR_ERROR,
                        current = doneNow,
                        total = totalForMode,
                        detail = "Stopped ($doneNow/$totalForMode saved).",
                        isActive = false
                    )
                )
                return Result.success()
            }

            val outcomes = coroutineScope {
                chunk.map { segment ->
                    async {
                        val existingFile = segment.audioPath?.let { File(it) }
                        if (segment.status == SegmentStatus.AUDIO_READY &&
                            existingFile?.exists() == true &&
                            existingFile.length() > 0L
                        ) {
                            return@async null
                        }

                        val doneBefore = alreadyDoneAtomic.get()
                        container.progressStore.update(
                            BookPreparationProgress(
                                bookId = bookId,
                                mode = mode,
                                phase = PrepPhase.GENERATING_VOICEOVER,
                                current = doneBefore,
                                total = totalForMode,
                                detail = if (concurrency > 1) {
                                    "Dual-GPU voiceover (${doneBefore + 1}/$totalForMode) • Page ${segment.pageNumber}"
                                } else {
                                    "Generating $modeLabel voiceover (${doneBefore + 1}/$totalForMode) • Page ${segment.pageNumber}"
                                },
                                snippet = segment.explanation.take(90).replace('\n', ' '),
                                isActive = true
                            )
                        )

                        val outputFile = File(audioDir, "${segment.id}.${engine.fileExtension}")
                        val res = engine.synthesize(
                            text = segment.explanation,
                            outputFile = outputFile,
                            voiceId = null
                        )
                        segment to res
                    }
                }.awaitAll()
            }

            var shouldFail: Result? = null
            for (pair in outcomes) {
                val (segment, result) = pair ?: continue
                result.fold(
                    onSuccess = { synthesis ->
                        container.database.segmentDao().updateAudio(
                            segmentId = segment.id,
                            status = SegmentStatus.AUDIO_READY,
                            audioPath = synthesis.audioFile.absolutePath,
                            durationMs = synthesis.durationMs,
                            voiceEngineId = engine.engineId
                        )
                        val doneNow = alreadyDoneAtomic.incrementAndGet()
                        alreadyDone = doneNow
                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastNotificationUpdateMs >= 1_200L || doneNow == totalForMode) {
                            lastNotificationUpdateMs = nowMs
                            runCatching {
                                setForeground(
                                    createForegroundInfo(
                                        bookId = bookId,
                                        title = "Generating $modeLabel voiceover",
                                        text = "${book.title} • $doneNow/$totalForMode (Page ${segment.pageNumber})",
                                        current = doneNow,
                                        total = totalForMode
                                    )
                                )
                            }
                        }
                        container.progressStore.update(
                            BookPreparationProgress(
                                bookId = bookId,
                                mode = mode,
                                phase = PrepPhase.GENERATING_VOICEOVER,
                                current = doneNow,
                                total = totalForMode,
                                detail = "Saved $modeLabel audio ($doneNow/$totalForMode) • Page ${segment.pageNumber}",
                                snippet = segment.explanation.take(90).replace('\n', ' '),
                                isActive = true
                            )
                        )
                    },
                    onFailure = { err ->
                        container.database.segmentDao().updateStatus(segment.id, SegmentStatus.FAILED)
                        val doneNow = alreadyDoneAtomic.get()
                        container.progressStore.update(
                            BookPreparationProgress(
                                bookId = bookId,
                                mode = mode,
                                phase = PrepPhase.PAUSED_OR_ERROR,
                                current = doneNow,
                                total = totalForMode,
                                detail = err.message ?: "Voice synthesis failed.",
                                isActive = false,
                                error = err.message
                            )
                        )
                        shouldFail = when {
                            err is QuotaExceededException -> Result.failure()
                            runAttemptCount < 1 -> Result.retry()
                            else -> Result.failure()
                        }
                    }
                )
            }
            shouldFail?.let { return it }
        }

        container.progressStore.update(
            BookPreparationProgress(
                bookId = bookId,
                mode = mode,
                phase = PrepPhase.COMPLETED,
                current = alreadyDone,
                total = totalForMode,
                detail = if (mode == SegmentMode.READ_ALOUD) {
                    "Complete story voiceover ready ($alreadyDone/$totalForMode paragraphs)."
                } else {
                    "Prepared $alreadyDone/$totalForMode explanation audio clips."
                },
                isActive = false
            )
        )

        // Re-read book so tapping Stop (which sets downloadAll = false) immediately halts chaining!
        val latestBook = container.database.bookDao().getById(bookId)
        if (!isStopped && mode == SegmentMode.EXPLAIN && latestBook?.downloadAll == true) {
            val explainedPages = container.database.segmentDao()
                .getExplainedPages(bookId, SegmentMode.EXPLAIN).toSet()
            val explainablePages = container.database.paragraphDao()
                .getAllByBook(bookId)
                .filter { it.isExplainable }
                .map { it.pageNumber }
                .distinct()
                .sorted()
            val nextPage = explainablePages.firstOrNull { it !in explainedPages }
            if (nextPage != null) {
                PreparationScheduler.enqueueLookaheadOrJump(
                    context = applicationContext,
                    bookId = bookId,
                    startPage = nextPage,
                    endPage = (nextPage + 5).coerceAtMost(latestBook.totalPages)
                )
            } else {
                // Reached the real last explainable page! Clear downloadAll cleanly.
                container.database.bookDao().setDownloadAll(bookId, false)
            }
        }
        return Result.success()
    }

    private suspend fun ensureReadAloudSegments(
        container: jai.novel.explainer.AppContainer,
        bookId: String,
        startPage: Int,
        endPage: Int
    ) {
        val existingIds = container.database.segmentDao()
            .getAllByBook(bookId, SegmentMode.READ_ALOUD)
            .map { it.id }
            .toSet()
        val paragraphs = container.database.paragraphDao().getRange(bookId, startPage, endPage)
            .filter { it.text.any { ch -> ch.isLetterOrDigit() } }

        container.progressStore.update(
            BookPreparationProgress(
                bookId = bookId,
                mode = SegmentMode.READ_ALOUD,
                phase = PrepPhase.PREPARING_READ_ALOUD,
                current = 0,
                total = paragraphs.size,
                detail = "Preparing ${paragraphs.size} paragraphs for full-story voiceover (0 Gemini quota)…",
                isActive = true
            )
        )

        val orderPerPage = mutableMapOf<Int, Int>()
        val now = System.currentTimeMillis()
        val toInsert = paragraphs.mapNotNull { p ->
            val order = orderPerPage.getOrDefault(p.pageNumber, 0)
            orderPerPage[p.pageNumber] = order + 1
            val segId = "${bookId}_read_p${p.globalIndex}"
            if (segId in existingIds) return@mapNotNull null
            SegmentEntity(
                id = segId,
                bookId = bookId,
                mode = SegmentMode.READ_ALOUD,
                batchStartPage = startPage,
                batchEndPage = endPage,
                pageNumber = p.pageNumber,
                orderInPage = order,
                paragraphIndicesJson = json.encodeToString(listOf(p.globalIndex)),
                explanation = p.text,
                status = SegmentStatus.TEXT_READY,
                createdAt = now
            )
        }
        if (toInsert.isNotEmpty()) {
            container.database.segmentDao().insertAll(toInsert)
        }
    }

    private fun createForegroundInfo(
        bookId: String,
        title: String,
        text: String,
        current: Int,
        total: Int
    ): ForegroundInfo {
        val channelId = "voiceover_generation"
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            channelId,
            "Voiceover Generation",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress while generating offline neural audio"
        }
        nm.createNotificationChannel(channel)

        val cancelIntent = Intent(applicationContext, CancelWorkReceiver::class.java).apply {
            putExtra(PreparationScheduler.KEY_BOOK_ID, bookId)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            applicationContext,
            bookId.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(if (total > 0) "${((current * 100) / total).coerceIn(0, 100)}%" else null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), current.coerceIn(0, total.coerceAtLeast(1)), total <= 0)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", cancelPendingIntent)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }
}
