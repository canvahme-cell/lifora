package com.lifora.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.theme.LiforaThemeExtras

@Composable
private fun growProgress(key: Any?): Float {
    var started by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { started = true }
    val still = LiforaThemeExtras.reduceMotion
    val p by animateFloatAsState(if (started || still) 1f else 0f, tween(if (still) 0 else 900, easing = FastOutSlowInEasing), label = "grow")
    return p
}

data class BarGroup(val label: String, val values: List<Long>)

/**
 * Vertical grouped bars (e.g. income vs expense per month). [colors] has one colour per series.
 */
@Composable
fun GroupedBarChart(groups: List<BarGroup>, colors: List<Color>, modifier: Modifier = Modifier, height: Dp = 160.dp) {
    val max = groups.flatMap { it.values }.maxOrNull()?.coerceAtLeast(1) ?: 1
    val p = growProgress(groups)
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().height(height),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            groups.forEach { g ->
                Row(Modifier.fillMaxHeight().weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                    g.values.forEachIndexed { i, v ->
                        val frac = (v.toFloat() / max * p).coerceIn(0f, 1f)
                        val c = colors[i % colors.size]
                        Box(
                            Modifier
                                .padding(horizontal = 2.dp)
                                .width(10.dp)
                                .fillMaxHeight(frac.coerceAtLeast(0.01f))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                .background(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.55f)))),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            groups.forEach {
                Text(
                    it.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

data class Slice(val label: String, val value: Long, val color: Color, val valueText: String)

/** Donut with a legend underneath; shows the top slices and lumps the rest into "others". */
@Composable
fun DonutChart(slices: List<Slice>, centerTitle: String, centerValue: String, modifier: Modifier = Modifier, size: Dp = 180.dp) {
    val total = slices.sumOf { it.value }.coerceAtLeast(1)
    val p = growProgress(slices)
    val track = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size)) {
                val stroke = this.size.minDimension * 0.16f
                val inset = stroke / 2
                val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                var start = -90f
                slices.forEach { s ->
                    val sweep = 360f * s.value / total * p
                    if (sweep > 0.5f) {
                        drawArc(s.color, start + 1f, (sweep - 2f).coerceAtLeast(0.5f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    start += 360f * s.value / total * p
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(centerValue, style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(14.dp))
        slices.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(s.color, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(s.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${(s.value * 100 / total)}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Text(s.valueText, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

data class HBar(val label: String, val value: Long, val valueText: String, val colors: List<Color>)

/** Horizontal bars, e.g. profit per business. Negative values grow in the error colour. */
@Composable
fun HorizontalBars(bars: List<HBar>, modifier: Modifier = Modifier) {
    val max = bars.maxOfOrNull { kotlin.math.abs(it.value) }?.coerceAtLeast(1) ?: 1
    val p = growProgress(bars)
    val neg = MaterialTheme.colorScheme.error
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bars.forEach { b ->
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text(b.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(b.valueText, style = MaterialTheme.typography.titleSmall, color = if (b.value < 0) neg else MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))) {
                    Box(
                        Modifier
                            .fillMaxWidth((kotlin.math.abs(b.value).toFloat() / max * p).coerceIn(0.02f, 1f))
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(if (b.value < 0) Brush.horizontalGradient(listOf(neg, neg.copy(alpha = 0.6f))) else Brush.horizontalGradient(b.colors)),
                    )
                }
            }
        }
    }
}
