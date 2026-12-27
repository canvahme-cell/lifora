package com.lifora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One life record of any kind (task, project, note, document, product…). */
@Entity(
    tableName = "record",
    indices = [
        Index("space_id"), Index("kind"), Index("project_id"), Index("parent_id"), Index("collection_id"),
        Index("person_id"), Index("due_at"), Index("deleted_at"),
    ],
)
data class RecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val kind: String,
    val title: String = "",
    val body: String = "",
    val status: String = "",
    val priority: Int = 0,
    @ColumnInfo(name = "parent_id") val parentId: String? = null,
    @ColumnInfo(name = "project_id") val projectId: String? = null,
    @ColumnInfo(name = "collection_id") val collectionId: String? = null,
    @ColumnInfo(name = "person_id") val personId: String? = null,
    @ColumnInfo(name = "start_at") val startAt: Long? = null,
    @ColumnInfo(name = "due_at") val dueAt: Long? = null,
    @ColumnInfo(name = "done_at") val doneAt: Long? = null,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long? = null,
    val currency: String? = null,
    val color: Long? = null,
    val pinned: Boolean = false,
    /** Tags stored as "|tag1|tag2|" so a tag can be matched with LIKE '%|tag|%'. */
    val tags: String = "",
    val data: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** Any-to-any link. Stored once; backlinks are the same row read the other way. */
@Entity(
    tableName = "link",
    primaryKeys = ["from_type", "from_id", "to_type", "to_id"],
    indices = [Index("to_type", "to_id")],
)
data class LinkEntity(
    @ColumnInfo(name = "from_type") val fromType: String,
    @ColumnInfo(name = "from_id") val fromId: String,
    @ColumnInfo(name = "to_type") val toType: String,
    @ColumnInfo(name = "to_id") val toId: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "attachment", indices = [Index("owner_type", "owner_id")])
data class AttachmentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "owner_type") val ownerType: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    val name: String,
    val mime: String,
    val size: Long,
    /** Path relative to the app's private files folder. */
    @ColumnInfo(name = "local_path") val localPath: String,
    val encrypted: Boolean = false,
    @ColumnInfo(name = "drive_file_id") val driveFileId: String? = null,
    /** Text read from the photo (on the phone), so photos are searchable. */
    @ColumnInfo(name = "ocr_text", defaultValue = "") val ocrText: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** Earlier versions of a record, kept so edits can be undone. */
@Entity(tableName = "record_version", indices = [Index("record_id")])
data class RecordVersionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "record_id") val recordId: String,
    val snapshot: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "collection_def", indices = [Index("space_id")])
data class CollectionDefEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val definition: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** Search text for everything in the app, kept up to date by the repositories. Matched with LIKE so Bangla works. */
@Entity(tableName = "search_entry", primaryKeys = ["entity_type", "entity_id"], indices = [Index("updated_at")])
data class SearchEntryEntity(
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    val kind: String,
    val title: String,
    /** Lower-cased title + body + tags + extra text. */
    val text: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** An Assistant conversation. */
@Entity(tableName = "chat_thread", indices = [Index("updated_at")])
data class ChatThreadEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    /** Kept whatever its age. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** Cards that were not saved yet, as JSON; never a login. */
    @ColumnInfo(defaultValue = "") val cards: String = "",
)

/** Something the assistant knows about the user, because they said so. */
@Entity(tableName = "ai_memory", indices = [Index("updated_at")])
data class AiMemoryEntity(
    @PrimaryKey val id: String,
    val text: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** How the assistant should do one kind of work, in the user's words. [builtIn] names the one that came with Lifora. */
@Entity(tableName = "ai_skill")
data class AiSkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "when_to") val whenTo: String,
    val how: String,
    @ColumnInfo(name = "built_in") val builtIn: String = "",
    val enabled: Boolean = true,
    val archived: Boolean = false,
    val uses: Int = 0,
    @ColumnInfo(name = "used_at") val usedAt: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** How a skill was before it was changed. */
@Entity(tableName = "ai_skill_version", indices = [Index("skill_id")])
data class AiSkillVersionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "skill_id") val skillId: String,
    val name: String,
    @ColumnInfo(name = "when_to") val whenTo: String,
    val how: String,
    val at: Long,
)

/** One message; assistant messages keep which provider/model answered and the tokens used. */
@Entity(tableName = "chat_message", indices = [Index("thread_id")])
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "thread_id") val threadId: String,
    val role: String,
    val text: String,
    val provider: String = "",
    val model: String = "",
    @ColumnInfo(name = "tokens_in") val tokensIn: Long = 0,
    @ColumnInfo(name = "tokens_out") val tokensOut: Long = 0,
    val error: Boolean = false,
    val at: Long,
    /** What was shown or done with it, as JSON (figures, found items, saved entries). */
    @ColumnInfo(defaultValue = "") val data: String = "",
)

/** One day a habit was done. [day] is the epoch day. */
@Entity(tableName = "habit_check", primaryKeys = ["habit_id", "day"])
data class HabitCheckEntity(
    @ColumnInfo(name = "habit_id") val habitId: String,
    val day: Long,
    val at: Long,
)

/**
 * One AI request (successful or not): which connection and model, for which job, tokens and time. Kept only on this
 * phone (not synced): keys and connections are per phone too.
 */
@Entity(tableName = "ai_usage", indices = [Index("at"), Index("connection_id")])
data class AiUsageEntity(
    @PrimaryKey val id: String,
    val at: Long,
    /** INBOX, VISION, ASSISTANT or TEST. */
    val task: String,
    @ColumnInfo(name = "connection_id") val connectionId: String,
    @ColumnInfo(name = "connection_name") val connectionName: String,
    val model: String,
    @ColumnInfo(name = "tokens_in") val tokensIn: Long,
    @ColumnInfo(name = "tokens_out") val tokensOut: Long,
    @ColumnInfo(name = "usd_micro") val usdMicro: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val ok: Boolean,
    /** Error kind when not ok (RATE_LIMIT, BAD_KEY...). */
    val error: String = "",
    /** 1 = first choice; 2+ = used because earlier ones failed. */
    val attempt: Int = 1,
    /** Of [tokensIn]: read from the provider's cache, at a fraction of the price. */
    @ColumnInfo(name = "tokens_kept", defaultValue = "0") val tokensKept: Long = 0,
    /** The same for all requests made for one message of the user. Made up for it: nothing of what was said is kept. */
    @ColumnInfo(defaultValue = "") val turn: String = "",
    /** What this request was for within the message (UNDERSTAND, RULES, ANSWER or CHECK), or empty. */
    @ColumnInfo(defaultValue = "") val step: String = "",
    /** The job it was done for, when that is not [task], whose models did it: a talk is first understood by those of the Inbox. */
    @ColumnInfo(name = "used_for", defaultValue = "") val usedFor: String = "",
    /** About how many of [tokensIn] were rules, lists, memory and so on ("RULES:2650,LISTS:400"). Only sizes. */
    @ColumnInfo(defaultValue = "") val shares: String = "",
) {
    /** The job it was done for. */
    val job: String get() = usedFor.ifEmpty { task }
}

/** Totals for one model in one job. */
data class AiStepTotals(val connectionId: String, val model: String, val requests: Int, val okCount: Int, val usdMicro: Long, val durationMs: Long)

/** Totals for one connection (or one model / task within it). */
data class AiUsageTotals(
    val key: String,
    val requests: Int,
    val okCount: Int,
    val tokensIn: Long,
    val tokensOut: Long,
    val usdMicro: Long,
    val lastAt: Long,
    val tokensKept: Long = 0,
)
