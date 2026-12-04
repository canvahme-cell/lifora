package com.lifora.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// "Frosted Pastel": indigo + violet + pink on a soft pastel background, with frosted glass surfaces.
object Palette {
    val Indigo = Color(0xFF6366F1)
    val IndigoLight = Color(0xFF818CF8)
    val Violet = Color(0xFFA855F7)
    val VioletLight = Color(0xFFC084FC)
    val Pink = Color(0xFFF0ABFC)
    val Cyan = Color(0xFFA5F3FC)
    val Lilac = Color(0xFFF5D0FE)
    val Periwinkle = Color(0xFFC7D2FE)
    val Ink = Color(0xFF1B1E33)
}

internal val LightColors = lightColorScheme(
    primary = Palette.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF9333EA),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E8FF),
    onSecondaryContainer = Color(0xFF3B0764),
    tertiary = Color(0xFFDB2777),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE7F3),
    onTertiaryContainer = Color(0xFF500724),
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF4C0519),
    background = Color(0xFFF4F6FD),
    onBackground = Palette.Ink,
    surface = Color(0xFFF7F8FE),
    onSurface = Palette.Ink,
    surfaceVariant = Color(0xFFE6E8F5),
    onSurfaceVariant = Color(0xFF5B5F7A),
    outline = Color(0xFFA9ADC8),
    outlineVariant = Color(0xFFDCDFEF),
    inverseSurface = Color(0xFF2A2D45),
    inverseOnSurface = Color(0xFFF1F2FB),
    inversePrimary = Color(0xFFA5B4FC),
    surfaceDim = Color(0xFFDDE0EE),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFF),
    surfaceContainer = Color(0xFFF2F3FC),
    surfaceContainerHigh = Color(0xFFECEEF9),
    surfaceContainerHighest = Color(0xFFE6E8F5),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3730A3),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFD8B4FE),
    onSecondary = Color(0xFF3B0764),
    secondaryContainer = Color(0xFF581C87),
    onSecondaryContainer = Color(0xFFF3E8FF),
    tertiary = Color(0xFFF9A8D4),
    onTertiary = Color(0xFF500724),
    tertiaryContainer = Color(0xFF831843),
    onTertiaryContainer = Color(0xFFFCE7F3),
    error = Color(0xFFFDA4AF),
    onError = Color(0xFF4C0519),
    errorContainer = Color(0xFF881337),
    onErrorContainer = Color(0xFFFFE4E6),
    background = Color(0xFF0C0E1D),
    onBackground = Color(0xFFEEF0FF),
    surface = Color(0xFF12152A),
    onSurface = Color(0xFFEEF0FF),
    surfaceVariant = Color(0xFF262A45),
    onSurfaceVariant = Color(0xFFB4B8D6),
    outline = Color(0xFF6E7395),
    outlineVariant = Color(0xFF2E3250),
    inverseSurface = Color(0xFFEEF0FF),
    inverseOnSurface = Color(0xFF1B1E33),
    inversePrimary = Palette.Indigo,
    surfaceDim = Color(0xFF0C0E1D),
    surfaceBright = Color(0xFF2C3050),
    surfaceContainerLowest = Color(0xFF0A0C18),
    surfaceContainerLow = Color(0xFF151830),
    surfaceContainer = Color(0xFF191C36),
    surfaceContainerHigh = Color(0xFF20243F),
    surfaceContainerHighest = Color(0xFF282C4A),
)

/** Colors Material does not define: money in/out and the frosted-glass look. */
@Immutable
data class LiforaExtendedColors(
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val glassFill: Color,
    val glassFillStrong: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val glassShadow: Color,
    val blob1: Color,
    val blob2: Color,
    val blob3: Color,
    val heroGradient: List<Color>,
    val accentGradient: List<Color>,
    val onGradient: Color,
    val isDark: Boolean,
)

internal val LightExtended = LiforaExtendedColors(
    income = Color(0xFF059669),
    incomeContainer = Color(0x1F10B981),
    expense = Color(0xFFE11D48),
    expenseContainer = Color(0x1AF43F5E),
    glassFill = Color(0x8CFFFFFF),
    glassFillStrong = Color(0xF7FAFAFF),
    glassBorder = Color(0xE6FFFFFF),
    glassHighlight = Color(0x99FFFFFF),
    glassShadow = Color(0x336366F1),
    blob1 = Palette.Cyan,
    blob2 = Palette.Lilac,
    blob3 = Palette.Periwinkle,
    heroGradient = listOf(Palette.IndigoLight, Palette.VioletLight, Palette.Pink),
    accentGradient = listOf(Palette.Indigo, Palette.VioletLight),
    onGradient = Color.White,
    isDark = false,
)

internal val DarkExtended = LiforaExtendedColors(
    income = Color(0xFF34D399),
    incomeContainer = Color(0x2634D399),
    expense = Color(0xFFFB7185),
    expenseContainer = Color(0x26FB7185),
    glassFill = Color(0x14FFFFFF),
    glassFillStrong = Color(0xF5181B33),
    glassBorder = Color(0x24FFFFFF),
    glassHighlight = Color(0x26FFFFFF),
    glassShadow = Color(0x66000000),
    blob1 = Color(0x8C0891B2),
    blob2 = Color(0x997C3AED),
    blob3 = Color(0x8C4338CA),
    heroGradient = listOf(Color(0xFF6366F1), Color(0xFF9333EA), Color(0xFFDB2777)),
    accentGradient = listOf(Color(0xFF818CF8), Color(0xFFC084FC)),
    onGradient = Color.White,
    isDark = true,
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtended }

/** True when the user asked for less motion; animations then jump to their end state. */
val LocalReduceMotion = staticCompositionLocalOf { false }
