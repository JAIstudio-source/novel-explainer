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

// Warm ivory paper — calm, editorial, zero harsh glare
val LightReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.LIGHT,
    background = Color(0xFFFAF9F7),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF2F1EE),
    textPrimary = Color(0xFF19191B),
    textSecondary = Color(0xFF55555E),
    textMuted = Color(0xFF8C8C96),
    accent = Color(0xFF2B59C3),
    accentSoft = Color(0xFFEAF0FC),
    highlightFill = Color(0xFFE8EFFC),
    highlightBar = Color(0xFF2B59C3),
    divider = Color(0xFFE8E6E1),
    success = Color(0xFF1F7A4D),
    warning = Color(0xFFB4690E),
    danger = Color(0xFFC0392B)
)

// Classic book-page sepia — balanced low-contrast warmth
val SepiaReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.SEPIA,
    background = Color(0xFFF4EFE6),
    surface = Color(0xFFFAF6EE),
    surfaceElevated = Color(0xFFEBE3D5),
    textPrimary = Color(0xFF2A241E),
    textSecondary = Color(0xFF635648),
    textMuted = Color(0xFF948576),
    accent = Color(0xFF7D5333),
    accentSoft = Color(0xFFECE0D3),
    highlightFill = Color(0xFFE8DCCA),
    highlightBar = Color(0xFF8D603D),
    divider = Color(0xFFE0D5C5),
    success = Color(0xFF2F6946),
    warning = Color(0xFFA55E0B),
    danger = Color(0xFFA6342B)
)

// True OLED pitch black — crisp slate-blue accent, zero muddy yellow cast
val DarkReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.DARK,
    background = Color(0xFF000000),
    surface = Color(0xFF0D0F13),
    surfaceElevated = Color(0xFF161920),
    textPrimary = Color(0xFFE8ECF2),
    textSecondary = Color(0xFF9CA5B4),
    textMuted = Color(0xFF636C7D),
    accent = Color(0xFF7DA2F5),
    accentSoft = Color(0xFF141E33),
    highlightFill = Color(0xFF18243B),
    highlightBar = Color(0xFF7DA2F5),
    divider = Color(0xFF1C2028),
    success = Color(0xFF56C288),
    warning = Color(0xFFE0A458),
    danger = Color(0xFFEF6B6B)
)

fun paletteFor(mode: ReaderThemeMode): ReaderPalette = when (mode) {
    ReaderThemeMode.LIGHT -> LightReaderPalette
    ReaderThemeMode.SEPIA -> SepiaReaderPalette
    ReaderThemeMode.DARK -> DarkReaderPalette
}

val LocalReaderPalette = staticCompositionLocalOf { DarkReaderPalette }
