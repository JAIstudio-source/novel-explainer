package jai.novel.explainer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import jai.novel.explainer.R
import jai.novel.explainer.core.database.ReaderThemeMode

val LoraFontFamily = FontFamily(
    Font(R.font.lora_regular, FontWeight.Normal),
    Font(R.font.lora_regular, FontWeight.Medium),
    Font(R.font.lora_regular, FontWeight.SemiBold)
)

val MerriweatherFontFamily = FontFamily(
    Font(R.font.merriweather_regular, FontWeight.Normal),
    Font(R.font.merriweather_regular, FontWeight.Medium)
)

val NunitoFontFamily = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_regular, FontWeight.Medium),
    Font(R.font.nunito_regular, FontWeight.SemiBold)
)

enum class ReaderFontChoice(val id: String, val label: String) {
    LORA("lora", "Lora"),
    MERRIWEATHER("merriweather", "Merriweather"),
    NUNITO("nunito", "Nunito"),
    SYSTEM("system", "System");

    fun fontFamily(): FontFamily = when (this) {
        LORA -> LoraFontFamily
        MERRIWEATHER -> MerriweatherFontFamily
        NUNITO -> NunitoFontFamily
        SYSTEM -> FontFamily.Serif
    }

    companion object {
        fun fromId(id: String?): ReaderFontChoice =
            entries.firstOrNull { it.id == id } ?: LORA
    }
}

@Immutable
data class ReaderPalette(
    val mode: ReaderThemeMode,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val highlightFill: Color,
    val highlightBar: Color,
    val divider: Color,
    val success: Color,
    val warning: Color,
    val danger: Color
)

// Soft black & charcoal grey + signature logo purple (default flagship dark mode)
val DarkReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.DARK,
    background = Color(0xFF0E0F12),
    surface = Color(0xFF16181D),
    surfaceElevated = Color(0xFF1F2229),
    textPrimary = Color(0xFFECEEF2),
    textSecondary = Color(0xFF9EA4B0),
    textMuted = Color(0xFF6B7280),
    accent = Color(0xFF9B6BFF),
    accentSoft = Color(0xFF231B36),
    highlightFill = Color(0xFF211A33),
    highlightBar = Color(0xFF9B6BFF),
    divider = Color(0xFF282C35),
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171)
)

// Crisp soft light paper + complementary logo purple accent
val LightReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.LIGHT,
    background = Color(0xFFF8F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1EFF5),
    textPrimary = Color(0xFF18181B),
    textSecondary = Color(0xFF52525B),
    textMuted = Color(0xFF8A8A96),
    accent = Color(0xFF6D3FE0),
    accentSoft = Color(0xFFEFE9FC),
    highlightFill = Color(0xFFECE5FC),
    highlightBar = Color(0xFF6D3FE0),
    divider = Color(0xFFE4E2EA),
    success = Color(0xFF1F7A4D),
    warning = Color(0xFFB4690E),
    danger = Color(0xFFC0392B)
)

// Warm book-page sepia + muted plum-purple harmony
val SepiaReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.SEPIA,
    background = Color(0xFFF4EFE6),
    surface = Color(0xFFFAF6EE),
    surfaceElevated = Color(0xFFEBE3D5),
    textPrimary = Color(0xFF2A241E),
    textSecondary = Color(0xFF635648),
    textMuted = Color(0xFF948576),
    accent = Color(0xFF734A9E),
    accentSoft = Color(0xFFECE3F2),
    highlightFill = Color(0xFFE8DFEE),
    highlightBar = Color(0xFF734A9E),
    divider = Color(0xFFE0D5C5),
    success = Color(0xFF2F6946),
    warning = Color(0xFFA55E0B),
    danger = Color(0xFFA6342B)
)

val LocalReaderPalette = staticCompositionLocalOf { DarkReaderPalette }

fun paletteFor(mode: ReaderThemeMode): ReaderPalette = when (mode) {
    ReaderThemeMode.LIGHT -> LightReaderPalette
    ReaderThemeMode.SEPIA -> SepiaReaderPalette
    ReaderThemeMode.DARK -> DarkReaderPalette
}
