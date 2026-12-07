package com.lifora.core.model.records

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What a health record is. Each tab of Health makes its own kind, with only the fields that kind needs:
 * a prescription (doctor visit), one medicine, one test or report, or one vaccine. "Vitals" holds measurements.
 */
enum class HealthType { VISIT, MEDICINE, TEST, VACCINE, VITALS }

object HealthTypes {
    /** The type of a record; records made before the types are read from what they hold. */
    fun of(d: HealthData): HealthType {
        HealthType.entries.firstOrNull { it.name == d.type }?.let { return it }
        val visitText = d.symptoms.isNotBlank() || d.diagnosis.isNotBlank() || d.doctor.isNotBlank() || d.hospital.isNotBlank() || d.outcome.isNotBlank()
        return when {
            !visitText && d.vitals.isNotEmpty() && d.medicines.isEmpty() && d.tests.isEmpty() && d.vaccines.isEmpty() -> HealthType.VITALS
            !visitText && d.medicines.isNotEmpty() && d.tests.isEmpty() && d.vaccines.isEmpty() -> HealthType.MEDICINE
            else -> HealthType.VISIT
        }
    }

    fun of(r: Record): HealthType = of(runCatching { r.typed<HealthData>() }.getOrDefault(HealthData()))
}

/**
 * One dose answered from a reminder or the medicine page, kept as an ACTIVITY record tagged "medicine" (so it syncs,
 * backs up and shows in the timeline). [slot] is the reminder time ("08:00"); [skipped] when not taken on purpose.
 */
@Serializable
data class DoseLogData(
    val recordId: String = "",
    val medicine: String = "",
    val slot: String = "",
    val amount: Double = 0.0,
    val skipped: Boolean = false,
    /** The time the dose was planned for (the reminder), when known. */
    val scheduledAt: Long? = null,
)

/** One planned dose of a medicine: the day and the time of day. */
data class PlannedDose(val day: LocalDate, val slot: String, val amount: Double) {
    fun at(zone: ZoneId): Long = day.atTime(LocalTime.parse(slot)).atZone(zone).toInstant().toEpochMilli()
}

/** Everything the medicine page shows about a course: where it is, how regularly it was taken, and the stock. */
data class MedSummary(
    val startDay: LocalDate,
    val endDay: LocalDate?,
    /** Day of the course today (1-based), and how many days it has (null = no end). */
    val dayNumber: Int,
    val totalDays: Int?,
    /** Doses planned so far (up to now), taken, skipped, and planned but not answered (missed). */
    val dueSoFar: Int,
    val taken: Int,
    val skipped: Int,
    val missed: Int,
    /** Doses planned for the whole course (null = no end). */
    val plannedTotal: Int?,
    /** Units the whole course needs from today to the end (null = no end). */
    val unitsStillNeeded: Double?,
    /** Stock by the plan: the last count minus every planned dose since then (null = never counted). */
    val expectedStock: Double?,
    /** The day the stock runs out at the planned rate (null = not counted / no daily dose). */
    val runsOutOn: LocalDate?,
) {
    /** Taken out of the doses that were due so far, in percent (null before the first dose). */
    val adherence: Int? get() = dueSoFar.takeIf { it > 0 }?.let { (taken * 100 / it).coerceIn(0, 100) }
    val active: Boolean get() = endDay == null || !LocalDate.now().isAfter(endDay)
}

object MedCourse {
    /** A dose counts as missed once this long has passed without an answer. */
    const val GRACE_MS = 2 * 3_600_000L

    /** Times of day with a dose, and how much at each (falls back to 1 per reminder time). */
    fun slots(m: Medicine): List<Pair<String, Double>> {
        val amounts = m.amounts.filter { it > 0 }
        if (m.times.isNotEmpty()) return m.times.mapIndexed { i, t -> t to (amounts.getOrNull(i)?.takeIf { amounts.size == m.times.size } ?: amounts.firstOrNull() ?: 1.0) }
        val fromDose = Dose.times(m.amounts)
        return fromDose.mapIndexed { i, t -> t to (amounts.getOrNull(i) ?: 1.0) }
    }

    fun startDay(m: Medicine, recordStart: Long?, zone: ZoneId): LocalDate =
        (m.startAt ?: recordStart)?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: LocalDate.now(zone)

    fun endDay(m: Medicine, zone: ZoneId): LocalDate? = m.until?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

    /** Every planned dose from [from] to [to] (both days included), within the course. */
    fun planned(m: Medicine, recordStart: Long?, from: LocalDate, to: LocalDate, zone: ZoneId): List<PlannedDose> {
        val start = maxOf(from, startDay(m, recordStart, zone))
        val end = endDay(m, zone)?.let { minOf(it, to) } ?: to
        if (end.isBefore(start)) return emptyList()
        val s = slots(m)
        if (s.isEmpty()) return emptyList()
        val out = ArrayList<PlannedDose>()
        var d = start
        while (!d.isAfter(end)) {
            s.forEach { (t, a) -> if (runCatching { LocalTime.parse(t) }.isSuccess) out += PlannedDose(d, t, a) }
            d = d.plusDays(1)
            if (out.size > 5_000) break
        }
        return out
    }

    /** The answers (taken/skipped) logged for this medicine of this record. */
    fun logsFor(logs: List<Pair<Long, DoseLogData>>, recordId: String, name: String): List<Pair<Long, DoseLogData>> =
        logs.filter { (_, d) -> (d.recordId == recordId || d.recordId.isEmpty()) && d.medicine.equals(name, true) }

    fun summary(m: Medicine, recordStart: Long?, logs: List<Pair<Long, DoseLogData>>, now: Long, zone: ZoneId = ZoneId.systemDefault()): MedSummary {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = startDay(m, recordStart, zone)
        val end = endDay(m, zone)
        val all = if (end != null) planned(m, recordStart, start, end, zone) else emptyList()
        val soFar = planned(m, recordStart, start, minOf(today, end ?: today), zone).filter { it.at(zone) <= now }
        // Each planned dose is answered by a log on the same day for the same slot (or the nearest one that day).
        val byDay = logs.groupBy { (at, d) -> d.scheduledAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: Instant.ofEpochMilli(at).atZone(zone).toLocalDate() }
        var taken = 0
        var skipped = 0
        var missed = 0
        soFar.groupBy { it.day }.forEach { (day, doses) ->
            val answers = byDay[day].orEmpty()
            val t = answers.count { !it.second.skipped }
            val sk = answers.count { it.second.skipped }
            val counted = minOf(doses.size, t + sk)
            taken += minOf(t, doses.size)
            skipped += minOf(sk, doses.size - minOf(t, doses.size))
            val late = doses.count { it.at(zone) + GRACE_MS <= now }
            missed += (late - counted).coerceAtLeast(0)
        }
        val perDay = slots(m).sumOf { it.second }
        val expected = m.stockCounted?.let { c ->
            val countedAt = m.stockCountedAt ?: return@let null
            val since = planned(m, recordStart, Instant.ofEpochMilli(countedAt).atZone(zone).toLocalDate(), today, zone)
                .filter { it.at(zone) in (countedAt + 1)..now }
            (c - since.sumOf { it.amount }).coerceAtLeast(0.0)
        }
        val stockNow = m.stock ?: expected
        val runsOut = stockNow?.let { s -> perDay.takeIf { it > 0 }?.let { today.plusDays((s / it).toLong()) } }
        val needed = end?.let { e -> planned(m, recordStart, today, e, zone).filter { it.at(zone) > now }.sumOf { it.amount } }
        return MedSummary(
            startDay = start,
            endDay = end,
            dayNumber = (ChronoUnit.DAYS.between(start, today) + 1).toInt().coerceAtLeast(0),
            totalDays = end?.let { (ChronoUnit.DAYS.between(start, it) + 1).toInt() },
            dueSoFar = soFar.size,
            taken = taken,
            skipped = skipped,
            missed = missed,
            plannedTotal = end?.let { all.size },
            unitsStillNeeded = needed,
            expectedStock = expected,
            runsOutOn = runsOut,
        )
    }

    /** For a calendar: each day of the course so far → (taken, planned). */
    fun byDay(m: Medicine, recordStart: Long?, logs: List<Pair<Long, DoseLogData>>, now: Long, days: Int = 28, zone: ZoneId = ZoneId.systemDefault()): List<Triple<LocalDate, Int, Int>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val from = maxOf(startDay(m, recordStart, zone), today.minusDays(days.toLong() - 1))
        val plan = planned(m, recordStart, from, today, zone).groupBy { it.day }
        val got = logs.filter { !it.second.skipped }.groupBy { (at, d) -> Instant.ofEpochMilli(d.scheduledAt ?: at).atZone(zone).toLocalDate() }
        val out = ArrayList<Triple<LocalDate, Int, Int>>()
        var d = from
        while (!d.isAfter(today)) {
            out += Triple(d, got[d].orEmpty().size, plan[d].orEmpty().size)
            d = d.plusDays(1)
        }
        return out
    }
}
