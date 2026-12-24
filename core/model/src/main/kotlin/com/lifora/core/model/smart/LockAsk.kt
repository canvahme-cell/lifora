package com.lifora.core.model.smart

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * What was asked of the phone's own lock: after [minutes] (0 = now), once at [time] (on [day], else the next time the
 * clock shows it), or [regular]ly at [time] on [days] (1 = Monday … 7 = Sunday; none = every day). With [off] a lock is
 * called off instead: the next one, or with [regular] the set times themselves; [time] tells which, when it was said.
 */
data class LockAsk(
    val minutes: Int? = null,
    val day: LocalDate? = null,
    val time: LocalTime? = null,
    val regular: Boolean = false,
    val days: Set<Int> = emptySet(),
    val off: Boolean = false,
) {
    /** The moment of a lock that comes once; null when it is not said or already past. */
    fun once(now: Long, zone: ZoneId): Long? {
        if (off || regular) return null
        minutes?.let { m -> return (now + m * PhoneLockPlan.MINUTE).takeIf { m in 0..MOST } }
        val t = time ?: return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(d: LocalDate) = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
        return if (day != null) at(day).takeIf { it > now } else at(today).takeIf { it > now } ?: at(today.plusDays(1))
    }

    /** "time" while it is not known when to lock. */
    fun missing(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String? =
        "time".takeIf { !off && if (regular) time == null else once(now, zone) == null }

    companion object {
        /** A week. */
        const val MOST = 7 * 24 * 60

        /** The number of a day by its English name ("FRIDAY", "fri"). */
        fun dayOf(name: String): Int? = name.trim().uppercase().takeIf { it.length >= 3 }?.let { n -> DayOfWeek.entries.firstOrNull { it.name.startsWith(n) }?.value }
    }
}

/** The plan with [ask] carried out; the same plan when there is nothing to call off. [id] is for a new set time. */
fun PhoneLockPlan.with(ask: LockAsk, now: Long, zone: ZoneId, id: String): PhoneLockPlan {
    val at = ask.time?.let { "%02d:%02d".format(java.util.Locale.ROOT, it.hour, it.minute) }
    if (ask.off && ask.regular) {
        return copy(timerAt = timerAt.takeIf { at != null }, times = times.map { if (at == null || it.at == at) it.copy(on = false) else it })
    }
    if (ask.off) {
        val timer = timerAt?.takeIf { it > now }
        val timerClock = timer?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime().withSecond(0).withNano(0) }
        if (ask.time == null || ask.time == timerClock) next(now, zone)?.takeIf { ask.time == null || it.timer }?.let { return done(it) }
        val set = copy(timerAt = null).next(now, zone)?.takeIf { n -> ask.time == null || Instant.ofEpochMilli(n.at).atZone(zone).toLocalTime() == ask.time } ?: return this
        return done(set)
    }
    if (ask.regular) {
        val t = at ?: return this
        val same = times.firstOrNull { it.at == t && it.days == ask.days }
        return withTimes(if (same != null) times.map { if (it == same) it.copy(on = true) else it } else times + LockTime(id, t, ask.days), now)
    }
    val moment = ask.once(now, zone) ?: return this
    return copy(timerAt = moment, timerFrom = now)
}

/** The locks that are set, in words for the AI. */
fun PhoneLockPlan.describe(now: Long, zone: ZoneId): String {
    val timer = timerAt?.takeIf { it > now }?.let { "one-time lock at " + Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString().take(16).replace('T', ' ') }
    val set = times.map { t -> "${t.at} " + (if (t.days.isEmpty()) "every day" else t.days.sorted().joinToString("+") { DayOfWeek.of(it).name }) + if (t.on) "" else " (switched off)" }
    return (listOfNotNull(timer) + set).joinToString("; ").ifEmpty { "none" }
}
