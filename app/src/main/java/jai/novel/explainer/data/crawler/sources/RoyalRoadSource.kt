package jai.novel.explainer.data.crawler.sources

import jai.novel.explainer.data.crawler.CrawledChapter
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.HtmlParagraphExtractor
import jai.novel.explainer.data.crawler.NovelChapterRef
import jai.novel.explainer.data.crawler.NovelDetail
import jai.novel.explainer.data.crawler.NovelSearchItem
import jai.novel.explainer.data.crawler.NovelSource
import java.net.URLEncoder

/**
 * Crawler for Royal Road (https://www.royalroad.com) — one of the largest
 * free original web novel platforms with clean, well-structured HTML.
 */
class RoyalRoadSource(
    private val http: CrawlerHttpClient
) : NovelSource {
    override val id = "royalroad"
    override val name = "Royal Road"
    override val baseUrl = "https://www.royalroad.com"
    override val description = "Original web novels, LitRPG, progression fantasy & sci-fi"

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/fictions/best-rated?page=${page.coerceAtLeast(1)}"
        val doc = http.getDocument(url)
        return parseFictionList(doc)
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/fictions/latest-updates?page=${page.coerceAtLeast(1)}"
        val doc = http.getDocument(url)
        return parseFictionList(doc)
    }

    override suspend fun completed(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/fictions/complete?page=${page.coerceAtLeast(1)}"
        val doc = http.getDocument(url)
        return parseFictionList(doc)
    }

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/fictions/search?title=$encoded&page=${page.coerceAtLeast(1)}"
        val doc = http.getDocument(url)
        return parseFictionList(doc)
    }

    private fun parseFictionList(doc: org.jsoup.nodes.Document): List<NovelSearchItem> {
        return doc.select("div.fiction-list-item").mapNotNull { item ->
            val titleLink = item.selectFirst("h2.fiction-title a") ?: return@mapNotNull null
            val title = titleLink.text().trim()
            val href = titleLink.absUrl("href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (title.isBlank()) return@mapNotNull null

            val coverUrl = item.selectFirst("figure img")?.absUrl("src")?.takeIf { it.isNotBlank() }
            val rating = item.selectFirst("span.star")?.attr("title")?.takeIf { it.isNotBlank() }
                ?: item.selectFirst("li.list-inline-item span[title]")?.attr("title")
            val latestChapter = item.select("div.stats div.col-sm-6").firstOrNull {
                it.text().contains("Chapters", ignoreCase = true)
            }?.text()?.trim()

            NovelSearchItem(
                sourceId = id,
                title = title,
                url = href,
                coverUrl = coverUrl,
                latestChapter = latestChapter,
                rating = rating
            )
        }
    }

    override suspend fun fetchDetail(url: String): NovelDetail {
        val doc = http.getDocument(url)
        val title = doc.selectFirst("div.fic-title h1")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: "Untitled Novel"
        val author = doc.selectFirst("div.fic-title h4 a")?.text()?.trim()
            ?: doc.selectFirst("span[property=name] a")?.text()?.trim()
        val coverUrl = doc.selectFirst("div.fic-header img.thumbnail")?.absUrl("src")
            ?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("meta[property=og:image]")?.attr("content")
        val synopsis = doc.selectFirst("div.description div.hidden-content")?.text()?.trim()
            ?: doc.selectFirst("div.description")?.text()?.trim()
        val status = doc.select("div.fiction-info span.label").firstOrNull {
            val t = it.text().uppercase()
            t == "ONGOING" || t == "COMPLETED" || t == "HIATUS" || t == "STUB" || t == "DROPPED"
        }?.text()?.trim()
        val genres = doc.select("div.fiction-info span.tags a").map { it.text().trim() }.filter { it.isNotBlank() }

        val chapters = doc.select("table#chapters tbody tr.chapter-row").mapIndexedNotNull { idx, row ->
            val link = row.selectFirst("td a") ?: return@mapIndexedNotNull null
            val chUrl = link.absUrl("href").takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val chTitle = link.text().trim().ifBlank { "Chapter ${idx + 1}" }
            NovelChapterRef(index = idx + 1, title = chTitle, url = chUrl)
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
        val doc = http.getDocument(chapter.url, referer = baseUrl)
        val content = doc.selectFirst("div.chapter-inner.chapter-content")
            ?: doc.selectFirst("div.chapter-content")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(content)
        val title = doc.selectFirst("div.fic-header h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() } ?: chapter.title
        return CrawledChapter(
            index = chapter.index,
            title = title,
            paragraphs = paragraphs
        )
    }
}
