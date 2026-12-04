package com.lifora.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lifora.core.designsystem.R

/** Hind Siliguri covers both Bangla and Latin, so mixed text looks consistent. */
val LiforaFontFamily = FontFamily(
    Font(R.font.hind_siliguri_regular, FontWeight.Normal),
    Font(R.font.hind_siliguri_medium, FontWeight.Medium),
    Font(R.font.hind_siliguri_semibold, FontWeight.SemiBold),
    Font(R.font.hind_siliguri_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = LiforaFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

// Line heights are a little taller than Material defaults so Bangla vowel signs are not clipped.
val LiforaTypography = Typography(
    displayLarge = style(54, 66, FontWeight.Normal),
    displayMedium = style(44, 54, FontWeight.Normal),
    displaySmall = style(36, 46, FontWeight.Normal),
    headlineLarge = style(32, 42, FontWeight.SemiBold),
    headlineMedium = style(28, 38, FontWeight.SemiBold),
    headlineSmall = style(24, 34, FontWeight.SemiBold),
    titleLarge = style(22, 30, FontWeight.SemiBold),
    titleMedium = style(16, 26, FontWeight.SemiBold, 0.1),
    titleSmall = style(14, 22, FontWeight.SemiBold, 0.1),
    bodyLarge = style(16, 26, FontWeight.Normal, 0.2),
    bodyMedium = style(14, 22, FontWeight.Normal, 0.2),
    bodySmall = style(12, 18, FontWeight.Normal, 0.3),
    labelLarge = style(14, 22, FontWeight.Medium, 0.1),
    labelMedium = style(12, 18, FontWeight.Medium, 0.4),
    labelSmall = style(11, 16, FontWeight.Medium, 0.4),
)
