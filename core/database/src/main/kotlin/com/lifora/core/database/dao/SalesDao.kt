package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.ItemEntity
import com.lifora.core.database.entity.TxnLineEntity
import kotlinx.coroutines.flow.Flow

/** Items a business sells or buys, and the lines of sale / purchase transactions. */
@Dao
interface SalesDao {
    @Upsert suspend fun upsertItem(e: ItemEntity)

    @Query("SELECT * FROM item WHERE deleted_at IS NULL ORDER BY archived, name COLLATE NOCASE")
    fun observeItems(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM item WHERE id = :id")
    suspend fun getItem(id: String): ItemEntity?

    @Query("UPDATE item SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setItemDeleted(id: String, at: Long?, now: Long)

    @Upsert suspend fun upsertLines(lines: List<TxnLineEntity>)

    @Query("DELETE FROM txn_line WHERE txn_id = :txnId")
    suspend fun deleteLines(txnId: String)

    @Query("SELECT * FROM txn_line WHERE txn_id = :txnId AND deleted_at IS NULL ORDER BY sort")
    fun observeLines(txnId: String): Flow<List<TxnLineEntity>>

    /** Lines of every sale / purchase that is not in Trash. */
    @Query(
        """SELECT l.* FROM txn_line l JOIN txn t ON t.id = l.txn_id
           WHERE l.deleted_at IS NULL AND t.deleted_at IS NULL ORDER BY t.occurred_at DESC, l.sort""",
    )
    fun observeActiveLines(): Flow<List<TxnLineEntity>>
}
