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

    /** Sensible starting points for Bangladesh mosques (the user changes them). */
    val DEFAULT_AZAN = mapOf(Prayer.FAJR to "+10", Prayer.DHUHR to "+15", Prayer.ASR to "+10", Prayer.MAGHRIB to "+0", Prayer.ISHA to "+15")
    val DEFAULT_JAMAAT = mapOf(Prayer.FAJR to "+30", Prayer.DHUHR to "+45", Prayer.ASR to "+25", Prayer.MAGHRIB to "+5", Prayer.ISHA to "+45")
}
