package com.lifora.feature.finance

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.lifora.core.data.finance.DueState
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DuePayment
import java.io.File

/** One line of a person's statement. [signedMinor] > 0 means they owe you more after it. */
data class StatementRow(val at: Long, val text: String, val signedMinor: Long, val currency: String)

/** Builds the rows: each due adds to what is owed, each payment takes it away. Oldest first. */
internal fun statementRows(dues: List<DueState>, payments: List<DuePayment>, labels: StatementLabels): List<StatementRow> {
    val byId = dues.associateBy { it.due.id }
    val rows = ArrayList<StatementRow>()
    dues.forEach { d ->
        val sign = if (d.due.direction == DueDirection.RECEIVABLE) 1 else -1
        val what = if (sign > 0) labels.theyOwe else labels.youOwe
        rows += StatementRow(d.due.givenAt, listOf(what, d.due.reason).filter { it.isNotBlank() }.joinToString(": "), sign * d.due.principalMinor, d.due.currency)
    }
    payments.forEach { p ->
        val d = byId[p.dueId] ?: return@forEach
        val sign = if (d.due.direction == DueDirection.RECEIVABLE) -1 else 1
        val what = if (sign < 0) labels.theyPaid else labels.youPaid
        rows += StatementRow(p.paidAt, listOf(what, p.note.ifBlank { d.due.reason }).filter { it.isNotBlank() }.joinToString(": "), sign * p.amountMinor, d.due.currency)
    }
    return rows.sortedBy { it.at }
}

data class StatementLabels(
    val title: String,
    val theyOwe: String,
    val youOwe: String,
    val theyPaid: String,
    val youPaid: String,
    val balanceLine: (String) -> String,
    val footer: String,
)

/** Formatted lines shared by the text, image and PDF versions. */
internal fun statementLines(
    rows: List<StatementRow>,
    labels: StatementLabels,
    date: (Long) -> String,
    money: (Long, String) -> String,
): Pair<List<String>, String> {
    var running = 0L
    val lines = rows.map { r ->
        running += r.signedMinor
        val sign = if (r.signedMinor >= 0) "+" else "−"
        "${date(r.at)}  ${r.text}  $sign${money(kotlin.math.abs(r.signedMinor), r.currency)}  = ${money(running, r.currency)}"
    }
    val cur = rows.lastOrNull()?.currency ?: "BDT"
    return lines to labels.balanceLine(money(running, cur))
}

internal fun statementText(name: String, labels: StatementLabels, lines: List<String>, total: String): String =
    buildString {
        appendLine("${labels.title}: $name")
        appendLine()
        lines.forEach { appendLine(it) }
        appendLine()
        appendLine(total)
        appendLine()
        append(labels.footer)
    }

internal fun shareDir(context: Context): File = File(context.cacheDir, "share").apply { mkdirs() }

private fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

/** Shares as plain text, preferring WhatsApp when it is installed. */
internal fun shareText(context: Context, text: String, whatsApp: Boolean) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    if (whatsApp) {
        try {
            context.startActivity(Intent(send).setPackage("com.whatsapp").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to the normal chooser.
        }
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun shareFile(context: Context, file: File, mime: String) {
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uriFor(context, file))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun paints(scale: Float): Triple<Paint, Paint, Paint> {
    val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f * scale; typeface = Typeface.DEFAULT_BOLD; color = 0xFF1E1B4B.toInt() }
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * scale; color = 0xFF111827.toInt() }
    val bold = Paint(body).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 15f * scale }
    return Triple(title, body, bold)
}

/** Draws the statement as a PNG and shares it. */
internal fun shareImage(context: Context, name: String, labels: StatementLabels, lines: List<String>, total: String) {
    val scale = 2f
    val (title, body, bold) = paints(scale)
    val width = (720 * scale).toInt()
    val lh = 24f * scale
    val height = ((110 + lines.size * 24 + 110) * scale).toInt()
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(0xFFF8FAFF.toInt())
    var y = 50f * scale
    c.drawText("${labels.title}: $name", 32f * scale, y, title)
    y += 40f * scale
    lines.forEach { c.drawText(it, 32f * scale, y, body); y += lh }
    y += 16f * scale
    c.drawText(total, 32f * scale, y, bold)
    y += 34f * scale
    c.drawText(labels.footer, 32f * scale, y, Paint(body).apply { color = 0xFF6B7280.toInt() })
    val file = File(shareDir(context), "statement.png")
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    shareFile(context, file, "image/png")
}

/** Writes an A4 PDF (as many pages as needed) and shares it. */
internal fun sharePdf(context: Context, name: String, labels: StatementLabels, lines: List<String>, total: String) {
    val (title, body, bold) = paints(1f)
    val doc = PdfDocument()
    val perPage = 34
    val chunks = lines.chunked(perPage).ifEmpty { listOf(emptyList()) }
    chunks.forEachIndexed { i, chunk ->
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
        val c = page.canvas
        var y = 56f
        if (i == 0) {
            c.drawText("${labels.title}: $name", 40f, y, title)
            y += 36f
        }
        chunk.forEach { c.drawText(it, 40f, y, body); y += 20f }
        if (i == chunks.lastIndex) {
            y += 14f
            c.drawText(total, 40f, y, bold)
            c.drawText(labels.footer, 40f, 812f, Paint(body).apply { color = 0xFF6B7280.toInt(); textSize = 10f })
        }
        doc.finishPage(page)
    }
    val file = File(shareDir(context), "statement.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    shareFile(context, file, "application/pdf")
}
