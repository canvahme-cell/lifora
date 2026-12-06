package com.lifora.core.recordui

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifora.core.designsystem.component.ActionIcon
import java.io.ByteArrayOutputStream

/** One line drawn with a finger. */
data class Stroke2(val points: List<Offset>, val color: Color, val width: Float)

/** Pure: draws [strokes] on a white picture of [w]×[h] and returns PNG bytes. */
fun renderDoodle(strokes: List<Stroke2>, w: Int, h: Int): ByteArray {
    val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawColor(android.graphics.Color.WHITE)
    strokes.forEach { s ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = s.color.toArgb(); strokeWidth = s.width; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        if (s.points.size == 1) {
            c.drawPoint(s.points[0].x, s.points[0].y, p)
        } else {
            val path = android.graphics.Path()
            s.points.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
            c.drawPath(path, p)
        }
    }
    return ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
}

private val INKS = listOf(Color(0xFF111827), Color(0xFFEF4444), Color(0xFF2563EB), Color(0xFF16A34A), Color(0xFFF59E0B), Color(0xFFA855F7))

/** A full-screen drawing pad: pick a colour and thickness, undo, clear, save as a picture. */
@Composable
fun DoodleDialog(onDismiss: () -> Unit, onSave: (ByteArray) -> Unit) {
    val strokes = remember { mutableStateListOf<Stroke2>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var ink by remember { mutableStateOf(INKS.first()) }
    var width by remember { mutableStateOf(8f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Outlined.Close, stringResource(R.string.doodle_close), onDismiss)
                Text(stringResource(R.string.doodle_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                ActionIcon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.doodle_undo), { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, enabled = strokes.isNotEmpty())
                ActionIcon(Icons.Outlined.DeleteSweep, stringResource(R.string.doodle_clear), { strokes.clear() }, enabled = strokes.isNotEmpty())
                TextButton(onClick = { onSave(renderDoodle(strokes.toList(), size.width, size.height)) }, enabled = strokes.isNotEmpty()) {
                    Text(stringResource(R.string.doodle_save))
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .onSizeChanged { size = it }
                    .pointerInput(ink, width) {
                        detectDragGestures(
                            onDragStart = { o -> current = listOf(o) },
                            onDragEnd = { if (current.isNotEmpty()) strokes += Stroke2(current, ink, width); current = emptyList() },
                            onDragCancel = { current = emptyList() },
                            onDrag = { change, _ -> current = current + change.position },
                        )
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    (strokes + listOfNotNull(current.takeIf { it.isNotEmpty() }?.let { Stroke2(it, ink, width) })).forEach { s ->
                        val path = Path()
                        s.points.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                        if (s.points.size == 1) path.lineTo(s.points[0].x + 0.1f, s.points[0].y)
                        drawPath(path, s.color, style = Stroke(s.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                INKS.forEach { c ->
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(c)
                            .border(if (c == ink) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .clickable { ink = c },
                    )
                }
                Box(Modifier.weight(1f))
                listOf(4f, 8f, 16f).forEach { w ->
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { width = w }
                            .border(if (w == width) 2.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size((w + 2).dp).clip(CircleShape).background(ink)) }
                }
            }
        }
    }
}
