package jai.novel.explainer

import jai.novel.explainer.data.tts.VoiceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {

    @Test
    fun hasThreeWinningModelsOnly() {
        val ids = VoiceCatalog.downloadableModels.map { it.id }
        assertEquals(
            listOf(
                VoiceCatalog.SUPERTONIC_V3_MODEL_ID,
                VoiceCatalog.DEFAULT_KOKORO_MODEL_ID,
                VoiceCatalog.PIPER_AMY_MODEL_ID
            ),
            ids
        )
    }

    @Test
    fun hasUniqueKokoroV1SpeakerIds() {
        val sids = VoiceCatalog.kokoroVoices.map { it.speakerId }
        assertTrue(sids.isNotEmpty())
        assertEquals(sids.size, sids.toSet().size)
        assertTrue(sids.all { it in 0..52 })
    }

    @Test
    fun resolvesKokoroAndSupertonicSpeakers() {
        // Kokoro v1.0 INT8
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("af_heart"))
        assertEquals(2, VoiceCatalog.kokoroSpeakerId("af_bella"))
        assertEquals(16, VoiceCatalog.kokoroSpeakerId("am_michael"))
        assertEquals(21, VoiceCatalog.kokoroSpeakerId("bf_emma"))
        assertEquals(26, VoiceCatalog.kokoroSpeakerId("bm_george"))
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("af"))
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("unknown_voice"))

        // Supertonic 3
        assertTrue(VoiceCatalog.isSupertonicModel(VoiceCatalog.SUPERTONIC_V3_MODEL_ID))
        assertEquals(10, VoiceCatalog.supertonicVoices.size)
        assertEquals(0, VoiceCatalog.supertonicSpeakerId("F1"))
        assertEquals(5, VoiceCatalog.supertonicSpeakerId("M1"))
        assertEquals(9, VoiceCatalog.supertonicSpeakerId("M5"))
    }

    @Test
    fun gatesMultiVoiceSelectionAndMigratesLegacyIds() {
        assertTrue(VoiceCatalog.supportsMultipleVoices(VoiceCatalog.SUPERTONIC_V3_MODEL_ID))
        assertTrue(VoiceCatalog.supportsMultipleVoices(VoiceCatalog.DEFAULT_KOKORO_MODEL_ID))
        assertFalse(VoiceCatalog.supportsMultipleVoices(VoiceCatalog.PIPER_AMY_MODEL_ID))
        assertTrue(VoiceCatalog.voicesForModel(VoiceCatalog.PIPER_AMY_MODEL_ID).isEmpty())

        assertEquals(VoiceCatalog.DEFAULT_KOKORO_MODEL_ID, VoiceCatalog.normalizeModelId("kokoro-en-v0_19"))
        assertEquals(VoiceCatalog.DEFAULT_KOKORO_MODEL_ID, VoiceCatalog.normalizeModelId("kokoro-multi-lang-v1_0"))
    }

    @Test
    fun selectsCorrectPhonemeLangForAccent() {
        assertEquals("en-us", VoiceCatalog.kokoroLangForVoice("af_heart"))
        assertEquals("en-us", VoiceCatalog.kokoroLangForVoice("am_michael"))
        assertEquals("en-gb", VoiceCatalog.kokoroLangForVoice("bf_emma"))
        assertEquals("en-gb", VoiceCatalog.kokoroLangForVoice("bm_george"))
    }
}
