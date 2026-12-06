package com.lifora.core.model.prayer

import java.time.LocalDateTime
import java.time.LocalTime

/**
 * When the azan or jamaat of a prayer is: "+15" = 15 minutes after the prayer time starts, "13:30" = that clock time,
 * "" = not set. Each mosque differs, so the user sets these.
 */
object PrayerEvents {
    fun at(start: LocalDateTime, slot: String): LocalDateTime? {
        val s = slot.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("+")) return s.drop(1).toLongOrNull()?.let { start.plusMinutes(it) }
        val t = runCatching { LocalTime.parse(s.padStart(5, '0')) }.getOrNull() ?: return null
        return start.toLocalDate().atTime(t)
    }

    /** The clock time of a fixed slot ("13:30"); null for "+30" (minutes after the start), "" or anything else. */
    fun clock(slot: String): LocalTime? {
        val s = slot.trim()
        if (!s.contains(':') || s.startsWith("+")) return null
        return runCatching { LocalTime.parse(s.padStart(5, '0')) }.getOrNull()
    }

    /**
     * The quiet time around each jamaat: from [before] minutes before it to [after] minutes after. Other alarms that
     * fall inside are held until the end, so nothing rings during the prayer.
     */
    fun quietWindows(jamaats: List<LocalDateTime>, before: Int = 5, after: Int = 15): List<ClosedRange<LocalDateTime>> =
        jamaats.map { it.minusMinutes(before.toLong())..it.plusMinutes(after.toLong()) }

    /** [at] itself, or the end of the quiet window it falls in (windows that touch are followed to the last one). */
    fun heldUntil(at: LocalDateTime, windows: List<ClosedRange<LocalDateTime>>): LocalDateTime {
        var t = at
        var moved = true
        while (moved) {
            moved = false
            windows.firstOrNull { t >= it.start && t < it.endInclusive }?.let { t = it.endInclusive; moved = true }
        }
        return t
    }

    /** Sensible starting points for Bangladesh mosques (the user changes them). */
    val DEFAULT_AZAN = mapOf(Prayer.FAJR to "+10", Prayer.DHUHR to "+15", Prayer.ASR to "+10", Prayer.MAGHRIB to "+0", Prayer.ISHA to "+15")
    val DEFAULT_JAMAAT = mapOf(Prayer.FAJR to "+30", Prayer.DHUHR to "+45", Prayer.ASR to "+25", Prayer.MAGHRIB to "+5", Prayer.ISHA to "+45")
}
