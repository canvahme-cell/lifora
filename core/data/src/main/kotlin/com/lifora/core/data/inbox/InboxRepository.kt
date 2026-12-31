package com.lifora.core.data.inbox

import com.lifora.core.common.Ids
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.entity.InboxItemEntity
import com.lifora.core.database.entity.SpaceEntity
import com.lifora.core.model.InboxItem
import com.lifora.core.model.TrashedItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Provider
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.model.records.EntityTypes
import javax.inject.Singleton

@Singleton
class InboxRepository @Inject constructor(
    private val dao: InboxDao,
    private val clock: Clock,
    private val search: Provider<SearchRepository>,
) : TrashSource {

    val items: Flow<List<InboxItem>> = dao.observeActive().map { list -> list.map { it.toModel() } }

    val count: Flow<Int> = dao.observeActiveCount()

    /** The item captured most recently (and when), so the Inbox can highlight it. */
    val lastCaptured = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Long>?>(null)

    suspend fun capture(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val now = clock.millis()
        val id = Ids.newId(now)
        dao.insert(
            InboxItemEntity(
                id = id,
                spaceId = SpaceEntity.PERSONAL_SPACE_ID,
                text = trimmed,
                createdAt = now,
                updatedAt = now,
            ),
        )
        runCatching { search.get().refresh(EntityTypes.INBOX, id) }
        lastCaptured.value = id to now
        return id
    }

    /** Several messages pasted at once: one item each; a message whose transaction ID is already here is skipped. */
    suspend fun captureMany(text: String): BatchResult {
        val parts = com.lifora.core.model.smart.Batch.split(text)
        val seen = HashSet<String>()
        var skipped = 0
        val ids = parts.mapNotNull { part ->
            val trx = com.lifora.core.model.smart.Batch.trxId(part)
            if (trx != null && (!seen.add(trx) || dao.countContaining(trx) > 0)) {
                skipped++
                null
            } else {
                capture(part)
            }
        }
        return BatchResult(ids, skipped)
    }

    /** Whether a message with this transaction id was ever here, also one that was filed or thrown away. */
    suspend fun hasTrxId(id: String): Boolean = id.isNotBlank() && dao.textsContaining(id).any { com.lifora.core.model.smart.Batch.holds(it, id) }

    suspend fun updateText(id: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            dao.updateText(id, trimmed, clock.millis())
            runCatching { search.get().refresh(EntityTypes.INBOX, id) }
        }
    }

    suspend fun moveToTrash(id: String) = dao.moveToTrash(id, clock.millis())

    // TrashSource
    override val entityType: String = ENTITY_TYPE

    override fun observeTrashed(): Flow<List<TrashedItem>> = dao.observeTrashed().map { list ->
        list.map { TrashedItem(ENTITY_TYPE, it.id, it.text, it.deletedAt ?: it.updatedAt) }
    }

    override suspend fun restore(id: String) = dao.restore(id, clock.millis())

    override suspend fun deleteForever(id: String) = dao.deleteForever(id)

    override suspend fun purgeTrashedBefore(cutoff: Long): Int = dao.purgeTrashedBefore(cutoff)

    private fun InboxItemEntity.toModel() = InboxItem(id = id, text = text, createdAt = createdAt, updatedAt = updatedAt)

    companion object {
        const val ENTITY_TYPE = "inbox_item"
    }
}

/** What [InboxRepository.captureMany] did: the new items, and how many were already here. */
data class BatchResult(val ids: List<String>, val skipped: Int)
