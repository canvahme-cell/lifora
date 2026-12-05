package com.lifora.core.scan

import java.time.LocalDate

/** One line of a receipt. [totalMinor] is the line's total in paisa; quantity may be unknown. */
data class ReceiptItem(val name: String, val quantity: Double? = null, val unit: String = "", val totalMinor: Long)

data class Receipt(
    val shop: String = "",
    val date: LocalDate? = null,
    val totalMinor: Long? = null,
    val items: List<ReceiptItem> = emptyList(),
    /** "ai" when an AI read the photo, "ocr" for on-phone text recognition. */
    val source: String = "ocr",
    val text: String = "",
)

/** Reads totals, dates and lines from recognized receipt text, without any AI. Bangla digits are understood. */
object ReceiptParser {
    private val BN = "০১২৩৪৫৬৭৮৯"
    fun latinDigits(s: String) = s.map { c -> BN.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")

    private val amount = Regex("""(?<![\d.])(\d{1,3}(?:,\d{2,3})+|\d+)(?:\.(\d{1,2}))?(?![\d])""")
    private val totalWords = listOf("grand total", "net total", "total", "net payable", "payable", "amount due", "মোট", "সর্বমোট", "নীট")
    private val skipWords = listOf("subtotal", "sub total", "vat", "tax", "discount", "change", "cash", "paid", "tel", "phone", "bin", "invoice", "qty")

    fun toMinor(match: MatchResult): Long {
        val whole = match.groupValues[1].replace(",", "").toLongOrNull() ?: return 0
        val frac = match.groupValues[2].padEnd(2, '0').take(2).toLongOrNull() ?: 0
        return whole * 100 + frac
    }

    fun parse(raw: String, today: LocalDate = LocalDate.now()): Receipt {
        val text = latinDigits(raw)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Same lines as written (digit conversion keeps positions), so item names keep Bangla digits.
        val original = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Total: the amount on a line that says total (the last such line wins: "Grand total" usually comes after "Total").
        var total: Long? = null
        lines.forEachIndexed { i, l ->
            val low = l.lowercase()
            if (totalWords.any { it in low } && "sub" !in low) {
                val m = amount.findAll(l).lastOrNull() ?: lines.getOrNull(i + 1)?.let { amount.findAll(it).lastOrNull() }
                m?.let { total = toMinor(it) }
            }
        }
        val date = findDate(text, today)
        // Items: lines that end with an amount and are not totals / taxes / phone numbers.
        val items = lines.mapIndexedNotNull { idx, l ->
            val low = l.lowercase()
            if (totalWords.any { it in low } || skipWords.any { it in low } || "date" in low || "তারিখ" in low) return@mapIndexedNotNull null
            if (dmy.containsMatchIn(l) || ymd.containsMatchIn(l)) return@mapIndexedNotNull null
            val m = amount.findAll(l).lastOrNull() ?: return@mapIndexedNotNull null
            if (m.range.last < l.length - 3) return@mapIndexedNotNull null
            val src = original.getOrNull(idx)?.takeIf { it.length == l.length } ?: l
            val name = src.substring(0, m.range.first).trim().trimEnd(':', '-', '.', '৳', '$').trim()
            if (name.length < 2 || name.all { it.isDigit() || it == ' ' || it == 'x' || it == '.' }) return@mapIndexedNotNull null
            val v = toMinor(m)
            if (v <= 0 || v > 10_000_000_00) return@mapIndexedNotNull null
            ReceiptItem(name.take(60), totalMinor = v)
        }
        val shop = lines.firstOrNull { l -> l.any { it.isLetter() } && amount.find(l) == null }.orEmpty().take(60)
        return Receipt(shop, date, total ?: items.takeIf { it.isNotEmpty() }?.sumOf { it.totalMinor }, items, "ocr", raw)
    }

    private val dmy = Regex("""\b(\d{1,2})[/.-](\d{1,2})[/.-](\d{2,4})\b""")
    private val ymd = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")

    fun findDate(text: String, today: LocalDate): LocalDate? {
        ymd.find(text)?.let { m -> runCatching { return LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) } }
        dmy.find(text)?.let { m ->
            var y = m.groupValues[3].toInt()
            if (y < 100) y += 2000
            runCatching { return LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }
        }
        return null
    }
}
