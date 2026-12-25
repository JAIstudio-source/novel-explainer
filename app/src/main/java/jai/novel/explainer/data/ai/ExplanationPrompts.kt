package jai.novel.explainer.data.ai

import jai.novel.explainer.core.database.ExplanationPreset
import jai.novel.explainer.core.database.ParagraphEntity
import jai.novel.explainer.core.database.StoryBibleEntryEntity
import kotlinx.serialization.Serializable

@Serializable
data class RawExplanationSegment(
    val paragraphs: List<Int>,
    val explanation: String
)

@Serializable
data class RawExplanationBatchResponse(
    val segments: List<RawExplanationSegment>,
    val batchSummary: String = ""
)

object ExplanationPrompts {

    fun buildBatchPrompt(
        bookTitle: String,
        startPage: Int,
        endPage: Int,
        preset: ExplanationPreset,
        storyBibleUpToPage: List<StoryBibleEntryEntity>,
        previousBatchSummary: String?,
        paragraphs: List<ParagraphEntity>
    ): String {
        val bibleText = StoryBiblePrompts.formatBibleForPrompt(storyBibleUpToPage, endPage)
        val prevSummaryText = previousBatchSummary?.takeIf { it.isNotBlank() }
            ?: "This is the start of the book."
        val expectedIndices = paragraphs.filter { it.isExplainable }.map { it.globalIndex }

        val paragraphBlock = buildString {
            var lastPage = -1
            for (p in paragraphs) {
                if (p.pageNumber != lastPage) {
                    lastPage = p.pageNumber
                    append("\n[Page ${p.pageNumber}]\n")
                }
                append("[${p.globalIndex}] ${p.text}\n")
            }
        }

        val pageCount = (endPage - startPage + 1).coerceAtLeast(1)
        val targetTotalWords = preset.targetWords * pageCount

        return """
            You are a warm, articulate audiobook narrator and literary guide explaining "$bookTitle" in clear, natural English.
            Explain pages $startPage to $endPage.

            CRITICAL RULES:
            1. NO SPOILERS: Never reveal, hint at, or foreshadow anything beyond page $endPage.
            2. DO NOT READ OR REPEAT THE TEXT VERBATIM. Your job is to EXPLAIN what is really happening—character motives, mood, tension, subtle clues, unfamiliar details, and why the moment matters—like a smart friend whispering helpful context between scenes.
            3. Use smooth, spoken-friendly English (no bullet points, no markdown, no "[Paragraph 4]" meta-talk).
            4. Aim for roughly ${preset.targetWords} words per page (~$targetTotalWords words total across these $pageCount page(s)).
            5. Group 1-3 closely related consecutive paragraphs per segment.
            6. Every single paragraph number in this exact list MUST appear ONCE and ONLY ONCE across your segments:
               $expectedIndices
            7. Do NOT invent any paragraph number outside that list and do NOT skip any paragraph.

            STORY BIBLE (FACTS KNOWN UP TO PAGE $endPage ONLY):
            $bibleText

            PREVIOUS BATCH SUMMARY:
            $prevSummaryText

            NUMBERED PARAGRAPHS TO EXPLAIN:
            $paragraphBlock

            Return ONLY valid JSON matching this schema:
            {
              "segments": [
                {
                  "paragraphs": [1, 2],
                  "explanation": "Natural spoken English explanation for those paragraphs."
                }
              ],
              "batchSummary": "2-4 sentence spoiler-free summary of what happened in pages $startPage-$endPage for continuity."
            }
        """.trimIndent()
    }

    fun buildRepairPrompt(
        previousJson: String,
        validationError: String,
        expectedIndices: List<Int>
    ): String {
        return """
            Your previous JSON failed paragraph-coverage validation:
            $validationError

            Fix it so that every integer in this exact list appears EXACTLY ONCE across `segments`, with no missing or extra numbers:
            $expectedIndices

            Return ONLY valid JSON in the exact format:
            {
              "segments": [{ "paragraphs": [1, 2], "explanation": "..." }],
              "batchSummary": "..."
            }

            PREVIOUS OUTPUT:
            $previousJson
        """.trimIndent()
    }
}
