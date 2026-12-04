package com.lifora.core.data.records

import com.lifora.core.common.Digits
import com.lifora.core.database.dao.SearchDao
import com.lifora.core.database.entity.SearchEntryEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the search table in step with every write. Text is lower-cased with Latin digits so either digit style matches. */
@Singleton
class SearchIndexer @Inject constructor(private val dao: SearchDao) {

    fun normalize(text: String): String = Digits.toLatin(text).lowercase()

    suspend fun put(type: String, id: String, kind: String, title: String, vararg parts: String?, updatedAt: Long) {
        val text = normalize(listOf(title, *parts).filterNotNull().filter { it.isNotBlank() }.joinToString(" \u0001 "))
        dao.upsert(SearchEntryEntity(type, id, kind, title.take(200), text.take(20_000), updatedAt))
    }

    suspend fun remove(type: String, id: String) = dao.delete(type, id)
}
