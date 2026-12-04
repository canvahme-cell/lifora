package com.lifora.core.data.trash

import com.lifora.core.model.TrashPolicy
import com.lifora.core.model.TrashedItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** One Trash for every section: combines all [TrashSource]s registered with Hilt. */
@Singleton
class TrashRepository @Inject constructor(
    private val sources: Set<@JvmSuppressWildcards TrashSource>,
    private val clock: Clock,
) {
    val items: Flow<List<TrashedItem>> =
        if (sources.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(sources.map { it.observeTrashed() }) { lists ->
                lists.flatMap { it }.sortedByDescending { it.deletedAt }
            }
        }

    suspend fun restore(item: TrashedItem) = source(item.entityType).restore(item.id)

    suspend fun deleteForever(item: TrashedItem) = source(item.entityType).deleteForever(item.id)

    suspend fun emptyTrash(items: List<TrashedItem>) = items.forEach { deleteForever(it) }

    /** Permanently removes items that have been in Trash longer than the retention period. */
    suspend fun purgeExpired(): Int {
        val cutoff = TrashPolicy.purgeCutoff(clock.millis())
        return sources.sumOf { it.purgeTrashedBefore(cutoff) }
    }

    private fun source(type: String): TrashSource =
        sources.firstOrNull { it.entityType == type } ?: error("No trash source for $type")
}
