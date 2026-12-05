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
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt FROM ai_usage WHERE at >= :since GROUP BY connection_id",
    )
    fun observeByConnection(since: Long): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT task AS `key`, COUNT(*) AS requests, SUM(ok) AS okCount, SUM(tokens_in) AS tokensIn, SUM(tokens_out) AS tokensOut, " +
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt FROM ai_usage WHERE connection_id = :id GROUP BY task",
    )
    fun observeTasksFor(id: String): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT model AS `key`, COUNT(*) AS requests, SUM(ok) AS okCount, SUM(tokens_in) AS tokensIn, SUM(tokens_out) AS tokensOut, " +
            "SUM(usd_micro) AS usdMicro, MAX(at) AS lastAt FROM ai_usage WHERE connection_id = :id GROUP BY model ORDER BY requests DESC",
    )
    fun observeModelsFor(id: String): Flow<List<AiUsageTotals>>

    @Query(
        "SELECT 'all' AS `key`, COUNT(*) AS requests, COALESCE(SUM(ok), 0) AS okCount, COALESCE(SUM(tokens_in), 0) AS tokensIn, " +
            "COALESCE(SUM(tokens_out), 0) AS tokensOut, COALESCE(SUM(usd_micro), 0) AS usdMicro, COALESCE(MAX(at), 0) AS lastAt FROM ai_usage WHERE at >= :since",
    )
    fun observeTotal(since: Long): Flow<AiUsageTotals>

    /** Keeps the newest [keep] rows. */
    @Query("DELETE FROM ai_usage WHERE id NOT IN (SELECT id FROM ai_usage ORDER BY at DESC LIMIT :keep)")
    suspend fun prune(keep: Int)
}
