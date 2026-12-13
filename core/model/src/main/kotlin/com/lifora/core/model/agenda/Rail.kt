package com.lifora.core.model.agenda

/** A timeline entry's state: the next one to do, coming, done, missed, skipped, or just information. */
enum class RailStatus { NEXT, UPCOMING, DONE, MISSED, SKIPPED, INFO }

/** What [RailMath] needs to know about one entry. */
data class RailInput(val at: Long, val done: Boolean = false, val skipped: Boolean = false, val info: Boolean = false)

/**
 * The timeline's status rules, pure and unit tested: done / skipped stay so; a past entry not done is missed (after
 * [graceMs]); the first future (or still-in-grace) entry not done is NEXT; later ones are upcoming.
 */
object RailMath {
    fun statuses(items: List<RailInput>, now: Long, graceMs: Long = 0): List<RailStatus> {
        val nextIndex = items.indices.filter { i -> val e = items[i]; !e.info && !e.done && !e.skipped && e.at + graceMs >= now }.minByOrNull { items[it].at }
        return items.mapIndexed { i, e ->
            when {
                e.info -> RailStatus.INFO
                e.done -> RailStatus.DONE
                e.skipped -> RailStatus.SKIPPED
                i == nextIndex -> RailStatus.NEXT
                e.at + graceMs < now -> RailStatus.MISSED
                else -> RailStatus.UPCOMING
            }
        }
    }

    /** Where to scroll first: the NEXT entry, else the first one after now, else the last. */
    fun focusIndex(statuses: List<RailStatus>, times: List<Long>, now: Long): Int =
        statuses.indexOf(RailStatus.NEXT).takeIf { it >= 0 } ?: times.indexOfFirst { it >= now }.takeIf { it >= 0 } ?: (times.size - 1).coerceAtLeast(0)
}
