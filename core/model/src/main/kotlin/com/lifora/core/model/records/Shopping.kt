package com.lifora.core.model.records

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One price seen for a product: when, where, and the price per unit. */
data class PricePoint(val productId: String, val placeId: String?, val unitPrice: Long, val at: Long, val bought: Boolean = true)

/** How a product's price moved: latest vs the one before, and the cheapest shop lately. */
data class PriceTrend(val productId: String, val latest: Long, val previous: Long?, val cheapestPlace: String?, val cheapest: Long?) {
    val changePercent: Int? get() = previous?.takeIf { it > 0 }?.let { ((latest - it) * 100 / it).toInt() }
    /** Up or down by at least 10%. */
    val alert: Boolean get() = (changePercent ?: 0).let { it >= 10 || it <= -10 }
}

object Shopping {
    private const val DAY = 86_400_000L

    fun trend(productId: String, points: List<PricePoint>, now: Long): PriceTrend? {
        val p = points.filter { it.productId == productId }.sortedBy { it.at }
        val last = p.lastOrNull() ?: return null
        val recent = p.filter { now - it.at <= 90 * DAY && it.placeId != null }
        val best = recent.minByOrNull { it.unitPrice }
        return PriceTrend(productId, last.unitPrice, p.dropLast(1).lastOrNull()?.unitPrice, best?.placeId, best?.unitPrice)
    }

    /**
     * Things usually bought again by now: bought at least twice, and the time since the last purchase is about the
     * usual gap or more. Not suggested when already on the list.
     */
    fun dueAgain(points: List<PricePoint>, onList: Set<String>, now: Long): List<String> =
        points.filter { it.bought }.groupBy { it.productId }.filterKeys { it !in onList }.mapNotNull { (id, l) ->
            val times = l.map { it.at }.sorted()
            if (times.size < 2) return@mapNotNull null
            val gap = (times.last() - times.first()) / (times.size - 1)
            if (gap < DAY) return@mapNotNull null
            if (now - times.last() >= gap * 9 / 10) id to (now - times.last()).toDouble() / gap else null
        }.sortedByDescending { it.second }.map { it.first }.take(8)

    // ---------------------------------------------------------------- Document dates

    private val LABEL = Regex("""(?i)(date\s+of\s+expiry|expiry\s+date|expiry|expires|valid\s+until|valid\s+till|মেয়াদ\s*উত্তীর্ণ|মেয়াদোত্তীর্ণ|মেয়াদ)""")
    private val DATE = Regex("""(\d{1,2})[\s./-]+([A-Za-z]{3,9}|\d{1,2})[\s./-]+(\d{4}|\d{2})""")

    /** The expiry date printed on an ID, passport or licence (text read from a scan), if it can be found. */
    fun expiryDate(text: String): LocalDate? {
        val t = com.lifora.core.model.smart.SmartRules.withoutCommand(text)
        val label = LABEL.find(t) ?: return null
        val after = t.substring(label.range.last + 1).take(60)
        val m = DATE.find(after) ?: return null
        val (d, mo, y) = m.destructured
        val month = mo.toIntOrNull() ?: runCatching {
            java.time.Month.from(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH).parse(mo.take(3).lowercase().replaceFirstChar { it.uppercase() })).value
        }.getOrNull() ?: return null
        val year = y.toInt().let { if (it < 100) 2000 + it else it }
        return runCatching { LocalDate.of(year, month, d.toInt()) }.getOrNull()
    }
}
