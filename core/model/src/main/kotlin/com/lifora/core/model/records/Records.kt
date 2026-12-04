package com.lifora.core.model.records

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Every life record (task, project, note, health record, document, product…) shares one shape.
 * Kind-specific details live in [Record.data] as JSON, read through the typed classes below.
 */
enum class RecordKind {
    TASK, PROJECT, IDEA, NOTE, JOURNAL, ACTIVITY,
    HEALTH, DOCUMENT,
    PRODUCT, PLACE, PRICE, SHOPPING,
    COLLECTION_ITEM,
}

enum class TaskStatus { TODO, DOING, DONE }

enum class ProjectStatus { IDEA, PLANNING, IN_PROGRESS, ON_HOLD, DONE }

enum class Repeat { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

data class Record(
    val id: String,
    val kind: RecordKind,
    val title: String = "",
    val body: String = "",
    val status: String = "",
    val priority: Int = 0,
    val parentId: String? = null,
    val projectId: String? = null,
    val collectionId: String? = null,
    val personId: String? = null,
    val startAt: Long? = null,
    val dueAt: Long? = null,
    val doneAt: Long? = null,
    val amountMinor: Long? = null,
    val currency: String? = null,
    val color: Long? = null,
    val pinned: Boolean = false,
    val tags: List<String> = emptyList(),
    val data: String = "{}",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    inline fun <reified T> typed(): T = RecordJson.decodeFromString(data)

    fun <T> withData(serializer: kotlinx.serialization.KSerializer<T>, value: T): Record =
        copy(data = RecordJson.encodeToString(serializer, value))
}

val RecordJson = Json { ignoreUnknownKeys = true; encodeDefaults = false; isLenient = true }

@Serializable
data class TaskData(val repeat: Repeat = Repeat.NONE, val remindAtTime: Boolean = false)

@Serializable
data class ProjectData(val businessUnitId: String? = null, val goal: String = "")

@Serializable
data class JournalData(val mood: Int = 0)

@Serializable
data class Medicine(val name: String, val dose: String = "", val frequency: String = "", val days: String = "")

@Serializable
data class LabTest(val name: String, val result: String = "", val date: Long? = null)

@Serializable
data class HealthData(
    val symptoms: String = "",
    val diagnosis: String = "",
    val doctor: String = "",
    val hospital: String = "",
    val outcome: String = "",
    val medicines: List<Medicine> = emptyList(),
    val tests: List<LabTest> = emptyList(),
)

@Serializable
data class DocumentData(
    val docType: String = "",
    val number: String = "",
    val issuedAt: Long? = null,
    val remindDays: Int = 30,
)

@Serializable
data class ProductData(
    val brand: String = "",
    val variant: String = "",
    val size: String = "",
    val unit: String = "PIECE",
    val barcode: String = "",
)

@Serializable
data class PlaceData(val area: String = "", val city: String = "", val online: Boolean = false, val url: String = "")

@Serializable
data class PriceData(
    val placeId: String? = null,
    val quantity: String = "1",
    val unit: String = "PIECE",
    val unitPriceMinor: Long? = null,
    val purchased: Boolean = true,
    val txnId: String? = null,
)

@Serializable
data class ShoppingData(val productId: String? = null, val quantity: String = "1", val checked: Boolean = false)

/** Field types a user can add to a custom collection. */
enum class FieldKind { TEXT, LONG_TEXT, NUMBER, MONEY, DATE, SELECT, MULTI_SELECT, CHECKBOX, PERSON, BUSINESS, RATING, LINK }

@Serializable
data class FieldDef(
    val key: String,
    val label: String,
    val kind: FieldKind = FieldKind.TEXT,
    val options: List<String> = emptyList(),
    val required: Boolean = false,
)

enum class CollectionView { LIST, CARDS, TABLE }

@Serializable
data class CollectionDef(
    val id: String,
    val name: String,
    val icon: String = "grid",
    val color: Long = 0xFF8B5CF6,
    val fields: List<FieldDef> = emptyList(),
    val view: CollectionView = CollectionView.LIST,
    /** When set, items can create a transaction from this money field. */
    val moneyFieldKey: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

/** Values of one custom-collection item: field key → text (lists joined with "\n"). */
@Serializable
data class CollectionValues(val values: Map<String, String> = emptyMap())

/** A link between any two things in the app (records, transactions, people, dues…). */
data class LinkRef(val type: String, val id: String)

object EntityTypes {
    const val RECORD = "record"
    const val TXN = "txn"
    const val PERSON = "person"
    const val DUE = "due"
    const val INBOX = "inbox_item"
}

data class Attachment(
    val id: String,
    val ownerType: String,
    val ownerId: String,
    val name: String,
    val mime: String,
    val size: Long,
    val encrypted: Boolean,
    val createdAt: Long,
)

data class SearchHit(val entityType: String, val entityId: String, val kind: String, val title: String, val snippet: String, val updatedAt: Long)

data class RecordVersion(val id: String, val recordId: String, val title: String, val body: String, val createdAt: Long)
