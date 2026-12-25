package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lifora.core.database.entity.AiMemoryEntity
import com.lifora.core.database.entity.AiSkillEntity
import com.lifora.core.database.entity.AiSkillVersionEntity
import kotlinx.coroutines.flow.Flow

/** What the assistant remembers about the user, and its skills. */
@Dao
interface AgentDao {
    @Query("SELECT * FROM ai_memory ORDER BY updated_at DESC") fun observeMemories(): Flow<List<AiMemoryEntity>>
    @Upsert suspend fun upsertMemory(e: AiMemoryEntity)
    @Query("SELECT * FROM ai_memory WHERE id = :id") suspend fun memory(id: String): AiMemoryEntity?
    @Query("DELETE FROM ai_memory WHERE id = :id") suspend fun deleteMemory(id: String)
    @Query("DELETE FROM ai_memory") suspend fun clearMemories()

    @Query("SELECT * FROM ai_skill ORDER BY created_at, id") fun observeSkills(): Flow<List<AiSkillEntity>>
    @Query("SELECT * FROM ai_skill WHERE id = :id") suspend fun skill(id: String): AiSkillEntity?
    @Upsert suspend fun upsertSkill(e: AiSkillEntity)
    @Query("DELETE FROM ai_skill WHERE id = :id") suspend fun deleteSkillRow(id: String)
    @Query("DELETE FROM ai_skill_version WHERE skill_id = :id") suspend fun deleteVersions(id: String)
    @Query("SELECT * FROM ai_skill_version WHERE skill_id = :id ORDER BY at DESC, id DESC") fun observeVersions(id: String): Flow<List<AiSkillVersionEntity>>
    @Insert suspend fun insertVersion(e: AiSkillVersionEntity)
    @Query("DELETE FROM ai_skill_version WHERE skill_id = :id AND id NOT IN (SELECT id FROM ai_skill_version WHERE skill_id = :id ORDER BY at DESC, id DESC LIMIT :keep)")
    suspend fun trimVersions(id: String, keep: Int)

    @Transaction
    suspend fun change(e: AiSkillEntity, before: AiSkillVersionEntity) {
        insertVersion(before)
        upsertSkill(e)
        trimVersions(e.id, 20)
    }

    @Transaction
    suspend fun deleteSkill(id: String) { deleteVersions(id); deleteSkillRow(id) }
}
