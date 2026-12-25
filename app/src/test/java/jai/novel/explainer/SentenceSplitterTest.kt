package jai.novel.explainer

import jai.novel.explainer.ui.reader.SentenceSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceSplitterTest {

    @Test
    fun splitsSentencesRespectingAbbreviationsAndQuotes() {
        val text = "Dr. Harrow opened the door. \"Don't touch the crown!\" Mira whispered. Then the clock struck seven."
        val spans = SentenceSplitter.split(text)

        assertEquals(4, spans.size)
        assertEquals("Dr. Harrow opened the door.", spans[0].text)
        assertEquals("\"Don't touch the crown!\"", spans[1].text)
        assertEquals("Mira whispered.", spans[2].text)
        assertEquals("Then the clock struck seven.", spans[3].text)

        // Verify character offsets slice back cleanly
        for (span in spans) {
            assertEquals(span.text, text.substring(span.start, span.end))
        }
    }

    @Test
    fun mapsPlaybackPositionToCorrectSpokenSentence() {
        val text = "First short sentence. Second sentence is right in the middle of the paragraph. Third and final sentence."
        val startSpan = SentenceSplitter.activeSentenceAt(text, positionMs = 0L, durationMs = 10_000L)
        val midSpan = SentenceSplitter.activeSentenceAt(text, positionMs = 4_500L, durationMs = 10_000L)
        val endSpan = SentenceSplitter.activeSentenceAt(text, positionMs = 9_500L, durationMs = 10_000L)

        assertNotNull(startSpan)
        assertNotNull(midSpan)
        assertNotNull(endSpan)
        assertTrue(startSpan!!.text.startsWith("First"))
        assertTrue(midSpan!!.text.startsWith("Second"))
        assertTrue(endSpan!!.text.startsWith("Third"))
    }
}
