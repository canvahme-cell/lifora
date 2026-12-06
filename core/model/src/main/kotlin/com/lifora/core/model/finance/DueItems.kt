package com.lifora.core.model.finance

import java.math.BigDecimal

/**
 * Goods taken on credit (e.g. from a shop), kept inside the due's note as readable lines so they need no new table
 * and still read well in exports: "• Rice × 5 @ 70 = 350".
 */
data class DueItem(val name: String, val qty: String = "1", val price: String = "") {
    /** Line total in major units, or null when price or quantity is not a number. */
    val total: BigDecimal? get() = runCatching { BigDecimal(qty.ifBlank { "1" }) * BigDecimal(price) }.getOrNull()
}

object DueItems {
    private const val BULLET = "• "
    private val LINE = Regex("""^•\s*(.+?)\s*×\s*([0-9.]+)\s*@\s*([0-9.]+)(?:\s*=\s*[0-9.]+)?\s*$""")

    fun line(i: DueItem): String {
        val t = i.total?.stripTrailingZeros()?.toPlainString()
        return "$BULLET${i.name.trim()} × ${i.qty.ifBlank { "1" }} @ ${i.price}" + (t?.let { " = $it" } ?: "")
    }

    /** Splits a note into its item lines and the rest of the text. */
    fun parse(note: String): Pair<List<DueItem>, String> {
        val items = mutableListOf<DueItem>()
        val rest = mutableListOf<String>()
        note.lines().forEach { l ->
            val m = LINE.find(l.trim())
            if (m != null) items += DueItem(m.groupValues[1], m.groupValues[2], m.groupValues[3]) else rest += l
        }
        return items to rest.joinToString("\n").trim()
    }

    /** Items first, then the free note. Rows without a name are dropped. */
    fun compose(items: List<DueItem>, note: String): String =
        (items.filter { it.name.isNotBlank() }.map(::line) + listOfNotNull(note.trim().takeIf { it.isNotEmpty() })).joinToString("\n")

    /** Sum of the rows that have a price, as a plain number string ("" when none do). */
    fun sum(items: List<DueItem>): String {
        val totals = items.mapNotNull { it.total }
        return if (totals.isEmpty()) "" else totals.fold(BigDecimal.ZERO, BigDecimal::add).stripTrailingZeros().toPlainString()
    }
}
