package jai.novel.explainer

import jai.novel.explainer.data.tts.FictionTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FictionTextNormalizerTest {

    @Test
    fun normalizesSmartQuotesLigaturesAndDashes() {
        val raw = "“Wait—don’t stop!” Dr. Smith saidﬁnally… really!!!"
        val expected = "\"Wait, don't stop!\" Doctor Smith saidfinally... really!"
        assertEquals(expected, FictionTextNormalizer.normalize(raw))
    }

    @Test
    fun handlesLineWrapsAndSceneBreaks() {
        val raw = "He walked into\nthe quiet hall.\n\n* * *\n\nSilence returned."
        val normalized = FictionTextNormalizer.normalize(raw)
        assertTrue(normalized.contains("into the quiet hall."))
        assertFalse(normalized.contains("*"))
        assertTrue(normalized.contains("..."))
        assertTrue(normalized.contains("Silence returned."))
    }

    @Test
    fun expandsCommonAbbreviations() {
        val raw = "Mr. Vance met Mrs. Vance at St. Jude vs. Dr. Cole in Ch. 4, No. 2."
        val normalized = FictionTextNormalizer.normalize(raw)
        assertTrue(normalized.contains("Mister Vance"))
        assertTrue(normalized.contains("Missus Vance"))
        assertTrue(normalized.contains("Saint Jude"))
        assertTrue(normalized.contains("versus Doctor Cole"))
        assertTrue(normalized.contains("Chapter 4"))
        assertTrue(normalized.contains("Number 2."))
    }

    @Test
    fun detectsPureSceneBreaks() {
        assertTrue(FictionTextNormalizer.isPureSceneBreak("***"))
        assertTrue(FictionTextNormalizer.isPureSceneBreak("  - - -  "))
        assertTrue(FictionTextNormalizer.isPureSceneBreak("   "))
        assertFalse(FictionTextNormalizer.isPureSceneBreak("Chapter 1"))
    }
}
