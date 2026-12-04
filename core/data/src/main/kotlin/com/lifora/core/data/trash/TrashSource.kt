package com.lifora.core.data.trash

import com.lifora.core.model.TrashedItem
import kotlinx.coroutines.flow.Flow

/** Implemented by every repository whose records can be moved to Trash. */
interface TrashSource {
    val entityType: String
    fun observeTrashed(): Flow<List<TrashedItem>>
    suspend fun restore(id: String)
    suspend fun deleteForever(id: String)
    suspend fun purgeTrashedBefore(cutoff: Long): Int
}
