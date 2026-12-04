package com.lifora.core.data.records

import com.lifora.core.database.dao.LinkDao
import com.lifora.core.database.entity.LinkEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.records.LinkRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Any record can be linked to any other: task ↔ transaction ↔ person ↔ document… */
@Singleton
class LinkRepository @Inject constructor(private val dao: LinkDao, private val clock: Clock) {

    suspend fun link(a: LinkRef, b: LinkRef) {
        if (a == b) return
        dao.insert(LinkEntity(a.type, a.id, b.type, b.id, PERSONAL_SPACE_ID, clock.millis()))
    }

    suspend fun unlink(a: LinkRef, b: LinkRef) = dao.delete(a.type, a.id, b.type, b.id)

    /** Everything linked to [ref], whichever side created the link. */
    fun observeLinked(ref: LinkRef): Flow<List<LinkRef>> = dao.observeFor(ref.type, ref.id).map { l ->
        l.map { if (it.fromType == ref.type && it.fromId == ref.id) LinkRef(it.toType, it.toId) else LinkRef(it.fromType, it.fromId) }.distinct()
    }

    suspend fun linked(ref: LinkRef): List<LinkRef> = dao.linksFor(ref.type, ref.id).map {
        if (it.fromType == ref.type && it.fromId == ref.id) LinkRef(it.toType, it.toId) else LinkRef(it.fromType, it.fromId)
    }
}
