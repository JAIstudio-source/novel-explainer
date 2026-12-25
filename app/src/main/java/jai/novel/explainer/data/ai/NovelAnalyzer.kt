package jai.novel.explainer.data.ai

import androidx.room.withTransaction
import jai.novel.explainer.core.database.AnalysisStatus
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.BatchSummaryEntity
import jai.novel.explainer.core.database.BibleCategory
import jai.novel.explainer.core.database.ExplanationPreset
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.SegmentEntity
import jai.novel.explainer.core.database.SegmentMode
import jai.novel.explainer.core.database.SegmentStatus
import jai.novel.explainer.core.database.StoryBibleEntryEntity
import jai.novel.explainer.core.quota.QuotaExceededException
import jai.novel.explainer.core.quota.RateLimitCooldownException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class NovelAnalyzer(
    private val db: AppDatabase,
    private val geminiClient: GeminiClient
) {
    companion object {
        // Sized safely for light novels with dense character lists & dialogue
        const val MAX_WORDS_PER_ANALYSIS_CHUNK = 18_000
        const val FIRST_BATCH_PAGES = 3
        const val STANDARD_BATCH_PAGES = 6
        const val MAX_PARAGRAPHS_PER_BATCH = 45
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Analyzes the whole book once in token-safe chunks, storing spoiler-tagged Story Bible entries.
     * Resumes cleanly from already-finished chunks and skips malformed single-chunk responses
     * without permanently blocking explanations.
     */
    suspend fun analyzeBook(
        bookId: String,
        apiKey: String,
        model: String,
        dailyCap: Int
    ) {
        val book = db.bookDao().getById(bookId) ?: return
        if (book.analysisStatus == AnalysisStatus.READY) return

        val allParagraphs = db.paragraphDao().getAllByBook(bookId)
        if (allParagraphs.isEmpty()) {
            db.bookDao().updateAnalysisProgress(bookId, AnalysisStatus.FAILED, 0, 0, "Book has no paragraphs.")
            return
        }

        val chunks = chunkParagraphs(allParagraphs, MAX_WORDS_PER_ANALYSIS_CHUNK)
        db.bookDao().updateAnalysisProgress(
            bookId = bookId,
            status = AnalysisStatus.ANALYZING,
            done = book.analysisChunksDone.coerceAtMost(chunks.size),
            total = chunks.size,
            error = null
        )

        val startChunk = book.analysisChunksDone.coerceIn(0, chunks.size)
        try {
            for (idx in startChunk until chunks.size) {
                val prompt = StoryBiblePrompts.buildChunkAnalysisPrompt(
                    bookTitle = book.title,
                    chunkIndex = idx,
                    totalChunks = chunks.size,
                    paragraphs = chunks[idx]
                )
                val rawJson = geminiClient.generateJson(
                    apiKey = apiKey,
                    model = model,
                    prompt = prompt,
                    dailyCap = dailyCap
                )
                val parsed = runCatching {
                    json.decodeFromString(RawStoryBibleResponse.serializer(), rawJson)
                }.getOrDefault(RawStoryBibleResponse(emptyList()))

                val entries = parsed.entries.mapNotNull { raw ->
                    val category = runCatching { BibleCategory.valueOf(raw.category.uppercase()) }
                        .getOrNull() ?: return@mapNotNull null
                    if (raw.key.isBlank() || raw.content.isBlank()) return@mapNotNull null
                    StoryBibleEntryEntity(
                        id = "${bookId}_c${idx}_${UUID.randomUUID().toString().take(8)}",
                        bookId = bookId,
                        category = category,
                        key = raw.key.trim(),
                        content = raw.content.trim(),
                        firstAppearanceChapter = raw.firstAppearanceChapter.coerceAtLeast(0),
                        firstAppearancePage = raw.firstAppearancePage.coerceIn(1, book.totalPages)
                    )
                }

                db.withTransaction {
                    if (entries.isNotEmpty()) {
                        db.storyBibleDao().insertAll(entries)
                    }
                    val done = idx + 1
                    val nextStatus = if (done >= chunks.size) AnalysisStatus.READY else AnalysisStatus.ANALYZING
                    db.bookDao().updateAnalysisProgress(bookId, nextStatus, done, chunks.size, null)
                }
            }

            if (startChunk >= chunks.size) {
                db.bookDao().updateAnalysisProgress(bookId, AnalysisStatus.READY, chunks.size, chunks.size, null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val currentBook = db.bookDao().getById(bookId)
            db.bookDao().updateAnalysisProgress(
                bookId = bookId,
                status = AnalysisStatus.FAILED,
                done = currentBook?.analysisChunksDone ?: startChunk,
                total = chunks.size,
                error = e.message ?: "Analysis failed."
            )
            throw e
        }
    }

    /**
     * Generates GUARANTEED paragraph-linked explanations for pages [startPage]..[endPage]:
     * 1. Skips immediately if all explainable pages in the range are already saved.
     * 2. Caps each AI request at [MAX_PARAGRAPHS_PER_BATCH] paragraphs (ideal for dialogue-heavy light novels).
     * 3. On validation failure: runs 1 repair retry -> auto-splits batch in half -> salvages valid segments
     *    on a single page so an explanation batch never permanently breaks.
     */
    suspend fun explainBatch(
        bookId: String,
        startPage: Int,
        endPage: Int,
        preset: ExplanationPreset,
        apiKey: String,
        model: String,
        dailyCap: Int
    ): List<SegmentEntity> {
        val book = db.bookDao().getById(bookId) ?: return emptyList()
        val safeStart = startPage.coerceIn(1, book.totalPages)
        val safeEnd = endPage.coerceIn(safeStart, book.totalPages)

        val paragraphs = db.paragraphDao().getRange(bookId, safeStart, safeEnd)
        val explainable = paragraphs.filter { it.isExplainable }
        if (explainable.isEmpty()) return emptyList()

        val existing = db.segmentDao().getInPageRange(bookId, safeStart, safeEnd, SegmentMode.EXPLAIN)
        val existingPages = existing.map { it.pageNumber }.toSet()
        val targetPages = explainable.map { it.pageNumber }.toSet()
        if (targetPages.all { it in existingPages }) {
            return existing
        }

        // If the batch has too many short dialogue paragraphs (common in light novels),
        // split cleanly by page range first so Gemini stays accurate.
        if (safeStart < safeEnd && explainable.size > MAX_PARAGRAPHS_PER_BATCH) {
            val mid = (safeStart + safeEnd) / 2
            val left = explainBatch(bookId, safeStart, mid, preset, apiKey, model, dailyCap)
            val right = explainBatch(bookId, mid + 1, safeEnd, preset, apiKey, model, dailyCap)
            return left + right
        }

        val bibleUpToPage = db.storyBibleDao().getUpToPage(bookId, safeEnd)
        val prevSummary = db.batchSummaryDao().getPreviousSummary(bookId, safeStart)?.summary

        val prompt = ExplanationPrompts.buildBatchPrompt(
            bookTitle = book.title,
            startPage = safeStart,
            endPage = safeEnd,
            preset = preset,
            storyBibleUpToPage = bibleUpToPage,
            previousBatchSummary = prevSummary,
            paragraphs = paragraphs
        )

        val expectedIndices = explainable.map { it.globalIndex }
        val firstRaw = geminiClient.generateJson(apiKey, model, prompt, dailyCap)
        var validation = SegmentValidator.parseAndValidate(firstRaw, expectedIndices)

        if (validation is ValidationResult.Invalid) {
            // 1 targeted repair retry
            val repairPrompt = ExplanationPrompts.buildRepairPrompt(
                previousJson = validation.rawJson,
                validationError = validation.reason,
                expectedIndices = expectedIndices
            )
            val repairedRaw = try {
                geminiClient.generateJson(apiKey, model, repairPrompt, dailyCap)
            } catch (e: RateLimitCooldownException) {
                throw e
            } catch (e: QuotaExceededException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                validation.rawJson
            }
            validation = SegmentValidator.parseAndValidate(repairedRaw, expectedIndices)
        }

        // Auto-split fallback if multi-page batch still failed validation
        if (validation is ValidationResult.Invalid && safeStart < safeEnd) {
            val mid = (safeStart + safeEnd) / 2
            val left = explainBatch(bookId, safeStart, mid, preset, apiKey, model, dailyCap)
            val right = explainBatch(bookId, mid + 1, safeEnd, preset, apiKey, model, dailyCap)
            return left + right
        }

        val finalBatch = when (validation) {
            is ValidationResult.Valid -> validation.batch
            is ValidationResult.Invalid -> salvageSinglePageBatch(
                rawJson = validation.rawJson,
                expectedIndices = expectedIndices,
                paragraphs = explainable
            )
        }

        val pageByParagraph = paragraphs.associate { it.globalIndex to it.pageNumber }
        val orderCounter = mutableMapOf<Int, Int>()
        val now = System.currentTimeMillis()

        val segmentEntities = finalBatch.segments
            .sortedBy { it.paragraphs.minOrNull() ?: Int.MAX_VALUE }
            .map { rawSeg ->
                val sortedIndices = rawSeg.paragraphs.distinct().sorted()
                val pageNumber = pageByParagraph[sortedIndices.first()] ?: safeStart
                val orderInPage = orderCounter.getOrDefault(pageNumber, 0)
                orderCounter[pageNumber] = orderInPage + 1
                SegmentEntity(
                    id = "${bookId}_p${pageNumber}_s${orderInPage}",
                    bookId = bookId,
                    mode = SegmentMode.EXPLAIN,
                    batchStartPage = safeStart,
                    batchEndPage = safeEnd,
                    pageNumber = pageNumber,
                    orderInPage = orderInPage,
                    paragraphIndicesJson = json.encodeToString(sortedIndices),
                    explanation = rawSeg.explanation.trim(),
                    status = SegmentStatus.TEXT_READY,
                    createdAt = now
                )
            }

        db.withTransaction {
            db.segmentDao().insertAll(segmentEntities)
            if (finalBatch.batchSummary.isNotBlank()) {
                db.batchSummaryDao().upsert(
                    BatchSummaryEntity(
                        id = "${bookId}_b${safeStart}_${safeEnd}",
                        bookId = bookId,
                        startPage = safeStart,
                        endPage = safeEnd,
                        summary = finalBatch.batchSummary.trim()
                    )
                )
            }
        }

        return segmentEntities
    }

    /**
     * Final safety net on a single page: keeps every valid segment Gemini produced,
     * drops invalid/duplicate indices, and cleanly attaches any skipped paragraph so
     * the page always completes.
     */
    private fun salvageSinglePageBatch(
        rawJson: String,
        expectedIndices: List<Int>,
        paragraphs: List<ParagraphEntity>
    ): RawExplanationBatchResponse {
        val cleaned = GeminiClient.stripCodeFences(rawJson)
        val parsed = runCatching {
            json.decodeFromString(RawExplanationBatchResponse.serializer(), cleaned)
        }.getOrNull() ?: runCatching {
            val list = json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(RawExplanationSegment.serializer()),
                cleaned
            )
            RawExplanationBatchResponse(segments = list)
        }.getOrNull()

        val expectedSet = expectedIndices.toSet()
        val used = mutableSetOf<Int>()
        val kept = mutableListOf<RawExplanationSegment>()

        parsed?.segments?.forEach { seg ->
            if (seg.explanation.isBlank()) return@forEach
            val valid = seg.paragraphs.filter { it in expectedSet && used.add(it) }
            if (valid.isNotEmpty()) {
                kept += RawExplanationSegment(valid, seg.explanation.trim())
            }
        }

        val missing = expectedIndices.filter { it !in used }
        if (missing.isNotEmpty()) {
            if (kept.isNotEmpty()) {
                val last = kept.removeAt(kept.lastIndex)
                kept += last.copy(paragraphs = (last.paragraphs + missing).sorted())
            } else {
                // Guaranteed non-empty fallback using the page text context
                val combined = paragraphs.joinToString(" ") { it.text }.take(400)
                kept += RawExplanationSegment(
                    paragraphs = expectedIndices,
                    explanation = "This passage continues the scene: $combined"
                )
            }
        }

        return RawExplanationBatchResponse(
            segments = kept,
            batchSummary = parsed?.batchSummary.orEmpty()
        )
    }

    private fun chunkParagraphs(
        paragraphs: List<ParagraphEntity>,
        maxWordsPerChunk: Int
    ): List<List<ParagraphEntity>> {
        val chunks = mutableListOf<List<ParagraphEntity>>()
        var current = mutableListOf<ParagraphEntity>()
        var wordCount = 0

        for (p in paragraphs) {
            if (current.isNotEmpty() && wordCount + p.wordCount > maxWordsPerChunk) {
                chunks += current
                current = mutableListOf()
                wordCount = 0
            }
            current += p
            wordCount += p.wordCount
        }
        if (current.isNotEmpty()) chunks += current
        return chunks
    }
}
