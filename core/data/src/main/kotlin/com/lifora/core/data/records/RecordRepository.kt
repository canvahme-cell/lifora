package com.lifora.core.data.records

import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.data.trash.TrashSource
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.RecordDao
import com.lifora.core.database.entity.RecordVersionEntity
import com.lifora.core.model.TrashedItem
import com.lifora.core.model.records.CollectionValues
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordJson
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.RecordVersion
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class Snapshot(val title: String, val body: String, val data: String, val tags: List<String>)

@Singleton
class RecordRepository @Inject constructor(
    private val db: LiforaDatabase,
    private val dao: RecordDao,
    private val indexer: SearchIndexer,
    private val clock: Clock,
) : TrashSource {

    fun observe(id: String): Flow<Record?> = dao.observe(id).map { it?.toModel() }
    fun observeKind(kind: RecordKind): Flow<List<Record>> = dao.observeKind(kind.name).map { l -> l.map { it.toModel() } }
    fun observeKinds(kinds: List<RecordKind>): Flow<List<Record>> = dao.observeKinds(kinds.map { it.name }).map { l -> l.map { it.toModel() } }
    fun observeProject(projectId: String): Flow<List<Record>> = dao.observeProject(projectId).map { l -> l.map { it.toModel() } }
    fun observeChildren(parentId: String): Flow<List<Record>> = dao.observeChildren(parentId).map { l -> l.map { it.toModel() } }
    fun observeCollection(collectionId: String): Flow<List<Record>> = dao.observeCollection(collectionId).map { l -> l.map { it.toModel() } }
    fun observePerson(personId: String): Flow<List<Record>> = dao.observePerson(personId).map { l -> l.map { it.toModel() } }
    fun observeVersions(recordId: String): Flow<List<RecordVersion>> = dao.observeVersions(recordId).map { l ->
        l.mapNotNull { v ->
            runCatching { RecordJson.decodeFromString(Snapshot.serializer(), v.snapshot) }.getOrNull()?.let {
                RecordVersion(v.id, v.recordId, it.title, it.body, v.createdAt)
            }
        }
    }

    suspend fun get(id: String): Record? = dao.get(id)?.toModel()
    /** The record, unless it is gone or in the trash. */
    suspend fun live(id: String): Record? = dao.get(id)?.takeIf { it.deletedAt == null }?.toModel()
    suspend fun getMany(ids: List<String>): List<Record> = if (ids.isEmpty()) emptyList() else dao.getMany(ids).map { it.toModel() }

    /**
     * Creates or updates a record. When the title, text or details change, the previous
     * version is kept (last 20) so it can be restored.
     */
    suspend fun save(record: Record, keepVersion: Boolean = true): String = db.withTransaction {
        val now = clock.millis()
        val id = record.id.ifEmpty { Ids.newId(now) }
        val old = dao.get(id)
        if (keepVersion && old != null && (old.title != record.title.trim() || old.body != record.body || old.data != record.data)) {
            val snap = Snapshot(old.title, old.body, old.data, decodeTags(old.tags))
            dao.insertVersion(RecordVersionEntity(Ids.newId(now), id, RecordJson.encodeToString(Snapshot.serializer(), snap), old.updatedAt))
            dao.trimVersions(id, 20)
        }
        val saved = record.copy(id = id)
        dao.upsert(saved.toEntity(now, old?.createdAt ?: now))
        index(saved.copy(updatedAt = now))
        id
    }.also { if (record.kind in TIMED_KINDS) onTimedChange?.invoke() }

    /** Set by the app: called when a task, health record or habit changes, so reminders are planned again. */
    var onTimedChange: (() -> Unit)? = null

    suspend fun restoreVersion(version: RecordVersion) {
        val r = get(version.recordId) ?: return
        save(r.copy(title = version.title, body = version.body))
    }

    suspend fun setPinned(id: String, pinned: Boolean) {
        get(id)?.let { save(it.copy(pinned = pinned)) }
    }

    /** Marks a task done or not; a repeating task gets its next copy when completed. */
    suspend fun setTaskDone(id: String, done: Boolean) {
        val t = get(id) ?: return
        val now = clock.millis()
        save(t.copy(status = if (done) TaskStatus.DONE.name else TaskStatus.TODO.name, doneAt = if (done) now else null))
        if (done && t.status != TaskStatus.DONE.name) {
            val repeat = runCatching { t.typed<TaskData>().repeat }.getOrDefault(Repeat.NONE)
            val next = nextDue(t.dueAt, repeat)
            if (next != null) {
                save(t.copy(id = "", status = TaskStatus.TODO.name, doneAt = null, dueAt = next))
            }
        }
    }

    /** Done for good: a repeating task makes no next copy, and it no longer keeps reminding. The task itself stays, as done. */
    suspend fun finishTask(id: String) {
        val t = live(id) ?: return
        val data = runCatching { t.typed<TaskData>() }.getOrDefault(TaskData())
        save(t.copy(status = TaskStatus.DONE.name, doneAt = t.doneAt ?: clock.millis()).withData(TaskData.serializer(), data.copy(repeat = Repeat.NONE, insist = false)))
    }

    suspend fun setTaskStatus(id: String, status: TaskStatus) {
        if (status == TaskStatus.DONE) setTaskDone(id, true) else get(id)?.let { save(it.copy(status = status.name, doneAt = null)) }
    }

    suspend fun moveToTrash(id: String) {
        val now = clock.millis()
        dao.setDeleted(id, now, now)
        indexer.remove(EntityTypes.RECORD, id)
        timedChanged(id)
    }

    /** In the trash or back from it: its reminders go or come with it. */
    private suspend fun timedChanged(id: String) {
        if (dao.get(id)?.toModel()?.kind in TIMED_KINDS) onTimedChange?.invoke()
    }

    private suspend fun index(r: Record) {
        val extra = when (r.kind) {
            RecordKind.COLLECTION_ITEM -> runCatching { r.typed<CollectionValues>().values.values.joinToString(" ") }.getOrNull()
            else -> r.data.takeIf { it.length > 2 }?.let { jsonText(it) }
        }
        indexer.put(EntityTypes.RECORD, r.id, r.kind.name, r.title, r.body, r.tags.joinToString(" ") { "#$it" }, extra, updatedAt = r.updatedAt)
    }

    /** Pulls readable values out of the JSON details for searching. */
    private fun jsonText(json: String): String =
        Regex("\":\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(json).map { it.groupValues[1] }
            .filter { it.length > 1 && !ID_LIKE.matches(it) && it !in CODES }.joinToString(" ")

    suspend fun reindexAll() {
        dao.allActive().forEach { index(it.toModel()) }
    }

    // Trash
    override val entityType: String = EntityTypes.RECORD
    override fun observeTrashed(): Flow<List<TrashedItem>> = dao.observeTrashed().map { l ->
        l.filter { e -> l.none { it.id == e.parentId } } // children travel with their parent
            .map { TrashedItem(entityType, it.id, "${it.kind}|${it.title}", it.deletedAt ?: it.updatedAt) }
    }
    override suspend fun restore(id: String) {
        dao.setDeleted(id, null, clock.millis())
        get(id)?.let { index(it) }
        timedChanged(id)
    }
    override suspend fun deleteForever(id: String) = dao.deleteForever(id)
    override suspend fun purgeTrashedBefore(cutoff: Long): Int = dao.purge(cutoff)

    companion object {
        private val TIMED_KINDS = setOf(RecordKind.TASK, RecordKind.HEALTH, RecordKind.HABIT)

        /** Ids and enum codes inside a record's JSON are not useful search text. */
        private val ID_LIKE = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val CODES = setOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "PIECE", "LIST", "CARDS", "TABLE")

        fun nextDue(due: Long?, repeat: Repeat, zone: ZoneId = ZoneId.systemDefault()): Long? {
            if (due == null || repeat == Repeat.NONE) return null
            val d = Instant.ofEpochMilli(due).atZone(zone)
            val n = when (repeat) {
                Repeat.DAILY -> d.plusDays(1)
                Repeat.WEEKLY -> d.plusWeeks(1)
                Repeat.MONTHLY -> d.plusMonths(1)
                Repeat.YEARLY -> d.plusYears(1)
                Repeat.NONE -> d
            }
            return n.toInstant().toEpochMilli()
        }
    }
}
