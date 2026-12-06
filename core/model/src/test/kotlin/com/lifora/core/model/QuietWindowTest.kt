package com.lifora.core.model

import com.lifora.core.model.prayer.PrayerEvents
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class QuietWindowTest {
    private val jamaat = LocalDateTime.of(2026, 12, 7, 13, 30)
    private val w = PrayerEvents.quietWindows(listOf(jamaat))

    @Test fun insideIsHeldToTheEnd() {
        assertEquals(LocalDateTime.of(2026, 12, 7, 13, 45), PrayerEvents.heldUntil(LocalDateTime.of(2026, 12, 7, 13, 25), w))
        assertEquals(LocalDateTime.of(2026, 12, 7, 13, 45), PrayerEvents.heldUntil(LocalDateTime.of(2026, 12, 7, 13, 44), w))
    }

    @Test fun outsideStays() {
        val before = LocalDateTime.of(2026, 12, 7, 13, 24)
        assertEquals(before, PrayerEvents.heldUntil(before, w))
        val after = LocalDateTime.of(2026, 12, 7, 13, 45)
        assertEquals(after, PrayerEvents.heldUntil(after, w))
    }

    @Test fun slotClock() {
        // "+30" is minutes after the start, never hour 30 (this crashed the time picker).
        assertEquals(null, PrayerEvents.clock("+30"))
        assertEquals(null, PrayerEvents.clock("+45"))
        assertEquals(null, PrayerEvents.clock(""))
        assertEquals(null, PrayerEvents.clock("25:00"))
        assertEquals(java.time.LocalTime.of(13, 30), PrayerEvents.clock("13:30"))
        assertEquals(java.time.LocalTime.of(5, 5), PrayerEvents.clock("5:05"))
    }
}
