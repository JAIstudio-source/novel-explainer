package jai.novel.explainer

import jai.novel.explainer.data.importer.TextCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun filtersCopyrightCreditsAndWebBoilerplate() {
        val result = TextCleaner.cleanChapterParagraphs(
            rawParagraphs = listOf(
                "Copyright © 2024 Jane Doe",
                "All rights reserved.",
                "ISBN-13: 978-1-23456-789-0",
                "Cover design by Studio Press",
                "Translated by Alex",
                "TL: Alex",
                "ED: Jamie",
                "A/N: Thanks for reading!",
                "If you find any errors (broken links, non-standard content, etc..), Please let us know.",
                "Previous Chapter | Next Chapter",
                "https://example.com/novel",
                "\"Copyright?\" Mara laughed, tossing the crumpled receipt onto the desk.",
                "Rain tapped gently against the window."
            ),
            bookTitle = "The Clockmaker's Second Key",
            chapterTitle = "Chapter 1: The Parcel on the Counter"
        )
        assertEquals(
            listOf(
                "\"Copyright?\" Mara laughed, tossing the crumpled receipt onto the desk.",
                "Rain tapped gently against the window."
            ),
            result
        )
    }

    @Test
    fun detectsLooseTitleDuplicatesAndDynamicPageNumbers() {
        assertTrue(
            TextCleaner.isTitleDuplicate(
                "The Clockmaker's Second Key | 14",
                bookTitle = "The Clockmaker's Second Key"
            )
        )
        assertTrue(
            TextCleaner.isTitleDuplicate(
                "The Parcel on the Counter",
                chapterTitle = "Chapter 1: The Parcel on the Counter"
            )
        )
        assertTrue(
            TextCleaner.isTitleDuplicate(
                "The Clockmaker's Second Key by Jane Doe",
                bookTitle = "The Clockmaker's Second Key"
            )
        )
        assertFalse(
            TextCleaner.isTitleDuplicate(
                "She turned the second key and listened.",
                bookTitle = "The Clockmaker's Second Key"
            )
        )
    }

    @Test
    fun detectsFrontAndBackMatterSections() {
        assertTrue(
            TextCleaner.isFrontOrBackMatterSection(
                title = "Copyright Page",
                paragraphs = listOf("Some custom note.")
            )
        )
        assertTrue(
            TextCleaner.isFrontOrBackMatterSection(
                title = null,
                paragraphs = listOf(
                    "The Clockmaker's Second Key",
                    "by Jane Doe",
                    "Copyright © 2024 Jane Doe",
                    "All rights reserved."
                ),
                bookTitle = "The Clockmaker's Second Key",
                author = "Jane Doe"
            )
        )
        assertFalse(
            TextCleaner.isFrontOrBackMatterSection(
                title = "Chapter 1: The Parcel",
                paragraphs = listOf(
                    "Rain tapped against the brass window frame.",
                    "A damp parcel rested beside the ledger.",
                    "Arthur slid off his spectacles and read the stamp."
                ),
                bookTitle = "The Clockmaker's Second Key",
                author = "Jane Doe"
            )
        )
    }
}
