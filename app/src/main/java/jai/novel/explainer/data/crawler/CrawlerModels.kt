package jai.novel.explainer.data.crawler

import kotlinx.serialization.Serializable

@Serializable
data class NovelSearchItem(
    val sourceId: String,
    val title: String,
    val url: String,
    val coverUrl: String? = null,
    val author: String? = null,
    val latestChapter: String? = null,
    val rating: String? = null
)

@Serializable
data class NovelChapterRef(
    val index: Int,
    val title: String,
    val url: String
)

@Serializable
data class NovelDetail(
    val sourceId: String,
    val title: String,
    val url: String,
    val author: String? = null,
    val coverUrl: String? = null,
    val synopsis: String? = null,
    val status: String? = null,
    val genres: List<String> = emptyList(),
    val chapters: List<NovelChapterRef> = emptyList()
)

data class CrawledChapter(
    val index: Int,
    val title: String,
    val paragraphs: List<String>
)

@Serializable
data class CrawledSourceMeta(
    val sourceId: String,
    val sourceUrl: String,
    val coverUrl: String? = null,
    val downloadedChapterUrls: List<String> = emptyList(),
    val totalChaptersAtDownload: Int = 0,
    val downloadedAt: Long = 0L
)

enum class DownloadPhase {
    IDLE,
    DOWNLOADING,
    SAVING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class CrawlDownloadState(
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val novelTitle: String = "",
    val novelUrl: String = "",
    val completedChapters: Int = 0,
    val totalChapters: Int = 0,
    val currentChapterTitle: String = "",
    val savedBookId: String? = null,
    val errorMessage: String? = null
) {
    val progress: Float
        get() = if (totalChapters <= 0) 0f else (completedChapters.toFloat() / totalChapters).coerceIn(0f, 1f)

    val isActive: Boolean
        get() = phase == DownloadPhase.DOWNLOADING || phase == DownloadPhase.SAVING
}
