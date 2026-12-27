package jai.novel.explainer.data.crawler.sources

import jai.novel.explainer.data.crawler.CrawledChapter
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.HtmlParagraphExtractor
import jai.novel.explainer.data.crawler.NovelChapterRef
import jai.novel.explainer.data.crawler.NovelDetail
import jai.novel.explainer.data.crawler.NovelSearchItem
import jai.novel.explainer.data.crawler.NovelSource
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Smart generic URL crawler that works with almost any web novel TOC page
 * when no dedicated source plugin matches.
 */
class GenericUrlSource(
    private val http: CrawlerHttpClient
) : NovelSource {
    override val id = "generic_url"
    override val name = "Any Novel URL"
    override val baseUrl = ""
    override val description = "Paste any novel table-of-contents URL"
    override val supportsBrowse = false
    override val supportsSearch = false

    override fun matchesUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    override suspend fun popular(page: Int): List<NovelSearchItem> = emptyList()

    override suspend fun search(query: String, page: Int): List<NovelSearchItem> = emptyList()

    override suspend fun fetchDetail(url: String): NovelDetail {
        val doc = http.getDocument(url)
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: doc.title().trim().ifBlank { "Web Novel" }
        val coverUrl = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { it.isNotBlank() }
        val synopsis = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
            ?: doc.selectFirst("meta[name=description]")?.attr("content")?.trim()

        val chapters = detectChapterLinks(doc)

        return NovelDetail(
            sourceId = id,
            title = title,
            url = url,
            coverUrl = coverUrl,
            synopsis = synopsis,
            chapters = chapters
        )
    }

    override suspend fun fetchChapter(chapter: NovelChapterRef): CrawledChapter {
        val doc = http.getDocument(chapter.url)
        val bestContainer = findBestContentContainer(doc)
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(bestContainer)
        return CrawledChapter(
            index = chapter.index,
            title = chapter.title,
            paragraphs = paragraphs
        )
    }

    private fun detectChapterLinks(doc: Document): List<NovelChapterRef> {
        val chapterKeyword = Regex(
            "(chapter|chap\\.?|ch\\.?\\s*\\d+|episode|ep\\.?\\s*\\d+|volume|vol\\.?\\s*\\d+)",
            RegexOption.IGNORE_CASE
        )
        val seen = mutableSetOf<String>()
        val candidates = mutableListOf<NovelChapterRef>()

        // First look inside explicit chapter list containers
        val scopedLinks = doc.select(
            "ul.list-chapter a, div.chapter-list a, div#chapterlist a, " +
                "table#chapters a, ul.chapters a, div.eplister a, ol.chapter-list a"
        )
        val sourceLinks = if (scopedLinks.size >= 3) scopedLinks else doc.select("a[href]")

        for (link in sourceLinks) {
            val href = link.absUrl("href").substringBefore('#').trim()
            val text = link.text().trim()
            if (href.isBlank() || text.isBlank() || text.length > 140) continue
            if (href.startsWith("javascript:", ignoreCase = true)) continue
            if (!seen.add(href)) continue

            val matches = scopedLinks.size >= 3 ||
                chapterKeyword.containsMatchIn(text) ||
                chapterKeyword.containsMatchIn(href)
            if (matches) {
                candidates += NovelChapterRef(
                    index = candidates.size + 1,
                    title = text,
                    url = href
                )
            }
        }
        return candidates
    }

    private fun findBestContentContainer(doc: Document): Element? {
        // Check common web novel content selectors first
        val commonSelectors = listOf(
            "div.chapter-inner.chapter-content",
            "div#chapter-content",
            "div.chapter-content",
            "div#chr-content",
            "div.chapter-c",
            "div.reading-content",
            "div.entry-content",
            "article"
        )
        for (selector in commonSelectors) {
            val el = doc.selectFirst(selector)
            if (el != null && el.text().length > 200) return el
        }

        // Readability-style fallback: pick the container whose direct <p> children hold the most text
        return doc.select("div, main, section")
            .maxByOrNull { el ->
                val directP = el.children().filter { it.tagName() == "p" }
                directP.sumOf { it.text().length }
            }
            ?: doc.body()
    }
}
