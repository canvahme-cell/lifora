package com.lifora.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lifora.core.database.entity.ChatMessageEntity
import com.lifora.core.database.entity.ChatThreadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Upsert suspend fun upsertThread(e: ChatThreadEntity)

    @Query("SELECT * FROM chat_thread WHERE deleted_at IS NULL ORDER BY pinned DESC, updated_at DESC")
    fun observeThreads(): Flow<List<ChatThreadEntity>>

    /** Talks with [q] in the title or in anything that was said. */
    @Query(
        "SELECT * FROM chat_thread WHERE deleted_at IS NULL AND (instr(lower(title), lower(:q)) > 0 OR id IN " +
            "(SELECT thread_id FROM chat_message WHERE error = 0 AND instr(lower(text), lower(:q)) > 0)) ORDER BY pinned DESC, updated_at DESC",
    )
    fun search(q: String): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    suspend fun getThread(id: String): ChatThreadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMessages(l: List<ChatMessageEntity>)

    @Query("SELECT * FROM chat_message WHERE thread_id = :threadId ORDER BY at, id")
    suspend fun messages(threadId: String): List<ChatMessageEntity>

    /** What the user said lately, newest first. */
    @Query("SELECT * FROM chat_message WHERE role = 'user' AND error = 0 AND at >= :since AND thread_id != :besides ORDER BY at DESC LIMIT :limit")
    suspend fun said(since: Long, besides: String, limit: Int): List<ChatMessageEntity>

    /** What was said in other talks between two moments, newest first. */
    @Query("SELECT * FROM chat_message WHERE error = 0 AND at >= :from AND at < :until AND thread_id != :besides ORDER BY at DESC, id DESC LIMIT :limit")
    suspend fun between(from: Long, until: Long, besides: String, limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_message WHERE thread_id = :threadId")
    suspend fun deleteMessages(threadId: String)

    @Query("DELETE FROM chat_thread WHERE id = :id")
    suspend fun deleteThread(id: String)

    @Query("UPDATE chat_thread SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    /** The talk exactly as it is now. */
    @Transaction
    suspend fun replace(thread: ChatThreadEntity, messages: List<ChatMessageEntity>) {
        upsertThread(thread)
        deleteMessages(thread.id)
        insertMessages(messages)
    }

    @Query("DELETE FROM chat_message WHERE thread_id NOT IN (SELECT id FROM chat_thread)")
    suspend fun deleteLooseMessages()

    @Query("DELETE FROM chat_thread WHERE pinned = 0 AND updated_at < :before")
    suspend fun deleteThreadsBefore(before: Long): Int

    @Query("DELETE FROM chat_thread")
    suspend fun deleteAllThreads()

    /** Old talks go for good; pinned ones stay. */
    @Transaction
    suspend fun prune(before: Long) { if (deleteThreadsBefore(before) > 0) deleteLooseMessages() }

    @Transaction
    suspend fun clear() { deleteAllThreads(); deleteLooseMessages() }

    @Transaction
    suspend fun remove(threadId: String) { deleteMessages(threadId); deleteThread(threadId) }
}
