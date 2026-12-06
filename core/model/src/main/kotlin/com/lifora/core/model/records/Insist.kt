package com.lifora.core.model.records

/**
 * The "keep reminding" rule for important tasks and medicines: after a reminder, again every [everyMin] minutes until
 * the user acts; "later" (snooze) moves the next one to the chosen time, after which the repeats start again; after
 * [forMin] minutes without any answer it stops and counts as missed. Pure, unit tested.
 */
data class InsistState(val key: String, val title: String, val text: String, val startedAt: Long, val count: Int = 1, val alert: String = "")

object Insist {
    sealed interface Next {
        data class RemindAt(val at: Long) : Next
        data object Missed : Next
    }

    /** After a reminder was shown at [now] for [s]: when to remind again, or give up. */
    fun next(s: InsistState, now: Long, everyMin: Int, forMin: Int): Next {
        val end = s.startedAt + forMin * 60_000L
        val at = now + everyMin.coerceAtLeast(1) * 60_000L
        return if (at > end) Next.Missed else Next.RemindAt(at)
    }

    /** "Later": the repeats restart from the chosen time, with a fresh window. */
    fun snoozed(s: InsistState, until: Long): InsistState = s.copy(startedAt = until, count = 0)
}
