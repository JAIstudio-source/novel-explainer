package jai.novel.explainer

import jai.novel.explainer.data.ai.SegmentValidator
import jai.novel.explainer.data.ai.ValidationResult
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentValidatorTest {

    @Test
    fun acceptsValidWrapperJsonWithCodeFences() {
        val raw = """
            ```json
            {
              "segments": [
                { "paragraphs": [1, 2], "explanation": "Julian opens the shop and finds a mysterious parcel." },
                { "paragraphs": [3], "explanation": "He unwraps a silver pocket watch with a warning note." }
              ],
              "batchSummary": "Julian receives an unexplained pocket watch from his late grandfather."
            }
            ```
        """.trimIndent()

        val result = SegmentValidator.parseAndValidate(raw, listOf(1, 2, 3))
        assertTrue(result is ValidationResult.Valid)
    }

    @Test
    fun acceptsBareArrayFormatFromPrd() {
        val raw = """
            [
              {"paragraphs": [4, 5], "explanation": "He steps into the workshop and spots an iron key."},
              {"paragraphs": [6], "explanation": "Mira arrives at the shop door."}
            ]
        """.trimIndent()

        val result = SegmentValidator.parseAndValidate(raw, listOf(4, 5, 6))
        assertTrue(result is ValidationResult.Valid)
    }

    @Test
    fun rejectsMissingParagraph() {
        val raw = """[{"paragraphs": [1], "explanation": "Only covers paragraph one."}]"""
        val result = SegmentValidator.parseAndValidate(raw, listOf(1, 2))
        assertTrue(result is ValidationResult.Invalid)
        assertTrue((result as ValidationResult.Invalid).reason.contains("Missing"))
    }

    @Test
    fun rejectsDuplicateParagraph() {
        val raw = """
            [
              {"paragraphs": [1, 2], "explanation": "First."},
              {"paragraphs": [2, 3], "explanation": "Second."}
            ]
        """.trimIndent()
        val result = SegmentValidator.parseAndValidate(raw, listOf(1, 2, 3))
        assertTrue(result is ValidationResult.Invalid)
        assertTrue((result as ValidationResult.Invalid).reason.contains("Duplicate"))
    }

    @Test
    fun rejectsOutOfRangeParagraph() {
        val raw = """[{"paragraphs": [1, 99], "explanation": "Bad index."}]"""
        val result = SegmentValidator.parseAndValidate(raw, listOf(1, 2))
        assertTrue(result is ValidationResult.Invalid)
        assertTrue((result as ValidationResult.Invalid).reason.contains("Out-of-range"))
    }
}
