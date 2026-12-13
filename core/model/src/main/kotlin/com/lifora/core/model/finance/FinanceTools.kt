package com.lifora.core.model.finance

/** How a difference between the app's balance and the real balance is put right. */
enum class ReconcileMode {
    /** A visible correction (ADJUST_IN / ADJUST_OUT): kept in history, never counted as income or expense. */
    ADJUST,
    /** The opening balance changes; nothing is added to history (for a wrong start). Past reports change too. */
    OPENING,
    /** A forgotten income or expense: added as one and counted in profit and loss. */
    FORGOTTEN,
}

/** One change that makes an account's balance match the real one. [diff] = real − app (minor units). */
sealed interface ReconcileChange {
    val accountId: String
    val diff: Long

    data class Adjust(override val accountId: String, val currency: String, override val diff: Long) : ReconcileChange
    data class Opening(override val accountId: String, val newOpeningMinor: Long, override val diff: Long) : ReconcileChange
    data class Forgotten(override val accountId: String, val currency: String, override val diff: Long, val categoryId: String?) : ReconcileChange
}

/** "Match all balances": what to change for each account whose real balance differs. Pure, unit tested. */
object Reconcile {
    fun plan(
        accounts: List<Account>,
        balances: Map<String, Long>,
        real: Map<String, Long>,
        modes: Map<String, ReconcileMode> = emptyMap(),
        categories: Map<String, String?> = emptyMap(),
    ): List<ReconcileChange> = accounts.mapNotNull { a ->
        val app = balances[a.id] ?: a.openingBalanceMinor
        val target = real[a.id] ?: return@mapNotNull null
        val diff = target - app
        if (diff == 0L) return@mapNotNull null
        when (modes[a.id] ?: ReconcileMode.ADJUST) {
            ReconcileMode.ADJUST -> ReconcileChange.Adjust(a.id, a.currency, diff)
            ReconcileMode.OPENING -> ReconcileChange.Opening(a.id, a.openingBalanceMinor + diff, diff)
            ReconcileMode.FORGOTTEN -> ReconcileChange.Forgotten(a.id, a.currency, diff, categories[a.id])
        }
    }

    /** How many accounts differ and by how much in all (absolute, per currency). */
    fun summary(changes: List<ReconcileChange>, accounts: List<Account>): Map<String, Long> {
        val cur = accounts.associate { it.id to it.currency }
        return changes.groupBy { cur[it.accountId].orEmpty() }.mapValues { (_, l) -> l.sumOf { kotlin.math.abs(it.diff) } }
    }
}

/** What the health check can find. */
enum class IssueKind {
    /** A transaction's account is gone (deleted or never existed). */
    MISSING_ACCOUNT,
    /** A transaction belongs to a due that is in Trash, but is itself not. */
    DUE_TRASHED_TXN_ACTIVE,
    /** A due is active, but the transaction it came from is in Trash. */
    TXN_TRASHED_DUE_ACTIVE,
    /** A due payment points at a transaction that is gone. */
    PAYMENT_TXN_MISSING,
    /** A repayment transaction points at a due payment that is gone. */
    LEDGER_TXN_NO_PAYMENT,
    /** More was paid on a due than it was for. */
    OVERPAID,
    /** Same type, account and amount within two minutes. */
    DUPLICATE,
    /** A transaction in another currency than its account, with no rate. */
    NO_RATE,
    /** A cash or mobile-money account below zero. */
    NEGATIVE_CASH,
    /** A transfer from an account to itself. */
    SELF_TRANSFER,
}

/**
 * One finding. [safe] fixes lose nothing (they can all be done with one tap); the others need a choice. [txnIds] are
 * the transactions it is about (for a duplicate: the first is kept, the rest are the extra ones).
 */
data class Issue(
    val kind: IssueKind,
    val txnIds: List<String> = emptyList(),
    val dueId: String? = null,
    val paymentId: String? = null,
    val accountId: String? = null,
    val amountMinor: Long = 0,
    val safe: Boolean = false,
)

/** A row with whether it is in Trash, for [FinanceAudit]. */
data class Trashable<T>(val item: T, val deleted: Boolean)

/** The health check of the books, pure and unit tested. */
object FinanceAudit {
    private val CASH_LIKE = setOf(AccountType.CASH, AccountType.BKASH, AccountType.NAGAD, AccountType.ROCKET)
    const val DUPLICATE_WINDOW_MS = 2 * 60_000L

    fun run(
        accounts: List<Account>,
        txns: List<Trashable<Transaction>>,
        dues: List<Trashable<Due>>,
        payments: List<Trashable<DuePayment>>,
        ratedCurrencies: Set<String> = emptySet(),
        base: String = "BDT",
    ): List<Issue> {
        val out = ArrayList<Issue>()
        val accountById = accounts.associateBy { it.id }
        val active = txns.filter { !it.deleted }.map { it.item }
        val txnById = txns.associateBy { it.item.id }
        val dueById = dues.associateBy { it.item.id }
        val payById = payments.associateBy { it.item.id }

        active.forEach { t ->
            if (t.accountId !in accountById || (t.type.isTransfer && t.toAccountId != null && t.toAccountId !in accountById)) {
                out += Issue(IssueKind.MISSING_ACCOUNT, listOf(t.id), accountId = t.accountId, amountMinor = t.amountMinor)
            }
            val dueOf = t.dueId ?: t.refDueId
            if (dueOf != null && dueById[dueOf]?.deleted == true) {
                out += Issue(IssueKind.DUE_TRASHED_TXN_ACTIVE, listOf(t.id), dueId = dueOf, amountMinor = t.amountMinor, safe = true)
            }
            t.duePaymentId?.let { pid ->
                if (payById[pid]?.deleted != false) out += Issue(IssueKind.LEDGER_TXN_NO_PAYMENT, listOf(t.id), paymentId = pid, amountMinor = t.amountMinor)
            }
            val acc = accountById[t.accountId]
            if (acc != null && t.currency != acc.currency && t.currency != base && t.currency !in ratedCurrencies) {
                out += Issue(IssueKind.NO_RATE, listOf(t.id), accountId = acc.id, amountMinor = t.amountMinor)
            }
            if (t.type == TxnType.TRANSFER && t.toAccountId == t.accountId) {
                out += Issue(IssueKind.SELF_TRANSFER, listOf(t.id), accountId = t.accountId, amountMinor = t.amountMinor, safe = t.toAmountMinor == null || t.toAmountMinor == t.amountMinor)
            }
        }
        dues.filter { !it.deleted }.map { it.item }.forEach { d ->
            val origin = d.originTxnId?.let { txnById[it] } ?: txns.firstOrNull { it.item.dueId == d.id && it.item.type.isLedger && it.item.duePaymentId == null }
            if (origin?.deleted == true) out += Issue(IssueKind.TXN_TRASHED_DUE_ACTIVE, listOf(origin.item.id), dueId = d.id, amountMinor = d.principalMinor)
            val over = FinanceMath.overpaid(d, payments.filter { !it.deleted && it.item.dueId == d.id }.map { it.item })
            if (over > 0) out += Issue(IssueKind.OVERPAID, dueId = d.id, amountMinor = over)
        }
        payments.filter { !it.deleted && dueById[it.item.dueId]?.deleted != true }.map { it.item }.forEach { p ->
            val tid = p.txnId ?: return@forEach
            if (txnById[tid]?.deleted != false) out += Issue(IssueKind.PAYMENT_TXN_MISSING, listOf(tid), dueId = p.dueId, paymentId = p.id, amountMinor = p.amountMinor)
        }
        // Possible duplicates: the same entry typed twice within two minutes (ledger and sale rows are left out).
        active.filter { !it.type.isLedger && it.docKind == null && it.dueId == null && it.duePaymentId == null }
            .groupBy { Triple(it.type, it.accountId, it.amountMinor to it.currency) }.values.forEach { group ->
                val sorted = group.sortedBy { it.occurredAt }
                var i = 0
                while (i < sorted.size) {
                    var j = i + 1
                    while (j < sorted.size && sorted[j].occurredAt - sorted[i].occurredAt <= DUPLICATE_WINDOW_MS) j++
                    if (j - i > 1) out += Issue(IssueKind.DUPLICATE, sorted.subList(i, j).map { it.id }, accountId = sorted[i].accountId, amountMinor = sorted[i].amountMinor)
                    i = j
                }
            }
        accounts.filter { it.type in CASH_LIKE && !it.archived }.forEach { a ->
            val b = FinanceMath.balance(a, active)
            if (b < 0) out += Issue(IssueKind.NEGATIVE_CASH, accountId = a.id, amountMinor = -b)
        }
        return out
    }
}

/** What deleting some transactions takes with it. */
data class DeletePlan(val txnIds: Set<String>, val dueIds: Set<String>, val paymentIds: Set<String>) {
    /** Everything other than what was chosen. */
    fun related(chosen: Collection<String>): Int = (txnIds - chosen.toSet()).size + dueIds.size + paymentIds.size
}

/** Deleting transactions: what goes with them, and how to keep balances as they are. Pure, unit tested. */
object Deletion {
    /**
     * A sale or purchase on credit takes its due, the due's payments and their transactions with it; a repayment
     * takes its due payment.
     */
    fun plan(chosen: Collection<String>, txns: List<Transaction>, payments: List<DuePayment>): DeletePlan {
        val byId = txns.associateBy { it.id }
        val tx = LinkedHashSet<String>(chosen)
        val dues = LinkedHashSet<String>()
        val pays = LinkedHashSet<String>()
        chosen.mapNotNull { byId[it] }.forEach { t ->
            t.refDueId?.let { d ->
                dues += d
                txns.filter { it.dueId == d || it.refDueId == d }.forEach { tx += it.id }
                payments.filter { it.dueId == d }.forEach { p -> pays += p.id; p.txnId?.let { tx += it } }
            }
            t.duePaymentId?.let { pays += it }
        }
        return DeletePlan(tx, dues, pays)
    }

    /**
     * "Remove from history, keep the balance": one correction per account that undoes what the removed transactions
     * did to it, so every balance stays as it is. A transfer gets a correction in both accounts.
     */
    fun keepBalance(removed: List<Transaction>, accounts: List<Account>, at: Long, note: String): List<Transaction> {
        val net = LinkedHashMap<String, Long>()
        removed.forEach { t ->
            listOfNotNull(t.accountId, t.toAccountId).distinct().forEach { a -> net[a] = (net[a] ?: 0L) + FinanceMath.accountEffect(t, a) }
        }
        val cur = accounts.associate { it.id to it.currency }
        return net.filterValues { it != 0L }.map { (a, effect) ->
            Transaction(
                id = "", type = if (effect > 0) TxnType.ADJUST_IN else TxnType.ADJUST_OUT, amountMinor = kotlin.math.abs(effect),
                currency = cur[a] ?: removed.first().currency, occurredAt = at, accountId = a, description = note,
            )
        }
    }

    /**
     * "Close the books before a date": transactions before [cutoff] go; each account's net effect of them moves into
     * its opening balance, so today's balances stay the same. Rows that belong to a due still open stay (listed in
     * [ClosePlan.kept]).
     */
    fun closeBefore(cutoff: Long, txns: List<Transaction>, openDueIds: Set<String>, payments: List<DuePayment>): ClosePlan {
        val openPayments = payments.filter { it.dueId in openDueIds }.map { it.id }.toSet()
        val old = txns.filter { it.occurredAt < cutoff }
        val (keep, go) = old.partition { t -> t.dueId in openDueIds || t.refDueId in openDueIds || t.duePaymentId in openPayments }
        val delta = LinkedHashMap<String, Long>()
        go.forEach { t -> listOfNotNull(t.accountId, t.toAccountId).distinct().forEach { a -> delta[a] = (delta[a] ?: 0L) + FinanceMath.accountEffect(t, a) } }
        return ClosePlan(go.map { it.id }.toSet(), delta.filterValues { it != 0L }, keep.map { it.id })
    }
}

data class ClosePlan(val txnIds: Set<String>, val openingDelta: Map<String, Long>, val kept: List<String>)
