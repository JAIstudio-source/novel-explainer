package jai.novel.explainer.core.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import jai.novel.explainer.core.database.ExplanationPreset
import jai.novel.explainer.core.database.ReaderThemeMode
import jai.novel.explainer.core.database.VoiceEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPrefsStore by preferencesDataStore(name = "user_preferences")

data class ReaderSettings(
    val themeMode: ReaderThemeMode = ReaderThemeMode.LIGHT,
    val fontSizeSp: Float = 18.5f,
    val lineSpacingMultiplier: Float = 1.62f,
    val useSerifFont: Boolean = true,
    val readerFontId: String = "lora",
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f, // Real-time pitch control (applies to Kokoro, Piper, and all engines)
    val synthesisSpeed: Float = 1.0f, // Default 1.0x natural pacing
    val ttsThreads: Int = 2, // Benchmark-tuned default (auto-tunable per device: 1/2/3/4/6/8)
    val ttsProvider: String = "cpu", // "cpu" or "nnapi" (auto-fallback to cpu if unsupported)
    val explanationPreset: ExplanationPreset = ExplanationPreset.STANDARD,
    val voiceEngineType: VoiceEngineType = VoiceEngineType.KOKORO_ON_DEVICE,
    val kokoroVoiceId: String = "af_heart",
    val supertonicVoiceId: String = "F1",
    val kokoroModelId: String = "kokoro-int8-multi-lang-v1_0",
    val chirpVoiceName: String = "en-US-Chirp3-HD-Aoede",
    val geminiModel: String = "gemini-2.5-flash-lite",
    val dailyGeminiCap: Int = 400,
    val geminiPrivacyAcknowledged: Boolean = false
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing_multiplier")
        val USE_SERIF = booleanPreferencesKey("use_serif_font")
        val READER_FONT = stringPreferencesKey("reader_font_id")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val SYNTHESIS_SPEED = floatPreferencesKey("synthesis_speed")
        val TTS_THREADS = intPreferencesKey("tts_threads")
        val TTS_PROVIDER = stringPreferencesKey("tts_provider")
        val EXPLANATION_PRESET = stringPreferencesKey("explanation_preset")
        val VOICE_ENGINE = stringPreferencesKey("voice_engine_type")
        val KOKORO_VOICE = stringPreferencesKey("kokoro_voice_id")
        val SUPERTONIC_VOICE = stringPreferencesKey("supertonic_voice_id")
        val KOKORO_MODEL = stringPreferencesKey("kokoro_model_id")
        val CHIRP_VOICE = stringPreferencesKey("chirp_voice_name")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val DAILY_GEMINI_CAP = intPreferencesKey("daily_gemini_cap")
        val PRIVACY_ACK = booleanPreferencesKey("gemini_privacy_ack")
    }

    val settingsFlow: Flow<ReaderSettings> = context.userPrefsStore.data.map { prefs ->
        ReaderSettings(
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ReaderThemeMode.valueOf(it) }.getOrNull() }
                ?: ReaderThemeMode.LIGHT,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 18.5f).coerceIn(14f, 28f),
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.62f).coerceIn(1.25f, 2.1f),
            useSerifFont = prefs[Keys.USE_SERIF] ?: true,
            readerFontId = prefs[Keys.READER_FONT] ?: "lora",
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.75f, 2.0f),
            playbackPitch = (prefs[Keys.PLAYBACK_PITCH] ?: 1.0f).coerceIn(0.75f, 1.35f),
            synthesisSpeed = (prefs[Keys.SYNTHESIS_SPEED] ?: 1.0f).coerceIn(0.70f, 1.30f),
            ttsThreads = (prefs[Keys.TTS_THREADS] ?: 2).coerceIn(1, 8),
            ttsProvider = prefs[Keys.TTS_PROVIDER]?.takeIf { it == "cpu" || it == "nnapi" } ?: "cpu",
            explanationPreset = prefs[Keys.EXPLANATION_PRESET]
                ?.let { runCatching { ExplanationPreset.valueOf(it) }.getOrNull() }
                ?: ExplanationPreset.STANDARD,
            voiceEngineType = prefs[Keys.VOICE_ENGINE]
                ?.let { runCatching { VoiceEngineType.valueOf(it) }.getOrNull() }
                ?: VoiceEngineType.KOKORO_ON_DEVICE,
            kokoroVoiceId = prefs[Keys.KOKORO_VOICE] ?: "af_heart",
            supertonicVoiceId = prefs[Keys.SUPERTONIC_VOICE] ?: "F1",
            kokoroModelId = jai.novel.explainer.data.tts.VoiceCatalog.normalizeModelId(prefs[Keys.KOKORO_MODEL]),
            chirpVoiceName = prefs[Keys.CHIRP_VOICE] ?: "en-US-Chirp3-HD-Aoede",
            geminiModel = prefs[Keys.GEMINI_MODEL]?.takeIf { it.isNotBlank() } ?: "gemini-2.5-flash-lite",
            dailyGeminiCap = (prefs[Keys.DAILY_GEMINI_CAP] ?: 400).coerceIn(20, 500),
            geminiPrivacyAcknowledged = prefs[Keys.PRIVACY_ACK] ?: false
        )
    }

    suspend fun setThemeMode(mode: ReaderThemeMode) {
        context.userPrefsStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.userPrefsStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(14f, 28f) }
    }

    suspend fun setLineSpacing(multiplier: Float) {
        context.userPrefsStore.edit { it[Keys.LINE_SPACING] = multiplier.coerceIn(1.25f, 2.1f) }
    }

    suspend fun setUseSerif(serif: Boolean) {
        context.userPrefsStore.edit { it[Keys.USE_SERIF] = serif }
    }

    suspend fun setReaderFont(fontId: String) {
        context.userPrefsStore.edit { it[Keys.READER_FONT] = fontId.trim() }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.userPrefsStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.75f, 2.0f) }
    }

    suspend fun setPlaybackPitch(pitch: Float) {
        context.userPrefsStore.edit { it[Keys.PLAYBACK_PITCH] = pitch.coerceIn(0.75f, 1.35f) }
    }

    suspend fun setSynthesisSpeed(speed: Float) {
        context.userPrefsStore.edit { it[Keys.SYNTHESIS_SPEED] = speed.coerceIn(0.70f, 1.30f) }
    }

    suspend fun setTtsThreads(threads: Int) {
        context.userPrefsStore.edit { it[Keys.TTS_THREADS] = threads.coerceIn(1, 8) }
    }

    suspend fun setTtsProvider(provider: String) {
        val safe = if (provider == "nnapi") "nnapi" else "cpu"
        context.userPrefsStore.edit { it[Keys.TTS_PROVIDER] = safe }
    }

    suspend fun setExplanationPreset(preset: ExplanationPreset) {
        context.userPrefsStore.edit { it[Keys.EXPLANATION_PRESET] = preset.name }
    }

    suspend fun setVoiceEngine(type: VoiceEngineType) {
        context.userPrefsStore.edit { it[Keys.VOICE_ENGINE] = type.name }
    }

    suspend fun setGeminiModel(model: String) {
        context.userPrefsStore.edit { it[Keys.GEMINI_MODEL] = model.trim().ifEmpty { "gemini-2.5-flash-lite" } }
    }

    suspend fun setDailyGeminiCap(cap: Int) {
        context.userPrefsStore.edit { it[Keys.DAILY_GEMINI_CAP] = cap.coerceIn(20, 500) }
    }

    suspend fun setChirpVoice(voice: String) {
        context.userPrefsStore.edit { it[Keys.CHIRP_VOICE] = voice.trim() }
    }

    suspend fun setKokoroVoice(voice: String) {
        context.userPrefsStore.edit { it[Keys.KOKORO_VOICE] = voice.trim() }
    }

    suspend fun setSupertonicVoice(voice: String) {
        context.userPrefsStore.edit { it[Keys.SUPERTONIC_VOICE] = voice.trim() }
    }

    suspend fun setKokoroModel(modelId: String) {
        context.userPrefsStore.edit { it[Keys.KOKORO_MODEL] = modelId.trim() }
    }

    suspend fun setPrivacyAcknowledged(ack: Boolean) {
        context.userPrefsStore.edit { it[Keys.PRIVACY_ACK] = ack }
    }
}
