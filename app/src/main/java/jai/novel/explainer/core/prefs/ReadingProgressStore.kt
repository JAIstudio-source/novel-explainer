package jai.novel.explainer.core.prefs

import android.content.Context
import jai.novel.explainer.core.database.SegmentMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ModeProgress(
    val page: Int,
    val segmentId: String? = null,
    val scrollIndex: Int = 0,
    val audioPositionMs: Long = 0L
)

@Serializable
data class BookmarkEntry(
    val page: Int,
    val mode: String = SegmentMode.READ_ALOUD.name,
    val label: String = "Page $page",
    val segmentId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Stores manual user bookmarks (multiple per book) completely separately from
 * automatic per-mode reading progress, using SharedPreferences + commit()/apply()
 * so data always survives closing the app and switching between Read Aloud & Explain.
 */
class ReadingProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("reading_progress_v2", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun getBookmarks(bookId: String): List<BookmarkEntry> {
        val raw = prefs.getString(bookmarksKey(bookId), null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<BookmarkEntry>>(raw) }
            .getOrDefault(emptyList())
            .sortedBy { it.page }
    }

    fun toggleBookmark(
        bookId: String,
        page: Int,
        mode: SegmentMode,
        label: String,
        segmentId: String?
    ): Pair<Boolean, List<BookmarkEntry>> {
        val current = getBookmarks(bookId).toMutableList()
        val existingIdx = current.indexOfFirst { it.page == page }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            current.add(
                BookmarkEntry(
                    page = page,
                    mode = mode.name,
                    label = label.ifBlank { "Page $page" },
                    segmentId = segmentId,
                    createdAt = System.currentTimeMillis()
                )
            )
            added = true
        }
        val sorted = current.sortedBy { it.page }
        saveBookmarks(bookId, sorted)
        return added to sorted
    }

    fun removeBookmark(bookId: String, page: Int): List<BookmarkEntry> {
        val updated = getBookmarks(bookId).filterNot { it.page == page }
        saveBookmarks(bookId, updated)
        return updated
    }

    private fun saveBookmarks(bookId: String, list: List<BookmarkEntry>) {
        prefs.edit()
            .putString(bookmarksKey(bookId), json.encodeToString(list))
            .commit()
    }

    fun getModeProgress(bookId: String, mode: SegmentMode): ModeProgress? {
        val raw = prefs.getString(modeKey(bookId, mode), null) ?: return null
        return runCatching { json.decodeFromString<ModeProgress>(raw) }.getOrNull()
    }

    fun saveModeProgress(
        bookId: String,
        mode: SegmentMode,
        page: Int,
        segmentId: String? = null,
        scrollIndex: Int = 0,
        audioPositionMs: Long = 0L
    ) {
        if (page <= 0) return
        val entry = ModeProgress(
            page = page,
            segmentId = segmentId,
            scrollIndex = scrollIndex.coerceAtLeast(0),
            audioPositionMs = audioPositionMs.coerceAtLeast(0L)
        )
        prefs.edit()
            .putString(modeKey(bookId, mode), json.encodeToString(entry))
            .apply()
    }

    private fun bookmarksKey(bookId: String) = "bms_$bookId"
    private fun modeKey(bookId: String, mode: SegmentMode) = "prog_${bookId}_${mode.name}"
}
