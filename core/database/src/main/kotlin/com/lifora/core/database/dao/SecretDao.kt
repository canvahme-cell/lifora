package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.SecretItemEntity
import com.lifora.core.database.entity.SecretLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SecretDao {
    @Upsert suspend fun upsert(e: SecretItemEntity)

    @Query("SELECT * FROM secret_item WHERE deleted_at IS NULL")
    fun observeActive(): Flow<List<SecretItemEntity>>

    @Query("SELECT * FROM secret_item WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashed(): Flow<List<SecretItemEntity>>

    @Query("SELECT * FROM secret_item")
    suspend fun all(): List<SecretItemEntity>

    @Query("UPDATE secret_item SET deleted_at = :at, updated_at = :now, dirty = 1 WHERE id = :id")
    suspend fun setDeleted(id: String, at: Long?, now: Long)

    @Query("DELETE FROM secret_item WHERE id = :id AND deleted_at IS NOT NULL")
    suspend fun deleteForever(id: String)

    @Query("DELETE FROM secret_item WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun purge(cutoff: Long): Int

    @Query("DELETE FROM secret_item")
    suspend fun deleteAll()

    @Insert suspend fun log(e: SecretLogEntity)

    @Query("SELECT * FROM secret_log ORDER BY at DESC LIMIT :limit")
    fun observeLog(limit: Int): Flow<List<SecretLogEntity>>

    @Query("DELETE FROM secret_log WHERE at < :cutoff")
    suspend fun trimLog(cutoff: Long)

    @Query("DELETE FROM secret_log")
    suspend fun clearLog()
}
