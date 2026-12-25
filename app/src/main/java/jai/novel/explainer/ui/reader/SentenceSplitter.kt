package jai.novel.explainer.ui.reader

data class TextSpanRange(
    val start: Int,
    val end: Int,
    val text: String
)

/**
 * Splits a paragraph into literary sentences with exact character offsets so Read Aloud mode
 * can highlight only the currently spoken sentence (never the whole paragraph).
 */
object SentenceSplitter {
    private val abbreviations = setOf(
        "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "vs", "etc",
        "no", "vol", "ch", "fig", "inc", "ltd", "co", "jan", "feb", "mar",
        "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec"
    )
    private val closingPunctuation = setOf('"', '\'', '”', '’', ')', ']')

    // Bounded LRU cache so scrolling and playback ticks never re-parse unchanged paragraphs
    private val cache = object : java.util.LinkedHashMap<String, List<TextSpanRange>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TextSpanRange>>?): Boolean {
            return size > 256
        }
    }

    fun split(paragraph: String): List<TextSpanRange> {
        if (paragraph.isBlank()) return emptyList()
        synchronized(cache) {
            cache[paragraph]?.let { return it }
        }

        val computed = splitUncached(paragraph)
        synchronized(cache) {
            cache[paragraph] = computed
        }
        return computed
    }

    private fun splitUncached(paragraph: String): List<TextSpanRange> {

        val result = mutableListOf<TextSpanRange>()
        var sentenceStart = 0
        var i = 0
        val n = paragraph.length

        while (i < n) {
            val ch = paragraph[i]
            val isTerminator = ch == '.' || ch == '!' || ch == '?'
            if (isTerminator) {
                // Consume consecutive terminators (e.g. "..." or "?!")
                var end = i + 1
                while (end < n && (paragraph[end] == '.' || paragraph[end] == '!' || paragraph[end] == '?')) {
                    end++
                }
                // Consume closing quotes/parens attached to the sentence ending
                while (end < n && paragraph[end] in closingPunctuation) {
                    end++
                }

                val isAbbrev = ch == '.' && end == i + 1 && isPrecedingAbbreviation(paragraph, i)
                val atEnd = end >= n
                val followedBySpace = end < n && paragraph[end].isWhitespace()

                if (!isAbbrev && (atEnd || followedBySpace)) {
                    val slice = paragraph.substring(sentenceStart, end).trim()
                    if (slice.isNotEmpty()) {
                        val trimmedStart = paragraph.indexOf(slice, sentenceStart).coerceAtLeast(sentenceStart)
                        val trimmedEnd = (trimmedStart + slice.length).coerceAtMost(n)
                        result += TextSpanRange(trimmedStart, trimmedEnd, slice)
                    }
                    sentenceStart = end
                    while (sentenceStart < n && paragraph[sentenceStart].isWhitespace()) {
                        sentenceStart++
                    }
                    i = sentenceStart
                    continue
                }
                i = end
                continue
            }
            i++
        }

        if (sentenceStart < n) {
            val tail = paragraph.substring(sentenceStart).trim()
            if (tail.isNotEmpty()) {
                val trimmedStart = paragraph.indexOf(tail, sentenceStart).coerceAtLeast(sentenceStart)
                val trimmedEnd = (trimmedStart + tail.length).coerceAtMost(n)
                result += TextSpanRange(trimmedStart, trimmedEnd, tail)
            }
        }

        return result
    }

    /**
     * Maps playback progress ([positionMs] / [durationMs]) to the active sentence span
     * proportionally by character length (accounts for natural pauses via terminator weights).
     */
    fun activeSentenceAt(
        paragraph: String,
        positionMs: Long,
        durationMs: Long
    ): TextSpanRange? {
        val sentences = split(paragraph)
        if (sentences.isEmpty()) return null
        if (sentences.size == 1 || durationMs <= 0L) return sentences.first()

        val fraction = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val weights = sentences.map { (it.text.length + 10).toFloat() }
        val totalWeight = weights.sum()
        val targetWeight = fraction * totalWeight

        var acc = 0f
        for (idx in sentences.indices) {
            acc += weights[idx]
            if (targetWeight <= acc) return sentences[idx]
        }
        return sentences.last()
    }

    private fun isPrecedingAbbreviation(text: String, dotIndex: Int): Boolean {
        var start = dotIndex - 1
        while (start >= 0 && text[start].isLetter()) start--
        val word = text.substring(start + 1, dotIndex).lowercase()
        if (word.isEmpty()) return false
        if (word.length == 1 && word[0].isLetter()) return true // Initial like "J."
        return word in abbreviations
    }
}
