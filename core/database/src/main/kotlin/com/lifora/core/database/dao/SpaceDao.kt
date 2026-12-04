package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.lifora.core.database.entity.SpaceEntity

@Dao
interface SpaceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(space: SpaceEntity)

    @Query("SELECT * FROM space WHERE deleted_at IS NULL ORDER BY created_at")
    suspend fun all(): List<SpaceEntity>
}
