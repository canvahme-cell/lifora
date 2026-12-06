package com.lifora.feature.finance

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.lifora.core.model.finance.TxnLine
import java.io.File

/** What goes on a cash memo. Amounts are already formatted. */
data class Memo(
    val shop: String, val customer: String, val date: String, val number: String,
    val lines: List<Triple<String, String, String>>, val total: String, val paidNote: String, val labels: MemoLabels,
)

data class MemoLabels(val title: String, val customer: String, val date: String, val item: String, val qty: String, val amount: String, val total: String, val thanks: String)

object CashMemo {
    /** One A5 page, made on the phone, shared through Android's share sheet (WhatsApp, Messenger, print…). */
    fun share(context: Context, m: Memo) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(420, 595, 1).create())
        val c = page.canvas
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f }
        val bold = Paint(p).apply { isFakeBoldText = true }
        val big = Paint(bold).apply { textSize = 16f }
        val right = Paint(p).apply { textAlign = Paint.Align.RIGHT }
        var y = 40f
        c.drawText(m.shop, 30f, y, big); y += 18f
        c.drawText(m.labels.title + "  #" + m.number, 30f, y, bold); y += 16f
        c.drawText(m.labels.date + ": " + m.date, 30f, y, p); y += 14f
        if (m.customer.isNotBlank()) { c.drawText(m.labels.customer + ": " + m.customer, 30f, y, p); y += 14f }
        y += 8f
        c.drawLine(30f, y, 390f, y, p); y += 14f
        c.drawText(m.labels.item, 30f, y, bold); c.drawText(m.labels.qty, 260f, y, bold); c.drawText(m.labels.amount, 390f, y, Paint(bold).apply { textAlign = Paint.Align.RIGHT }); y += 6f
        c.drawLine(30f, y, 390f, y, p); y += 14f
        m.lines.take(28).forEach { (name, qty, amt) ->
            c.drawText(name.take(36), 30f, y, p); c.drawText(qty, 260f, y, p); c.drawText(amt, 390f, y, right); y += 14f
        }
        c.drawLine(30f, y, 390f, y, p); y += 16f
        c.drawText(m.labels.total, 30f, y, big); c.drawText(m.total, 390f, y, Paint(big).apply { textAlign = Paint.Align.RIGHT }); y += 18f
        if (m.paidNote.isNotBlank()) { c.drawText(m.paidNote, 30f, y, p); y += 14f }
        c.drawText(m.labels.thanks, 30f, 560f, Paint(p).apply { color = 0xFF64748B.toInt() })
        doc.finishPage(page)
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "memo-${m.number}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
    }

    fun qty(l: TxnLine): String = qtyText(l.quantityMilli) + " " + l.unit.lowercase()
}
