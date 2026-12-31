package com.lifora.core.data.finance

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.room.withTransaction
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.common.Ids
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.database.entity.TxnEntity
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Provider
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.records.EntityTypes
import javax.inject.Singleton

private val Context.financePrefs: DataStore<Preferences> by preferencesDataStore(name = "finance_prefs")

/** What the user picked last time for a transaction type, so the next entry needs fewer taps. */
data class LastUsed(val accountId: String?, val businessUnitId: String?, val categoryId: String?)

internal fun Transaction.toEntity(now: Long, createdAt: Long = now) = TxnEntity(
    id = id, spaceId = PERSONAL_SPACE_ID, type = type.name, amountMinor = amountMinor, currency = currency, occurredAt = occurredAt,
    accountId = accountId, toAccountId = toAccountId, toAmountMinor = toAmountMinor, businessUnitId = businessUnitId,
    toBusinessUnitId = toBusinessUnitId, categoryId = categoryId, personId = personId, description = description.trim(),
    dueId = dueId, duePaymentId = duePaymentId, docKind = docKind?.name, refDueId = refDueId, createdAt = createdAt, updatedAt = now,
)

@Singleton
class TransactionRepository @Inject constructor(
    private val db: com.lifora.core.database.LiforaDatabase,
    private val dao: TxnDao,
    private val dueDao: com.lifora.core.database.dao.DueDao,
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val search: Provider<SearchRepository>,
) : TrashSource {

    fun observeRange(from: Long, to: Long): Flow<List<Transaction>> = dao.observeRange(from, to).map { l -> l.map { it.toModel() } }

    fun observeRecent(limit: Int): Flow<List<Transaction>> = dao.observeRecent(limit).map { l -> l.map { it.toModel() } }

    fun observeForPerson(personId: String): Flow<List<Transaction>> = dao.observeForPerson(personId).map { l -> l.map { it.toModel() } }

    fun observeForAccount(accountId: String): Flow<List<Transaction>> = dao.observeForAccount(accountId).map { l -> l.map { it.toModel() } }

    fun observeForBusiness(businessUnitId: String): Flow<List<Transaction>> = dao.observeForBusiness(businessUnitId).map { l -> l.map { it.toModel() } }

    /** Sales and purchases (transactions with item lines). */
    fun observeDocs(): Flow<List<Transaction>> = dao.observeDocs().map { l -> l.map { it.toModel() } }

    /**
     * Records the difference between what the app shows and the real balance as a visible correction.
     * It changes the balance only; it is never counted as income or expense. Returns null when nothing changes.
     */
    suspend fun adjustBalance(accountId: String, currency: String, currentMinor: Long, realMinor: Long, at: Long, note: String): String? {
        val diff = realMinor - currentMinor
        if (diff == 0L) return null
        return save(
            Transaction(
                id = "", type = if (diff > 0) TxnType.ADJUST_IN else TxnType.ADJUST_OUT, amountMinor = kotlin.math.abs(diff),
                currency = currency, occurredAt = at, accountId = accountId, description = note,
            ),
        )
    }

    fun observe(id: String): Flow<Transaction?> = dao.observe(id).map { it?.toModel() }

    suspend fun get(id: String): Transaction? = dao.get(id)?.toModel()

    suspend fun firstDate(): Long? = dao.firstDate()

    suspend fun allActive(): List<Transaction> = dao.allActive().map { it.toModel() }.sortedBy { it.occurredAt }

    /** Whether this transaction id of a bank or wallet is already in Finance, with this amount. */
    suspend fun hasTrxId(id: String, amountMinor: Long): Boolean =
        id.isNotBlank() && dao.describedWith(id, amountMinor).any { com.lifora.core.model.smart.Batch.holds(it.description, id) }

    /** Creates or updates a transaction. Ledger-generated rows are edited through the ledger instead. */
    suspend fun save(txn: Transaction): String {
        require(txn.amountMinor > 0) { "Amount must be positive" }
        val now = clock.millis()
        val id = txn.id.ifEmpty { Ids.newId(now) }
        val existing = dao.get(id)
        dao.upsert(txn.copy(id = id).toEntity(now, existing?.createdAt ?: now))
        rememberLastUsed(txn)
        runCatching { search.get().refresh(EntityTypes.TXN, id) }
        return id
    }

    /**
     * A sale / purchase on credit takes its due (and the due's transactions) to Trash with it, all in one database
     * transaction, so the due and the sale never end up half in Trash.
     */
    suspend fun moveToTrash(id: String) = db.withTransaction {
        val now = clock.millis()
        dao.get(id)?.refDueId?.let { dueId ->
            dueDao.setDeleted(dueId, now, now)
            dao.setDeletedForDue(dueId, now, now)
        }
        dao.setDeleted(id, now, now)
    }

    suspend fun lastUsed(type: TxnType): LastUsed {
        val p = context.financePrefs.data.first()
        return LastUsed(p[key(type, "acc")], p[key(type, "bu")], p[key(type, "cat")])
    }

    private suspend fun rememberLastUsed(t: Transaction) {
        context.financePrefs.edit { p ->
            p[key(t.type, "acc")] = t.accountId
            t.businessUnitId?.let { p[key(t.type, "bu")] = it }
            t.categoryId?.let { p[key(t.type, "cat")] = it }
        }
    }

    private fun key(type: TxnType, what: String) = stringPreferencesKey("last_${type.name}_$what")

    // Trash: ledger rows travel with their due, so only stand-alone transactions are listed here.
    override val entityType: String = "txn"
    override fun observeTrashed(): Flow<List<TrashedItem>> = dao.observeTrashed().map { l ->
        l.map { TrashedItem(entityType, it.id, "${it.type}|${it.amountMinor}|${it.currency}|${it.description}", it.deletedAt ?: it.updatedAt) }
    }
    override suspend fun restore(id: String) = db.withTransaction {
        val now = clock.millis()
        // An entry of a removed account brings its account back too (otherwise it would have nowhere to belong).
        dao.get(id)?.let { t ->
            listOfNotNull(t.accountId, t.toAccountId).forEach { a ->
                db.financeDao().getAccount(a)?.takeIf { it.deletedAt != null }?.let { db.financeDao().upsertAccount(it.copy(deletedAt = null, updatedAt = now, dirty = true)) }
            }
        }
        dao.get(id)?.refDueId?.let { dueId ->
            dueDao.setDeleted(dueId, null, now)
            dao.restoreForDue(dueId, now)
        }
        dao.setDeleted(id, null, now)
    }
    override suspend fun deleteForever(id: String) = dao.deleteForever(id)
    override suspend fun purgeTrashedBefore(cutoff: Long): Int = dao.purge(cutoff)
}
