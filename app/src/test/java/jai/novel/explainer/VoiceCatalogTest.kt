package jai.novel.explainer

import jai.novel.explainer.data.tts.VoiceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {

    @Test
    fun hasUniqueKokoroV1SpeakerIds() {
        val sids = VoiceCatalog.kokoroVoices.map { it.speakerId }
        assertTrue(sids.isNotEmpty())
        assertEquals(sids.size, sids.toSet().size)
        assertTrue(sids.all { it in 0..52 })
    }

    @Test
    fun resolvesV1AndLegacyV019SpeakerIds() {
        // Kokoro v1.0 INT8 (default)
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("af_heart"))
        assertEquals(2, VoiceCatalog.kokoroSpeakerId("af_bella"))
        assertEquals(16, VoiceCatalog.kokoroSpeakerId("am_michael"))
        assertEquals(21, VoiceCatalog.kokoroSpeakerId("bf_emma"))
        assertEquals(26, VoiceCatalog.kokoroSpeakerId("bm_george"))
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("af"))
        assertEquals(3, VoiceCatalog.kokoroSpeakerId("unknown_voice"))

        // Legacy Kokoro v0.19
        assertEquals(1, VoiceCatalog.kokoroSpeakerId("af_heart", VoiceCatalog.LEGACY_KOKORO_V019_ID))
        assertEquals(6, VoiceCatalog.kokoroSpeakerId("am_michael", VoiceCatalog.LEGACY_KOKORO_V019_ID))
        assertEquals(7, VoiceCatalog.kokoroSpeakerId("bf_emma", VoiceCatalog.LEGACY_KOKORO_V019_ID))
        assertEquals(0, VoiceCatalog.kokoroSpeakerId("af", VoiceCatalog.LEGACY_KOKORO_V019_ID))
        assertEquals(0, VoiceCatalog.kokoroSpeakerId("unknown_voice", VoiceCatalog.LEGACY_KOKORO_V019_ID))

        assertTrue(VoiceCatalog.downloadableModels.size >= 3)
    }

    @Test
    fun selectsCorrectPhonemeLangForAccent() {
        assertEquals("en-us", VoiceCatalog.kokoroLangForVoice("af_heart"))
        assertEquals("en-us", VoiceCatalog.kokoroLangForVoice("am_michael"))
        assertEquals("en-gb", VoiceCatalog.kokoroLangForVoice("bf_emma"))
        assertEquals("en-gb", VoiceCatalog.kokoroLangForVoice("bm_george"))
    }

    @Test
    fun resolvesSupertonicVoicesAndModels() {
        assertTrue(VoiceCatalog.isSupertonicModel(VoiceCatalog.SUPERTONIC_V3_MODEL_ID))
        assertEquals(10, VoiceCatalog.supertonicVoices.size)
        assertEquals(0, VoiceCatalog.supertonicSpeakerId("F1"))
        assertEquals(5, VoiceCatalog.supertonicSpeakerId("M1"))
        assertEquals(9, VoiceCatalog.supertonicSpeakerId("M5"))
        assertEquals(10, VoiceCatalog.voicesForModel(VoiceCatalog.SUPERTONIC_V3_MODEL_ID).size)
        assertTrue(VoiceCatalog.downloadableModels.any { it.id == VoiceCatalog.KOKORO_V1_FP32_MODEL_ID })
    }
}
