package com.lifora.core.model.finance

/** One line of an order message: what, how many, the unit, and a price if the customer wrote one. */
data class OrderLine(val name: String, val qty: String = "1", val unit: String = "", val price: String = "")

/** An order pasted from WhatsApp / Messenger: the items, and who it is for if the message says. */
data class OrderDraft(val lines: List<OrderLine>, val customer: String = "", val phone: String = "", val address: String = "")

/**
 * Reads an order message such as
 *   "চাল ৫ কেজি, ডাল ২ কেজি ১২০ টাকা\n2 pcs shirt @ 450\nনাম: রহিম 01712345678, ঠিকানা: মিরপুর ১০"
 * into lines. Bangla digits are understood; anything it cannot read stays out (the seller checks the draft).
 */
object OrderText {
    private const val BN = "০১২৩৪৫৬৭৮৯"
    private val UNITS = mapOf(
        "কেজি" to "kg", "kg" to "kg", "কে.জি" to "kg", "গ্রাম" to "g", "g" to "g", "gm" to "g", "লিটার" to "L", "ltr" to "L", "l" to "L", "litre" to "L", "liter" to "L",
        "পিস" to "pcs", "টি" to "pcs", "টা" to "pcs", "pcs" to "pcs", "pc" to "pcs", "piece" to "pcs", "pieces" to "pcs", "ডজন" to "dozen", "dozen" to "dozen",
        "প্যাকেট" to "pack", "packet" to "pack", "pack" to "pack", "বক্স" to "box", "box" to "box", "হালি" to "hali", "গজ" to "yard", "গিগা" to "",
    )
    private val GREETING = Regex("""^(assalam|আসসালাম|সালাম|salam|hi\b|hello|হাই|হ্যালো|ধন্যবাদ|thanks|thank you|please|প্লিজ|অর্ডার করতে চাই|order)""")
    private val PHONE = Regex("""(?:\+?88)?01[3-9]\d{8}""")
    private val NUM = """\d+(?:\.\d+)?"""

    fun latin(s: String): String = s.map { c -> BN.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")

    fun parse(message: String): OrderDraft {
        val text = latin(message)
        val phone = PHONE.find(text.replace(Regex("[\\s-]"), ""))?.value.orEmpty()
        var customer = ""
        var address = ""
        val lines = mutableListOf<OrderLine>()
        text.split('\n', ',', '،', ';').map { it.trim().trimStart('-', '•', '*', '.', ')').trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val low = part.lowercase()
            when {
                low.startsWith("নাম") || low.startsWith("name") -> customer = part.substringAfter(':', part.substringAfter(' ', "")).replace(PHONE, "").trim()
                low.startsWith("ঠিকানা") || low.startsWith("address") || low.startsWith("addr") -> address = part.substringAfter(':', part.substringAfter(' ', "")).trim()
                PHONE.containsMatchIn(part.replace(Regex("[\\s-]"), "")) && Regex("""\d""").findAll(part).count() >= 10 && part.length < 30 -> Unit
                GREETING.containsMatchIn(low) -> Unit
                else -> line(part)?.let { lines += it }
            }
        }
        return OrderDraft(lines, customer, phone, address)
    }

    /** "চাল 5 কেজি 70 টাকা", "2 pcs shirt @ 450", "Rice x3", "ডিম ২ হালি" → a line, or null when no item is named. */
    fun line(part: String): OrderLine? {
        var s = part.replace(Regex("(?i)(tk|taka|টাকা|৳|bdt)"), " TK ").replace(Regex("\\s+"), " ").trim()
        // Price: a number after "@", "দাম", "rate", or followed by TK.
        var price = ""
        Regex("""(?:@|দাম|rate|price)\s*:?\s*($NUM)""", RegexOption.IGNORE_CASE).find(s)?.let { price = it.groupValues[1]; s = s.removeRange(it.range) }
        if (price.isEmpty()) Regex("""($NUM)\s*TK""").find(s)?.let { price = it.groupValues[1]; s = s.removeRange(it.range) }
        s = s.replace("TK", " ").trim()
        // Quantity with a unit ("5 কেজি", "5kg"), or "x3" / "3x", or a bare number.
        var qty = ""
        var unit = ""
        val unitAlt = UNITS.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        Regex("""($NUM)\s*($unitAlt)(?![\p{L}])""", RegexOption.IGNORE_CASE).find(s)?.let { m ->
            qty = m.groupValues[1]; unit = UNITS[m.groupValues[2].lowercase()] ?: UNITS[m.groupValues[2]].orEmpty(); s = s.removeRange(m.range)
        }
        if (qty.isEmpty()) Regex("""(?:x|×)\s*($NUM)|($NUM)\s*(?:x|×)""", RegexOption.IGNORE_CASE).find(s)?.let { m ->
            qty = m.groupValues[1].ifEmpty { m.groupValues[2] }; s = s.removeRange(m.range)
        }
        if (qty.isEmpty()) Regex("""(?<![\p{L}\d])($NUM)(?![\p{L}\d])""").find(s)?.let { m -> qty = m.groupValues[1]; s = s.removeRange(m.range) }
        val name = s.replace(Regex("""[:=\-–]+"""), " ").replace(Regex("\\s+"), " ").trim().trim('.')
        if (name.isEmpty() || !Regex("""\p{L}""").containsMatchIn(name)) return null
        if (unit.isEmpty() && UNITS.containsKey(name.lowercase())) return null
        return OrderLine(name, qty.ifEmpty { "1" }, unit, price)
    }
}
