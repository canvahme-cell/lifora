package com.lifora.core.model.smart

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** A time of day at which the phone locks itself, on [days] (1 = Monday … 7 = Sunday; none = every day). */
@Serializable
data class LockTime(val id: String, val at: String, val days: Set<Int> = emptySet(), val on: Boolean = true)

/** When the phone locks itself: once at [timerAt], and at each of [times]. Locks up to [doneUntil] are done, moved or called off. */
@Serializable
data class PhoneLockPlan(val timerAt: Long? = null, val timerFrom: Long = 0, val times: List<LockTime> = emptyList(), val doneUntil: Long = 0) {

    data class Next(val at: Long, val timer: Boolean)

    /** The next lock; one that was missed by up to [LATE] still counts. */
    fun next(now: Long, zone: ZoneId): Next? {
        val after = maxOf(doneUntil, now - LATE)
        val timer = timerAt?.takeIf { it > now - LATE }?.let { Next(it, true) }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val set = times.filter { it.on }.mapNotNull { t ->
            val at = runCatching { LocalTime.parse(t.at) }.getOrNull() ?: return@mapNotNull null
            (-1L..7L).firstNotNullOfOrNull { d ->
                val day = today.plusDays(d)
                day.atTime(at).atZone(zone).toInstant().toEpochMilli().takeIf { (t.days.isEmpty() || day.dayOfWeek.value in t.days) && it > after }
            }
        }.minOrNull()?.let { Next(it, false) }
        return listOfNotNull(timer, set).minByOrNull { it.at }
    }

    fun start(now: Long, minutes: Int) = copy(timerAt = now + minutes * MINUTE, timerFrom = now)

    /** The lock at [n] happened or was called off. */
    fun done(n: Next) = if (n.timer) copy(timerAt = null) else copy(doneUntil = maxOf(doneUntil, n.at))

    /** The lock at [n], [minutes] later, just this once. */
    fun later(n: Next, now: Long, minutes: Int): PhoneLockPlan {
        val at = maxOf(n.at, now) + minutes * MINUTE
        // A set time becomes a timer for today only; one already running for sooner stays.
        return done(n).let { p -> p.copy(timerAt = p.timerAt?.let { minOf(it, at) } ?: at, timerFrom = if (n.timer) timerFrom else now) }
    }

    /** A time set or switched on now starts with its next turn, not one just past. */
    fun withTimes(list: List<LockTime>, now: Long) = copy(times = list.sortedBy { it.at }, doneUntil = maxOf(doneUntil, now))

    companion object {
        const val MINUTE = 60_000L

        /** A phone that was off or asleep at the time is not locked in the user's hands long after. */
        const val LATE = 5 * MINUTE
    }
}
