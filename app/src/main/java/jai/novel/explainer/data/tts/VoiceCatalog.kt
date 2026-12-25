package jai.novel.explainer.data.tts

data class VoiceOption(
    val id: String,
    val displayName: String,
    val accent: String,
    val gender: String,
    val style: String,
    val speakerId: Int = 0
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
    /**
     * Downloadable neural TTS models managed inside the app.
     */
    val downloadableModels: List<KokoroModelSpec> = listOf(
        KokoroModelSpec(
            id = "kokoro-en-v0_19",
            displayName = "Kokoro English v0.19",
            description = "Natural storytelling voice • 11 US/UK English speakers",
            approxSizeLabel = "~300 MB",
            archiveName = "kokoro-en-v0_19.tar.bz2",
            extractedDirName = "kokoro-en-v0_19",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
            speakersCount = 11
        ),
        KokoroModelSpec(
            id = "vits-piper-en_US-amy-medium",
            displayName = "Piper Amy (Fast & Light)",
            description = "Lightweight US English neural voice • ultra fast on phone",
            approxSizeLabel = "~65 MB",
            archiveName = "vits-piper-en_US-amy-medium.tar.bz2",
            extractedDirName = "vits-piper-en_US-amy-medium",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium.tar.bz2",
            speakersCount = 1
        )
    )

    /**
     * 11 built-in neural speakers in Kokoro English v0.19 (ordered by sherpa-onnx speaker id 0..10).
     */
    val kokoroVoices: List<VoiceOption> = listOf(
        VoiceOption("af", "Default Warm", "US", "Female", "Balanced & calm", speakerId = 0),
        VoiceOption("af_bella", "Bella", "US", "Female", "Expressive & bright", speakerId = 1),
        VoiceOption("af_nicole", "Nicole", "US", "Female", "Soft & intimate", speakerId = 2),
        VoiceOption("af_sarah", "Sarah", "US", "Female", "Clear narrator", speakerId = 3),
        VoiceOption("af_sky", "Sky", "US", "Female", "Light & youthful", speakerId = 4),
        VoiceOption("am_adam", "Adam", "US", "Male", "Warm & steady", speakerId = 5),
        VoiceOption("am_michael", "Michael", "US", "Male", "Deep audiobook", speakerId = 6),
        VoiceOption("bf_emma", "Emma", "UK", "Female", "Classic British", speakerId = 7),
        VoiceOption("bf_isabella", "Isabella", "UK", "Female", "Gentle British", speakerId = 8),
        VoiceOption("bm_george", "George", "UK", "Male", "Rich British", speakerId = 9),
        VoiceOption("bm_lewis", "Lewis", "UK", "Male", "Crisp British", speakerId = 10)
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

    fun kokoroSpeakerId(voiceId: String?): Int {
        if (voiceId == null) return 0
        // Accept legacy "af_heart" alias smoothly
        if (voiceId == "af_heart") return 1
        return kokoroVoices.firstOrNull { it.id == voiceId }?.speakerId ?: 0
    }

    fun kokoroVoiceById(voiceId: String?): VoiceOption {
        if (voiceId == "af_heart") return kokoroVoices[1]
        return kokoroVoices.firstOrNull { it.id == voiceId } ?: kokoroVoices.first()
    }

    fun modelById(id: String?): KokoroModelSpec {
        return downloadableModels.firstOrNull { it.id == id } ?: downloadableModels.first()
    }
}
