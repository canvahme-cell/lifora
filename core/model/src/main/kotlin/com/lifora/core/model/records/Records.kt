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
    HABIT, GOAL,
    ASSET,
    /** A saved web or video link (Links section). */
    LINK,
    /** One of the everyday tools (festival budget, tenants, vehicle, study, sleep & water, lent items, food). */
    KIT,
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
data class TaskData(
    val repeat: Repeat = Repeat.NONE,
    val remindAtTime: Boolean = false,
    /** Important: the reminder keeps coming back every few minutes until Done or snoozed. */
    val insist: Boolean = false,
    /** How the reminder rings; null = the default for tasks (Settings → Notifications). */
    val alert: AlertStyle? = null,
    /** A phone number to call from the reminder (call reminders). */
    val phone: String = "",
)

/** How a reminder rings: a full alarm (card on screen, sound until answered), a notification with sound, or silent. */
enum class AlertStyle { ALARM, SOUND, SILENT }

@Serializable
data class ProjectData(val businessUnitId: String? = null, val goal: String = "")

@Serializable
data class JournalData(val mood: Int = 0)

@Serializable
data class Medicine(
    val name: String,
    val dose: String = "",
    val frequency: String = "",
    val days: String = "",
    /** Reminder times as "08:00". */
    val times: List<String> = emptyList(),
    val remind: Boolean = false,
    /** Last day to take it (start of day millis); null = no end. */
    val until: Long? = null,
    /** Keeps reminding every few minutes until "Taken" or snoozed (on by default for medicines). */
    val insist: Boolean = true,
    /** How it rings; null = the default for medicines. */
    val alert: AlertStyle? = null,
    /** How much at each time of day: morning, noon, night (0 = not then), e.g. [1.0, 0.0, 0.5]. */
    val amounts: List<Double> = emptyList(),
    /** tablet, capsule, spoon, ml, drop, puff, injection… */
    val unit: String = "",
    /** "before" / "after" a meal, or "empty" stomach; "" = not said. */
    val meal: String = "",
    /** How many are left at home (tablets, ml…); null = not counted. Goes down with each "Taken". */
    val stock: Double? = null,
    /** First day of the course (start of day millis); null = the record's date. */
    val startAt: Long? = null,
    /** The prescription (health record) that gave this medicine. */
    val prescriptionId: String? = null,
    /** The last time the stock was counted by hand, and the count then (for "how many should be left"). */
    val stockCountedAt: Long? = null,
    val stockCounted: Double? = null,
) {
    /** Units taken in a day by the dose buttons. */
    val perDay: Double get() = amounts.sum()

    /** Whole days the stock lasts, or null when not counted / no daily dose. */
    fun daysLeft(): Int? = stock?.let { s -> perDay.takeIf { it > 0 }?.let { (s / it).toInt() } }
}

/** Stock bookkeeping for "Taken". */
object MedStock {
    /** The amount for the reminder at [time] (the n-th time is the n-th time of day with a dose); 1 when unknown. */
    fun amountAt(m: Medicine, time: String): Double {
        val slots = m.amounts.filter { it > 0 }
        val i = m.times.indexOf(time)
        return if (i >= 0 && slots.size == m.times.size) slots[i] else slots.firstOrNull() ?: 1.0
    }

    /** True when it is time to buy more: three days or less left. */
    fun low(m: Medicine): Boolean = m.daysLeft()?.let { it <= 3 } ?: (m.stock != null && m.stock <= 0.0)
}

/** The morning / noon / night dose buttons and what they mean for the reminder times. */
object Dose {
    val SLOT_TIMES = listOf("08:00", "14:00", "21:00")
    val STEPS = listOf(0.0, 0.5, 1.0, 1.5, 2.0, 3.0)

    /** "1+0+½" as doctors write it. */
    fun frequency(amounts: List<Double>): String = amounts.joinToString("+") { amount(it) }

    fun amount(v: Double): String = when {
        v == 0.0 -> "0"
        v % 1.0 == 0.0 -> v.toLong().toString()
        v % 1.0 == 0.5 -> (if (v >= 1) v.toLong().toString() else "") + "½"
        else -> v.toString()
    }

    /** Reads "1+0+1", "১+০+১" or "1-0-½" back into amounts (3 slots); empty when it is not that form. */
    fun parse(freq: String): List<Double> {
        val bn = "০১২৩৪৫৬৭৮৯"
        val t = freq.map { c -> bn.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")
        val parts = t.split('+', '-').map { it.trim() }
        if (parts.size != 3) return emptyList()
        return parts.map { p ->
            val half = p.endsWith("½")
            val whole = p.removeSuffix("½").ifEmpty { "0" }.toDoubleOrNull() ?: return emptyList()
            whole + if (half) 0.5 else 0.0
        }
    }

    /** Reminder times for the slots that have a dose (keeping times you set for them). */
    fun times(amounts: List<Double>, current: List<String> = emptyList()): List<String> =
        amounts.mapIndexedNotNull { i, v -> if (v > 0) current.getOrNull(i)?.takeIf { it.isNotBlank() } ?: SLOT_TIMES[i] else null }
}

/** A habit to keep: how many days a week, and an optional daily reminder time ("21:00"). */
@Serializable
data class HabitData(val perWeek: Int = 7, val remindTime: String = "", val color: Long = 0xFF10B981)

/**
 * A goal. The target is the record's amountMinor (money, in minor units) or a plain number when [money] is false.
 * Progress is [current], or the balance of [accountId] for a savings goal.
 */
@Serializable
data class GoalData(val current: Long = 0, val accountId: String? = null, val money: Boolean = true, val unit: String = "")

@Serializable
data class LabTest(
    val name: String,
    val result: String = "",
    val date: Long? = null,
    /** Lab or hospital where it was done. */
    val lab: String = "",
    /** Unit of the result (mg/dL, mmol/L…) and the normal range as printed on the report ("70–110"). */
    val unit: String = "",
    val range: String = "",
    /** False while the test is only advised and not done yet. */
    val done: Boolean = true,
)

@Serializable
data class HealthData(
    /** What this record is: see [HealthType]. Empty for records made before the types (read by [HealthTypes.of]). */
    val type: String = "",
    val symptoms: String = "",
    val diagnosis: String = "",
    val doctor: String = "",
    val hospital: String = "",
    val outcome: String = "",
    val medicines: List<Medicine> = emptyList(),
    val tests: List<LabTest> = emptyList(),
    /** Body measurements over time (kept in one "Vitals" health record). */
    val vitals: List<Vital> = emptyList(),
    /** Vaccines given, with the next dose (reminded a week before). */
    val vaccines: List<Vaccine> = emptyList(),
    /** The doctor as a person in People (the [doctor] text is kept for the name). */
    val doctorId: String? = null,
    /** Next visit the doctor asked for. */
    val nextVisitAt: Long? = null,
    /** For a test or vaccine record: the prescription it came from. */
    val prescriptionId: String? = null,
)

@Serializable
data class Vaccine(val name: String, val givenAt: Long? = null, val nextDueAt: Long? = null, val dose: Int = 0, val place: String = "")

/** One measurement: weight (kg), blood pressure ([value] / [value2] mmHg), blood sugar (mmol/L) or pulse (bpm). */
@Serializable
data class Vital(val type: VitalType, val value: Double, val value2: Double? = null, val at: Long, val note: String = "")

enum class VitalType { WEIGHT, BP, SUGAR, PULSE }

/** How a measurement compares with the usual healthy range (general guidance, not a diagnosis). */
enum class VitalFlag { LOW, NORMAL, HIGH }

object Vitals {
    fun flag(v: Vital): VitalFlag = when (v.type) {
        VitalType.BP -> when {
            v.value >= 140 || (v.value2 ?: 0.0) >= 90 -> VitalFlag.HIGH
            v.value < 90 || (v.value2 ?: 70.0) < 60 -> VitalFlag.LOW
            else -> VitalFlag.NORMAL
        }
        VitalType.SUGAR -> when {
            v.value >= 7.8 -> VitalFlag.HIGH
            v.value < 3.9 -> VitalFlag.LOW
            else -> VitalFlag.NORMAL
        }
        VitalType.PULSE -> when {
            v.value > 100 -> VitalFlag.HIGH
            v.value < 50 -> VitalFlag.LOW
            else -> VitalFlag.NORMAL
        }
        VitalType.WEIGHT -> VitalFlag.NORMAL
    }

    /** Change from the first to the last of [list] (same type), e.g. weight −2.5 kg. */
    fun change(list: List<Vital>): Double? = list.sortedBy { it.at }.takeIf { it.size >= 2 }?.let { it.last().value - it.first().value }
}

/** Something valuable the user owns. Record.amountMinor = what it is worth now; Record.dueAt = warranty end. */
@Serializable
data class AssetData(
    val category: String = "",
    val purchasedAt: Long? = null,
    val purchasePriceMinor: Long? = null,
    val shop: String = "",
    val serial: String = "",
    val remindDays: Int = 30,
    /** Counted in net worth. */
    val countInNetWorth: Boolean = true,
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


/** Streaks and completion for habits; days are epoch days. */
object HabitMath {
    /** Consecutive days up to today (or up to yesterday when today is not done yet). */
    fun currentStreak(days: Set<Long>, today: Long): Int {
        var d = if (today in days) today else today - 1
        var n = 0
        while (d in days) { n++; d-- }
        return n
    }

    fun bestStreak(days: Set<Long>): Int {
        var best = 0
        var run = 0
        var prev = Long.MIN_VALUE
        days.sorted().forEach { d ->
            run = if (d == prev + 1) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }

    /** Share of the target met over the last [weeks] weeks (0..1). */
    fun score(days: Set<Long>, today: Long, perWeek: Int, weeks: Int = 4): Float {
        val done = days.count { it in (today - weeks * 7 + 1)..today }
        val target = perWeek.coerceIn(1, 7) * weeks
        return (done.toFloat() / target).coerceIn(0f, 1f)
    }
}
