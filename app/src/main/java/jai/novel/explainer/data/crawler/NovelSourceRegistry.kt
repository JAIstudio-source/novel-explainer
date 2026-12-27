package jai.novel.explainer.data.crawler

import jai.novel.explainer.data.crawler.sources.AllNovelFullSource
import jai.novel.explainer.data.crawler.sources.CustomSiteSource
import jai.novel.explainer.data.crawler.sources.GenericUrlSource
import jai.novel.explainer.data.crawler.sources.NovelLightSource
import jai.novel.explainer.data.crawler.sources.RanobesSource
import jai.novel.explainer.data.crawler.sources.ReadNovelFullSource
import jai.novel.explainer.data.crawler.sources.RoyalRoadSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.net.URI

data class GlobalCrawlResult(
    val items: List<NovelSearchItem>,
    val sourcesSucceeded: Int,
    val sourcesTotal: Int,
    val failedSourceNames: List<String>
)

/**
 * Central registry of built-in AND user-added light/web novel crawler sources.
 */
class NovelSourceRegistry(
    private val http: CrawlerHttpClient,
    private val customSourceStore: CustomSourceStore? = null
) {
    val readNovelFull = ReadNovelFullSource(http)
    val allNovelFull = AllNovelFullSource(http)
    val ranobes = RanobesSource(http)
    val novelLight = NovelLightSource(http)
    val royalRoad = RoyalRoadSource(http)
    val genericUrl = GenericUrlSource(http)

    private val builtInSources: List<NovelSource> = listOf(
        readNovelFull,
        allNovelFull,
        ranobes,
        novelLight,
        royalRoad
    )

    private fun customSources(): List<NovelSource> {
        val entries = customSourceStore?.entries?.value.orEmpty()
        return entries.map { entry ->
            CustomSiteSource(
                id = entry.id,
                name = entry.name,
                baseUrl = entry.baseUrl,
                http = http,
                delegate = genericUrl
            )
        }
    }

    /** Reactive list of all browseable sources (built-in + user-added). */
    val browseSourcesFlow: Flow<List<NovelSource>>? =
        customSourceStore?.entries?.map { entries ->
            builtInSources + entries.map { entry ->
                CustomSiteSource(
                    id = entry.id,
                    name = entry.name,
                    baseUrl = entry.baseUrl,
                    http = http,
                    delegate = genericUrl
                )
            }
        }

    /** Snapshot of all browseable sources (built-in + user-added). */
    val browseSources: List<NovelSource>
        get() = builtInSources + customSources()

    private val allSources: List<NovelSource>
        get() = browseSources + genericUrl

    fun byId(id: String): NovelSource =
        allSources.firstOrNull { it.id == id } ?: genericUrl

    fun matchUrl(url: String): NovelSource =
        browseSources.firstOrNull { it.matchesUrl(url) } ?: genericUrl

    fun isCustomSource(id: String): Boolean =
        id.startsWith("custom_")

    fun removeCustomSource(id: String) {
        customSourceStore?.remove(id)
    }

    /**
     * Tests whether [rawUrl] is crawlable (triggering app-managed Cloudflare
     * WebView verification if needed), persists it as a custom source, and
     * returns the new [NovelSource] plus how many novel links were detected.
     */
    suspend fun addCustomSourceByUrl(rawUrl: String): Pair<NovelSource, Int> {
        val normalized = rawUrl.trim().let {
            if (!it.startsWith("http://", true) && !it.startsWith("https://", true)) "https://$it" else it
        }.trimEnd('/')
        val uri = URI(normalized)
        val host = uri.host?.removePrefix("www.")
            ?: throw IllegalArgumentException("Invalid site URL.")
        val baseUrl = "${uri.scheme}://${uri.host}"
        val id = "custom_${host.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
        val prettyName = host.substringBefore('.').replaceFirstChar { it.uppercase() }

        val candidate = CustomSiteSource(
            id = id,
            name = prettyName,
            baseUrl = baseUrl,
            http = http,
            delegate = genericUrl
        )

        val doc = http.getDocument(normalized, referer = baseUrl)
        val detected = candidate.extractNovelLinks(doc)
        if (detected.isEmpty()) {
            throw IllegalStateException(
                "Could not detect novel links on $host. Try using \"Open Novel URL\" for a specific novel page instead."
            )
        }

        val siteTitle = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 24 }
            ?: prettyName

        val entry = CustomSourceEntry(
            id = id,
            name = siteTitle,
            baseUrl = normalized
        )
        customSourceStore?.addOrUpdate(entry)
        return CustomSiteSource(
            id = entry.id,
            name = entry.name,
            baseUrl = entry.baseUrl,
            http = http,
            delegate = genericUrl
        ) to detected.size
    }

    suspend fun globalPopular(page: Int = 1, forceRefresh: Boolean = false): GlobalCrawlResult {
        val key = "global:popular:$page"
        if (!forceRefresh) CrawlerCache.getGlobalFeed(key)?.let { return it }
        return queryAllSources { source -> source.popular(page) }.also {
            CrawlerCache.putGlobalFeed(key, it)
        }
    }

    suspend fun globalLatest(page: Int = 1, forceRefresh: Boolean = false): GlobalCrawlResult {
        val key = "global:latest:$page"
        if (!forceRefresh) CrawlerCache.getGlobalFeed(key)?.let { return it }
        return queryAllSources { source -> source.latest(page) }.also {
            CrawlerCache.putGlobalFeed(key, it)
        }
    }

    suspend fun globalCompleted(page: Int = 1, forceRefresh: Boolean = false): GlobalCrawlResult {
        val key = "global:completed:$page"
        if (!forceRefresh) CrawlerCache.getGlobalFeed(key)?.let { return it }
        return queryAllSources { source -> source.completed(page) }.also {
            CrawlerCache.putGlobalFeed(key, it)
        }
    }

    suspend fun globalSearch(query: String, page: Int = 1, forceRefresh: Boolean = false): GlobalCrawlResult {
        val trimmed = query.trim()
        val key = "global:search:${trimmed.lowercase()}:$page"
        if (!forceRefresh) CrawlerCache.getGlobalFeed(key)?.let { return it }
        val raw = queryAllSources { source -> source.search(trimmed, page) }
        val tokens = trimmed.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        val ranked = raw.items.sortedByDescending { item ->
            val t = item.title.lowercase()
            val q = trimmed.lowercase()
            val score = when {
                t == q -> 100
                t.startsWith(q) -> 80
                t.contains(q) -> 60
                tokens.isNotEmpty() && tokens.all { t.contains(it) } -> 45
                tokens.isNotEmpty() -> tokens.count { t.contains(it) } * 12
                else -> 0
            }
            score + (if (!item.coverUrl.isNullOrBlank()) 1 else 0)
        }
        return raw.copy(items = ranked).also {
            CrawlerCache.putGlobalFeed(key, it)
        }
    }

    private suspend fun queryAllSources(
        block: suspend (NovelSource) -> List<NovelSearchItem>
    ): GlobalCrawlResult = coroutineScope {
        val currentSources = browseSources
        val results = currentSources.map { source ->
            async {
                source to runCatching { block(source) }.getOrNull()
            }
        }.awaitAll()

        val succeededLists = mutableListOf<List<NovelSearchItem>>()
        val failedNames = mutableListOf<String>()

        for ((source, list) in results) {
            if (list != null) {
                succeededLists += list
            } else {
                failedNames += source.name
            }
        }

        val interleaved = mutableListOf<NovelSearchItem>()
        val maxLen = succeededLists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in succeededLists) {
                if (i < list.size) {
                    interleaved += list[i]
                }
            }
        }

        GlobalCrawlResult(
            items = interleaved.distinctBy { it.url },
            sourcesSucceeded = succeededLists.size,
            sourcesTotal = currentSources.size,
            failedSourceNames = failedNames
        )
    }
}
