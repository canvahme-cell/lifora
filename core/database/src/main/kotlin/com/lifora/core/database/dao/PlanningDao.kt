package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.BudgetEntity
import com.lifora.core.database.entity.FxHistoryEntity
import com.lifora.core.database.entity.RecurringEntity
import kotlinx.coroutines.flow.Flow

/** Recurring bills, budgets and exchange-rate history. */
@Dao
interface PlanningDao {
    @Upsert suspend fun upsertRecurring(e: RecurringEntity)

    @Query("SELECT * FROM recurring WHERE deleted_at IS NULL ORDER BY paused, next_due_at")
    fun observeRecurring(): Flow<List<RecurringEntity>>

    @Query("SELECT * FROM recurring WHERE deleted_at IS NULL AND paused = 0")
    suspend fun activeRecurring(): List<RecurringEntity>

    @Query("SELECT * FROM recurring WHERE id = :id")
    suspend fun getRecurring(id: String): RecurringEntity?

    @Query("UPDATE recurring SET deleted_at = :at, updated_at = :at, dirty = 1 WHERE id = :id")
    suspend fun deleteRecurring(id: String, at: Long)

    @Upsert suspend fun upsertBudget(e: BudgetEntity)

    @Query("SELECT * FROM budget WHERE deleted_at IS NULL ORDER BY created_at")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budget WHERE deleted_at IS NULL")
    suspend fun allBudgets(): List<BudgetEntity>

    @Query("UPDATE budget SET deleted_at = :at, updated_at = :at, dirty = 1 WHERE id = :id")
    suspend fun deleteBudget(id: String, at: Long)

    @Insert suspend fun insertFxHistory(e: FxHistoryEntity)

    @Query("SELECT * FROM fx_history ORDER BY at DESC")
    fun observeFxHistory(): Flow<List<FxHistoryEntity>>
}
