package jai.novel.explainer.data.crawler.sources

import jai.novel.explainer.data.crawler.CrawledChapter
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.HtmlParagraphExtractor
import jai.novel.explainer.data.crawler.NovelChapterRef
import jai.novel.explainer.data.crawler.NovelDetail
import jai.novel.explainer.data.crawler.NovelSearchItem
import jai.novel.explainer.data.crawler.NovelSource
import org.jsoup.nodes.Document
import java.net.URLEncoder

/**
 * Crawler for Ranobes (https://ranobes.net).
 * Verified live: HTTP 200, zero Cloudflare, real `.webp` covers, clean
 * `/chapters/<id>/` chapter listing, and `div#arrticle` chapter prose.
 */
class RanobesSource(
    private val http: CrawlerHttpClient,
    override val baseUrl: String = "https://ranobes.net"
) : NovelSource {
    override val id = "ranobes"
    override val name = "Ranobes"
    override val description = "Translated web novels, light novels & cultivation"

    override fun matchesUrl(url: String): Boolean =
        url.contains("ranobes.net", ignoreCase = true) || url.contains("ranobes.top", ignoreCase = true)

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/novels/page/${page.coerceAtLeast(1)}/"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/updates/page/${page.coerceAtLeast(1)}/"
        val doc = runCatching { http.getDocument(url, referer = "$baseUrl/") }.getOrNull()
        val parsed = doc?.let { parseListPage(it) }.orEmpty()
        return if (parsed.isNotEmpty()) parsed else popular(page)
    }

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val url = "$baseUrl/search/$encoded/page/${page.coerceAtLeast(1)}/"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    private fun parseListPage(doc: Document): List<NovelSearchItem> {
        return doc.select("article.shortstory").mapNotNull { article ->
            val titleLink = article.selectFirst("h2.title a") ?: return@mapNotNull null
            val title = titleLink.text().trim()
            val href = titleLink.absUrl("href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (title.isBlank()) return@mapNotNull null

            val coverUrl = article.selectFirst("img.cover__img, figure.cover img, img")?.let { img ->
                img.absUrl("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
            }
            val rating = article.selectFirst("div.r-rate strong")?.text()?.trim()?.takeIf { it.isNotBlank() }
            val latestChapter = article.selectFirst("a.up_label")?.text()?.trim()?.takeIf { it.isNotBlank() }

            NovelSearchItem(
                sourceId = id,
                title = title,
                url = href,
                coverUrl = coverUrl,
                latestChapter = latestChapter,
                rating = rating
            )
        }.distinctBy { it.url }
    }

    override suspend fun fetchDetail(url: String): NovelDetail {
        val doc = http.getDocument(url, referer = "$baseUrl/")
        val title = doc.selectFirst("h1.title, h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "Untitled Novel"

        val coverUrl = doc.selectFirst("div.poster img, figure.cover img, img.cover__img")?.let { img ->
            img.absUrl("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
        } ?: doc.selectFirst("meta[property=og:image]")?.attr("content")

        val synopsis = doc.selectFirst("div.moreless__full, div.cont-text")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()

        val author = doc.selectFirst("span[itemprop=creator] a, li[title*=Author] a")?.text()?.trim()
        val status = doc.selectFirst("li:contains(Status) a, span.status")?.text()?.trim()
        val genres = doc.select("div.links a[href*=/tags/], span[itemprop=genre] a")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(8)

        val novelId = Regex("/novels/(\\d+)-").find(url)?.groupValues?.getOrNull(1)
            ?: Regex("/chapters/(\\d+)/").find(doc.html())?.groupValues?.getOrNull(1)

        val chapters = mutableListOf<NovelChapterRef>()
        val seen = mutableSetOf<String>()

        if (!novelId.isNullOrBlank()) {
            runCatching {
                val tocDoc = http.getDocument("$baseUrl/chapters/$novelId/", referer = url)
                val chapterPattern = Regex("https?://ranobes\\.net/[a-z0-9-]+-\\d+/\\d+\\.html", RegexOption.IGNORE_CASE)
                tocDoc.select("a[href]").forEach { a ->
                    val chUrl = a.absUrl("href").trim()
                    if (!chapterPattern.matches(chUrl)) return@forEach
                    val chTitle = a.attr("title").ifBlank { a.text() }.trim()
                    if (chTitle.isBlank() || !seen.add(chUrl)) return@forEach
                    chapters += NovelChapterRef(
                        index = chapters.size + 1,
                        title = chTitle,
                        url = chUrl
                    )
                }
            }
        }

        // Ranobes lists chapters newest-first on /chapters/<id>/ — reverse to ascending reading order
        val ordered = chapters.reversed().mapIndexed { idx, ref -> ref.copy(index = idx + 1) }

        return NovelDetail(
            sourceId = id,
            title = title,
            url = url,
            author = author,
            coverUrl = coverUrl,
            synopsis = synopsis,
            status = status,
            genres = genres,
            chapters = ordered
        )
    }

    override suspend fun fetchChapter(chapter: NovelChapterRef): CrawledChapter {
        val doc = http.getDocument(chapter.url, referer = "$baseUrl/")
        // Ranobes uses the intentionally double-'r' id="arrticle"
        val content = doc.selectFirst("div#arrticle")
            ?: doc.selectFirst("div.text")
            ?: doc.selectFirst("article")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(content)
        val title = doc.selectFirst("h1.title, h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: chapter.title
        return CrawledChapter(
            index = chapter.index,
            title = title,
            paragraphs = paragraphs
        )
    }
}
