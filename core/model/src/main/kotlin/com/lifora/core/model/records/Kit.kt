package com.lifora.core.model.records

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** The small everyday tools (Tools section). A KIT record's `status` holds the tool's name. */
enum class KitTool { FESTIVAL, RENT, VEHICLE, STUDY, SLEEP_WATER, LENT, FOOD }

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
