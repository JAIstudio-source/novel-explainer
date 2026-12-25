package jai.novel.explainer.work

import jai.novel.explainer.core.database.SegmentMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow

enum class PrepPhase {
    IDLE,
    BUILDING_STORY_BIBLE,
    EXPLAINING_TEXT,
    PREPARING_READ_ALOUD,
    GENERATING_VOICEOVER,
    COMPLETED,
    PAUSED_OR_ERROR
}

data class BookPreparationProgress(
    val bookId: String,
    val mode: SegmentMode = SegmentMode.EXPLAIN,
    val phase: PrepPhase = PrepPhase.IDLE,
    val current: Int = 0,
    val total: Int = 0,
    val detail: String = "",
    val snippet: String = "",
    val isActive: Boolean = false,
    val error: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val fraction: Float
        get() = if (total > 0) (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * In-memory reactive progress bus updated by background WorkManager workers so
 * both Library and Reader display live phase, counts, and segment snippets without delay.
 */
class PreparationProgressStore {
    private val _byBook = MutableStateFlow<Map<String, BookPreparationProgress>>(emptyMap())
    val allProgress: StateFlow<Map<String, BookPreparationProgress>> = _byBook.asStateFlow()

    fun observe(bookId: String): Flow<BookPreparationProgress?> =
        _byBook.map { it[bookId] }

    fun update(progress: BookPreparationProgress) {
        _byBook.value = _byBook.value + (progress.bookId to progress.copy(updatedAt = System.currentTimeMillis()))
    }

    fun clear(bookId: String) {
        _byBook.value = _byBook.value - bookId
    }
}
