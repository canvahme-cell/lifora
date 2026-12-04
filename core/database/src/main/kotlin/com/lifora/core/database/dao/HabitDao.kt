package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.lifora.core.database.entity.HabitCheckEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HabitDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun check(e: HabitCheckEntity)

    @Query("DELETE FROM habit_check WHERE habit_id = :habitId AND day = :day")
    suspend fun uncheck(habitId: String, day: Long)

    @Query("SELECT * FROM habit_check WHERE day >= :fromDay")
    fun observeSince(fromDay: Long): Flow<List<HabitCheckEntity>>

    @Query("SELECT * FROM habit_check WHERE habit_id = :habitId")
    fun observeFor(habitId: String): Flow<List<HabitCheckEntity>>

    @Query("SELECT COUNT(*) FROM habit_check WHERE habit_id = :habitId AND day = :day")
    suspend fun isChecked(habitId: String, day: Long): Int
}
