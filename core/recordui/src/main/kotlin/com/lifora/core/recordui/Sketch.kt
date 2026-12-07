package com.lifora.core.recordui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.ui.LiforaTextField
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What can be drawn on a sketch. Strokes keep every point; shapes keep the corner they started at and where they ended. */
enum class SketchTool { SELECT, PEN, MARKER, HIGHLIGHT, ERASER, LINE, ARROW, DARROW, RECT, RRECT, ELLIPSE, TRIANGLE, STAR, DIAMOND, TEXT, STICKER, HAND }

/**
 * One thing on a sketch: a stroke, a shape, text or a sticker. [pts] are x,y pairs in sketch coordinates; [dx], [dy],
 * [scale] and [rot] (degrees, about the item's centre) move it after it was drawn.
 */
data class SketchItem(
    val id: Long,
    val tool: SketchTool,
    val pts: List<Float>,
    val color: Int,
    val width: Float,
    val fill: Boolean = false,
    val text: String = "",
    val size: Float = 48f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
    val rot: Float = 0f,
) {
    /** Bounding box before moving / turning. */
    fun box(): RectF {
        if (tool == SketchTool.TEXT || tool == SketchTool.STICKER) {
            val w = size * (text.length.coerceAtLeast(1) * 0.6f).coerceAtLeast(1f)
            return RectF(pts[0], pts[1] - size, pts[0] + w, pts[1] + size * 0.25f)
        }
        val xs = pts.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = pts.filterIndexed { i, _ -> i % 2 == 1 }
        return RectF(xs.minOrNull() ?: 0f, ys.minOrNull() ?: 0f, xs.maxOrNull() ?: 0f, ys.maxOrNull() ?: 0f)
    }

    /** True when (x, y) touches it (with [slop] around), taking the move into account. */
    fun hit(x: Float, y: Float, slop: Float): Boolean {
        val b = box()
        val cx = b.centerX()
        val cy = b.centerY()
        // Undo the move: translate back, unrotate, unscale about the centre.
        var px = x - dx - cx
        var py = y - dy - cy
        val a = Math.toRadians(-rot.toDouble())
        val rx = (px * cos(a) - py * sin(a)).toFloat()
        val ry = (px * sin(a) + py * cos(a)).toFloat()
        px = rx / scale + cx
        py = ry / scale + cy
        return px >= b.left - slop && px <= b.right + slop && py >= b.top - slop && py <= b.bottom + slop
    }
}

/** The whole sketch: its size, the paper and what is on it. Stored as JSON inside the PNG so it can be edited again. */
data class SketchDoc(val w: Float, val h: Float, val paper: String = "PLAIN", val items: List<SketchItem> = emptyList(), val bg: String = "")

object SketchCodec {
    fun toJson(d: SketchDoc): String = JSONObject().apply {
        put("v", 1); put("w", d.w.toDouble()); put("h", d.h.toDouble()); put("paper", d.paper); if (d.bg.isNotEmpty()) put("bg", d.bg)
        put("items", JSONArray().apply {
            d.items.forEach { i ->
                put(JSONObject().apply {
                    put("id", i.id); put("t", i.tool.name); put("c", i.color); put("w", i.width.toDouble()); put("f", i.fill)
                    put("x", i.text); put("s", i.size.toDouble()); put("dx", i.dx.toDouble()); put("dy", i.dy.toDouble())
                    put("sc", i.scale.toDouble()); put("r", i.rot.toDouble())
                    put("p", JSONArray().apply { i.pts.forEach { put(it.toDouble()) } })
                })
            }
        })
    }.toString()

    fun fromJson(s: String): SketchDoc? = runCatching {
        val o = JSONObject(s)
        val arr = o.getJSONArray("items")
        SketchDoc(
            o.getDouble("w").toFloat(), o.getDouble("h").toFloat(), o.optString("paper", "PLAIN"),
            (0 until arr.length()).map { k ->
                val j = arr.getJSONObject(k)
                val p = j.getJSONArray("p")
                SketchItem(
                    j.getLong("id"), SketchTool.valueOf(j.getString("t")), (0 until p.length()).map { p.getDouble(it).toFloat() },
                    j.getInt("c"), j.getDouble("w").toFloat(), j.optBoolean("f"), j.optString("x"), j.optDouble("s", 48.0).toFloat(),
                    j.optDouble("dx").toFloat(), j.optDouble("dy").toFloat(), j.optDouble("sc", 1.0).toFloat(), j.optDouble("r").toFloat(),
                )
            },
            o.optString("bg", ""),
        )
    }.getOrNull()

    /** The photo a sketch is drawn on, if any. */
    fun background(d: SketchDoc): Bitmap? = d.bg.takeIf { it.isNotEmpty() }?.let { b ->
        runCatching { android.util.Base64.decode(b, android.util.Base64.NO_WRAP).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull()
    }

    /** A new sketch on a photo: the photo is shrunk to [width] px wide and kept inside the sketch as its background. */
    fun onPhoto(photo: ByteArray, width: Int = 1080): SketchDoc? {
        val src = android.graphics.BitmapFactory.decodeByteArray(photo, 0, photo.size) ?: return null
        val h = (src.height * width.toFloat() / src.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, width, h, true)
        val jpg = ByteArrayOutputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 82, out); out.toByteArray() }
        return SketchDoc(width.toFloat(), h.toFloat(), "PLAIN", emptyList(), android.util.Base64.encodeToString(jpg, android.util.Base64.NO_WRAP))
    }

    private const val KEY = "lifora-sketch"

    /** Adds the sketch JSON to a PNG as a text chunk (just before the end), so the picture can be opened for editing. */
    fun embed(png: ByteArray, json: String): ByteArray {
        val iend = png.size - 12
        if (iend <= 8) return png
        val data = KEY.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0) + json.toByteArray(Charsets.UTF_8)
        val type = "tEXt".toByteArray(Charsets.ISO_8859_1)
        val crc = CRC32().apply { update(type); update(data) }.value
        val out = ByteArrayOutputStream()
        out.write(png, 0, iend)
        out.write(int(data.size)); out.write(type); out.write(data); out.write(int(crc.toInt()))
        out.write(png, iend, 12)
        return out.toByteArray()
    }

    /** The sketch JSON kept in a PNG by [embed], or null for an ordinary picture. */
    fun extract(png: ByteArray): String? {
        var i = 8
        while (i + 8 <= png.size) {
            val len = ((png[i].toInt() and 0xFF) shl 24) or ((png[i + 1].toInt() and 0xFF) shl 16) or ((png[i + 2].toInt() and 0xFF) shl 8) or (png[i + 3].toInt() and 0xFF)
            val type = String(png, i + 4, 4, Charsets.ISO_8859_1)
            if (len < 0 || i + 12 + len > png.size) return null
            if (type == "tEXt") {
                val body = png.copyOfRange(i + 8, i + 8 + len)
                val z = body.indexOf(0)
                if (z > 0 && String(body, 0, z, Charsets.ISO_8859_1) == KEY) return String(body, z + 1, body.size - z - 1, Charsets.UTF_8)
            }
            if (type == "IEND") return null
            i += 12 + len
        }
        return null
    }

    private fun int(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    /** Draws the sketch on a white picture of its size and returns a PNG with the editable sketch inside. */
    fun render(d: SketchDoc): ByteArray {
        val bmp = Bitmap.createBitmap(d.w.toInt().coerceAtLeast(1), d.h.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        background(d)?.let { c.drawBitmap(it, null, RectF(0f, 0f, d.w, d.h), null) }
        drawPaper(c, d.paper, d.w, d.h)
        d.items.forEach { drawItem(c, it) }
        val png = ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
        return embed(png, toJson(d))
    }

    fun drawPaper(c: android.graphics.Canvas, paper: String, w: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDCE3EE.toInt(); strokeWidth = 1.5f }
        val step = 40f
        when (paper) {
            "GRID" -> {
                var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
                var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
            }
            "DOTS" -> {
                p.strokeWidth = 4f; p.strokeCap = Paint.Cap.ROUND
                var x = step; while (x < w) { var y = step; while (y < h) { c.drawPoint(x, y, p); y += step }; x += step }
            }
            "LINES" -> { var y = step * 1.5f; while (y < h) { c.drawLine(0f, y, w, y, p); y += step } }
        }
    }

    /** Draws one item with Android's canvas (used for the PNG and the live board alike). */
    fun drawItem(c: android.graphics.Canvas, i: SketchItem) {
        val b = i.box()
        c.save()
        c.translate(i.dx, i.dy)
        c.rotate(i.rot, b.centerX(), b.centerY())
        c.scale(i.scale, i.scale, b.centerX(), b.centerY())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = i.color; strokeWidth = i.width; style = if (i.fill) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val pts = i.pts
        when (i.tool) {
            SketchTool.PEN, SketchTool.MARKER, SketchTool.HIGHLIGHT -> {
                p.style = Paint.Style.STROKE
                if (i.tool == SketchTool.HIGHLIGHT) { p.alpha = 90; p.strokeCap = Paint.Cap.SQUARE }
                val path = android.graphics.Path()
                for (k in pts.indices step 2) if (k == 0) path.moveTo(pts[0], pts[1]) else path.lineTo(pts[k], pts[k + 1])
                if (pts.size == 2) path.lineTo(pts[0] + 0.1f, pts[1])
                c.drawPath(path, p)
            }
            SketchTool.LINE, SketchTool.ARROW, SketchTool.DARROW -> {
                p.style = Paint.Style.STROKE
                val (x1, y1, x2, y2) = corners(pts)
                c.drawLine(x1, y1, x2, y2, p)
                if (i.tool != SketchTool.LINE) arrowHead(c, x1, y1, x2, y2, p)
                if (i.tool == SketchTool.DARROW) arrowHead(c, x2, y2, x1, y1, p)
            }
            SketchTool.RECT -> c.drawRect(b, p)
            SketchTool.RRECT -> c.drawRoundRect(b, 24f, 24f, p)
            SketchTool.ELLIPSE -> c.drawOval(b, p)
            SketchTool.TRIANGLE -> c.drawPath(android.graphics.Path().apply { moveTo(b.centerX(), b.top); lineTo(b.right, b.bottom); lineTo(b.left, b.bottom); close() }, p)
            SketchTool.DIAMOND -> c.drawPath(android.graphics.Path().apply { moveTo(b.centerX(), b.top); lineTo(b.right, b.centerY()); lineTo(b.centerX(), b.bottom); lineTo(b.left, b.centerY()); close() }, p)
            SketchTool.STAR -> {
                val path = android.graphics.Path()
                val cx = b.centerX(); val cy = b.centerY(); val ro = minOf(b.width(), b.height()) / 2f; val ri = ro * 0.45f
                for (k in 0 until 10) {
                    val r = if (k % 2 == 0) ro else ri
                    val a = Math.toRadians(-90.0 + k * 36.0)
                    val x = cx + (r * cos(a)).toFloat(); val y = cy + (r * sin(a)).toFloat()
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                c.drawPath(path, p)
            }
            SketchTool.TEXT, SketchTool.STICKER -> {
                p.style = Paint.Style.FILL; p.textSize = i.size
                c.drawText(i.text, pts[0], pts[1], p)
            }
            else -> Unit
        }
        c.restore()
    }

    private fun corners(pts: List<Float>): List<Float> = listOf(pts[0], pts[1], pts.getOrElse(pts.size - 2) { pts[0] }, pts.getOrElse(pts.size - 1) { pts[1] })

    private fun arrowHead(c: android.graphics.Canvas, x1: Float, y1: Float, x2: Float, y2: Float, p: Paint) {
        val a = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val len = (p.strokeWidth * 4f).coerceAtLeast(22f)
        listOf(a + Math.PI * 0.85, a - Math.PI * 0.85).forEach { t ->
            c.drawLine(x2, y2, x2 + (len * cos(t)).toFloat(), y2 + (len * sin(t)).toFloat(), p)
        }
    }
}

private val COLORS = listOf(0xFF111827, 0xFFEF4444, 0xFFF97316, 0xFFF59E0B, 0xFF16A34A, 0xFF0EA5E9, 0xFF2563EB, 0xFF7C3AED, 0xFFDB2777, 0xFF92400E, 0xFF64748B, 0xFFFFFFFF).map { it.toInt() }
private val STICKERS = listOf("⬆️", "⬇️", "⬅️", "➡️", "↗️", "↘️", "↙️", "↖️", "🔄", "✅", "❌", "⭐", "❤️", "📌", "💡", "⚠️", "❓", "❗", "🔥", "🎯", "📅", "⏰", "💰", "🛒", "🏠", "📞", "✉️", "📝", "👍", "👎", "😀", "😢", "🙂", "🎉", "🚀", "🕌", "💊", "📈", "📉", "1️⃣", "2️⃣", "3️⃣")

private fun toolLabel(t: SketchTool): Int = when (t) {
    SketchTool.SELECT -> R.string.sk_select
    SketchTool.PEN -> R.string.sk_pen
    SketchTool.MARKER -> R.string.sk_marker
    SketchTool.HIGHLIGHT -> R.string.sk_highlight
    SketchTool.ERASER -> R.string.sk_eraser
    SketchTool.LINE -> R.string.sk_line
    SketchTool.ARROW -> R.string.sk_arrow
    SketchTool.DARROW -> R.string.sk_darrow
    SketchTool.RECT -> R.string.sk_rect
    SketchTool.RRECT -> R.string.sk_rrect
    SketchTool.ELLIPSE -> R.string.sk_ellipse
    SketchTool.TRIANGLE -> R.string.sk_triangle
    SketchTool.STAR -> R.string.sk_star
    SketchTool.DIAMOND -> R.string.sk_diamond
    SketchTool.TEXT -> R.string.sk_text
    SketchTool.STICKER -> R.string.sk_sticker
    SketchTool.HAND -> R.string.sk_hand
}

private fun toolEmoji(t: SketchTool): String = when (t) {
    SketchTool.SELECT -> "👆"; SketchTool.PEN -> "✏️"; SketchTool.MARKER -> "🖊️"; SketchTool.HIGHLIGHT -> "🖍️"; SketchTool.ERASER -> "🧽"
    SketchTool.LINE -> "／"; SketchTool.ARROW -> "➝"; SketchTool.DARROW -> "↔"; SketchTool.RECT -> "▭"; SketchTool.RRECT -> "▢"
    SketchTool.ELLIPSE -> "◯"; SketchTool.TRIANGLE -> "△"; SketchTool.STAR -> "☆"; SketchTool.DIAMOND -> "◇"; SketchTool.TEXT -> "🔤"
    SketchTool.STICKER -> "😀"; SketchTool.HAND -> "✋"
}

/**
 * The sketch board: pencil, pen, highlighter and eraser; lines, arrows and shapes (filled or not); text and stickers;
 * select to move, resize, turn or delete; plain, grid, dotted or lined paper; pinch (✋) to zoom and pan; undo and redo.
 * Saved as a picture that keeps the sketch inside, so it opens again for editing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SketchBoard(initial: SketchDoc? = null, onDismiss: () -> Unit, onSave: (ByteArray) -> Unit) {
    val items = remember { mutableStateListOf<SketchItem>().apply { initial?.items?.let { addAll(it) } } }
    val undo = remember { mutableStateListOf<List<SketchItem>>() }
    val redo = remember { mutableStateListOf<List<SketchItem>>() }
    var tool by remember { mutableStateOf(SketchTool.PEN) }
    var color by remember { mutableStateOf(COLORS.first()) }
    var width by remember { mutableStateOf(6f) }
    var fill by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf(initial?.paper ?: "PLAIN") }
    var current by remember { mutableStateOf<SketchItem?>(null) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var askText by remember { mutableStateOf<Offset?>(null) }
    var askSticker by remember { mutableStateOf<Offset?>(null) }
    var panel by remember { mutableStateOf("") }
    var nextId by remember { mutableStateOf(System.currentTimeMillis()) }
    val bgBitmap = remember(initial) { initial?.let { SketchCodec.background(it) } }
    var fitted by remember { mutableStateOf(false) }
    // A sketch on a photo starts zoomed so the whole photo fits the board.
    androidx.compose.runtime.LaunchedEffect(size) {
        if (!fitted && bgBitmap != null && size.width > 0 && initial != null) { zoom = (size.width / initial.w).coerceIn(0.2f, 4f); fitted = true }
    }
    fun commit(change: () -> Unit) {
        undo += items.toList(); if (undo.size > 60) undo.removeAt(0); redo.clear(); change()
    }
    fun toSketch(o: Offset) = Offset((o.x - pan.x) / zoom, (o.y - pan.y) / zoom)
    fun update(id: Long, f: (SketchItem) -> SketchItem) { val i = items.indexOfFirst { it.id == id }; if (i >= 0) items[i] = f(items[i]) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Outlined.Close, stringResource(R.string.doodle_close), onDismiss)
                Text(stringResource(R.string.sk_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                ActionIcon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.doodle_undo), { redo += items.toList(); items.clear(); items.addAll(undo.removeAt(undo.lastIndex)); selected = null }, enabled = undo.isNotEmpty())
                ActionIcon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.sk_redo), { undo += items.toList(); items.clear(); items.addAll(redo.removeAt(redo.lastIndex)); selected = null }, enabled = redo.isNotEmpty())
                ActionIcon(Icons.Outlined.DeleteSweep, stringResource(R.string.doodle_clear), { commit { items.clear() }; selected = null }, enabled = items.isNotEmpty())
                TextButton(onClick = {
                    val w = size.width.toFloat().coerceAtLeast(10f)
                    val h = size.height.toFloat().coerceAtLeast(10f)
                    onSave(SketchCodec.render(SketchDoc(initial?.w ?: w, initial?.h ?: h, paper, items.toList(), initial?.bg.orEmpty())))
                }, enabled = items.isNotEmpty()) { Text(stringResource(R.string.doodle_save)) }
            }
            // The board.
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .onSizeChanged { size = it }
                    .pointerInput(tool, color, width, fill, zoom, pan) {
                        when (tool) {
                            SketchTool.HAND -> detectTransformGestures { _, p, z, _ -> zoom = (zoom * z).coerceIn(0.5f, 4f); pan += p }
                            SketchTool.TEXT -> detectTapGestures { o -> askText = toSketch(o) }
                            SketchTool.STICKER -> detectTapGestures { o -> askSticker = toSketch(o) }
                            SketchTool.SELECT -> detectDragGestures(
                                onDragStart = { o ->
                                    val s = toSketch(o)
                                    selected = items.lastOrNull { it.hit(s.x, s.y, 24f) }?.id
                                    if (selected != null) { undo += items.toList(); redo.clear() }
                                },
                                onDrag = { ch, d -> selected?.let { id -> update(id) { it.copy(dx = it.dx + d.x / zoom, dy = it.dy + d.y / zoom) } }; ch.consume() },
                            )
                            SketchTool.ERASER -> detectDragGestures(
                                onDragStart = { undo += items.toList(); redo.clear() },
                                onDrag = { ch, _ ->
                                    val s = toSketch(ch.position)
                                    items.removeAll { it.hit(s.x, s.y, 18f / zoom) }
                                },
                            )
                            else -> detectDragGestures(
                                onDragStart = { o ->
                                    val s = toSketch(o)
                                    val w = when (tool) { SketchTool.MARKER -> width * 2.2f; SketchTool.HIGHLIGHT -> width * 4f; else -> width }
                                    current = SketchItem(nextId++, tool, listOf(s.x, s.y), color, w, fill = fill)
                                },
                                onDragEnd = { current?.let { c -> commit { items += c } }; current = null },
                                onDragCancel = { current = null },
                                onDrag = { ch, _ ->
                                    val s = toSketch(ch.position)
                                    current = current?.let { c ->
                                        if (c.tool in setOf(SketchTool.PEN, SketchTool.MARKER, SketchTool.HIGHLIGHT)) c.copy(pts = c.pts + listOf(s.x, s.y))
                                        else c.copy(pts = listOf(c.pts[0], c.pts[1], s.x, s.y))
                                    }
                                },
                            )
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    withTransform({ translate(pan.x, pan.y); scale(zoom, zoom, Offset.Zero) }) {
                        val nc = drawContext.canvas.nativeCanvas
                        bgBitmap?.let { nc.drawBitmap(it, null, RectF(0f, 0f, initial!!.w, initial.h), null) }
                        SketchCodec.drawPaper(nc, paper, size.width / zoom + 2000f, size.height / zoom + 2000f)
                        (items + listOfNotNull(current)).forEach { SketchCodec.drawItem(nc, it) }
                        selected?.let { id -> items.firstOrNull { it.id == id } }?.let { selectionBox(it) }
                    }
                }
            }
            // Selected item: bigger, smaller, turn, colour, delete.
            selected?.let { id ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { commit { update(id) { it.copy(scale = (it.scale * 1.15f).coerceAtMost(8f)) } } }) { Text("＋") }
                    TextButton(onClick = { commit { update(id) { it.copy(scale = (it.scale / 1.15f).coerceAtLeast(0.2f)) } } }) { Text("－") }
                    TextButton(onClick = { commit { update(id) { it.copy(rot = it.rot - 15f) } } }) { Text("⟲") }
                    TextButton(onClick = { commit { update(id) { it.copy(rot = it.rot + 15f) } } }) { Text("⟳") }
                    TextButton(onClick = { commit { update(id) { it.copy(color = color) } } }) { Text("🎨") }
                    Spacer(Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.sk_delete), { commit { items.removeAll { it.id == id } }; selected = null })
                }
            }
            // Tools.
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(SketchTool.SELECT, SketchTool.PEN, SketchTool.MARKER, SketchTool.HIGHLIGHT, SketchTool.ERASER, SketchTool.TEXT, SketchTool.STICKER, SketchTool.HAND).forEach { t ->
                    FilterChip(tool == t, { tool = t; if (t != SketchTool.SELECT) selected = null }, label = { Text(toolEmoji(t) + " " + stringResource(toolLabel(t))) })
                }
                FilterChip(panel == "shapes" || tool in SHAPES, { panel = if (panel == "shapes") "" else "shapes" }, label = { Text("◇ " + stringResource(R.string.sk_shapes)) })
                FilterChip(panel == "paper", { panel = if (panel == "paper") "" else "paper" }, label = { Text("📄 " + stringResource(R.string.sk_paper)) })
            }
            if (panel == "shapes") FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                SHAPES.forEach { t -> FilterChip(tool == t, { tool = t; selected = null; panel = "" }, label = { Text(toolEmoji(t) + " " + stringResource(toolLabel(t))) }) }
                FilterChip(fill, { fill = !fill }, label = { Text("◼ " + stringResource(R.string.sk_fill)) })
            }
            if (panel == "paper") Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                listOf("PLAIN" to R.string.sk_plain, "GRID" to R.string.sk_grid, "DOTS" to R.string.sk_dots, "LINES" to R.string.sk_lines).forEach { (k, l) ->
                    FilterChip(paper == k, { paper = k }, label = { Text(stringResource(l)) })
                }
                TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("1:1") }
            }
            // Colour and thickness.
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                COLORS.forEach { c ->
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c)).border(if (c == color) 3.dp else 1.dp, if (c == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable { color = c })
                }
                Spacer(Modifier.width(8.dp))
                listOf(3f, 6f, 12f, 20f).forEach { w ->
                    Box(Modifier.size(34.dp).clip(CircleShape).clickable { width = w }.border(if (w == width) 2.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size((w / 1.5f + 3).dp).clip(CircleShape).background(Color(color).takeIf { color != COLORS.last() } ?: Color.Gray))
                    }
                }
            }
        }
    }
    askText?.let { at ->
        var t by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askText = null },
            title = { Text(stringResource(R.string.sk_text)) },
            text = { LiforaTextField(t, { t = it }, stringResource(R.string.sk_text_hint), singleLine = false) },
            confirmButton = {
                TextButton(onClick = {
                    if (t.isNotBlank()) commit { items += SketchItem(nextId++, SketchTool.TEXT, listOf(at.x, at.y), color, 1f, text = t.trim(), size = 18f + width * 3f) }
                    askText = null
                }) { Text(stringResource(R.string.sk_place)) }
            },
            dismissButton = { TextButton(onClick = { askText = null }) { Text(stringResource(R.string.doodle_close)) } },
        )
    }
    askSticker?.let { at ->
        AlertDialog(
            onDismissRequest = { askSticker = null },
            title = { Text(stringResource(R.string.sk_sticker)) },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STICKERS.forEach { s ->
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable {
                            commit { items += SketchItem(nextId++, SketchTool.STICKER, listOf(at.x, at.y), android.graphics.Color.BLACK, 1f, text = s, size = 64f) }
                            askSticker = null
                        }, contentAlignment = Alignment.Center) { Text(s, style = MaterialTheme.typography.titleLarge) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { askSticker = null }) { Text(stringResource(R.string.doodle_close)) } },
        )
    }
}

private val SHAPES = listOf(SketchTool.LINE, SketchTool.ARROW, SketchTool.DARROW, SketchTool.RECT, SketchTool.RRECT, SketchTool.ELLIPSE, SketchTool.TRIANGLE, SketchTool.STAR, SketchTool.DIAMOND)

private fun DrawScope.selectionBox(i: SketchItem) {
    val b = i.box()
    val pad = 10f
    val w = (b.width() + pad * 2) * i.scale
    val h = (b.height() + pad * 2) * i.scale
    val cx = b.centerX() + i.dx
    val cy = b.centerY() + i.dy
    withTransform({ rotate(i.rot, Offset(cx, cy)) }) {
        drawRect(
            Color(0xFF6366F1), topLeft = Offset(cx - w / 2, cy - h / 2), size = androidx.compose.ui.geometry.Size(w, h),
            style = androidx.compose.ui.graphics.drawscope.Stroke(3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
        )
    }
}

@Suppress("unused")
private fun keep() = abs(hypot(1f, 1f))

/**
 * A large "Sketch board" button that opens the board and saves the sketch as a file of this item (it stays editable).
 * With [autoOpen] the board opens at once (used right after "New sketch").
 */
@Composable
fun SketchButton(
    type: String,
    id: String,
    encrypt: Boolean = false,
    autoOpen: Boolean = false,
    viewModel: RecordExtrasViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(key = "extras-$type-$id"),
) {
    if (id.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(type, id) { viewModel.bind(type, id) }
    var open by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableStateOf(autoOpen) }
    com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth(), onClick = { open = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✏️", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.extras_draw), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.sk_button_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (open) SketchBoard(onDismiss = { open = false }, onSave = { png ->
        open = false
        val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
        viewModel.import(android.net.Uri.fromFile(file), encrypt)
    })
}

/** Opens the board for an item when [open] is true (an editor's top-bar button); the sketch is saved as its file. */
@Composable
fun SketchLauncher(
    type: String,
    id: String,
    open: Boolean,
    onClose: () -> Unit,
    encrypt: Boolean = false,
) {
    if (id.isEmpty() || !open) return
    val viewModel: RecordExtrasViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(key = "extras-$type-$id")
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(type, id) { viewModel.bind(type, id) }
    SketchBoard(onDismiss = onClose, onSave = { png ->
        onClose()
        val file = java.io.File(context.cacheDir, "sketch-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
        viewModel.import(android.net.Uri.fromFile(file), encrypt)
    })
}
