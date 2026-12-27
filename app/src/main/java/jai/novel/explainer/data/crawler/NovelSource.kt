package jai.novel.explainer.data.crawler

/**
 * Contract for any light novel source crawler (like LNReader / QuickNovel plugins).
 */
interface NovelSource {
    val id: String
    val name: String
    val baseUrl: String
    val description: String

    /** Whether this source supports browsing popular / trending novels. */
    val supportsBrowse: Boolean get() = true

    /** Whether this source supports keyword search. */
    val supportsSearch: Boolean get() = true

    /** Returns true if this source knows how to parse the given URL directly. */
    fun matchesUrl(url: String): Boolean = url.contains(baseUrl.removePrefix("https://").removePrefix("http://"), ignoreCase = true)

    suspend fun popular(page: Int = 1): List<NovelSearchItem>

    suspend fun latest(page: Int = 1): List<NovelSearchItem> = popular(page)

    suspend fun completed(page: Int = 1): List<NovelSearchItem> = popular(page)

    suspend fun search(query: String, page: Int = 1): List<NovelSearchItem>

    suspend fun fetchDetail(url: String): NovelDetail

    suspend fun fetchChapter(chapter: NovelChapterRef): CrawledChapter
}
