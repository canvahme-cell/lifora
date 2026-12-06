package com.lifora.core.model.records

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** The small everyday tools (Tools section). A KIT record's `status` holds the tool's name. */
enum class KitTool { FESTIVAL, RENT, VEHICLE, STUDY, SLEEP_WATER, LENT, FOOD, QURAN, DOCTOR, METER, SHOP_SPEND }

// ---- Festival budget (Eid, Puja, weddings…): record title = the occasion, dueAt = its date.
@Serializable
data class FestivalLine(val name: String, val plannedMinor: Long = 0, val spentMinor: Long = 0)

@Serializable
data class FestivalData(val budgetMinor: Long = 0, val lines: List<FestivalLine> = emptyList()) {
    val planned: Long get() = lines.sumOf { it.plannedMinor }
    val spent: Long get() = lines.sumOf { it.spentMinor }
    /** Budget left after what is already spent (negative = over). */
    val left: Long get() = budgetMinor - spent

    companion object {
        /** A ready list for Eid in Bangladesh; amounts are left for you. */
        val EID = listOf("জামাকাপড়", "সালামি / ঈদি", "খাবার ও বাজার", "যাতায়াত / বাড়ি যাওয়া", "উপহার", "কুরবানি / যাকাত-ফিতরা", "অন্যান্য")
    }
}

// ---- Rent & tenants: one record per tenant; title = tenant name, amountMinor = monthly rent.
@Serializable
data class TenantData(
    val unit: String = "",
    val phone: String = "",
    /** Day of the month the rent is due (1–28). */
    val dueDay: Int = 5,
    val advanceMinor: Long = 0,
    /** Months paid, as "2026-12". */
    val paid: List<String> = emptyList(),
    /** The monthly reminder task, if one was made. */
    val taskId: String = "",
)

object Rent {
    fun key(ym: YearMonth) = "%04d-%02d".format(ym.year, ym.monthValue)

    /** Months from [from] up to [now] (inclusive) that are not paid yet. */
    fun unpaid(d: TenantData, from: YearMonth, now: YearMonth): List<YearMonth> =
        generateSequence(from) { it.plusMonths(1) }.takeWhile { !it.isAfter(now) }.filter { key(it) !in d.paid }.toList()
}

// ---- Car / bike log: one record per vehicle; title = its name.
@Serializable
enum class VehicleEntryKind { FUEL, SERVICE, OTHER }

@Serializable
data class VehicleEntry(val at: Long, val kind: VehicleEntryKind = VehicleEntryKind.FUEL, val odometer: Long = 0, val liters: Double = 0.0, val costMinor: Long = 0, val note: String = "")

@Serializable
data class VehicleData(val bike: Boolean = true, val entries: List<VehicleEntry> = emptyList(), val nextServiceKm: Long = 0, val nextServiceAt: Long? = null) {
    /** Km per litre over full tanks: distance between the first and last fuel entries ÷ litres filled after the first. */
    fun mileage(): Double? {
        val fuel = entries.filter { it.kind == VehicleEntryKind.FUEL && it.odometer > 0 }.sortedBy { it.odometer }
        if (fuel.size < 2) return null
        val km = fuel.last().odometer - fuel.first().odometer
        val litres = fuel.drop(1).sumOf { it.liters }
        return if (km <= 0 || litres <= 0) null else km / litres
    }
    val lastOdometer: Long get() = entries.maxOfOrNull { it.odometer } ?: 0
    fun spentSince(since: Long): Long = entries.filter { it.at >= since }.sumOf { it.costMinor }
}

// ---- Student mode: one record; class routine and exams.
@Serializable
data class ClassSlot(val day: Int, val time: String, val subject: String, val room: String = "")

@Serializable
data class Exam(val subject: String, val at: Long, val note: String = "")

@Serializable
data class StudyData(val routine: List<ClassSlot> = emptyList(), val exams: List<Exam> = emptyList()) {
    /** The next class from [now] within a week, or null. */
    fun nextClass(now: LocalDateTime): Pair<ClassSlot, LocalDateTime>? = routine.mapNotNull { c ->
        val t = runCatching { LocalTime.parse(c.time) }.getOrNull() ?: return@mapNotNull null
        val day = DayOfWeek.of(c.day.coerceIn(1, 7))
        var date = now.toLocalDate()
        while (date.dayOfWeek != day) date = date.plusDays(1)
        var at = date.atTime(t)
        if (at.isBefore(now)) at = at.plusWeeks(1)
        c to at
    }.minByOrNull { it.second }
}

// ---- Sleep & water: one record; one row per day.
@Serializable
data class DayHealth(val date: String, val sleptAt: String = "", val wokeAt: String = "", val glasses: Int = 0)

@Serializable
data class SleepWaterData(val days: List<DayHealth> = emptyList(), val glassGoal: Int = 8, val sleepGoalHours: Double = 7.5) {
    fun day(d: LocalDate): DayHealth = days.firstOrNull { it.date == d.toString() } ?: DayHealth(d.toString())
    fun with(day: DayHealth): SleepWaterData = copy(days = (days.filter { it.date != day.date } + day).sortedBy { it.date }.takeLast(400))

    companion object {
        /** Hours slept from bedtime to wake time ("23:30" → "06:15" = 6.75), or null. */
        fun hours(sleptAt: String, wokeAt: String): Double? {
            val a = runCatching { LocalTime.parse(sleptAt) }.getOrNull() ?: return null
            val b = runCatching { LocalTime.parse(wokeAt) }.getOrNull() ?: return null
            var m = Duration.between(a, b).toMinutes()
            if (m <= 0) m += 24 * 60
            return m / 60.0
        }
    }
}

// ---- Lent items: one record per item; title = the thing, startAt = lent on, dueAt = return by, doneAt = returned.
@Serializable
data class LentData(val person: String = "", val personId: String = "", val phone: String = "", val taskId: String = "")

// ---- Food & calories: one record per meal; startAt = when, amountMinor unused.
@Serializable
data class FoodItem(val name: String, val kcal: Int = 0)

@Serializable
data class FoodData(val items: List<FoodItem> = emptyList(), val byAi: Boolean = false) {
    val kcal: Int get() = items.sumOf { it.kcal }

    companion object {
        /** Reads the AI's reply: one item per line, "name | kcal". */
        fun parse(reply: String): List<FoodItem> = reply.lines().mapNotNull { l ->
            val parts = l.trim().trimStart('-', '•', '*').split('|', '—', ':').map { it.trim() }
            if (parts.size < 2) return@mapNotNull null
            val kcal = Regex("""\d+""").find(parts.last())?.value?.toIntOrNull() ?: return@mapNotNull null
            parts.first().takeIf { it.isNotBlank() }?.let { FoodItem(it, kcal) }
        }
    }
}

// ---- Quran & hadith: one record. Pages read per day (Mushaf of 604 pages), the page you are on, hadith read.
@Serializable
data class HadithRead(val book: String, val count: Int, val date: String)

@Serializable
data class QuranData(
    /** "2026-12-06" → pages read that day. */
    val pages: Map<String, Int> = emptyMap(),
    /** The page to start from next time (1–604). */
    val page: Int = 1,
    val khatams: Int = 0,
    val goal: Int = 4,
    val hadith: List<HadithRead> = emptyList(),
) {
    /** Adds [n] pages read on [day]; passing page 604 counts a khatam and starts again at 1. */
    fun read(n: Int, day: LocalDate): QuranData {
        if (n <= 0) return this
        var p = page + n
        var k = khatams
        while (p > TOTAL) { p -= TOTAL; k++ }
        val key = day.toString()
        return copy(pages = pages + (key to (pages[key] ?: 0) + n), page = p, khatams = k)
    }

    /** Para (juz) of the current page: 20 pages a para, as in the common Bangladeshi mushaf. */
    val para: Int get() = ((page - 2).coerceAtLeast(0) / 20 + 1).coerceIn(1, 30)

    /** Days in a row (ending today or yesterday) with any reading. */
    fun streak(today: LocalDate): Int {
        var d = if ((pages[today.toString()] ?: 0) > 0) today else today.minusDays(1)
        var n = 0
        while ((pages[d.toString()] ?: 0) > 0) { n++; d = d.minusDays(1) }
        return n
    }

    companion object { const val TOTAL = 604 }
}

// ---- Doctor appointments: one record each; title = doctor, startAt = when, personId-free "for" text.
@Serializable
data class AppointmentData(
    val forWhom: String = "",
    val place: String = "",
    val serial: String = "",
    val feeMinor: Long = 0,
    val phone: String = "",
    val note: String = "",
    val taskIds: List<String> = emptyList(),
)

// ---- Electricity meters: one record per meter; title = its name.
@Serializable
data class MeterReading(val at: Long, val kwh: Double = 0.0, val rechargeMinor: Long = 0, val note: String = "")

@Serializable
data class MeterData(
    val prepaid: Boolean = true,
    val number: String = "",
    /** Taka per unit (kWh) used for estimates; the bill's slabs vary, so this is the user's own average. */
    val ratePerUnit: Double = 8.0,
    val readings: List<MeterReading> = emptyList(),
) {
    private val sorted get() = readings.filter { it.kwh > 0 }.sortedBy { it.at }

    /** Units used per day between the first and last readings (cumulative meter), or null. */
    fun perDay(): Double? {
        val r = sorted
        if (r.size < 2) return null
        val days = (r.last().at - r.first().at) / 86_400_000.0
        val used = r.last().kwh - r.first().kwh
        return if (days < 0.5 || used <= 0) null else used / days
    }

    /** Units used in each month (from consecutive readings, spread by day), newest first. */
    fun monthly(zone: java.time.ZoneId): List<Pair<YearMonth, Double>> {
        val r = sorted
        val out = LinkedHashMap<YearMonth, Double>()
        r.zipWithNext().forEach { (a, b) ->
            val used = b.kwh - a.kwh
            if (used <= 0) return@forEach
            val ym = YearMonth.from(java.time.Instant.ofEpochMilli(b.at).atZone(zone))
            out[ym] = (out[ym] ?: 0.0) + used
        }
        return out.entries.map { it.key to it.value }.sortedByDescending { it.first }
    }

    val recharged: Long get() = readings.sumOf { it.rechargeMinor }
}
