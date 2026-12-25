package jai.novel.explainer

import jai.novel.explainer.data.tts.VoiceCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {

    @Test
    fun hasUniqueKokoroSpeakerIds() {
        val sids = VoiceCatalog.kokoroVoices.map { it.speakerId }
        assertEquals(11, sids.size)
        assertEquals(sids.size, sids.toSet().size)
        assertEquals((0..10).toList(), sids.sorted())
    }

    @Test
    fun resolvesLegacyHeartAliasAndUnknownFallback() {
        assertEquals(1, VoiceCatalog.kokoroSpeakerId("af_heart"))
        assertEquals(6, VoiceCatalog.kokoroSpeakerId("am_michael"))
        assertEquals(0, VoiceCatalog.kokoroSpeakerId("unknown_voice"))
        assertTrue(VoiceCatalog.downloadableModels.size >= 2)
    }
}
