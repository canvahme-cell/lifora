package com.lifora.core.model.prayer

import java.time.LocalDate
import java.time.LocalDateTime

/** How quiet the phone is, from loud to quietest. A higher one is "quieter". */
enum class QuietLevel { NORMAL, VIBRATE, SILENT, DND }

/** The time around one prayer when the phone is kept quiet. [id] is "<PRAYER>:<date>", e.g. "ISHA:2026-12-13". */
data class ModeWindow(val id: String, val prayer: Prayer, val start: LocalDateTime, val end: LocalDateTime)

/**
 * When the phone is kept quiet for prayer, pure and unit tested. With a jamaat time: from [before] minutes before
 * the jamaat to [after] minutes after it. Without one: from the prayer's start for [fallbackMinutes]. Friday's
 * Dhuhr uses the Jumu'ah time given as its jamaat. Windows that overlap or touch become one.
 */
object PhoneModeWindows {
    fun forDay(
        date: LocalDate,
        starts: Map<Prayer, LocalDateTime>,
        jamaats: Map<Prayer, LocalDateTime?>,
        before: Int,
        after: Int,
        fallbackMinutes: Int,
    ): List<ModeWindow> = starts.entries.filter { it.key != Prayer.SUNRISE }.map { (p, start) ->
        val j = jamaats[p]
        if (j != null) ModeWindow("${p.name}:$date", p, j.minusMinutes(before.coerceAtLeast(0).toLong()), j.plusMinutes(after.coerceAtLeast(1).toLong()))
        else ModeWindow("${p.name}:$date", p, start, start.plusMinutes(fallbackMinutes.coerceAtLeast(1).toLong()))
    }.let(::merge)

    /** Overlapping or touching windows become one, keeping the first one's id and prayer. */
    fun merge(list: List<ModeWindow>): List<ModeWindow> {
        val out = ArrayList<ModeWindow>()
        list.sortedBy { it.start }.forEach { w ->
            val last = out.lastOrNull()
            if (last != null && !w.start.isAfter(last.end)) out[out.size - 1] = last.copy(end = maxOf(last.end, w.end))
            else out += w
        }
        return out
    }
}

/** What happened in one window: the mode was put on (and is on), it ended, or putting the phone back failed. */
enum class ModePhase { ACTIVE, DONE, FAILED }

/** Kept on the phone for the last few windows. [end] is the window's end when the mode went on. */
data class ModeRecord(val windowId: String, val phase: ModePhase, val applied: QuietLevel, val appliedAt: Long, val end: Long)

/** A window in epoch milliseconds, for [PhoneModeState.decide]. */
data class ModeSpan(val id: String, val start: Long, val end: Long)

/**
 * The phone-mode rules the user set, pure and unit tested:
 * 1. Once at the start of a window: the chosen mode goes on, unless the phone is already quieter (then it stays so).
 * 2. Once at the end: the phone goes back to general (ringer on, nothing blocked), whatever it was before.
 * 3. Nothing else: between prayers the phone is left as the user set it.
 * When the end is noticed late (the app was stopped or the phone was off), the phone goes back to general only if it
 * is still in the mode Lifora put on; if the user changed it meanwhile, it is left alone. Turning the setting off in
 * the middle still ends the window that is on properly.
 */
object PhoneModeState {
    /** How late the end may be noticed and still count as on time. */
    const val GRACE_MS = 2 * 60_000L

    sealed interface Action {
        data class ApplyMode(val windowId: String, val level: QuietLevel, val end: Long) : Action
        data class SetGeneral(val windowId: String) : Action
        data class MarkDone(val windowId: String) : Action
        data object None : Action
    }

    fun quieter(a: QuietLevel, b: QuietLevel): QuietLevel = if (a.ordinal >= b.ordinal) a else b

    fun decide(now: Long, windows: List<ModeSpan>, stored: List<ModeRecord>, current: QuietLevel, chosen: QuietLevel?, settingsOn: Boolean): Action {
        // A window that is on (or whose end failed): end it when its time is over.
        stored.firstOrNull { it.phase == ModePhase.ACTIVE || it.phase == ModePhase.FAILED }?.let { r ->
            val end = windows.firstOrNull { it.id == r.windowId }?.end ?: r.end
            if (now < end && r.phase == ModePhase.ACTIVE) return Action.None
            val onTime = now - end <= GRACE_MS && r.phase == ModePhase.ACTIVE
            return if (onTime || current == r.applied) Action.SetGeneral(r.windowId) else Action.MarkDone(r.windowId)
        }
        val known = stored.map { it.windowId }.toSet()
        val inside = windows.firstOrNull { now >= it.start && now < it.end }
        if (inside != null && inside.id !in known) {
            return if (settingsOn && chosen != null) Action.ApplyMode(inside.id, quieter(current, chosen), inside.end) else Action.None
        }
        // A whole window passed while nothing ran (phone off): nothing to undo, only noted.
        windows.filter { it.end <= now }.maxByOrNull { it.end }?.takeIf { it.id !in known }?.let { return Action.MarkDone(it.id) }
        return Action.None
    }

    /** The records after [action] ran; [ok] is false when Android refused to change the mode. Keeps the last three ended. */
    fun after(stored: List<ModeRecord>, action: Action, now: Long, ok: Boolean, appliedNow: QuietLevel): List<ModeRecord> {
        val next = when (action) {
            is Action.ApplyMode -> stored.filter { it.windowId != action.windowId } + ModeRecord(action.windowId, ModePhase.ACTIVE, appliedNow, now, action.end)
            is Action.SetGeneral -> stored.map { if (it.windowId == action.windowId) it.copy(phase = if (ok) ModePhase.DONE else ModePhase.FAILED) else it }
            is Action.MarkDone -> {
                val r = stored.firstOrNull { it.windowId == action.windowId }
                if (r != null) stored.map { if (it.windowId == action.windowId) it.copy(phase = ModePhase.DONE) else it }
                else stored + ModeRecord(action.windowId, ModePhase.DONE, QuietLevel.NORMAL, now, now)
            }
            Action.None -> stored
        }
        // A window still on (or still to be put back) is never dropped.
        val open = next.filter { it.phase != ModePhase.DONE }
        return (next.filter { it.phase == ModePhase.DONE }.sortedBy { it.appliedAt }.takeLast(3) + open).sortedBy { it.appliedAt }
    }
}
