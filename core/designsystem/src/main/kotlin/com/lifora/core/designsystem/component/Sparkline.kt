package com.lifora.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/** Smooth area chart that draws itself from left to right. [points] are 0..1 values. */
@Composable
fun Sparkline(points: List<Float>, modifier: Modifier = Modifier, color: Color = Color.White) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val still = LiforaThemeExtras.reduceMotion
    val progress by animateFloatAsState(
        if (started || still) 1f else 0f,
        tween(if (still) 0 else 1400, easing = FastOutSlowInEasing),
        label = "spark",
    )
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val stepX = size.width / (points.size - 1)
        fun pt(i: Int) = Offset(i * stepX, size.height * (1f - points[i].coerceIn(0f, 1f)) * 0.85f + size.height * 0.1f)
        val line = Path().apply {
            moveTo(pt(0).x, pt(0).y)
            for (i in 1 until points.size) {
                val p0 = pt(i - 1)
                val p1 = pt(i)
                val mx = (p0.x + p1.x) / 2
                cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        clipRect(right = size.width * progress) {
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0f))))
            drawPath(line, color, style = Stroke(width = 2.6f * density, cap = StrokeCap.Round))
        }
    }
}
