package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.lifora.core.database.entity.InboxItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InboxDao {
    @Insert
    suspend fun insert(item: InboxItemEntity)

    @Query("SELECT * FROM inbox_item WHERE deleted_at IS NULL ORDER BY created_at DESC")
    fun observeActive(): Flow<List<InboxItemEntity>>

    @Query("SELECT * FROM inbox_item WHERE id = :id")
    suspend fun get(id: String): InboxItemEntity?

    @Query("SELECT * FROM inbox_item WHERE deleted_at IS NULL")
    suspend fun allActive(): List<InboxItemEntity>

    /** Any item (also filed ones still in Trash) whose text holds [needle]: finds a message added before. */
    @Query("SELECT COUNT(*) FROM inbox_item WHERE text LIKE '%' || :needle || '%'")
    suspend fun countContaining(needle: String): Int

    @Query("SELECT text FROM inbox_item WHERE text LIKE '%' || :needle || '%'")
    suspend fun textsContaining(needle: String): List<String>

    @Query("SELECT COUNT(*) FROM inbox_item WHERE deleted_at IS NULL")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM inbox_item WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<InboxItemEntity>>

    @Query("UPDATE inbox_item SET text = :text, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun updateText(id: String, text: String, now: Long)

    @Query("UPDATE inbox_item SET deleted_at = :now, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun moveToTrash(id: String, now: Long)

    @Query("UPDATE inbox_item SET deleted_at = NULL, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun restore(id: String, now: Long)

    @Query("DELETE FROM inbox_item WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deleteForever(id: String)

    @Query("DELETE FROM inbox_item WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purgeTrashedBefore(cutoff: Long): Int
}
