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
 * Crawler for AllNovelFull (https://allnovelfull.net).
 * Verified live: HTTP 200, zero Cloudflare, real `.jpg` covers hosted directly
 * on allnovelfull.net, full chapter lists, and clean `div#chapter-content` prose.
 */
class AllNovelFullSource(
    private val http: CrawlerHttpClient,
    override val baseUrl: String = "https://allnovelfull.net"
) : NovelSource {
    override val id = "allnovelfull"
    override val name = "AllNovelFull"
    override val description = "Translated light novels, xianxia, wuxia & web novels"

    override fun matchesUrl(url: String): Boolean =
        url.contains("allnovelfull.net", ignoreCase = true)

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/most-popular?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/latest-release-novel?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun completed(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/completed-novel?page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/search?keyword=$encoded&page=${page.coerceAtLeast(1)}"
        return parseListPage(http.getDocument(url, referer = "$baseUrl/"))
    }

    private fun parseListPage(doc: Document): List<NovelSearchItem> {
        return doc.select("div.li-row").mapNotNull { row ->
            val link = row.selectFirst("h3.tit a, div.txt h3 a, div.pic a") ?: return@mapNotNull null
            val title = link.attr("title").ifBlank { link.text() }.trim()
            val href = link.absUrl("href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (title.isBlank()) return@mapNotNull null

            val coverUrl = row.selectFirst("div.pic img, img")?.let { img ->
                // Prefer `src` first (always present & verified 200 OK JPEG); fall back to `data-src` / `srcset`
                val rawSrc = img.attr("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?: img.attr("data-src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?: img.attr("srcset").split(',').map { it.trim().substringBefore(' ') }
                        .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                    ?: ""
                when {
                    rawSrc.isBlank() -> null
                    rawSrc.startsWith("http", ignoreCase = true) -> rawSrc
                    rawSrc.startsWith("//") -> "https:$rawSrc"
                    rawSrc.startsWith("/") -> "$baseUrl$rawSrc"
                    else -> "$baseUrl/$rawSrc"
                }
            }
            val latestChapter = row.selectFirst("div.item a.chapter, span.s1, a.chapter")
                ?.text()?.trim()?.takeIf { it.isNotBlank() }
            val author = row.selectFirst("span.author")?.text()?.trim()?.takeIf { it.isNotBlank() }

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
        val title = doc.selectFirst("h1.tit, h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "Untitled Novel"

        val coverUrl = doc.selectFirst("div.pic img")?.let { img ->
            img.absUrl("src").takeIf { it.isNotBlank() && !it.startsWith("data:") }
                ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
        } ?: doc.selectFirst("meta[property=og:image]")?.attr("content")

        val synopsis = doc.selectFirst("div.inner div.desc-text, div.m-desc div.inner, div.txt p")
            ?.text()?.trim()

        val author = doc.select("div.item").firstOrNull {
            it.text().contains("Author", ignoreCase = true)
        }?.select("a")?.joinToString(", ") { it.text().trim() }?.takeIf { it.isNotBlank() }

        val genres = doc.select("div.item").firstOrNull {
            it.text().contains("Genre", ignoreCase = true)
        }?.select("a")?.map { it.text().trim() }.orEmpty()

        val status = doc.select("div.item").firstOrNull {
            it.text().contains("Status", ignoreCase = true)
        }?.selectFirst("a, span.s1")?.text()?.trim()

        val chapters = mutableListOf<NovelChapterRef>()
        val seen = mutableSetOf<String>()
        val chapterLinks = doc.select("ul#idData li a, div.m-newest2 ul.ul-list5 li a, ul.ul-list5 li a")
        chapterLinks.forEach { a ->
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
        val content = doc.selectFirst("div#chapter-content")
            ?: doc.selectFirst("div#article")
            ?: doc.selectFirst("div.txt")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(content)
        val title = doc.selectFirst("span.chapter, h2")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: chapter.title
        return CrawledChapter(
            index = chapter.index,
            title = title,
            paragraphs = paragraphs
        )
    }
}
