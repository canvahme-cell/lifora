package com.lifora.core.model.records

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The four boxes of the urgent / important matrix. */
enum class Quadrant { DO_NOW, PLAN, DELEGATE, LATER }

object Priorities {
    const val HIGH = 2

    fun urgent(t: Record, now: Long): Boolean = (t.dueAt ?: Long.MAX_VALUE) <= now + 48 * 3_600_000L

    fun important(t: Record): Boolean = t.priority >= HIGH || "important" in t.tags.map { it.lowercase() } ||
        runCatching { t.typed<TaskData>().insist }.getOrDefault(false)

    fun quadrant(t: Record, now: Long): Quadrant = when {
        urgent(t, now) && important(t) -> Quadrant.DO_NOW
        important(t) -> Quadrant.PLAN
        urgent(t, now) -> Quadrant.DELEGATE
        else -> Quadrant.LATER
    }

    /** Today's three: urgent-and-important first, then by due time and priority. */
    fun topThree(tasks: List<Record>, now: Long): List<Record> = tasks.filter { it.doneAt == null && it.status != "DONE" }
        .sortedWith(compareBy<Record> { quadrant(it, now).ordinal }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenByDescending { it.priority })
        .take(3)
}

/** Prayers and medicines ticked as done are kept as activity records with these tags. */
object DailyLog {
    const val PRAYER = "prayer"
    const val MEDICINE = "medicine"
    const val FOCUS = "focus"
    /** A missed prayer made up later (qaza), tagged with the prayer's name too. */
    const val QAZA = "qaza"

    /** Days in a row (ending today or yesterday) on which all [perDay] were done. */
    fun streak(doneByDay: Map<LocalDate, Int>, perDay: Int, today: LocalDate): Int {
        var d = if ((doneByDay[today] ?: 0) >= perDay) today else today.minusDays(1)
        var n = 0
        while ((doneByDay[d] ?: 0) >= perDay) { n++; d = d.minusDays(1) }
        return n
    }

    fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
