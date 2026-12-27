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
 * Crawler for NovelLight (active domain: https://novelight.net).
 * Focuses on translated Japanese, Korean, and Chinese light novels & web novels.
 */
class NovelLightSource(
    private val http: CrawlerHttpClient,
    override val baseUrl: String = "https://novelight.net"
) : NovelSource {
    override val id = "novelight"
    override val name = "NovelLight"
    override val description = "Japanese, Korean & Chinese light novels"

    override fun matchesUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("novelight.net") || lower.contains("novellight.com")
    }

    override suspend fun popular(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/catalog/?ordering=popularity&page=${page.coerceAtLeast(1)}"
        return parseCatalog(http.getDocument(url, referer = baseUrl))
    }

    override suspend fun latest(page: Int): List<NovelSearchItem> {
        val url = "$baseUrl/catalog/?ordering=-time_updated&page=${page.coerceAtLeast(1)}"
        return parseCatalog(http.getDocument(url, referer = baseUrl))
    }

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/catalog/?search=$encoded&page=${page.coerceAtLeast(1)}"
        return parseCatalog(http.getDocument(url, referer = baseUrl))
    }

    private fun parseCatalog(doc: Document): List<NovelSearchItem> {
        val cards = doc.select("div.manga-grid-list a.item, a.manga-grid-item, div.manga-grid-item, div.novel-item, div.book-item")
        return cards.mapNotNull { el ->
            val anchor = if (el.tagName() == "a") el else el.selectFirst("a[href]") ?: return@mapNotNull null
            val href = anchor.absUrl("href").takeIf { it.isNotBlank() && it.contains("/book/") }
                ?: anchor.absUrl("href").takeIf { it.isNotBlank() && !it.endsWith("/catalog/") }
                ?: return@mapNotNull null
            val title = el.selectFirst("div.title, h3, h4, .novel-title")?.text()?.trim()
                ?: anchor.attr("title").trim()
            if (title.isBlank()) return@mapNotNull null

            val coverUrl = el.selectFirst("img")?.let { img ->
                img.absUrl("src").takeIf { it.isNotBlank() }
                    ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
            }
            val rating = el.selectFirst("div.rating, span.rating, .score")?.text()?.trim()
                ?.takeIf { it.isNotBlank() }

            NovelSearchItem(
                sourceId = id,
                title = title,
                url = href,
                coverUrl = coverUrl,
                rating = rating
            )
        }.distinctBy { it.url }
    }

    override suspend fun fetchDetail(url: String): NovelDetail {
        val doc = http.getDocument(url, referer = baseUrl)
        val title = doc.selectFirst("header h1, h1.title, h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: "Untitled Novel"
        val coverUrl = doc.selectFirst("div.poster img, div.cover img, img.cover")?.let { img ->
            img.absUrl("src").takeIf { it.isNotBlank() }
                ?: img.absUrl("data-src").takeIf { it.isNotBlank() }
        } ?: doc.selectFirst("meta[property=og:image]")?.attr("content")

        val synopsis = doc.selectFirst("section.text-info, div.description, div.summary")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()

        val author = doc.select("div.mini-info a, div.author a, .meta a[href*=author]")
            .firstOrNull()?.text()?.trim()

        val genres = doc.select("div.tags a, a[href*=genre], a[href*=tag]")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val status = doc.selectFirst("span.status, div.status")?.text()?.trim()

        val chapters = mutableListOf<NovelChapterRef>()
        val seen = mutableSetOf<String>()
        doc.select("a.chapter, div.chapters a[href], ul.chapter-list li a[href]").forEach { a ->
            val chUrl = a.absUrl("href").takeIf { it.isNotBlank() } ?: return@forEach
            val chTitle = a.selectFirst("div.title, span.title")?.text()?.trim()
                ?: a.text().trim()
            if (seen.add(chUrl)) {
                chapters += NovelChapterRef(
                    index = chapters.size + 1,
                    title = chTitle.ifBlank { "Chapter ${chapters.size + 1}" },
                    url = chUrl
                )
            }
        }

        // Normalize to ascending chapter order if listed newest-first
        if (chapters.size >= 2) {
            val firstNum = Regex("\\d+").find(chapters.first().title)?.value?.toIntOrNull()
            val lastNum = Regex("\\d+").find(chapters.last().title)?.value?.toIntOrNull()
            if (firstNum != null && lastNum != null && firstNum > lastNum) {
                val reversed = chapters.reversed().mapIndexed { idx, ref -> ref.copy(index = idx + 1) }
                chapters.clear()
                chapters.addAll(reversed)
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
        val doc = http.getDocument(chapter.url, referer = baseUrl)
        val content = doc.selectFirst("div.chapter-text")
            ?: doc.selectFirst("div#chapter-text")
            ?: doc.selectFirst("div.chapter-content")
            ?: doc.selectFirst("article")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(content)
        return CrawledChapter(
            index = chapter.index,
            title = chapter.title,
            paragraphs = paragraphs
        )
    }
}
