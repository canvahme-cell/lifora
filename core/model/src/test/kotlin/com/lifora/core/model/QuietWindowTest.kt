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
}
