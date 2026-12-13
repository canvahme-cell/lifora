package com.lifora.core.data.finance

import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.TxnEntity
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.finance.ClosePlan
import com.lifora.core.model.finance.DeletePlan
import com.lifora.core.model.finance.Deletion
import com.lifora.core.model.finance.FinanceAudit
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.Issue
import com.lifora.core.model.finance.ReconcileChange
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.Trashable
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What one tool changed, so one Undo puts it all back: the rows as they were before (accounts, transactions, dues,
 * payments) and the transactions it created.
 */
class FinanceUndo internal constructor(
    internal val txns: List<TxnEntity>,
    internal val accounts: List<AccountEntity>,
    internal val dues: List<DueEntity>,
    internal val payments: List<DuePaymentEntity>,
    internal val created: List<String>,
) {
    val isEmpty: Boolean get() = txns.isEmpty() && accounts.isEmpty() && dues.isEmpty() && payments.isEmpty() && created.isEmpty()
}

/** How an account is removed. */
enum class AccountDeleteMode {
    /** To Trash with all its transactions (can be brought back); transfers keep the other account's balance. */
    TRASH_WITH_TXNS,
    /** Its transactions move to another account of the same currency first; then it goes. */
    MOVE_TXNS,
}

/**
 * The finance tools: match every balance at once, the health check of the books, deleting with or without keeping
 * the balance, closing old history, and removing an account. Every action runs in one database transaction and
 * returns a [FinanceUndo] for one Undo.
 */
@Singleton
class FinanceToolsRepository @Inject constructor(
    private val db: LiforaDatabase,
    private val finance: FinanceDao,
    private val txnDao: TxnDao,
    private val dueDao: DueDao,
    private val clock: Clock,
) : TrashSource {

    // ------------------------------------------------------------------ Match balances

    /** Applies the [changes] of "match all balances" together. */
    suspend fun reconcile(changes: List<ReconcileChange>, adjustNote: String, forgottenNote: String): FinanceUndo = db.withTransaction {
        val now = clock.millis()
        val accounts = changes.mapNotNull { finance.getAccount(it.accountId) }.distinctBy { it.id }
        val created = ArrayList<String>()
        changes.forEach { c ->
            when (c) {
                is ReconcileChange.Adjust -> created += insert(
                    Transaction("", if (c.diff > 0) TxnType.ADJUST_IN else TxnType.ADJUST_OUT, kotlin.math.abs(c.diff), c.currency, now, c.accountId, description = adjustNote), now,
                )
                is ReconcileChange.Forgotten -> created += insert(
                    Transaction("", if (c.diff > 0) TxnType.INCOME else TxnType.EXPENSE, kotlin.math.abs(c.diff), c.currency, now, c.accountId, categoryId = c.categoryId, description = forgottenNote), now,
                )
                is ReconcileChange.Opening -> finance.getAccount(c.accountId)?.let { a ->
                    finance.upsertAccount(a.copy(openingBalanceMinor = c.newOpeningMinor, updatedAt = now, dirty = true))
                }
            }
        }
        FinanceUndo(emptyList(), accounts, emptyList(), emptyList(), created)
    }

    // ------------------------------------------------------------------ Health check

    suspend fun audit(base: String, ratedCurrencies: Set<String>): List<Issue> {
        val accounts = finance.allAccounts().filter { it.deletedAt == null }.map { it.toModel() }
        val txns = txnDao.everything().map { Trashable(it.toModel(), it.deletedAt != null) }
        val dues = dueDao.everything().map { Trashable(it.toModel(), it.deletedAt != null) }
        val payments = dueDao.allPayments().map { Trashable(it.toModel(), it.deletedAt != null) }
        return FinanceAudit.run(accounts, txns, dues, payments, ratedCurrencies, base)
    }

    /** "Fix all safe ones": the fixes that lose nothing (they only send stray rows to Trash). */
    suspend fun fixSafe(issues: List<Issue>): FinanceUndo = trashTxns(issues.filter { it.safe }.flatMap { it.txnIds }.distinct())

    /** Sends transactions to Trash (no due or payment follows them). */
    suspend fun trashTxns(ids: List<String>): FinanceUndo = db.withTransaction {
        if (ids.isEmpty()) return@withTransaction FinanceUndo(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val before = txnDao.getAll(ids)
        val now = clock.millis()
        txnDao.setDeletedAll(ids, now, now)
        FinanceUndo(before, emptyList(), emptyList(), emptyList(), emptyList())
    }

    /** Brings transactions back from Trash (e.g. a due is active but its loan entry was in Trash). */
    suspend fun restoreTxns(ids: List<String>): FinanceUndo = db.withTransaction {
        val before = txnDao.getAll(ids)
        val now = clock.millis()
        txnDao.setDeletedAll(ids, null, now)
        FinanceUndo(before, emptyList(), emptyList(), emptyList(), emptyList())
    }

    /** Moves transactions to another account (when theirs is gone). */
    suspend fun moveTxns(ids: List<String>, from: String?, to: String): FinanceUndo = db.withTransaction {
        val before = txnDao.getAll(ids)
        val now = clock.millis()
        txnDao.upsertAll(
            before.map { t ->
                t.copy(
                    accountId = if (from == null || t.accountId == from) to else t.accountId,
                    toAccountId = if (t.toAccountId != null && t.toAccountId == from) to else t.toAccountId,
                    updatedAt = now, dirty = true,
                )
            },
        )
        FinanceUndo(before, emptyList(), emptyList(), emptyList(), emptyList())
    }

    /** Removes a due payment whose transaction is gone (the due's paid amount goes down). */
    suspend fun trashPayment(id: String): FinanceUndo = db.withTransaction {
        val before = listOfNotNull(dueDao.getPayment(id))
        val now = clock.millis()
        dueDao.setPaymentDeleted(id, now, now)
        FinanceUndo(emptyList(), emptyList(), emptyList(), before, emptyList())
    }

    // ------------------------------------------------------------------ Deleting

    /** What deleting [ids] takes with it (shown before deleting). */
    suspend fun deletePlan(ids: List<String>): DeletePlan =
        Deletion.plan(ids, txnDao.allActive().map { it.toModel() }, dueDao.allPayments().filter { it.deletedAt == null }.map { it.toModel() })

    /**
     * Deletes [ids] and what goes with them (to Trash). With [keepBalance], corrections are added so every balance
     * stays as it is ("remove from history only").
     */
    suspend fun delete(ids: List<String>, keepBalance: Boolean, note: String, intoOpening: Boolean = false): FinanceUndo = db.withTransaction {
        val now = clock.millis()
        val plan = deletePlan(ids)
        val txns = txnDao.getAll(plan.txnIds.toList())
        val dues = plan.dueIds.mapNotNull { dueDao.get(it) }
        val payments = plan.paymentIds.mapNotNull { dueDao.getPayment(it) }
        txnDao.setDeletedAll(plan.txnIds.toList(), now, now)
        plan.dueIds.forEach { dueDao.setDeleted(it, now, now) }
        plan.paymentIds.forEach { dueDao.setPaymentDeleted(it, now, now) }
        val removed = txns.filter { it.deletedAt == null }.map { it.toModel() }
        val changedAccounts = ArrayList<AccountEntity>()
        val created = when {
            !keepBalance -> emptyList()
            // Keep the balance by moving the removed entries' effect into each account's opening balance (no new entry).
            intoOpening -> {
                val delta = HashMap<String, Long>()
                removed.forEach { t -> listOfNotNull(t.accountId, t.toAccountId).distinct().forEach { a -> delta[a] = (delta[a] ?: 0L) + FinanceMath.accountEffect(t, a) } }
                delta.filterValues { it != 0L }.forEach { (a, d) ->
                    finance.getAccount(a)?.let { acc -> changedAccounts += acc; finance.upsertAccount(acc.copy(openingBalanceMinor = acc.openingBalanceMinor + d, updatedAt = now, dirty = true)) }
                }
                emptyList()
            }
            else -> Deletion.keepBalance(removed, finance.allAccounts().map { it.toModel() }, now, note).map { insert(it, now) }
        }
        FinanceUndo(txns, changedAccounts, dues, payments, created)
    }

    /** What closing the books before [cutoff] would do (shown first). */
    suspend fun closePlan(cutoff: Long): ClosePlan {
        val dues = dueDao.allActive().map { it.toModel() }
        val payments = dueDao.allPayments().filter { it.deletedAt == null }.map { it.toModel() }
        val open = dues.filter { d -> !FinanceMath.isSettled(d, payments.filter { it.dueId == d.id }) }.map { it.id }.toSet()
        return Deletion.closeBefore(cutoff, txnDao.allActive().map { it.toModel() }, open, payments)
    }

    /** Closes the books before [cutoff]: old rows to Trash, their effect into the opening balances. */
    suspend fun closeBefore(cutoff: Long): Pair<ClosePlan, FinanceUndo> = db.withTransaction {
        val now = clock.millis()
        val plan = closePlan(cutoff)
        val txns = txnDao.getAll(plan.txnIds.toList())
        val accounts = plan.openingDelta.keys.mapNotNull { finance.getAccount(it) }
        txnDao.setDeletedAll(plan.txnIds.toList(), now, now)
        accounts.forEach { a -> finance.upsertAccount(a.copy(openingBalanceMinor = a.openingBalanceMinor + (plan.openingDelta[a.id] ?: 0), updatedAt = now, dirty = true)) }
        plan to FinanceUndo(txns, accounts, emptyList(), emptyList(), emptyList())
    }

    // ------------------------------------------------------------------ Removing an account

    /**
     * Removes account [id]. [TRASH_WITH_TXNS][AccountDeleteMode.TRASH_WITH_TXNS]: it and its transactions go to Trash;
     * a transfer with another account leaves a correction there so that account's balance stays. [MOVE_TXNS]
     * [AccountDeleteMode.MOVE_TXNS]: its transactions (and opening balance) move to [target] (same currency), transfers
     * between the two are dropped, then it goes to Trash. Returns null when the target does not fit.
     */
    suspend fun deleteAccount(id: String, mode: AccountDeleteMode, target: String?, note: String): FinanceUndo? = db.withTransaction {
        val now = clock.millis()
        val acc = finance.getAccount(id) ?: return@withTransaction null
        val touching = txnDao.forAccount(id).filter { it.deletedAt == null }
        val created = ArrayList<String>()
        val changedAccounts = arrayListOf(acc)
        when (mode) {
            AccountDeleteMode.TRASH_WITH_TXNS -> {
                val others = finance.allAccounts().filter { it.id != id }.map { it.toModel() }
                touching.map { it.toModel() }.filter { it.type.isTransfer && (it.toAccountId ?: id) != it.accountId }.forEach { t ->
                    Deletion.keepBalance(listOf(t), others, now, note).filter { it.accountId != id }.forEach { created += insert(it, now) }
                }
                txnDao.setDeletedAll(touching.map { it.id }, now, now)
            }
            AccountDeleteMode.MOVE_TXNS -> {
                val to = target?.let { finance.getAccount(it) }?.takeIf { it.deletedAt == null && it.currency == acc.currency && it.id != id } ?: return@withTransaction null
                changedAccounts += to
                val between = touching.filter { (it.type == "TRANSFER" || it.type == "BUSINESS_TRANSFER") && setOf(it.accountId, it.toAccountId) == setOf(id, to.id) }
                txnDao.setDeletedAll(between.map { it.id }, now, now)
                txnDao.upsertAll(
                    (touching - between.toSet()).map { t ->
                        t.copy(accountId = if (t.accountId == id) to.id else t.accountId, toAccountId = if (t.toAccountId == id) to.id else t.toAccountId, updatedAt = now, dirty = true)
                    },
                )
                finance.upsertAccount(to.copy(openingBalanceMinor = to.openingBalanceMinor + acc.openingBalanceMinor, updatedAt = now, dirty = true))
            }
        }
        finance.upsertAccount(acc.copy(deletedAt = now, updatedAt = now, dirty = true))
        FinanceUndo(touching, changedAccounts, emptyList(), emptyList(), created)
    }

    // ------------------------------------------------------------------ Undo

    /** Puts everything one tool changed back as it was. */
    suspend fun undo(u: FinanceUndo) = db.withTransaction {
        val now = clock.millis()
        if (u.created.isNotEmpty()) txnDao.setDeletedAll(u.created, now, now)
        txnDao.upsertAll(u.txns.map { it.copy(updatedAt = now, dirty = true) })
        u.accounts.forEach { finance.upsertAccount(it.copy(updatedAt = now, dirty = true)) }
        dueDao.upsertAll(u.dues.map { it.copy(updatedAt = now, dirty = true) })
        dueDao.upsertPayments(u.payments.map { it.copy(updatedAt = now, dirty = true) })
    }

    private suspend fun insert(t: Transaction, now: Long): String {
        val id = Ids.newId(now)
        txnDao.upsert(t.copy(id = id).toEntity(now))
        return id
    }

    // ------------------------------------------------------------------ Trash (removed accounts)

    override val entityType: String = "account"

    override fun observeTrashed(): Flow<List<TrashedItem>> = finance.observeTrashedAccounts().map { l ->
        l.map { TrashedItem(entityType, it.id, it.name ?: it.systemKey.orEmpty(), it.deletedAt ?: it.updatedAt) }
    }

    /** Brings the account back with the transactions that went to Trash with it. */
    override suspend fun restore(id: String) = db.withTransaction {
        val now = clock.millis()
        val acc = finance.getAccount(id) ?: return@withTransaction
        val at = acc.deletedAt
        val with = txnDao.forAccount(id).filter { at != null && it.deletedAt == at }.map { it.id }
        txnDao.setDeletedAll(with, null, now)
        // The corrections made in other accounts when it was removed are no longer needed.
        val fixes = txnDao.everything().filter { at != null && it.createdAt == at && it.deletedAt == null && it.accountId != id && (it.type == "ADJUST_IN" || it.type == "ADJUST_OUT") }
        txnDao.setDeletedAll(fixes.map { it.id }, now, now)
        finance.upsertAccount(acc.copy(deletedAt = null, updatedAt = now, dirty = true))
    }

    override suspend fun deleteForever(id: String) = finance.deleteAccountForever(id)

    override suspend fun purgeTrashedBefore(cutoff: Long): Int = finance.purgeAccounts(cutoff)
}
