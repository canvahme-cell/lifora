package com.lifora.core.model

import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.PrayerTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class PrayerTimesTest {
    private fun near(expected: String, actual: java.time.LocalDateTime, minutes: Long = 4) {
        val diff = Duration.between(LocalTime.parse(expected), actual.toLocalTime()).toMinutes()
        assertTrue("expected $expected got ${actual.toLocalTime()}", kotlin.math.abs(diff) <= minutes)
    }

    @Test
    fun dhakaMatchesPublishedTimes() {
        // Dhaka, 5 December 2026 (Karachi angles, Hanafi Asr); published local tables give about these times.
        val t = PrayerTimes.forDay(LocalDate.of(2026, 12, 5), PrayerTimes.CITIES.first(), ZoneId.of("Asia/Dhaka"))
        near("05:04", t.getValue(Prayer.FAJR))
        near("06:24", t.getValue(Prayer.SUNRISE))
        near("11:51", t.getValue(Prayer.DHUHR))
        near("15:34", t.getValue(Prayer.ASR))
        near("17:12", t.getValue(Prayer.MAGHRIB))
        near("18:30", t.getValue(Prayer.ISHA))
        assertEquals(64, PrayerTimes.CITIES.size)
    }

    @Test
    fun hijriDate() {
        val (_, month, year) = PrayerTimes.hijri(LocalDate.of(2026, 12, 5))
        assertEquals(1448, year)
        assertTrue(month in 6..7)
    }
}
