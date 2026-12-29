package jai.novel.explainer.data.tts

data class VoiceOption(
    val id: String,
    val displayName: String,
    val accent: String,
    val gender: String,
    val style: String,
    val speakerId: Int = 0,
    val v019SpeakerId: Int = 0
)

data class KokoroModelSpec(
    val id: String,
    val displayName: String,
    val description: String,
    val approxSizeLabel: String,
    val archiveName: String,
    val extractedDirName: String,
    val downloadUrl: String,
    val speakersCount: Int
)

object VoiceCatalog {
    const val DEFAULT_KOKORO_MODEL_ID = "kokoro-int8-multi-lang-v1_0"
    const val KOKORO_V1_FP32_MODEL_ID = "kokoro-multi-lang-v1_0"
    const val SUPERTONIC_V3_MODEL_ID = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    const val LEGACY_KOKORO_V019_ID = "kokoro-en-v0_19"

    /**
     * Downloadable neural TTS models managed inside the app.
     */
    val downloadableModels: List<KokoroModelSpec> = listOf(
        KokoroModelSpec(
            id = SUPERTONIC_V3_MODEL_ID,
            displayName = "Supertonic 3 INT8 (Fastest Quality)",
            description = "Purpose-built for fast mobile CPU • 10 expressive voices • 31 langs",
            approxSizeLabel = "~150 MB",
            archiveName = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
            extractedDirName = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
            speakersCount = 10
        ),
        KokoroModelSpec(
            id = DEFAULT_KOKORO_MODEL_ID,
            displayName = "Kokoro v1.0 INT8",
            description = "Rich fiction prosody • 53 voices incl. Heart • compact INT8",
            approxSizeLabel = "~132 MB",
            archiveName = "kokoro-int8-multi-lang-v1_0.tar.bz2",
            extractedDirName = "kokoro-int8-multi-lang-v1_0",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            speakersCount = 53
        ),
        KokoroModelSpec(
            id = KOKORO_V1_FP32_MODEL_ID,
            displayName = "Kokoro v1.0 FP32 (Full Precision)",
            description = "Unquantized ARM64 NEON • often faster than INT8 on Snapdragon",
            approxSizeLabel = "~350 MB",
            archiveName = "kokoro-multi-lang-v1_0.tar.bz2",
            extractedDirName = "kokoro-multi-lang-v1_0",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2",
            speakersCount = 53
        ),
        KokoroModelSpec(
            id = LEGACY_KOKORO_V019_ID,
            displayName = "Kokoro English v0.19 (Legacy)",
            description = "Older FP32 release • 11 US/UK English speakers",
            approxSizeLabel = "~300 MB",
            archiveName = "kokoro-en-v0_19.tar.bz2",
            extractedDirName = "kokoro-en-v0_19",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
            speakersCount = 11
        ),
        KokoroModelSpec(
            id = "vits-piper-en_US-amy-medium",
            displayName = "Piper Amy (Fast & Light)",
            description = "Lightweight US English neural voice • ultra fast on low-end phones",
            approxSizeLabel = "~65 MB",
            archiveName = "vits-piper-en_US-amy-medium.tar.bz2",
            extractedDirName = "vits-piper-en_US-amy-medium",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
            speakersCount = 1
        )
    )

    /**
     * 10 built-in expressive voices in Supertonic 3 (F1..F5 = 0..4, M1..M5 = 5..9).
     */
    val supertonicVoices: List<VoiceOption> = listOf(
        VoiceOption("F1", "Sarah (F1)", "Neutral", "Female", "Balanced storyteller", speakerId = 0),
        VoiceOption("F2", "Lily (F2)", "Neutral", "Female", "Warm & gentle", speakerId = 1),
        VoiceOption("F3", "Claire (F3)", "Neutral", "Female", "Clear narrator", speakerId = 2),
        VoiceOption("F4", "Maya (F4)", "Neutral", "Female", "Bright & lively", speakerId = 3),
        VoiceOption("F5", "Hannah (F5)", "Neutral", "Female", "Soft & expressive", speakerId = 4),
        VoiceOption("M1", "Alex (M1)", "Neutral", "Male", "Steady & warm", speakerId = 5),
        VoiceOption("M2", "James (M2)", "Neutral", "Male", "Deep audiobook", speakerId = 6),
        VoiceOption("M3", "David (M3)", "Neutral", "Male", "Crisp narrator", speakerId = 7),
        VoiceOption("M4", "Lucas (M4)", "Neutral", "Male", "Youthful & energetic", speakerId = 8),
        VoiceOption("M5", "Marcus (M5)", "Neutral", "Male", "Rich & dramatic", speakerId = 9)
    )

    /**
     * Curated English storytelling speakers mapped accurately for both Kokoro v1.0
     * (primary `speakerId`, 0..52) and legacy v0.19 (`v019SpeakerId`, 0..10).
     */
    val kokoroVoices: List<VoiceOption> = listOf(
        VoiceOption("af_heart", "Heart", "US", "Female", "Top narrator • warm & natural", speakerId = 3, v019SpeakerId = 1),
        VoiceOption("af_bella", "Bella", "US", "Female", "Expressive & bright", speakerId = 2, v019SpeakerId = 1),
        VoiceOption("af_nicole", "Nicole", "US", "Female", "Soft & intimate", speakerId = 6, v019SpeakerId = 2),
        VoiceOption("af_sarah", "Sarah", "US", "Female", "Clear narrator", speakerId = 9, v019SpeakerId = 3),
        VoiceOption("af_sky", "Sky", "US", "Female", "Light & youthful", speakerId = 10, v019SpeakerId = 4),
        VoiceOption("af_aoede", "Aoede", "US", "Female", "Smooth storyteller", speakerId = 1, v019SpeakerId = 0),
        VoiceOption("af_kore", "Kore", "US", "Female", "Balanced & crisp", speakerId = 5, v019SpeakerId = 0),
        VoiceOption("af_nova", "Nova", "US", "Female", "Modern & engaging", speakerId = 7, v019SpeakerId = 0),
        VoiceOption("am_adam", "Adam", "US", "Male", "Warm & steady", speakerId = 11, v019SpeakerId = 5),
        VoiceOption("am_michael", "Michael", "US", "Male", "Deep audiobook", speakerId = 16, v019SpeakerId = 6),
        VoiceOption("am_fenrir", "Fenrir", "US", "Male", "Dramatic & intense", speakerId = 14, v019SpeakerId = 6),
        VoiceOption("am_puck", "Puck", "US", "Male", "Lively & youthful", speakerId = 18, v019SpeakerId = 5),
        VoiceOption("am_echo", "Echo", "US", "Male", "Clear & calm", speakerId = 12, v019SpeakerId = 5),
        VoiceOption("bf_emma", "Emma", "UK", "Female", "Classic British", speakerId = 21, v019SpeakerId = 7),
        VoiceOption("bf_isabella", "Isabella", "UK", "Female", "Gentle British", speakerId = 22, v019SpeakerId = 8),
        VoiceOption("bm_george", "George", "UK", "Male", "Rich British", speakerId = 26, v019SpeakerId = 9),
        VoiceOption("bm_lewis", "Lewis", "UK", "Male", "Crisp British", speakerId = 27, v019SpeakerId = 10),
        VoiceOption("bm_daniel", "Daniel", "UK", "Male", "Measured British", speakerId = 24, v019SpeakerId = 9),
        VoiceOption("bm_fable", "Fable", "UK", "Male", "Storybook British", speakerId = 25, v019SpeakerId = 10)
    )

    val chirpVoices: List<VoiceOption> = listOf(
        VoiceOption("en-US-Chirp3-HD-Aoede", "Aoede", "US", "Female", "Storyteller"),
        VoiceOption("en-US-Chirp3-HD-Charon", "Charon", "US", "Male", "Deep & thoughtful"),
        VoiceOption("en-US-Chirp3-HD-Fenrir", "Fenrir", "US", "Male", "Dramatic"),
        VoiceOption("en-US-Chirp3-HD-Kore", "Kore", "US", "Female", "Warm & clear"),
        VoiceOption("en-US-Chirp3-HD-Leda", "Leda", "US", "Female", "Soft & lyrical"),
        VoiceOption("en-US-Chirp3-HD-Orus", "Orus", "US", "Male", "Calm & crisp"),
        VoiceOption("en-US-Chirp3-HD-Puck", "Puck", "US", "Male", "Lively"),
        VoiceOption("en-US-Chirp3-HD-Zephyr", "Zephyr", "US", "Female", "Airy & smooth")
    )

    fun isSupertonicModel(modelId: String?): Boolean =
        modelId?.contains("supertonic", ignoreCase = true) == true

    fun voicesForModel(modelId: String?): List<VoiceOption> = when {
        isSupertonicModel(modelId) -> supertonicVoices
        else -> kokoroVoices
    }

    fun supertonicSpeakerId(voiceId: String?): Int {
        return supertonicVoices.firstOrNull { it.id.equals(voiceId, ignoreCase = true) }?.speakerId ?: 0
    }

    fun supertonicVoiceById(voiceId: String?): VoiceOption {
        return supertonicVoices.firstOrNull { it.id.equals(voiceId, ignoreCase = true) } ?: supertonicVoices.first()
    }

    fun kokoroSpeakerId(voiceId: String?, modelId: String = DEFAULT_KOKORO_MODEL_ID): Int {
        val isV019 = modelId == LEGACY_KOKORO_V019_ID
        if (voiceId == null || voiceId == "af") {
            return if (isV019) 0 else kokoroVoices.first().speakerId
        }
        val option = kokoroVoices.firstOrNull { it.id == voiceId }
            ?: return if (isV019) 0 else kokoroVoices.first().speakerId
        return if (isV019) option.v019SpeakerId else option.speakerId
    }

    fun kokoroVoiceById(voiceId: String?): VoiceOption {
        if (voiceId == "af") return kokoroVoices.first()
        return kokoroVoices.firstOrNull { it.id == voiceId } ?: kokoroVoices.first()
    }

    fun modelById(id: String?): KokoroModelSpec {
        return downloadableModels.firstOrNull { it.id == id } ?: downloadableModels.first()
    }

    /**
     * Returns the correct espeak-ng language tag for a Kokoro voice ID so British
     * voices use British phonemes instead of being forced through en-us.
     */
    fun kokoroLangForVoice(voiceId: String?): String {
        val id = voiceId?.trim()?.lowercase().orEmpty()
        return if (id.startsWith("bf_") || id.startsWith("bm_")) "en-gb" else "en-us"
    }
}
