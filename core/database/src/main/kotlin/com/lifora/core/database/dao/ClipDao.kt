package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.ClipItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {
    @Query("SELECT * FROM clip_item ORDER BY pinned DESC, last_used_at DESC")
    fun observeAll(): Flow<List<ClipItemEntity>>

    @Query("SELECT * FROM clip_item ORDER BY pinned DESC, last_used_at DESC")
    suspend fun all(): List<ClipItemEntity>

    @Query("SELECT * FROM clip_item ORDER BY last_used_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ClipItemEntity>>

    @Query("SELECT * FROM clip_item WHERE hash = :hash LIMIT 1")
    suspend fun byHash(hash: String): ClipItemEntity?

    @Query("SELECT * FROM clip_item WHERE id = :id")
    suspend fun get(id: String): ClipItemEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: ClipItemEntity): Long

    @Upsert
    suspend fun upsert(e: ClipItemEntity)

    @Upsert
    suspend fun upsertAll(list: List<ClipItemEntity>)

    @Query("UPDATE clip_item SET last_used_at = :at, use_count = use_count + 1 WHERE id = :id")
    suspend fun touch(id: String, at: Long)

    @Query("UPDATE clip_item SET pinned = :pinned, sort_order = :order WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean, order: Int)

    @Query("SELECT COALESCE(MAX(sort_order), 0) FROM clip_item WHERE pinned = 1")
    suspend fun maxPinnedOrder(): Int

    @Query("DELETE FROM clip_item WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("DELETE FROM clip_item WHERE pinned = 0")
    suspend fun deleteUnpinned()
}
