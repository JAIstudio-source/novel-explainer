package jai.novel.explainer.data.ai

import kotlinx.serialization.json.Json

sealed class ValidationResult {
    data class Valid(val batch: RawExplanationBatchResponse) : ValidationResult()
    data class Invalid(val reason: String, val rawJson: String) : ValidationResult()
}

/**
 * Validates that Gemini's paragraph-linked explanation JSON:
 * 1. Parses cleanly into segments (supports either wrapper object or bare JSON array from PRD).
 * 2. Every paragraph index is in the expected batch range.
 * 3. Zero explainable paragraphs are skipped.
 * 4. Zero paragraph indices are duplicated.
 * 5. Every explanation is non-blank.
 */
object SegmentValidator {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseAndValidate(
        rawResponse: String,
        expectedParagraphIndices: List<Int>
    ): ValidationResult {
        val cleaned = GeminiClient.stripCodeFences(rawResponse)
        val batch = parseFlexible(cleaned)
            ?: return ValidationResult.Invalid("Could not parse explanation JSON.", cleaned)

        if (batch.segments.isEmpty()) {
            return ValidationResult.Invalid("Segments list is empty.", cleaned)
        }

        val expectedSet = expectedParagraphIndices.toSet()
        val seen = mutableSetOf<Int>()
        val duplicates = mutableListOf<Int>()
        val invalid = mutableListOf<Int>()

        for ((idx, seg) in batch.segments.withIndex()) {
            if (seg.explanation.isBlank()) {
                return ValidationResult.Invalid("Segment #${idx + 1} has a blank explanation.", cleaned)
            }
            if (seg.paragraphs.isEmpty()) {
                return ValidationResult.Invalid("Segment #${idx + 1} has no paragraph numbers.", cleaned)
            }
            for (pNum in seg.paragraphs) {
                if (pNum !in expectedSet) {
                    invalid += pNum
                } else if (!seen.add(pNum)) {
                    duplicates += pNum
                }
            }
        }

        if (invalid.isNotEmpty()) {
            return ValidationResult.Invalid(
                "Out-of-range paragraph indices: ${invalid.distinct().sorted()}.",
                cleaned
            )
        }
        if (duplicates.isNotEmpty()) {
            return ValidationResult.Invalid(
                "Duplicate paragraph indices: ${duplicates.distinct().sorted()}.",
                cleaned
            )
        }
        val missing = expectedSet - seen
        if (missing.isNotEmpty()) {
            return ValidationResult.Invalid(
                "Missing paragraph indices: ${missing.sorted()}.",
                cleaned
            )
        }

        return ValidationResult.Valid(batch)
    }

    private fun parseFlexible(cleaned: String): RawExplanationBatchResponse? {
        runCatching {
            return json.decodeFromString(RawExplanationBatchResponse.serializer(), cleaned)
        }
        // Fallback: allow bare array [{"paragraphs": [4, 5], "explanation": "..."}]
        runCatching {
            val list = json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(RawExplanationSegment.serializer()),
                cleaned
            )
            return RawExplanationBatchResponse(segments = list, batchSummary = "")
        }
        return null
    }
}
