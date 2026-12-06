package com.lifora.core.model

import com.lifora.core.model.finance.IslamicCalendar
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class IslamicCalendarTest {
    @Test
    fun hawlIsAboutALunarYear() {
        val start = LocalDate.of(2026, 1, 10)
        val days = ChronoUnit.DAYS.between(start, IslamicCalendar.zakatDue(start))
        assertTrue(days in 353..356)
    }

    @Test
    fun nextRamadanIsWithinAYear() {
        val today = LocalDate.of(2026, 12, 6)
        val r = IslamicCalendar.ramadanStart(today)
        assertTrue(!r.isBefore(today) && ChronoUnit.DAYS.between(today, r) < 360)
        assertTrue(IslamicCalendar.inRamadan(r))
    }
}
