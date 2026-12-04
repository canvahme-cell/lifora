package com.lifora.core.data.records

import com.lifora.core.common.Ids
import com.lifora.core.database.dao.RecordDao
import com.lifora.core.database.entity.CollectionDefEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.records.CollectionDef
import com.lifora.core.model.records.RecordJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** User-defined sections ("Fish Shipments"…) with their own fields. Items are records of kind COLLECTION_ITEM. */
@Singleton
class CollectionRepository @Inject constructor(private val dao: RecordDao, private val clock: Clock) {

    val collections: Flow<List<CollectionDef>> = dao.observeCollections().map { l ->
        l.mapNotNull { runCatching { RecordJson.decodeFromString(CollectionDef.serializer(), it.definition) }.getOrNull() }
    }

    suspend fun save(def: CollectionDef): String {
        val now = clock.millis()
        val id = def.id.ifEmpty { Ids.newId(now) }
        val full = def.copy(id = id, createdAt = if (def.createdAt == 0L) now else def.createdAt, updatedAt = now)
        dao.upsertCollection(CollectionDefEntity(id, PERSONAL_SPACE_ID, RecordJson.encodeToString(CollectionDef.serializer(), full), full.createdAt, now))
        return id
    }

    suspend fun delete(id: String) = dao.deleteCollection(id, clock.millis())
}
