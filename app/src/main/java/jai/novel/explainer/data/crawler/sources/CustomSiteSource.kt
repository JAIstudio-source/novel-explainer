package jai.novel.explainer.data.crawler.sources

import jai.novel.explainer.data.crawler.CrawledChapter
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.NovelChapterRef
import jai.novel.explainer.data.crawler.NovelDetail
import jai.novel.explainer.data.crawler.NovelSearchItem
import jai.novel.explainer.data.crawler.NovelSource
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

/**
 * Browseable source created dynamically when the user adds a site by URL.
 * Automatically discovers the site's search `<form>` (GET or POST), supports
 * lazy-loaded cover images (`data-src`, `data-lazy-src`, `srcset`, sibling imgs),
 * and delegates chapter extraction to [GenericUrlSource].
 */
class CustomSiteSource(
    override val id: String,
    override val name: String,
    override val baseUrl: String,
    private val http: CrawlerHttpClient,
    private val delegate: GenericUrlSource = GenericUrlSource(http)
) : NovelSource {
    override val description: String = "Custom source ($baseUrl)"

    private val origin: String = runCatching {
        val uri = URI(baseUrl)
        "${uri.scheme}://${uri.host}"
    }.getOrDefault(baseUrl.trimEnd('/'))

    private val host: String = runCatching { URI(baseUrl).host.orEmpty() }.getOrDefault("")

    override fun matchesUrl(url: String): Boolean =
        host.isNotBlank() && url.contains(host, ignoreCase = true)

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val doc = http.getDocument(baseUrl, referer = origin)
        return extractNovelLinks(doc)
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> = popular(page)

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return popular(page)
        val encodedPlus = URLEncoder.encode(trimmed, "UTF-8")
        val encodedSpace = encodedPlus.replace("+", "%20")
        val queryTokens = trimmed.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }

        // 1. Auto-discover the site's own <form> search endpoint from its homepage
        val discovered = runCatching {
            val home = http.getDocument(origin, referer = origin)
            discoverSearchForm(home)
        }.getOrNull()

        if (discovered != null) {
            val (actionUrl, method, paramName) = discovered
            val formDoc = runCatching {
                if (method.equals("post", ignoreCase = true)) {
                    http.postFormDocument(
                        url = actionUrl,
                        formParams = mapOf(paramName to trimmed),
                        referer = origin
                    )
                } else {
                    val sep = if (actionUrl.contains('?')) "&" else "?"
                    http.getDocument(
                        url = "$actionUrl$sep$paramName=$encodedPlus",
                        referer = origin
                    )
                }
            }.getOrNull()
            if (formDoc != null) {
                val matched = extractNovelLinks(formDoc)
                val ranked = rankByQuery(matched, trimmed, queryTokens)
                if (ranked.isNotEmpty()) return ranked
            }
        }

        // 2. Common web novel search endpoints (GET + POST)
        val getCandidates = listOf(
            "$origin/search?keyword=$encodedPlus&page=${page.coerceAtLeast(1)}",
            "$origin/search?q=$encodedPlus&page=${page.coerceAtLeast(1)}",
            "$origin/search/?searchkey=$encodedPlus",
            "$origin/catalog/?search=$encodedPlus&page=${page.coerceAtLeast(1)}",
            "$origin/search/$encodedSpace/page/${page.coerceAtLeast(1)}/",
            "$origin/search/$encodedSpace/",
            "$origin/fictions/search?title=$encodedPlus&page=${page.coerceAtLeast(1)}",
            "$origin/?s=$encodedPlus&post_type=fiction",
            "$origin/?s=$encodedPlus",
            "$origin/?s=$encodedPlus&post_type=wp-manga"
        )

        var fallbackItems: List<NovelSearchItem> = emptyList()
        for (url in getCandidates) {
            val doc = runCatching { http.getDocument(url, referer = origin) }.getOrNull() ?: continue
            val items = extractNovelLinks(doc)
            if (items.isEmpty()) continue
            val matching = items.filter { matchesQuery(it.title, trimmed, queryTokens) }
            if (matching.isNotEmpty()) {
                return rankByQuery(matching, trimmed, queryTokens)
            }
            if (fallbackItems.isEmpty()) fallbackItems = items
        }

        // 3. Try FreeWebNovel-style POST search
        val postDoc = runCatching {
            http.postFormDocument(
                url = "$origin/search",
                formParams = mapOf("searchkey" to trimmed),
                referer = "$origin/"
            )
        }.getOrNull()
        if (postDoc != null) {
            val items = extractNovelLinks(postDoc)
            val matching = items.filter { matchesQuery(it.title, trimmed, queryTokens) }
            if (matching.isNotEmpty()) return rankByQuery(matching, trimmed, queryTokens)
            if (fallbackItems.isEmpty()) fallbackItems = items
        }

        return rankByQuery(fallbackItems, trimmed, queryTokens)
    }

    private fun discoverSearchForm(doc: Document): Triple<String, String, String>? {
        val forms = doc.select("form")
        for (form in forms) {
            val input = form.selectFirst(
                "input[type=search], input[name*=search], input[name*=key], " +
                    "input[name=q], input[name=s], input[name=query], input[name=title]"
            ) ?: continue
            val paramName = input.attr("name").trim()
            if (paramName.isEmpty()) continue
            val rawAction = form.absUrl("action").ifBlank { "$origin/search" }
            val method = form.attr("method").ifBlank { "get" }
            return Triple(rawAction, method, paramName)
        }
        return null
    }

    private fun matchesQuery(title: String, fullQuery: String, tokens: List<String>): Boolean {
        val lower = title.lowercase()
        if (lower.contains(fullQuery.lowercase())) return true
        return tokens.isNotEmpty() && tokens.any { lower.contains(it) }
    }

    private fun rankByQuery(
        items: List<NovelSearchItem>,
        fullQuery: String,
        tokens: List<String>
    ): List<NovelSearchItem> {
        val q = fullQuery.lowercase()
        return items.sortedByDescending { item ->
            val t = item.title.lowercase()
            when {
                t == q -> 100
                t.startsWith(q) -> 80
                t.contains(q) -> 60
                tokens.isNotEmpty() && tokens.all { t.contains(it) } -> 40
                tokens.isNotEmpty() -> tokens.count { t.contains(it) } * 10
                else -> 0
            } + (if (!item.coverUrl.isNullOrBlank()) 1 else 0)
        }
    }

    override suspend fun fetchDetail(url: String): NovelDetail =
        delegate.fetchDetail(url).copy(sourceId = id)

    override suspend fun fetchChapter(chapter: NovelChapterRef): CrawledChapter =
        delegate.fetchChapter(chapter)

    fun extractNovelLinks(doc: Document): List<NovelSearchItem> {
        val novelUrlPattern = Regex("(/novel/|/book/|/series/|/fiction/|/b/|/stories/|/novels/)", RegexOption.IGNORE_CASE)
        val byUrl = LinkedHashMap<String, NovelSearchItem>()

        fun putOrUpgrade(item: NovelSearchItem) {
            val existing = byUrl[item.url]
            if (existing == null) {
                byUrl[item.url] = item
            } else {
                val betterTitle = if (existing.title.length < 3 && item.title.length >= 3) item.title else existing.title
                val betterCover = existing.coverUrl ?: item.coverUrl
                byUrl[item.url] = existing.copy(title = betterTitle, coverUrl = betterCover)
            }
        }

        // 1. Prefer structured cards/rows
        val cards = doc.select(
            "div.li-row, div.list-novel div.row, div.search_main_box, div.fiction-list-item, " +
                "div.manga-grid-list a.item, div.novel-item, div.book-item, article.shortstory, " +
                "div.page-item-detail, div.c-tabs-item__content, article"
        )
        for (card in cards) {
            val a = if (card.tagName() == "a") card else card.selectFirst("h1 a, h2 a, h3 a, h4 a, a[href]")
            if (a == null) continue
            val href = a.absUrl("href").substringBefore('#').trim()
            if (href.isBlank() || href.startsWith("javascript:", ignoreCase = true)) continue
            if (href.contains("/chapter", ignoreCase = true)) continue
            val title = (a.attr("title").ifBlank { card.selectFirst("h1, h2, h3, h4, .title")?.text().orEmpty() }
                .ifBlank { a.text() }).trim()
            if (title.length < 2 || title.length > 140) continue
            val cover = extractCoverUrl(card) ?: extractCoverUrl(card.parent())
            putOrUpgrade(
                NovelSearchItem(
                    sourceId = id,
                    title = title,
                    url = href,
                    coverUrl = cover
                )
            )
            if (byUrl.size >= 50) return byUrl.values.toList()
        }

        // 2. Fallback: scan anchor links and check sibling/parent containers for cover <img>
        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href").substringBefore('#').trim()
            if (href.isBlank() || !novelUrlPattern.containsMatchIn(href)) continue
            if (href.contains("/chapter", ignoreCase = true)) continue
            val title = a.attr("title").ifBlank { a.text() }.trim()
            val cover = extractCoverUrl(a)
                ?: a.parent()?.let { extractCoverUrl(it) }
                ?: a.parent()?.parent()?.let { extractCoverUrl(it) }
            if (title.length < 2 && cover == null) continue
            putOrUpgrade(
                NovelSearchItem(
                    sourceId = id,
                    title = title.ifBlank { href.trimEnd('/').substringAfterLast('/').replace('-', ' ') },
                    url = href,
                    coverUrl = cover
                )
            )
            if (byUrl.size >= 50) break
        }
        return byUrl.values.filter { it.title.length >= 2 }.toList()
    }

    private fun extractCoverUrl(container: Element?): String? {
        if (container == null) return null
        val img = container.selectFirst("img") ?: return null
        val candidates = listOf(
            img.attr("data-src"),
            img.attr("data-lazy-src"),
            img.attr("data-original"),
            img.attr("data-cfsrc"),
            img.attr("src"),
            img.attr("srcset").split(',').firstOrNull()?.trim()?.substringBefore(' ').orEmpty()
        )
        for (raw in candidates) {
            val clean = raw.trim()
            if (clean.isBlank() || clean.startsWith("data:") || clean.contains("placeholder", ignoreCase = true)) {
                continue
            }
            return when {
                clean.startsWith("http://", true) || clean.startsWith("https://", true) -> clean
                clean.startsWith("//") -> "https:$clean"
                clean.startsWith("/") -> "$origin$clean"
                else -> "$origin/$clean"
            }
        }
        return null
    }
}
