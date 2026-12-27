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
 * Crawler for ReadNovelFull (https://readnovelfull.com).
 * Verified live: HTTP 200, zero Cloudflare, crisp HD covers (`t-300x439`),
 * AJAX full chapter archive (`ul.list-chapter`), and `div#chr-content` prose.
 */
class ReadNovelFullSource(
    private val http: CrawlerHttpClient,
    override val baseUrl: String = "https://readnovelfull.com"
) : NovelSource {
    override val id = "readnovelfull"
    override val name = "ReadNovelFull"
    override val description = "Huge catalog of translated light novels, xianxia & wuxia"

    override fun matchesUrl(url: String): Boolean =
        url.contains("readnovelfull.com", ignoreCase = true)

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/novel-list/most-popular-novel?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/novel-list/latest-release-novel?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun completed(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/novel-list/completed-novel?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/novel-list/search?keyword=$encoded&page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    private fun parseListPage(doc: Document): List<NovelSearchItem> {
        return doc.select("div.list-novel div.row").mapNotNull { row ->
            val link = row.selectFirst("h3.novel-title a") ?: return@mapNotNull null
            val title = link.attr("title").ifBlank { link.text() }.trim()
            val href = link.absUrl("href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (title.isBlank()) return@mapNotNull null

            val author = row.selectFirst("span.author")?.text()?.trim()?.takeIf { it.isNotBlank() }
            val coverUrl = row.selectFirst("img.cover, img")?.let { img ->
                val raw = img.absUrl("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
                // Upgrade 80x113 list thumbnails to crisp 300x439 HD covers
                raw?.replace("/thumb/t-80x113/", "/thumb/t-300x439/")
            }
            val latestChapter = row.selectFirst("div.text-info a span.chr-text, div.text-info a")
                ?.text()?.trim()?.takeIf { it.isNotBlank() }

            NovelSearchItem(
                sourceId = id,
                title = title,
                url = href,
                coverUrl = coverUrl,
                author = author,
                latestChapter = latestChapter
            )
        }.distinctBy { it.url }
    }

    override suspend fun fetchDetail(url: String): NovelDetail {
        val doc = http.getDocument(url, referer = "$baseUrl/")
        val title = doc.selectFirst("h3.title")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "Untitled Novel"

        val coverUrl = doc.selectFirst("div.book img")?.let { img ->
            val raw = img.absUrl("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
            raw?.replace("/thumb/t-80x113/", "/thumb/t-300x439/")
        } ?: doc.selectFirst("meta[property=og:image]")?.attr("content")

        val synopsis = doc.selectFirst("div.desc-text")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()

        val author = doc.select("ul.info li, div.info div").firstOrNull {
            it.text().contains("Author", ignoreCase = true)
        }?.select("a")?.joinToString(", ") { it.text().trim() }?.takeIf { it.isNotBlank() }

        val genres = doc.select("ul.info li, div.info div").firstOrNull {
            it.text().contains("Genre", ignoreCase = true)
        }?.select("a")?.map { it.text().trim() }.orEmpty()

        val status = doc.select("ul.info li, div.info div").firstOrNull {
            it.text().contains("Status", ignoreCase = true)
        }?.selectFirst("a")?.text()?.trim()

        val chapters = mutableListOf<NovelChapterRef>()
        val seen = mutableSetOf<String>()
        val novelId = doc.selectFirst("div#rating")?.attr("data-novel-id")?.takeIf { it.isNotBlank() }

        if (!novelId.isNullOrBlank()) {
            runCatching {
                val ajaxDoc = http.getDocument(
                    url = "$baseUrl/ajax/chapter-archive?novelId=$novelId",
                    referer = url
                )
                ajaxDoc.select("ul.list-chapter li a").forEach { a ->
                    val chUrl = a.absUrl("href").takeIf { it.isNotBlank() } ?: return@forEach
                    if (seen.add(chUrl)) {
                        chapters += NovelChapterRef(
                            index = chapters.size + 1,
                            title = a.attr("title").ifBlank { a.text() }.trim()
                                .ifBlank { "Chapter ${chapters.size + 1}" },
                            url = chUrl
                        )
                    }
                }
            }
        }

        if (chapters.isEmpty()) {
            doc.select("ul.list-chapter li a").forEach { a ->
                val chUrl = a.absUrl("href").takeIf { it.isNotBlank() } ?: return@forEach
                if (seen.add(chUrl)) {
                    chapters += NovelChapterRef(
                        index = chapters.size + 1,
                        title = a.attr("title").ifBlank { a.text() }.trim()
                            .ifBlank { "Chapter ${chapters.size + 1}" },
                        url = chUrl
                    )
                }
            }
        }

        return NovelDetail(
            sourceId = id,
            title = title,
            url = url,
            author = author,
            coverUrl = coverUrl,
            synopsis = synopsis,
            status = status,
            genres = genres,
            chapters = chapters
        )
    }

    override suspend fun fetchChapter(chapter: NovelChapterRef): CrawledChapter {
        val doc = http.getDocument(chapter.url, referer = "$baseUrl/")
        val content = doc.selectFirst("div#chr-content")
            ?: doc.selectFirst("div#chapter-content")
            ?: doc.selectFirst("div.chapter-c")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(content)
        val title = doc.selectFirst("a.chr-title span.chr-text, h2")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: chapter.title
        return CrawledChapter(
            index = chapter.index,
            title = title,
            paragraphs = paragraphs
        )
    }
}
