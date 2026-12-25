package jai.novel.explainer.data.ai

import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.StoryBibleEntryEntity
import kotlinx.serialization.Serializable

@Serializable
data class RawStoryBibleResponse(
    val entries: List<RawBibleEntry> = emptyList()
)

@Serializable
data class RawBibleEntry(
    val category: String,
    val key: String,
    val content: String,
    val firstAppearanceChapter: Int = 0,
    val firstAppearancePage: Int = 1
)

object StoryBiblePrompts {

    /**
     * Builds the prompt to analyze one chunk of the book and extract spoiler-tagged Story Bible entries.
     */
    fun buildChunkAnalysisPrompt(
        bookTitle: String,
        chunkIndex: Int,
        totalChunks: Int,
        paragraphs: List<ParagraphEntity>
    ): String {
        val textBlock = buildString {
            var lastPage = -1
            var lastChapter = -1
            for (p in paragraphs) {
                if (p.chapterIndex != lastChapter) {
                    lastChapter = p.chapterIndex
                    append("\n=== Chapter ${p.chapterIndex + 1}: ${p.chapterTitle.orEmpty()} ===\n")
                }
                if (p.pageNumber != lastPage) {
                    lastPage = p.pageNumber
                    append("\n[Page ${p.pageNumber}]\n")
                }
                append("[#${p.globalIndex}] ${p.text}\n")
            }
        }

        return """
            You are building a structured, spoiler-safe Story Bible for the book "$bookTitle".
            This is chunk ${chunkIndex + 1} of $totalChunks.

            Extract key facts strictly from the text below. Tag EVERY entry with the exact
            firstAppearanceChapter (0-based) and firstAppearancePage (1-based) where that fact first becomes known.
            This prevents spoiling readers earlier in the book.

            Allowed category values:
            - CHARACTER
            - RELATIONSHIP
            - TIMELINE
            - CHAPTER_SUMMARY
            - WORLD_TERM

            Return ONLY valid JSON matching this schema:
            {
              "entries": [
                {
                  "category": "CHARACTER",
                  "key": "Character or Concept Name",
                  "content": "Concise factual description strictly as revealed at first appearance.",
                  "firstAppearanceChapter": 0,
                  "firstAppearancePage": 1
                }
              ]
            }

            Keep entries crisp and informative (1-2 sentences each). Include a CHAPTER_SUMMARY entry for each chapter present in this chunk.

            BOOK TEXT:
            $textBlock
        """.trimIndent()
    }

    /**
     * Filters Story Bible entries so NO information from beyond [upToPage] can ever leak into prompts.
     */
    fun filterSpoilerSafe(
        entries: List<StoryBibleEntryEntity>,
        upToPage: Int
    ): List<StoryBibleEntryEntity> {
        return entries
            .filter { it.firstAppearancePage <= upToPage }
            .sortedWith(compareBy({ it.firstAppearancePage }, { it.category.name }, { it.key }))
    }

    fun formatBibleForPrompt(entries: List<StoryBibleEntryEntity>, upToPage: Int): String {
        val safe = filterSpoilerSafe(entries, upToPage)
        if (safe.isEmpty()) return "None yet."
        return safe.joinToString("\n") { entry ->
            "- [${entry.category.name}] ${entry.key} (p.${entry.firstAppearancePage}): ${entry.content}"
        }
    }
}
