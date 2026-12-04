package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.lifora.core.database.entity.ChatMessageEntity
import com.lifora.core.database.entity.ChatThreadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Upsert suspend fun upsertThread(e: ChatThreadEntity)

    @Query("SELECT * FROM chat_thread WHERE deleted_at IS NULL ORDER BY updated_at DESC")
    fun observeThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    suspend fun getThread(id: String): ChatThreadEntity?

    @Insert suspend fun insertMessage(e: ChatMessageEntity)

    @Query("SELECT * FROM chat_message WHERE thread_id = :threadId ORDER BY at")
    fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_message WHERE thread_id = :threadId ORDER BY at")
    suspend fun messages(threadId: String): List<ChatMessageEntity>

    @Query("DELETE FROM chat_message WHERE thread_id = :threadId")
    suspend fun deleteMessages(threadId: String)

    @Query("DELETE FROM chat_thread WHERE id = :id")
    suspend fun deleteThread(id: String)
}
