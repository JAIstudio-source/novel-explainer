package jai.novel.explainer.data.tts

/**
 * Cleans raw novel/webnovel text before passing it to on-device neural TTS engines
 * so narration pauses cleanly at scene breaks, dialogue, em-dashes, and abbreviations
 * instead of rushing or stumbling on raw markup.
 */
object FictionTextNormalizer {
    private val sceneBreakRegex = Regex(
        """^\s*(?:\*\s*){3,}\s*$|^\s*(?:-\s*){3,}\s*$|^\s*(?:~\s*){3,}\s*$|^\s*(?:•\s*){3,}\s*$|^\s*(?:=\s*){3,}\s*$|^\s*(?:_\s*){3,}\s*$""",
        setOf(RegexOption.MULTILINE)
    )
    private val zeroWidthRegex = Regex("""[\u200B-\u200D\uFEFF\u00AD]""")
    private val multiSpaceRegex = Regex("""[ \t]{2,}""")
    private val multiNewlineRegex = Regex("""\n{2,}""")
    private val singleNewlineInsideParaRegex = Regex("""(?<!\n)\n(?!\n)""")
    private val dashPauseRegex = Regex("""\s*(?:—|–|--+)\s*""")
    private val ellipsisRegex = Regex("""…|\.{4,}""")
    private val markdownBoldItalicRegex = Regex("""\*{1,3}([^*\n]+)\*{1,3}|_{1,2}([^_\n]+)_{1,2}""")
    private val repeatedPunctuationRegex = Regex("""([!?]){2,}""")

    private val abbreviationReplacements: List<Pair<Regex, String>> = listOf(
        Regex("""\bMr\.\s""") to "Mister ",
        Regex("""\bMrs\.\s""") to "Missus ",
        Regex("""\bMs\.\s""") to "Miss ",
        Regex("""\bDr\.\s""") to "Doctor ",
        Regex("""\bProf\.\s""") to "Professor ",
        Regex("""\bCapt\.\s""") to "Captain ",
        Regex("""\bSgt\.\s""") to "Sergeant ",
        Regex("""\bLt\.\s""") to "Lieutenant ",
        Regex("""\bGen\.\s""") to "General ",
        Regex("""\bSt\.\s""") to "Saint ",
        Regex("""\bvs\.\s""", RegexOption.IGNORE_CASE) to "versus ",
        Regex("""\betc\.(?=\s|$)""", RegexOption.IGNORE_CASE) to "etcetera",
        Regex("""\bVol\.\s""", RegexOption.IGNORE_CASE) to "Volume ",
        Regex("""\bCh\.\s""", RegexOption.IGNORE_CASE) to "Chapter ",
        Regex("""\bNo\.\s(?=\d)""") to "Number "
    )

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""

        var text = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ') // NBSP
            .replace(zeroWidthRegex, "")

        // Replace common typographic ligatures that espeak-ng sometimes splits awkwardly
        text = text
            .replace("ﬁ", "fi")
            .replace("ﬂ", "fl")
            .replace("ﬀ", "ff")
            .replace("ﬃ", "ffi")
            .replace("ﬄ", "ffl")

        // Normalize smart quotes to ASCII so dialogue boundaries stay predictable
        text = text
            .replace('“', '"')
            .replace('”', '"')
            .replace('„', '"')
            .replace('‘', '\'')
            .replace('’', '\'')
            .replace('‚', '\'')

        // Turn scene breaks into a deliberate pause instead of reading asterisks/hyphens aloud
        text = text.replace(sceneBreakRegex, " ... ")

        // Strip stray markdown emphasis markers (*word*, **word**, _word_)
        text = text.replace(markdownBoldItalicRegex) { match ->
            match.groupValues[1].ifEmpty { match.groupValues[2] }
        }

        // Collapse hard line wraps inside a single paragraph while preserving paragraph breaks
        text = text.replace(multiNewlineRegex, "\n\n")
        text = text.replace(singleNewlineInsideParaRegex, " ")
        text = text.replace("\n\n", "... ")

        // Normalize ellipses & em/en dashes for natural narration pauses
        text = text.replace(ellipsisRegex, "... ")
        text = text.replace(dashPauseRegex, ", ")

        // Collapse excessive "!!!" or "???" to a single crisp terminator
        text = text.replace(repeatedPunctuationRegex) { it.groupValues[1] }

        // Expand common novel abbreviations so TTS doesn't break or mispronounce them
        for ((pattern, replacement) in abbreviationReplacements) {
            text = text.replace(pattern, replacement)
        }

        // Clean extra spaces before punctuation and collapse duplicate whitespace
        text = text.replace(Regex("""\s+([,.;:!?])"""), "$1")
        text = text.replace(multiSpaceRegex, " ").trim()

        return text
    }

    /**
     * Returns true when a text block is purely a scene break or decorative divider
     * (no letters or digits) and should be skipped or replaced with silence.
     */
    fun isPureSceneBreak(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        return trimmed.none { it.isLetterOrDigit() }
    }
}
