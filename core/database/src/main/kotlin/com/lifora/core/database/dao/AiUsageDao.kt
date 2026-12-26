package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.lifora.core.database.entity.AiUsageEntity
import com.lifora.core.database.entity.AiUsageTotals
import kotlinx.coroutines.flow.Flow

@Dao
interface AiUsageDao {
    @Insert
    suspend fun insert(e: AiUsageEntity)

    @Query("SELECT * FROM ai_usage ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AiUsageEntity>>

    @Query("SELECT * FROM ai_usage WHERE connection_id = :id ORDER BY at DESC LIMIT :limit")
    fun observeFor(id: String, limit: Int): Flow<List<AiUsageEntity>>

    @Query(
        "SELECT connection_id AS `key`, COUNT(*) AS requests, SUM(ok) AS okCount, SUM(tokens_in) AS tokensIn, SUM(tokens_out) AS tokensOut, " +
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt, SUM(tokens_kept) AS tokensKept FROM ai_usage WHERE at >= :since GROUP BY connection_id",
    )
    fun observeByConnection(since: Long): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT CASE WHEN used_for = '' THEN task ELSE used_for END AS `key`, COUNT(*) AS requests, SUM(ok) AS okCount, SUM(tokens_in) AS tokensIn, SUM(tokens_out) AS tokensOut, " +
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt, SUM(tokens_kept) AS tokensKept FROM ai_usage WHERE connection_id = :id GROUP BY CASE WHEN used_for = '' THEN task ELSE used_for END",
    )
    fun observeTasksFor(id: String): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT model AS `key`, COUNT(*) AS requests, SUM(ok) AS okCount, SUM(tokens_in) AS tokensIn, SUM(tokens_out) AS tokensOut, " +
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt, SUM(tokens_kept) AS tokensKept FROM ai_usage WHERE connection_id = :id GROUP BY model ORDER BY requests DESC",
    )
    fun observeModelsFor(id: String): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT 'all' AS `key`, COUNT(*) AS requests, COALESCE(SUM(ok), 0) AS okCount, COALESCE(SUM(tokens_in), 0) AS tokensIn, " +
            "COALESCE(SUM(tokens_out), 0) AS tokensOut, COALESCE(SUM(usd_micro), 0) AS usdMicro, COALESCE(MAX(at), 0) AS lastAt, COALESCE(SUM(tokens_kept), 0) AS tokensKept FROM ai_usage WHERE at >= :since",
    )
    fun observeTotal(since: Long): Flow<AiUsageTotals>

    /** Per model, for one job since [since]: for "suggested order". */
    @Query(
        "SELECT connection_id AS connectionId, model, COUNT(*) AS requests, COALESCE(SUM(ok), 0) AS okCount, COALESCE(SUM(usd_micro), 0) AS usdMicro, " +
            "COALESCE(SUM(duration_ms), 0) AS durationMs FROM ai_usage WHERE task = :task AND at >= :since GROUP BY connection_id, model",
    )
    fun observeSteps(task: String, since: Long): Flow<List<com.lifora.core.database.entity.AiStepTotals>>

    /** Keeps the newest [keep] rows. */
    @Query("DELETE FROM ai_usage WHERE id NOT IN (SELECT id FROM ai_usage ORDER BY at DESC LIMIT :keep)")
    suspend fun prune(keep: Int)
}
