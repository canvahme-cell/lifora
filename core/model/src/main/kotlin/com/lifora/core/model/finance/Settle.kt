package com.lifora.core.model.finance

/** One shared expense: who paid, how much, and who shares it (empty = everyone in the book). */
data class SharedExpense(
    val id: String, val paidBy: String, val amountMinor: Long, val note: String, val at: Long,
    val among: List<String> = emptyList(), val deleted: Boolean = false,
    /** Custom shares (member → amount); when given they are used instead of an even split. */
    val shares: Map<String, Long> = emptyMap(),
)

/** "[from] pays [to] [amountMinor]". */
data class Transfer(val from: String, val to: String, val amountMinor: Long)

object Settle {
    /** Each member's balance: positive = others owe them, negative = they owe. Shares split evenly, remainder to the payer. */
    fun balances(members: List<String>, expenses: List<SharedExpense>): Map<String, Long> {
        val b = members.associateWith { 0L }.toMutableMap()
        expenses.filter { !it.deleted && it.amountMinor > 0 }.forEach { e ->
            val custom = e.shares.filterKeys { it in members }.filterValues { it > 0 }
            if (custom.isNotEmpty()) {
                b[e.paidBy] = (b[e.paidBy] ?: 0) + e.amountMinor
                custom.forEach { (m, v) -> b[m] = (b[m] ?: 0) - v }
                // Whatever the custom shares do not cover stays with the payer.
                b[e.paidBy] = (b[e.paidBy] ?: 0) - (e.amountMinor - custom.values.sum())
                return@forEach
            }
            val among = e.among.filter { it in members }.ifEmpty { members }
            if (among.isEmpty()) return@forEach
            val share = e.amountMinor / among.size
            b[e.paidBy] = (b[e.paidBy] ?: 0) + e.amountMinor
            among.forEach { m -> b[m] = (b[m] ?: 0) - share }
            // The rounding remainder stays with the payer.
            b[e.paidBy] = (b[e.paidBy] ?: 0) - (e.amountMinor - share * among.size)
        }
        return b
    }

    /** The fewest payments that settle everyone (largest debtor pays largest creditor first). */
    fun transfers(balances: Map<String, Long>): List<Transfer> {
        val owe = balances.filterValues { it < 0 }.mapValues { -it.value }.toMutableMap()
        val get = balances.filterValues { it > 0 }.toMutableMap()
        val out = ArrayList<Transfer>()
        while (owe.isNotEmpty() && get.isNotEmpty()) {
            val (d, dv) = owe.maxBy { it.value }
            val (c, cv) = get.maxBy { it.value }
            val x = minOf(dv, cv)
            out += Transfer(d, c, x)
            if (dv == x) owe.remove(d) else owe[d] = dv - x
            if (cv == x) get.remove(c) else get[c] = cv - x
        }
        return out
    }
}
