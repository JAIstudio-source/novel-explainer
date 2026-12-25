package jai.novel.explainer

import jai.novel.explainer.core.database.BibleCategory
import jai.novel.explainer.core.database.StoryBibleEntryEntity
import jai.novel.explainer.data.ai.StoryBiblePrompts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StoryBibleFilterTest {

    @Test
    fun strictlyExcludesFactsFromFuturePages() {
        val entries = listOf(
            StoryBibleEntryEntity("1", "b", BibleCategory.CHARACTER, "Julian", "Grandson and clockmaker", 0, 1),
            StoryBibleEntryEntity("2", "b", BibleCategory.CHARACTER, "Mira", "Visitor with navy coat", 0, 2),
            StoryBibleEntryEntity("3", "b", BibleCategory.TIMELINE, "Harbor Twist", "The watch synchronizes the tower clock", 2, 3)
        )

        val upToPage2 = StoryBiblePrompts.filterSpoilerSafe(entries, upToPage = 2)
        assertEquals(listOf("Julian", "Mira"), upToPage2.map { it.key })

        val promptText = StoryBiblePrompts.formatBibleForPrompt(entries, upToPage = 1)
        assertFalse(promptText.contains("Mira"))
        assertFalse(promptText.contains("Harbor Twist"))
    }
}
