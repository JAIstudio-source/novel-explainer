package jai.novel.explainer.data.crawler

import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory TTL cache for discovery feeds, search results, and novel details
 * so switching tabs or reopening a novel renders instantaneously without re-crawling.
 */
object CrawlerCache {
    private const val FEED_TTL_MS = 15L * 60L * 1000L // 15 minutes
    private const val DETAIL_TTL_MS = 30L * 60L * 1000L // 30 minutes

    private data class Entry<T>(val value: T, val storedAtMs: Long)

    private val feedCache = ConcurrentHashMap<String, Entry<List<NovelSearchItem>>>()
    private val globalFeedCache = ConcurrentHashMap<String, Entry<GlobalCrawlResult>>()
    private val detailCache = ConcurrentHashMap<String, Entry<NovelDetail>>()

    fun getFeed(key: String): List<NovelSearchItem>? {
        val entry = feedCache[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > FEED_TTL_MS) {
            feedCache.remove(key)
            return null
        }
        return entry.value
    }

    fun putFeed(key: String, items: List<NovelSearchItem>) {
        if (items.isNotEmpty()) {
            feedCache[key] = Entry(items, System.currentTimeMillis())
        }
    }

    fun getGlobalFeed(key: String): GlobalCrawlResult? {
        val entry = globalFeedCache[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > FEED_TTL_MS) {
            globalFeedCache.remove(key)
            return null
        }
        return entry.value
    }

    fun putGlobalFeed(key: String, result: GlobalCrawlResult) {
        if (result.items.isNotEmpty()) {
            globalFeedCache[key] = Entry(result, System.currentTimeMillis())
        }
    }

    fun getDetail(url: String): NovelDetail? {
        val entry = detailCache[url] ?: return null
        if (System.currentTimeMillis() - entry.storedAtMs > DETAIL_TTL_MS) {
            detailCache.remove(url)
            return null
        }
        return entry.value
    }

    fun putDetail(url: String, detail: NovelDetail) {
        detailCache[url] = Entry(detail, System.currentTimeMillis())
    }

    fun invalidateFeeds() {
        feedCache.clear()
        globalFeedCache.clear()
    }

    fun invalidateDetail(url: String) {
        detailCache.remove(url)
    }

    fun clearAll() {
        feedCache.clear()
        globalFeedCache.clear()
        detailCache.clear()
    }
}
