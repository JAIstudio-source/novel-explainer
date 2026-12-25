package jai.novel.explainer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import jai.novel.explainer.core.database.ReaderThemeMode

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

val LightReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.LIGHT,
    background = Color(0xFFFAFBFD),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1F3F7),
    textPrimary = Color(0xFF171A21),
    textSecondary = Color(0xFF4F5666),
    textMuted = Color(0xFF818A9C),
    accent = Color(0xFF3B5BDB),
    accentSoft = Color(0xFFE7ECFD),
    highlightFill = Color(0xFFE6EEFF),
    highlightBar = Color(0xFF3B5BDB),
    divider = Color(0xFFE3E7EF),
    success = Color(0xFF1F7A4D),
    warning = Color(0xFFB4690E),
    danger = Color(0xFFC23B32)
)

val SepiaReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.SEPIA,
    background = Color(0xFFF4ECDC),
    surface = Color(0xFFFAF4E8),
    surfaceElevated = Color(0xFFECE2CE),
    textPrimary = Color(0xFF2B2218),
    textSecondary = Color(0xFF615140),
    textMuted = Color(0xFF8F7D6A),
    accent = Color(0xFF7E4F2F),
    accentSoft = Color(0xFFE9DAC9),
    highlightFill = Color(0xFFE8D9C0),
    highlightBar = Color(0xFF8E5B38),
    divider = Color(0xFFDDD0B8),
    success = Color(0xFF2F6946),
    warning = Color(0xFFA55E0B),
    danger = Color(0xFFA6342B)
)

// True OLED pitch-black theme with crisp slate-blue accent (no muddy yellow tint)
val DarkReaderPalette = ReaderPalette(
    mode = ReaderThemeMode.DARK,
    background = Color(0xFF000000),
    surface = Color(0xFF0C0E12),
    surfaceElevated = Color(0xFF151921),
    textPrimary = Color(0xFFE6EAF2),
    textSecondary = Color(0xFFA4AEC0),
    textMuted = Color(0xFF6C7587),
    accent = Color(0xFF7AA2F7),
    accentSoft = Color(0xFF162136),
    highlightFill = Color(0xFF1A263D),
    highlightBar = Color(0xFF7AA2F7),
    divider = Color(0xFF1F242E),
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
