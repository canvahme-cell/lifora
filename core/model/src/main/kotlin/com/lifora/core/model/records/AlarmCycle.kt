package com.lifora.core.model.records

/**
 * One alarm that is ringing or waiting to ring again. It rings for a few minutes ([quietAt]), rests, and rings again
 * after a gap, until the user answers it. Kept across restarts.
 */
data class Ringing(
    val id: Int,
    val key: String,
    val title: String,
    val text: String,
    val sound: String = "",
    /** When the current round started ringing. */
    val startedAt: Long,
    /** When the current round goes quiet (it rings again [AlarmCycle.nextRingAt] later). */
    val quietAt: Long,
    /** 1 for the first round, 2 for the first repeat… */
    val cycle: Int = 1,
)

/**
 * The rules for ringing alarms, pure and unit tested. Several alarms can ring at once: only the newest one that is
 * still in its ringing round makes sound, the others keep their own notification. Answering one stops only that one.
 * An alarm nobody answers is never lost: after its ringing time it rests for a gap and rings again.
 */
object AlarmCycle {
    /** [id] starts ringing at [now] (a new alarm, or the next round of one that was resting). Newest last. */
    fun ring(list: List<Ringing>, id: Int, key: String, title: String, text: String, sound: String, now: Long, ringMs: Long): List<Ringing> {
        val old = list.firstOrNull { it.id == id }
        val r = Ringing(
            id, key, title.ifBlank { old?.title.orEmpty() }, text.ifBlank { old?.text.orEmpty() }, sound.ifBlank { old?.sound.orEmpty() },
            startedAt = now, quietAt = now + ringMs.coerceAtLeast(1_000), cycle = (old?.cycle ?: 0) + 1,
        )
        return list.filter { it.id != id } + r
    }

    /** The user answered [id] (done, later or stop): it leaves the list, the others go on. */
    fun answer(list: List<Ringing>, id: Int): List<Ringing> = list.filter { it.id != id }

    /** The one that makes sound now: the newest one still in its ringing round. */
    fun sounding(list: List<Ringing>, now: Long): Ringing? = list.filter { now < it.quietAt }.maxByOrNull { it.startedAt }

    /** Alarms whose ringing round is over (they wait to ring again). */
    fun resting(list: List<Ringing>, now: Long): List<Ringing> = list.filter { now >= it.quietAt }

    /** When the next ringing round ends (to stop the sound then), or null when nothing is ringing. */
    fun nextQuiet(list: List<Ringing>, now: Long): Long? = list.map { it.quietAt }.filter { it > now }.minOrNull()

    /** When a resting alarm rings again: [gapMs] after its round went quiet, and never in the past. */
    fun nextRingAt(r: Ringing, gapMs: Long, now: Long): Long = maxOf(r.quietAt + gapMs.coerceAtLeast(60_000), now + 1_000)

    /** After a restart (the phone was off): every alarm still waiting rings again soon, none is dropped. */
    fun afterRestart(list: List<Ringing>, now: Long, gapMs: Long): List<Pair<Ringing, Long>> =
        list.map { r -> r to if (r.quietAt > now) now + 30_000 else nextRingAt(r, gapMs, now + 30_000) }
}
