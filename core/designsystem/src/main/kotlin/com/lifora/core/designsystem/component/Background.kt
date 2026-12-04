package com.lifora.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Soft pastel colour clouds that drift slowly behind every screen. */
@Composable
fun LiforaBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LiforaThemeExtras.colors
    val base = MaterialTheme.colorScheme.background
    val still = LiforaThemeExtras.reduceMotion
    val transition = rememberInfiniteTransition(label = "bg")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Restart),
        label = "bgPhase",
    )
    val phase = if (still) 0.15f else t
    Box(
        modifier
            .fillMaxSize()
            .background(base)
            .drawBehind {
                val a = (phase * 2 * PI).toFloat()
                val w = size.width
                val h = size.height
                blob(c.blob1, Offset(w * (0.05f + 0.12f * cos(a)), h * (0.06f + 0.04f * sin(a))), w * 0.95f)
                blob(c.blob2, Offset(w * (1.0f - 0.10f * sin(a)), h * (0.42f + 0.06f * cos(a))), w * 0.9f)
                blob(c.blob3, Offset(w * (0.15f + 0.10f * sin(a)), h * (0.95f - 0.05f * cos(a))), w * 1.0f)
            },
        content = content,
    )
}

private fun DrawScope.blob(color: Color, center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            0f to color,
            0.55f to color.copy(alpha = color.alpha * 0.45f),
            1f to color.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
