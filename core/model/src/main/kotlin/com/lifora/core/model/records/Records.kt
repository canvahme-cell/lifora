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
    /** A folder of links ([LinkFolderData]); a link's parentId is its folder. */
    LINK_FOLDER,
    /** One of the everyday tools (festival budget, tenants, vehicle, study, sleep & water, lent items, food). */
    KIT,
    /** The user's own entry in the medicine guide: a health tip or a medicine ([GuideEntryData]). */
    GUIDE,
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
/**
 * How a reminder rings: a full [ALARM] (rings until answered); [POPUP], a card over the screen with Lifora's own
 * short chime; [SOUND], a notification with sound; or [SILENT], a quiet notification.
 */
enum class AlertStyle { ALARM, POPUP, SOUND, SILENT }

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

/**
 * A habit to keep. [type] is CHECK (done / not done), COUNT (tap a counter up to [target], e.g. 33 tasbih) or TIMER
 * ([target] minutes). [schedule] is DAILY, DAYS (only on [days], 1 = Monday … 7 = Sunday) or WEEKLY ([perWeek] any days).
 * [reminders] are times of day ("21:00"); [remindTime] is kept as the first one for older copies. [log] keeps each day's
 * count, note and skip by epoch day. [duaId] links a dua / zikr from the library, shown while counting.
 */
@Serializable
data class HabitData(
    val perWeek: Int = 7,
    val remindTime: String = "",
    val color: Long = 0xFF10B981,
    val type: String = HabitType.CHECK,
    val target: Int = 1,
    val unit: String = "",
    val schedule: String = HabitSchedule.DAILY,
    val days: List<Int> = emptyList(),
    val reminders: List<String> = emptyList(),
    val group: String = "",
    val icon: String = "",
    val vibrate: Boolean = true,
    val duaId: String = "",
    val log: Map<String, HabitDay> = emptyMap(),
    /** How its reminders ring: an [AlertStyle] name, or "" for the default set for habits. */
    val alert: String = "",
) {
    /** Every reminder time (old single time included), without repeats. */
    fun times(): List<String> = (reminders + remindTime).map { it.trim() }.filter { it.isNotBlank() }.distinct()

    /** Whether the habit is planned on this day (epoch day). */
    fun dueOn(day: Long): Boolean = when (schedule) {
        HabitSchedule.DAYS -> days.isEmpty() || java.time.LocalDate.ofEpochDay(day).dayOfWeek.value in days
        else -> true
    }

    fun dayLog(day: Long): HabitDay = log[day.toString()] ?: HabitDay()

    fun withDay(day: Long, d: HabitDay, keepDays: Int = 400): HabitData =
        copy(log = (log + (day.toString() to d)).filter { (k, v) -> (k.toLongOrNull() ?: 0) > day - keepDays && !v.isEmpty() })

    /** How many times a week it is meant to be done. */
    fun weekTarget(): Int = when (schedule) {
        HabitSchedule.DAYS -> days.size.takeIf { it > 0 } ?: 7
        HabitSchedule.WEEKLY -> perWeek.coerceIn(1, 7)
        else -> 7
    }

    fun skipped(): Set<Long> = log.filterValues { it.skipped }.keys.mapNotNull { it.toLongOrNull() }.toSet()
}

/** What happened on one day: how far the counter / timer got, a note, or a day skipped on purpose (keeps the streak). */
@Serializable
data class HabitDay(val count: Int = 0, val note: String = "", val skipped: Boolean = false) {
    fun isEmpty() = count == 0 && note.isBlank() && !skipped
}

object HabitType {
    const val CHECK = "CHECK"
    const val COUNT = "COUNT"
    const val TIMER = "TIMER"
}

object HabitSchedule {
    const val DAILY = "DAILY"
    const val DAYS = "DAYS"
    const val WEEKLY = "WEEKLY"
}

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

/**
 * The user's own entry in the medicine guide ([RecordKind.GUIDE]): a health tip (title, text in the body) or a
 * medicine (title = its name). Tips can come from anywhere: shared, copied, or filed from the Inbox.
 */
@Serializable
data class GuideEntryData(
    /** "TIP" or "MED". */
    val type: String = TIP,
    /** For a medicine: one of the guide's groups (pain, stomach…); for a tip: its own topic. */
    val group: String = "",
    val icon: String = "",
    val brands: String = "",
    val use: String = "",
    val how: String = "",
    val caution: String = "",
    val rx: Boolean = false,
    /** Where it came from (a web link), if any. */
    val source: String = "",
) {
    companion object {
        const val TIP = "TIP"
        const val MED = "MED"
    }
}

@Serializable
data class ProductData(
    val brand: String = "",
    val variant: String = "",
    val size: String = "",
    val unit: String = "PIECE",
    val barcode: String = "",
    /** The bazar shelf ([BazarList.Shelf] key) it is shown under, its usual counting unit ("কেজি") and an English name for search. */
    val shelf: String = "",
    val countUnit: String = "",
    val alias: String = "",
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

/**
 * One thing on the bazar list ("what we need"). [quantity] + [unit] say how much; [categoryId] is the finance category
 * it will be spent under; [source] says why it is on the list ([ShoppingSource]); [tripId] is set while a shopping
 * trip has taken it (so it does not show for another trip).
 */
@Serializable
data class ShoppingData(
    val productId: String? = null,
    val quantity: String = "1",
    val checked: Boolean = false,
    val unit: String = "",
    val categoryId: String? = null,
    val source: String = "",
    val urgent: Boolean = false,
    val note: String = "",
    val medRecordId: String? = null,
    val medName: String? = null,
    val tripId: String? = null,
    val expectedMinor: Long = 0,
)

/** Why a thing is on the bazar list. */
object ShoppingSource {
    const val MANUAL = ""
    const val MEDICINE = "medicine"
    const val STAPLE = "staple"
    const val FAMILY = "family"
}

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

    /**
     * Streak that understands the plan: days the habit isn't due and days skipped on purpose don't break it (and don't
     * count). Today not done yet doesn't break it either.
     */
    fun streak(days: Set<Long>, today: Long, data: HabitData): Int {
        if (data.schedule == HabitSchedule.WEEKLY && data.perWeek < 7) return weekStreak(days, today, data.perWeek)
        val skip = data.skipped()
        var d = today
        var n = 0
        var guard = 0
        while (guard++ < 800) {
            when {
                d in days -> n++
                d == today || d in skip || !data.dueOn(d) -> Unit
                else -> return n
            }
            d--
        }
        return n
    }

    /** Best run, by the same rules as [streak]. */
    fun best(days: Set<Long>, data: HabitData): Int {
        if (days.isEmpty()) return 0
        if (data.schedule == HabitSchedule.WEEKLY && data.perWeek < 7) return bestStreak(days)
        val skip = data.skipped()
        var best = 0
        var run = 0
        var d = days.min()
        val end = days.max()
        while (d <= end) {
            when {
                d in days -> { run++; best = maxOf(best, run) }
                d in skip || !data.dueOn(d) -> Unit
                else -> run = 0
            }
            d++
        }
        return best
    }

    /** Weeks in a row (this week counted once its target is met) that reached [perWeek] days. Weeks start on Saturday. */
    fun weekStreak(days: Set<Long>, today: Long, perWeek: Int): Int {
        val offset = (java.time.LocalDate.ofEpochDay(today).dayOfWeek.value + 1) % 7
        var start = today - offset
        var n = 0
        val thisWeek = days.count { it in start..today }
        if (thisWeek >= perWeek) n++
        start -= 7
        while (n < 200) {
            if (days.count { it in start..start + 6 } >= perWeek) n++ else break
            start -= 7
        }
        return n
    }

    /** Share of the plan met over the last [weeks] weeks (0..1), skipped days taken off the plan. */
    fun score(days: Set<Long>, today: Long, data: HabitData, weeks: Int = 4, since: Long? = null): Float {
        val from = maxOf(today - weeks * 7 + 1, minOf(since ?: Long.MIN_VALUE, days.minOrNull() ?: Long.MAX_VALUE))
        val done = days.count { it in from..today }
        val skip = data.skipped().count { it in from..today }
        val planned = if (data.schedule == HabitSchedule.WEEKLY) data.weekTarget() * weeks else (from..today).count { data.dueOn(it) }
        val target = (planned - skip).coerceAtLeast(1)
        return (done.toFloat() / target).coerceIn(0f, 1f)
    }

    /** Done days in each of the last [weeks] weeks (oldest first), for the weekly chart. */
    fun perWeek(days: Set<Long>, today: Long, weeks: Int = 8): List<Int> {
        val offset = (java.time.LocalDate.ofEpochDay(today).dayOfWeek.value + 1) % 7
        val start = today - offset
        return (weeks - 1 downTo 0).map { w -> val s = start - w * 7; days.count { it in s..s + 6 } }
    }

    /** Share of the target met over the last [weeks] weeks (0..1). */
    fun score(days: Set<Long>, today: Long, perWeek: Int, weeks: Int = 4): Float {
        val done = days.count { it in (today - weeks * 7 + 1)..today }
        val target = perWeek.coerceIn(1, 7) * weeks
        return (done.toFloat() / target).coerceIn(0f, 1f)
    }
}
