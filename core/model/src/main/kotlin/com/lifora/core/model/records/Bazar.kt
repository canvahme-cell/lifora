package com.lifora.core.model.records

import kotlinx.serialization.Serializable

/**
 * A shopping trip (বাজার): a list made at home, ticked at the shop with the real price, paid from one or more
 * accounts (and the rest on the shop's credit), then finished into expenses. Kept as a KIT record with status
 * SHOP_SPEND: title = the trip, dueAt = the day planned, doneAt = finished, amountMinor = what it cost.
 */
@Serializable
data class BazarData(
    /** PLAN (writing the list), SHOP (at the shop), DONE (finished into expenses). */
    val stage: String = Bazar.PLAN,
    val placeId: String? = null,
    val shop: String = "",
    val budgetMinor: Long = 0,
    val businessUnitId: String? = null,
    val items: List<BazarItem> = emptyList(),
    val payments: List<BazarPayment> = emptyList(),
    /** Whom the unpaid rest is owed to (the shop as a person) and by when. */
    val creditPersonId: String? = null,
    val creditDueAt: Long? = null,
    /** What finishing made: the expenses and the due, and how the money was split (for the trip's page). */
    val txnIds: List<String> = emptyList(),
    val dueId: String? = null,
    val breakdown: List<BazarSpend> = emptyList(),
)

/**
 * One thing to buy. [expectedMinor] is the guess for the whole line; [actualMinor] what it really cost. Things bought
 * together for one price share a [groupId]: the first of them holds the price, the others 0.
 */
@Serializable
data class BazarItem(
    val id: String,
    val name: String,
    val quantity: String = "1",
    val unit: String = "",
    val expectedMinor: Long = 0,
    val actualMinor: Long? = null,
    val bought: Boolean = false,
    val groupId: String? = null,
    val categoryId: String? = null,
    val productId: String? = null,
    /** The shopping-list entry it came from (ticked off when the trip is finished). */
    val shoppingId: String? = null,
    /** A medicine it refills: its stock goes up by [quantity] when the trip is finished. */
    val medRecordId: String? = null,
    val medName: String? = null,
)

@Serializable
data class BazarPayment(val accountId: String, val amountMinor: Long)

/** How much went on one category from one account (or on credit). */
@Serializable
data class BazarSpend(val accountId: String?, val categoryId: String?, val amountMinor: Long, val credit: Boolean = false)

object Bazar {
    const val PLAN = "PLAN"
    const val SHOP = "SHOP"
    const val DONE = "DONE"

    /** What a line costs now: the real price once bought, else the guess. */
    fun cost(i: BazarItem): Long = i.actualMinor ?: i.expectedMinor

    fun expected(d: BazarData): Long = d.items.sumOf { it.expectedMinor }
    fun spent(d: BazarData): Long = d.items.filter { it.bought }.sumOf { it.actualMinor ?: it.expectedMinor }
    fun paid(d: BazarData): Long = d.payments.sumOf { it.amountMinor }

    /** The unpaid rest, owed to the shop. */
    fun credit(d: BazarData): Long = (spent(d) - paid(d)).coerceAtLeast(0)

    /** Paid more than was bought: the trip cannot be finished until fixed. */
    fun overpaid(d: BazarData): Long = (paid(d) - spent(d)).coerceAtLeast(0)

    /** The groups' members in list order (the first one holds the price). */
    fun groups(d: BazarData): Map<String, List<BazarItem>> = d.items.filter { it.groupId != null }.groupBy { it.groupId!! }

    /** One thing that costs money: a single item, or a group bought for one price (named after all its items). */
    data class Lot(val name: String, val categoryId: String?, val amountMinor: Long, val items: List<BazarItem>)

    fun lots(d: BazarData): List<Lot> {
        val out = ArrayList<Lot>()
        val seen = HashSet<String>()
        d.items.filter { it.bought }.forEach { i ->
            val g = i.groupId
            if (g == null) {
                out += Lot(label(i), i.categoryId, cost(i), listOf(i))
            } else if (seen.add(g)) {
                val members = d.items.filter { it.groupId == g && it.bought }
                out += Lot(members.joinToString(" + ") { label(it) }, members.first().categoryId, members.sumOf { cost(it) }, members)
            }
        }
        return out.filter { it.amountMinor > 0 }
    }

    fun label(i: BazarItem): String {
        val q = i.quantity.trim()
        return if ((q.isEmpty() || q == "1") && i.unit.isBlank()) i.name.trim() else "${i.name.trim()} ($q ${i.unit})".replace(" )", ")")
    }

    /** A piece of one unit charged to one source. */
    data class Piece(val lot: Lot, val amountMinor: Long)

    /** One expense to record: from an account (or on credit), for one category, with its pieces as lines. */
    data class Charge(val accountId: String?, val credit: Boolean, val categoryId: String?, val pieces: List<Piece>) {
        val totalMinor: Long get() = pieces.sumOf { it.amountMinor }
    }

    /**
     * Splits what was bought over the payments in order, then the credit, so each payment becomes its own expense,
     * and within a payment one expense per category (medicine apart from groceries…). A thing that crosses from one
     * payment to the next is split between them. Totals always match to the poisha.
     */
    fun allocate(lots: List<Lot>, payments: List<BazarPayment>, creditMinor: Long): List<Charge> {
        data class Source(val accountId: String?, val credit: Boolean, var left: Long)
        val sources = payments.filter { it.amountMinor > 0 }.map { Source(it.accountId, false, it.amountMinor) }.toMutableList()
        if (creditMinor > 0) sources += Source(null, true, creditMinor)
        if (sources.isEmpty()) return emptyList()
        val pieces = sources.map { ArrayList<Piece>() }
        var s = 0
        lots.forEach { u ->
            var rest = u.amountMinor
            while (rest > 0) {
                while (s < sources.lastIndex && sources[s].left <= 0) s++
                val take = if (s == sources.lastIndex) rest else minOf(rest, sources[s].left)
                if (take <= 0) break
                pieces[s] += Piece(u, take)
                sources[s].left -= take
                rest -= take
            }
        }
        return sources.flatMapIndexed { i, src ->
            pieces[i].groupBy { it.lot.categoryId }.map { (cat, p) -> Charge(src.accountId, src.credit, cat, p) }
        }.filter { it.totalMinor > 0 }
    }

    /** Adds [n] (a quantity typed as text, e.g. "10") to a medicine's stock. */
    fun quantityOf(text: String): Double = text.trim().replace(',', '.').takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 1.0
}
