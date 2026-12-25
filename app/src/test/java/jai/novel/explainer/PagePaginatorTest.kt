package jai.novel.explainer

import jai.novel.explainer.data.importer.PagePaginator
import jai.novel.explainer.data.importer.RawChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PagePaginatorTest {

    @Test
    fun breaksPagesAtParagraphBoundariesNear300Words() {
        val p120 = List(120) { "word" }.joinToString(" ")
        val chapters = listOf(
            RawChapter(
                index = 0,
                title = "Chapter 1",
                paragraphs = listOf(p120, p120, p120, p120, p120)
            )
        )

        val pages = PagePaginator.paginate(chapters, targetWordsPerPage = 300)
        assertEquals(5, pages.size)
        // Global numbering is strictly sequential 1..5
        assertEquals(listOf(1, 2, 3, 4, 5), pages.map { it.globalIndex })
        // 120 + 120 = 240 on page 1; next 120 pushes to page 2
        assertEquals(listOf(1, 1, 2, 2, 3), pages.map { it.pageNumber })
    }

    @Test
    fun handlesSingleParagraphLargerThanTargetWithoutSplitting() {
        val p450 = List(450) { "word" }.joinToString(" ")
        val chapters = listOf(RawChapter(0, "Long", listOf(p450)))
        val pages = PagePaginator.paginate(chapters, targetWordsPerPage = 300)
        assertEquals(1, pages.size)
        assertEquals(1, pages.first().pageNumber)
        assertTrue(pages.first().wordCount == 450)
    }
}
