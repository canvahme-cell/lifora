package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.BusinessUnitEntity
import com.lifora.core.database.entity.CategoryEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.FxRateEntity
import com.lifora.core.database.entity.PersonEntity
import com.lifora.core.database.entity.TxnEntity
import kotlinx.coroutines.flow.Flow

data class AccountBalanceRow(val accountId: String, val balance: Long)

data class DueWithPaid(
    @Embedded val due: DueEntity,
    val paid: Long,
)

@Dao
interface FinanceDao {
    // ---- business units
    @Upsert suspend fun upsertBusinessUnit(e: BusinessUnitEntity)

    @Query("SELECT * FROM business_unit WHERE deleted_at IS NULL ORDER BY archived, sort, created_at")
    fun observeBusinessUnits(): Flow<List<BusinessUnitEntity>>

    @Query("SELECT COUNT(*) FROM business_unit")
    suspend fun businessUnitCount(): Int

    // ---- accounts
    @Upsert suspend fun upsertAccount(e: AccountEntity)

    @Query("SELECT * FROM account")
    suspend fun allAccounts(): List<AccountEntity>

    @Query("SELECT * FROM account WHERE id = :id")
    suspend fun getAccount(id: String): AccountEntity?

    @Query("SELECT * FROM account WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashedAccounts(): Flow<List<AccountEntity>>

    @Query("DELETE FROM account WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deleteAccountForever(id: String)

    @Query("DELETE FROM account WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purgeAccounts(cutoff: Long): Int

    @Query("SELECT * FROM account WHERE deleted_at IS NULL ORDER BY archived, sort, created_at")
    fun observeAccounts(): Flow<List<AccountEntity>>

    /** Current balance of every account: opening balance plus all movements that are not in Trash. */
    @Query(
        """
        SELECT a.id AS accountId,
          a.opening_balance_minor
          + COALESCE((SELECT SUM(CASE WHEN t.type IN ('INCOME','LOAN_TAKEN','REPAYMENT_RECEIVED','ADJUST_IN') THEN t.amount_minor ELSE -t.amount_minor END)
                      FROM txn t WHERE t.account_id = a.id AND t.deleted_at IS NULL), 0)
          + COALESCE((SELECT SUM(COALESCE(t.to_amount_minor, t.amount_minor))
                      FROM txn t WHERE t.to_account_id = a.id AND t.deleted_at IS NULL
                      AND t.type IN ('TRANSFER','BUSINESS_TRANSFER')), 0) AS balance
        FROM account a WHERE a.deleted_at IS NULL
        """,
    )
    fun observeBalances(): Flow<List<AccountBalanceRow>>

    @Query("SELECT COUNT(*) FROM txn WHERE (account_id = :accountId OR to_account_id = :accountId) AND deleted_at IS NULL")
    suspend fun txnCountForAccount(accountId: String): Int

    // ---- categories
    @Upsert suspend fun upsertCategory(e: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategories(list: List<CategoryEntity>)

    @Query("SELECT * FROM category WHERE deleted_at IS NULL ORDER BY sort, created_at")
    fun observeCategories(): Flow<List<CategoryEntity>>

    // ---- people
    @Upsert suspend fun upsertPerson(e: PersonEntity)

    @Query("SELECT * FROM person WHERE deleted_at IS NULL ORDER BY name COLLATE NOCASE")
    fun observePeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM person WHERE id = :id")
    suspend fun getPerson(id: String): PersonEntity?

    @Query("SELECT * FROM person WHERE deleted_at IS NULL")
    suspend fun allPeople(): List<PersonEntity>

    @Query("SELECT * FROM category")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT * FROM person WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashedPeople(): Flow<List<PersonEntity>>

    @Query("UPDATE person SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setPersonDeleted(id: String, at: Long?, now: Long)

    @Query("DELETE FROM person WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deletePersonForever(id: String)

    @Query("DELETE FROM person WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purgePeople(cutoff: Long): Int

    // ---- exchange rates
    @Upsert suspend fun upsertFx(e: FxRateEntity)

    @Query("SELECT * FROM fx_rate ORDER BY currency")
    fun observeFx(): Flow<List<FxRateEntity>>

    @Query("DELETE FROM fx_rate WHERE currency = :currency")
    suspend fun deleteFx(currency: String)
}

@Dao
interface TxnDao {
    @Upsert suspend fun upsert(e: TxnEntity)

    @Query("SELECT * FROM txn WHERE id = :id")
    suspend fun get(id: String): TxnEntity?

    @Query("SELECT * FROM txn WHERE id = :id")
    fun observe(id: String): Flow<TxnEntity?>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND occurred_at >= :from AND occurred_at < :to ORDER BY occurred_at DESC, created_at DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL ORDER BY occurred_at DESC, created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND person_id = :personId ORDER BY occurred_at DESC")
    fun observeForPerson(personId: String): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND (account_id = :accountId OR to_account_id = :accountId) ORDER BY occurred_at DESC LIMIT 200")
    fun observeForAccount(accountId: String): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND (business_unit_id = :buId OR to_business_unit_id = :buId) ORDER BY occurred_at DESC, created_at DESC")
    fun observeForBusiness(buId: String): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND doc_kind IS NOT NULL ORDER BY occurred_at DESC")
    fun observeDocs(): Flow<List<TxnEntity>>

    @Query("SELECT * FROM txn WHERE deleted_at IS NOT NULL AND due_id IS NULL ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<TxnEntity>>

    @Query("UPDATE txn SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setDeleted(id: String, at: Long?, now: Long)

    @Query("UPDATE txn SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE due_id = :dueId")
    suspend fun setDeletedForDue(dueId: String, at: Long?, now: Long)

    /** Brings back the loan transaction and the transactions of payments that are still active. */
    @Query(
        """UPDATE txn SET deleted_at = NULL, updated_at = :now, dirty = 1 WHERE due_id = :dueId AND (
             (due_payment_id IS NULL AND id = (SELECT origin_txn_id FROM due WHERE id = :dueId))
             OR due_payment_id IN (SELECT id FROM due_payment WHERE due_id = :dueId AND deleted_at IS NULL))""",
    )
    suspend fun restoreForDue(dueId: String, now: Long)

    @Query("DELETE FROM txn WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deleteForever(id: String)

    @Query("DELETE FROM txn WHERE due_id = :dueId")
    suspend fun deleteForeverForDue(dueId: String)

    @Query("DELETE FROM txn WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purge(cutoff: Long): Int

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL")
    suspend fun allActive(): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE deleted_at IS NULL AND amount_minor = :amountMinor AND description LIKE '%' || :needle || '%'")
    suspend fun describedWith(needle: String, amountMinor: Long): List<TxnEntity>

    /** Every row, in Trash or not (the health check and Undo). */
    @Query("SELECT * FROM txn")
    suspend fun everything(): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<TxnEntity>

    @Upsert suspend fun upsertAll(list: List<TxnEntity>)

    @Query("UPDATE txn SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id IN (:ids)")
    suspend fun setDeletedAll(ids: List<String>, at: Long?, now: Long)

    /** Transactions of an account (from or to), in Trash or not. */
    @Query("SELECT * FROM txn WHERE account_id = :accountId OR to_account_id = :accountId")
    suspend fun forAccount(accountId: String): List<TxnEntity>

    @Query("SELECT MIN(occurred_at) FROM txn WHERE deleted_at IS NULL")
    suspend fun firstDate(): Long?
}

@Dao
interface DueDao {
    @Upsert suspend fun upsert(e: DueEntity)

    @Upsert suspend fun upsertPayment(e: DuePaymentEntity)

    @Query(
        """SELECT d.*, COALESCE((SELECT SUM(p.amount_minor) FROM due_payment p WHERE p.due_id = d.id AND p.deleted_at IS NULL), 0) AS paid
           FROM due d WHERE d.deleted_at IS NULL ORDER BY (d.due_at IS NULL), d.due_at, d.given_at DESC""",
    )
    fun observeAll(): Flow<List<DueWithPaid>>

    @Query("SELECT * FROM due WHERE id = :id")
    fun observe(id: String): Flow<DueEntity?>

    @Query("SELECT * FROM due WHERE id = :id")
    suspend fun get(id: String): DueEntity?

    @Query("SELECT * FROM due WHERE deleted_at IS NULL")
    suspend fun allActive(): List<DueEntity>

    @Query("SELECT * FROM due")
    suspend fun everything(): List<DueEntity>

    @Query("SELECT * FROM due_payment")
    suspend fun allPayments(): List<DuePaymentEntity>

    @Upsert suspend fun upsertAll(list: List<DueEntity>)

    @Upsert suspend fun upsertPayments(list: List<DuePaymentEntity>)

    @Query("SELECT * FROM due_payment WHERE due_id = :dueId AND deleted_at IS NULL ORDER BY paid_at DESC")
    fun observePayments(dueId: String): Flow<List<DuePaymentEntity>>

    @Query(
        """SELECT p.* FROM due_payment p JOIN due d ON d.id = p.due_id
           WHERE d.person_id = :personId AND p.deleted_at IS NULL AND d.deleted_at IS NULL ORDER BY p.paid_at""",
    )
    fun observePaymentsForPerson(personId: String): Flow<List<DuePaymentEntity>>

    @Query("SELECT * FROM due_payment WHERE id = :id")
    suspend fun getPayment(id: String): DuePaymentEntity?

    @Query("UPDATE due_payment SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setPaymentDeleted(id: String, at: Long?, now: Long)

    @Query("SELECT * FROM due WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<DueEntity>>

    @Query("UPDATE due SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setDeleted(id: String, at: Long?, now: Long)

    @Query("DELETE FROM due WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deleteForever(id: String)

    @Query("DELETE FROM due_payment WHERE due_id = :dueId")
    suspend fun deletePaymentsForever(dueId: String)

    @Query("SELECT id FROM due WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun expiredIds(cutoff: Long): List<String>

    @Transaction
    suspend fun purge(cutoff: Long, txnDao: TxnDao): Int {
        val ids = expiredIds(cutoff)
        ids.forEach {
            txnDao.deleteForeverForDue(it)
            deletePaymentsForever(it)
            deleteForever(it)
        }
        return ids.size
    }
}
