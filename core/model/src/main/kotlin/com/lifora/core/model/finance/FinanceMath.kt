package com.lifora.core.model.finance

import com.lifora.core.model.Currencies
import java.math.BigDecimal
import java.math.RoundingMode

/** Pure money calculations. Every number is in minor units (paisa / cents); no floating point. */
object FinanceMath {

    /** Signed effect of [txn] on the balance of [accountId]. */
    fun accountEffect(txn: Transaction, accountId: String): Long {
        var effect = 0L
        if (txn.accountId == accountId) {
            effect += if (txn.type.isInflow) txn.amountMinor else -txn.amountMinor
        }
        if (txn.type.isTransfer && txn.toAccountId == accountId) {
            effect += txn.toAmountMinor ?: txn.amountMinor
        }
        return effect
    }

    /**
     * How much of an account's balance belongs to each business (key null = common money with no business). One
     * account can serve many businesses: each entry counts for the business written on it; the opening balance
     * counts for the account's usual business. Moving money between businesses inside one account shifts the shares
     * and leaves the balance as it is. The shares always add up to the balance.
     */
    fun businessShares(account: Account, txns: Iterable<Transaction>): Map<String?, Long> {
        val out = LinkedHashMap<String?, Long>()
        fun add(k: String?, v: Long) { if (v != 0L) out[k] = (out[k] ?: 0L) + v }
        add(account.defaultBusinessUnitId, account.openingBalanceMinor)
        txns.forEach { t ->
            if (t.accountId == account.id) add(t.businessUnitId, if (t.type.isInflow) t.amountMinor else -t.amountMinor)
            if (t.type.isTransfer && t.toAccountId == account.id) add(t.toBusinessUnitId ?: t.businessUnitId, t.toAmountMinor ?: t.amountMinor)
        }
        return out.filterValues { it != 0L }
    }

    /** Businesses that use an account (have any entry in it), most used first. */
    fun businessesUsing(accountId: String, txns: Iterable<Transaction>): List<String?> =
        txns.flatMap { t ->
            buildList {
                if (t.accountId == accountId) add(t.businessUnitId)
                if (t.type.isTransfer && t.toAccountId == accountId) add(t.toBusinessUnitId ?: t.businessUnitId)
            }
        }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    fun balance(account: Account, txns: Iterable<Transaction>): Long =
        txns.fold(account.openingBalanceMinor) { acc, t -> Math.addExact(acc, accountEffect(t, account.id)) }

    fun paid(payments: Iterable<DuePayment>): Long = payments.sumOf { it.amountMinor }

    /** Amount still outstanding. Never below zero; overpayment is reported by [overpaid]. */
    fun remaining(due: Due, payments: Iterable<DuePayment>): Long = (due.principalMinor - paid(payments)).coerceAtLeast(0)

    fun overpaid(due: Due, payments: Iterable<DuePayment>): Long = (paid(payments) - due.principalMinor).coerceAtLeast(0)

    fun isSettled(due: Due, payments: Iterable<DuePayment>): Boolean = remaining(due, payments) == 0L

    fun isOverdue(due: Due, payments: Iterable<DuePayment>, now: Long): Boolean =
        (due.dueAt ?: Long.MAX_VALUE) < now && !isSettled(due, payments)

    /** Progress 0..1 of how much of a due has been paid. */
    fun progress(due: Due, payments: Iterable<DuePayment>): Float =
        if (due.principalMinor <= 0) 1f else (paid(payments).toFloat() / due.principalMinor).coerceIn(0f, 1f)

    /**
     * Converts [amountMinor] in [currency] into the base currency using user-entered [rates].
     * Returns null when no rate is known for a foreign currency.
     */
    fun toBase(amountMinor: Long, currency: String, base: String, rates: Map<String, FxRate>): Long? {
        if (currency == base) return amountMinor
        val rate = rates[currency] ?: return null
        val srcDigits = Currencies.byCode(currency).minorDigits
        val dstDigits = Currencies.byCode(base).minorDigits
        return BigDecimal.valueOf(amountMinor)
            .movePointLeft(srcDigits)
            .multiply(BigDecimal.valueOf(rate.ratePerUnitMicros).movePointLeft(6))
            .movePointRight(dstDigits)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /** Net worth = account balances + money owed to you + other assets − money you owe. All in base currency. */
    fun netWorth(balances: Long, receivables: Long, payables: Long, assets: Long = 0): Long =
        Math.subtractExact(Math.addExact(Math.addExact(balances, receivables), assets), payables)
}

/** Totals for one period, optionally for one business unit. */
data class PeriodSummary(
    val incomeMinor: Long,
    val expenseMinor: Long,
    val transferInMinor: Long,
    val transferOutMinor: Long,
    val count: Int,
) {
    val profitMinor: Long get() = incomeMinor - expenseMinor
}

data class CategoryTotal(val categoryId: String?, val totalMinor: Long)

data class BusinessTotal(val businessUnitId: String?, val incomeMinor: Long, val expenseMinor: Long) {
    val profitMinor: Long get() = incomeMinor - expenseMinor
}

/** Report calculations over already-loaded transactions (amounts already in the same currency). */
object Reports {

    fun summary(txns: Iterable<Transaction>, businessUnitId: String? = null, amount: (Transaction) -> Long = { it.amountMinor }): PeriodSummary {
        var income = 0L
        var expense = 0L
        var tIn = 0L
        var tOut = 0L
        var count = 0
        for (t in txns) {
            val inBusiness = businessUnitId == null || t.businessUnitId == businessUnitId
            when (t.type) {
                TxnType.INCOME -> if (inBusiness) { income += amount(t); count++ }
                TxnType.EXPENSE -> if (inBusiness) { expense += amount(t); count++ }
                TxnType.BUSINESS_TRANSFER -> if (businessUnitId != null) {
                    if (t.businessUnitId == businessUnitId) { tOut += amount(t); count++ }
                    if (t.toBusinessUnitId == businessUnitId) { tIn += amount(t); count++ }
                }
                else -> Unit
            }
        }
        return PeriodSummary(income, expense, tIn, tOut, count)
    }

    /** Totals per category for one kind, largest first. [parentOf] rolls children up into their top-level parent. */
    fun byCategory(
        txns: Iterable<Transaction>,
        type: TxnType,
        parentOf: (String) -> String? = { null },
        amount: (Transaction) -> Long = { it.amountMinor },
    ): List<CategoryTotal> =
        txns.filter { it.type == type }
            .groupBy { t -> t.categoryId?.let { parentOf(it) ?: it } }
            .map { (id, list) -> CategoryTotal(id, list.sumOf(amount)) }
            .sortedByDescending { it.totalMinor }

    fun byBusiness(txns: Iterable<Transaction>, amount: (Transaction) -> Long = { it.amountMinor }): List<BusinessTotal> =
        txns.filter { it.type.affectsProfit }
            .groupBy { it.businessUnitId }
            .map { (id, list) ->
                BusinessTotal(
                    id,
                    list.filter { it.type == TxnType.INCOME }.sumOf(amount),
                    list.filter { it.type == TxnType.EXPENSE }.sumOf(amount),
                )
            }
            .sortedByDescending { it.incomeMinor + it.expenseMinor }
}

/** Price comparison helper (used by the Price Book): price per kg / litre / piece. */
object UnitPrice {
    enum class Unit(val base: String, val factor: Int) {
        G("kg", 1000), KG("kg", 1), ML("L", 1000), L("L", 1), PIECE("piece", 1), DOZEN("piece", 0)
    }

    /**
     * Price in minor units for one base unit (1 kg, 1 L or 1 piece) when [quantity] of [unit] cost [priceMinor].
     * Example: 500 ml for ৳20 → ৳40 per litre.
     */
    fun perBaseUnit(priceMinor: Long, quantity: BigDecimal, unit: Unit): Long {
        require(quantity > BigDecimal.ZERO) { "Quantity must be positive" }
        val inBase = when (unit) {
            Unit.DOZEN -> quantity.multiply(BigDecimal(12))
            else -> quantity.divide(BigDecimal(unit.factor), 10, RoundingMode.HALF_UP)
        }
        return BigDecimal.valueOf(priceMinor).divide(inBase, 0, RoundingMode.HALF_UP).longValueExact()
    }
}
