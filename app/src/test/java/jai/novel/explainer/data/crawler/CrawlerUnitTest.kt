package jai.novel.explainer.data.crawler

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrawlerUnitTest {

    @Test
    fun htmlParagraphExtractor_stripsAdsScriptsAndHiddenElements() {
        val html = """
            <div class="chapter-content">
              <script>alert('evil');</script>
              <div class="ads">Buy stuff now!</div>
              <p>The morning fog drifted slowly over the harbor.</p>
              <p style="display:none">Hidden watermark text</p>
              <p>Mira gripped the brass key tighter inside her coat pocket.</p>
            </div>
        """.trimIndent()
        val container = Jsoup.parse(html).selectFirst("div.chapter-content")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(container)

        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs[0].contains("morning fog"))
        assertTrue(paragraphs[1].contains("Mira gripped"))
        assertFalse(paragraphs.any { it.contains("watermark") || it.contains("Buy stuff") })
    }

    @Test
    fun htmlParagraphExtractor_handlesBrSeparatedText() {
        val html = """
            <div id="chapter-content">
              First paragraph line.<br><br>
              Second paragraph line.<br><br>
              Third paragraph line.
            </div>
        """.trimIndent()
        val container = Jsoup.parse(html).selectFirst("div#chapter-content")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(container)

        assertEquals(3, paragraphs.size)
        assertEquals("First paragraph line.", paragraphs[0])
        assertEquals("Third paragraph line.", paragraphs[2])
    }

    @Test
    fun htmlParagraphExtractor_mergesOrphanedFragmentsButKeepsPunctuatedShortLines() {
        val html = """
            <div class="chapter-content">
              <p>Wait!</p>
              <p>Suddenly he</p>
              <p>opened the heavy iron door.</p>
            </div>
        """.trimIndent()
        val container = Jsoup.parse(html).selectFirst("div.chapter-content")
        val paragraphs = HtmlParagraphExtractor.extractParagraphs(container)

        assertEquals(2, paragraphs.size)
        assertEquals("Wait!", paragraphs[0])
        assertEquals("Suddenly he opened the heavy iron door.", paragraphs[1])
    }

    @Test
    fun sourceRegistry_matchesKnownUrlsAndFallsBackToGeneric() {
        val registry = NovelSourceRegistry(CrawlerHttpClient())
        assertEquals("readnovelfull", registry.matchUrl("https://readnovelfull.com/world-defying-dan-god-v1.html").id)
        assertEquals("allnovelfull", registry.matchUrl("https://allnovelfull.net/hidden-marriage.html").id)
        assertEquals("ranobes", registry.matchUrl("https://ranobes.net/novels/1207291-that-bard-is-such-a-charmer.html").id)
        assertEquals("novelight", registry.matchUrl("https://novelight.net/book/example-novel").id)
        assertEquals("royalroad", registry.matchUrl("https://www.royalroad.com/fiction/21220/mother-of-learning").id)
        assertEquals("generic_url", registry.matchUrl("https://example-novels.blog/my-story").id)
    }
}
