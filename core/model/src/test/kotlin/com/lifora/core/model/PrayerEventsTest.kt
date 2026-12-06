package com.lifora.core.model

import com.lifora.core.model.prayer.PrayerEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class PrayerEventsTest {
    @Test
    fun offsetsAndFixedTimes() {
        val start = LocalDateTime.of(2026, 12, 6, 12, 5)
        assertEquals(LocalDateTime.of(2026, 12, 6, 12, 20), PrayerEvents.at(start, "+15"))
        assertEquals(LocalDateTime.of(2026, 12, 6, 13, 30), PrayerEvents.at(start, "13:30"))
        assertEquals(LocalDateTime.of(2026, 12, 6, 5, 40), PrayerEvents.at(start, "5:40"))
        assertNull(PrayerEvents.at(start, ""))
        assertNull(PrayerEvents.at(start, "abc"))
    }
}
