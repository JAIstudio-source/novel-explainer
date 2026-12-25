package jai.novel.explainer.data.tts

import java.io.File

data class SynthesisResult(
    val audioFile: File,
    val mimeType: String,
    val durationMs: Long,
    val charactersBilled: Int
)

/**
 * Swappable natural neural TTS engine interface.
 * Intentionally excludes robotic system TTS so every generated segment sounds human.
 */
interface VoiceEngine {
    val engineId: String
    val displayName: String
    val fileExtension: String
    val monthlyCharacterLimit: Long?

    suspend fun synthesize(
        text: String,
        outputFile: File,
        voiceId: String? = null
    ): Result<SynthesisResult>
}
