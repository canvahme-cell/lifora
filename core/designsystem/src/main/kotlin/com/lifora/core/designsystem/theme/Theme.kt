package com.lifora.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LiforaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun LiforaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    androidx.compose.runtime.remember { Appearance.load(ctx) }
    val accent by Appearance.accent.collectAsState()
    val compact by Appearance.compact.collectAsState()
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) base else Appearance.apply(base, accent, darkTheme)
    val ext = (if (darkTheme) DarkExtended else LightExtended).let { e -> if (accent == Accent.INDIGO) e else e.copy(heroGradient = accent.hero.map { Color(it) }) }
    CompositionLocalProvider(
        LocalExtendedColors provides ext,
        LocalReduceMotion provides reduceMotion,
        LocalCompactCards provides compact,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LiforaTypography,
            shapes = LiforaShapes,
            content = content,
        )
    }
}

object LiforaThemeExtras {
    val colors: LiforaExtendedColors
        @Composable get() = LocalExtendedColors.current

    val reduceMotion: Boolean
        @Composable get() = LocalReduceMotion.current
}
