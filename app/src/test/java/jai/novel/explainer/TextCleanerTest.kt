package jai.novel.explainer

import jai.novel.explainer.data.importer.TextCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCleanerTest {

    @Test
    fun rejoinsHyphenatedBrokenLines() {
        val raw = "The old clock-\nmaker stepped inside\nthe quiet room."
        assertEquals("The old clockmaker stepped inside the quiet room.", TextCleaner.cleanParagraph(raw))
    }

    @Test
    fun dropsStandalonePageNumbers() {
        assertEquals("", TextCleaner.cleanParagraph("42"))
        assertEquals("", TextCleaner.cleanParagraph("Page 12 of 310"))
        assertEquals("", TextCleaner.cleanParagraph("- 7 -"))
    }

    @Test
    fun removesMatchingHeadersAndEmptyLines() {
        val result = TextCleaner.cleanChapterParagraphs(
            rawParagraphs = listOf(
                "The Clockmaker's Second Key",
                "Chapter 1: The Parcel on the Counter",
                "14",
                "   ",
                "Rain tapped gently against the window."
            ),
            bookTitle = "The Clockmaker's Second Key",
            chapterTitle = "Chapter 1: The Parcel on the Counter"
        )
        assertEquals(listOf("Rain tapped gently against the window."), result)
        assertTrue(TextCleaner.countWords(result.first()) == 6)
    }
}
