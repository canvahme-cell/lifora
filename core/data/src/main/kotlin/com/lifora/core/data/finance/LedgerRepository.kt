package com.lifora.core.data.finance

import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DuePayment
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Provider
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.records.EntityTypes
import javax.inject.Singleton

data class DueState(val due: Due, val paidMinor: Long) {
    val remainingMinor: Long get() = (due.principalMinor - paidMinor).coerceAtLeast(0)
    val settled: Boolean get() = remainingMinor == 0L
    val progress: Float get() = if (due.principalMinor <= 0) 1f else (paidMinor.toFloat() / due.principalMinor).coerceIn(0f, 1f)
    fun overdue(now: Long): Boolean = (due.dueAt ?: Long.MAX_VALUE) < now && !settled
}

/**
 * Receivables and payables. Lending/borrowing and each repayment also create the matching
 * transaction, so account balances stay right; those transactions never count as income or expense.
 */
@Singleton
class LedgerRepository @Inject constructor(
    private val db: LiforaDatabase,
    private val dueDao: DueDao,
    private val txnDao: TxnDao,
    private val clock: Clock,
    private val search: Provider<SearchRepository>,
) : TrashSource {

    val dues: Flow<List<DueState>> = dueDao.observeAll().map { l -> l.map { DueState(it.due.toModel(), it.paid) } }

    fun observeDue(id: String): Flow<Due?> = dueDao.observe(id).map { it?.toModel() }

    fun observePaymentsForPerson(personId: String): Flow<List<DuePayment>> =
        dueDao.observePaymentsForPerson(personId).map { l -> l.map { it.toModel() } }

    fun observePayments(dueId: String): Flow<List<DuePayment>> = dueDao.observePayments(dueId).map { l -> l.map { it.toModel() } }

    /**
     * Creates or updates a due. When [accountId] is set, the money actually moved now
     * (you handed over / received cash), so a LOAN_GIVEN / LOAN_TAKEN transaction is kept in step.
     */
    suspend fun saveDue(due: Due, accountId: String?): String = db.withTransaction {
        val now = clock.millis()
        val id = due.id.ifEmpty { Ids.newId(now) }
        val old = dueDao.get(id)
        var originTxnId = old?.originTxnId
        if (accountId != null) {
            val txnId = originTxnId ?: Ids.newId(now)
            val txn = Transaction(
                id = txnId,
                type = if (due.direction == DueDirection.RECEIVABLE) TxnType.LOAN_GIVEN else TxnType.LOAN_TAKEN,
                amountMinor = due.principalMinor,
                currency = due.currency,
                occurredAt = due.givenAt,
                accountId = accountId,
                businessUnitId = due.businessUnitId,
                personId = due.personId,
                description = due.reason,
                dueId = id,
            )
            txnDao.upsert(txn.toEntity(now, txnDao.get(txnId)?.createdAt ?: now))
            originTxnId = txnId
        } else if (originTxnId != null) {
            txnDao.setDeleted(originTxnId, now, now)
            originTxnId = null
        }
        dueDao.upsert(
            DueEntity(
                id, PERSONAL_SPACE_ID, due.personId, due.businessUnitId, due.direction.name, due.principalMinor, due.currency,
                due.givenAt, due.dueAt, due.reason.trim(), due.note.trim(), accountId, originTxnId,
                createdAt = old?.createdAt ?: now, updatedAt = now,
            ),
        )
        id
    }.also { runCatching { search.get().refresh(EntityTypes.DUE, it) } }

    /** Records a (partial) payment and, when [accountId] is set, the matching repayment transaction. */
    suspend fun addPayment(dueId: String, amountMinor: Long, paidAt: Long, accountId: String?, note: String): String = db.withTransaction {
        require(amountMinor > 0) { "Amount must be positive" }
        val due = requireNotNull(dueDao.get(dueId)).toModel()
        val now = clock.millis()
        val paymentId = Ids.newId(now)
        var txnId: String? = null
        if (accountId != null) {
            txnId = Ids.newId(now)
            val txn = Transaction(
                id = txnId,
                type = if (due.direction == DueDirection.RECEIVABLE) TxnType.REPAYMENT_RECEIVED else TxnType.REPAYMENT_PAID,
                amountMinor = amountMinor,
                currency = due.currency,
                occurredAt = paidAt,
                accountId = accountId,
                businessUnitId = due.businessUnitId,
                personId = due.personId,
                description = note.ifBlank { due.reason },
                dueId = dueId,
                duePaymentId = paymentId,
            )
            txnDao.upsert(txn.toEntity(now))
        }
        dueDao.upsertPayment(DuePaymentEntity(paymentId, PERSONAL_SPACE_ID, dueId, amountMinor, paidAt, accountId, txnId, note.trim(), now, now))
        paymentId
    }

    /** Changes a payment and keeps its repayment transaction in step (created, updated or removed). */
    suspend fun updatePayment(paymentId: String, amountMinor: Long, paidAt: Long, accountId: String?, note: String) = db.withTransaction {
        require(amountMinor > 0) { "Amount must be positive" }
        val p = requireNotNull(dueDao.getPayment(paymentId))
        val due = requireNotNull(dueDao.get(p.dueId)).toModel()
        val now = clock.millis()
        var txnId = p.txnId
        if (accountId != null) {
            val id = txnId ?: Ids.newId(now)
            val txn = Transaction(
                id = id,
                type = if (due.direction == DueDirection.RECEIVABLE) TxnType.REPAYMENT_RECEIVED else TxnType.REPAYMENT_PAID,
                amountMinor = amountMinor, currency = due.currency, occurredAt = paidAt, accountId = accountId,
                businessUnitId = due.businessUnitId, personId = due.personId, description = note.ifBlank { due.reason },
                dueId = due.id, duePaymentId = paymentId,
            )
            txnDao.upsert(txn.toEntity(now, txnDao.get(id)?.createdAt ?: now))
            txnId = id
        } else if (txnId != null) {
            txnDao.setDeleted(txnId, now, now)
            txnId = null
        }
        dueDao.upsertPayment(p.copy(amountMinor = amountMinor, paidAt = paidAt, accountId = accountId, txnId = txnId, note = note.trim(), updatedAt = now, dirty = true))
    }

    /** Removes a payment (and its transaction). Payments are small, so this asks for confirmation instead of using Trash. */
    suspend fun deletePayment(paymentId: String) = db.withTransaction {
        val now = clock.millis()
        val p = dueDao.getPayment(paymentId) ?: return@withTransaction
        dueDao.setPaymentDeleted(paymentId, now, now)
        p.txnId?.let { txnDao.setDeleted(it, now, now) }
    }

    /** Moves a due, its payments' transactions and its loan transaction to Trash together. */
    suspend fun moveToTrash(dueId: String) = db.withTransaction {
        val now = clock.millis()
        dueDao.setDeleted(dueId, now, now)
        txnDao.setDeletedForDue(dueId, now, now)
    }

    // Trash
    override val entityType: String = "due"
    override fun observeTrashed(): Flow<List<TrashedItem>> = dueDao.observeTrashed().map { l ->
        l.map { TrashedItem(entityType, it.id, "${it.direction}|${it.principalMinor}|${it.currency}|${it.reason}", it.deletedAt ?: it.updatedAt) }
    }

    override suspend fun restore(id: String) = db.withTransaction {
        val now = clock.millis()
        dueDao.setDeleted(id, null, now)
        txnDao.restoreForDue(id, now)
    }

    override suspend fun deleteForever(id: String) = db.withTransaction {
        txnDao.deleteForeverForDue(id)
        dueDao.deletePaymentsForever(id)
        dueDao.deleteForever(id)
    }

    override suspend fun purgeTrashedBefore(cutoff: Long): Int = db.withTransaction { dueDao.purge(cutoff, txnDao) }

    companion object {
        fun remaining(due: Due, payments: List<DuePayment>) = FinanceMath.remaining(due, payments)
    }
}
