package com.lifora.core.model

import com.lifora.core.model.records.ClassSlot
import com.lifora.core.model.records.FestivalData
import com.lifora.core.model.records.FestivalLine
import com.lifora.core.model.records.FoodData
import com.lifora.core.model.records.FoodItem
import com.lifora.core.model.records.Rent
import com.lifora.core.model.records.SleepWaterData
import com.lifora.core.model.records.StudyData
import com.lifora.core.model.records.TenantData
import com.lifora.core.model.records.VehicleData
import com.lifora.core.model.records.VehicleEntry
import com.lifora.core.model.records.VehicleEntryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

class KitTest {
    @Test fun festival() {
        val d = FestivalData(10_000_00, listOf(FestivalLine("a", 6_000_00, 7_000_00), FestivalLine("b", 3_000_00, 4_000_00)))
        assertEquals(9_000_00, d.planned)
        assertEquals(-1_000_00, d.left)
    }

    @Test fun rentUnpaid() {
        val d = TenantData(paid = listOf("2026-10", "2026-12"))
        assertEquals(listOf(YearMonth.of(2026, 11)), Rent.unpaid(d, YearMonth.of(2026, 10), YearMonth.of(2026, 12)))
    }

    @Test fun mileage() {
        val d = VehicleData(entries = listOf(
            VehicleEntry(1, VehicleEntryKind.FUEL, 1000, 5.0), VehicleEntry(2, VehicleEntryKind.FUEL, 1200, 4.0),
            VehicleEntry(3, VehicleEntryKind.FUEL, 1400, 4.0), VehicleEntry(4, VehicleEntryKind.SERVICE, 1450),
        ))
        assertEquals(50.0, d.mileage()!!, 0.001)
        assertNull(VehicleData().mileage())
    }

    @Test fun nextClass() {
        val s = StudyData(listOf(ClassSlot(1, "09:00", "Math"), ClassSlot(3, "10:00", "Physics")))
        // Monday 2026-12-07 at 09:30: next is Wednesday's Physics.
        val (c, at) = s.nextClass(LocalDateTime.of(2026, 12, 7, 9, 30))!!
        assertEquals("Physics", c.subject)
        assertEquals(LocalDateTime.of(2026, 12, 9, 10, 0), at)
    }

    @Test fun sleepHours() {
        assertEquals(6.75, SleepWaterData.hours("23:30", "06:15")!!, 0.001)
        assertEquals(2.0, SleepWaterData.hours("13:00", "15:00")!!, 0.001)
    }

    @Test fun foodParse() {
        assertEquals(listOf(FoodItem("ভাত (১ প্লেট)", 340), FoodItem("Dal", 150)), FoodData.parse("- ভাত (১ প্লেট) | 340 kcal\nDal | about 150\nnonsense"))
    }

    @Test fun quran() {
        val d = com.lifora.core.model.records.QuranData(page = 600).read(10, java.time.LocalDate.of(2026, 12, 7))
        assertEquals(6, d.page)
        assertEquals(1, d.khatams)
        assertEquals(1, d.streak(java.time.LocalDate.of(2026, 12, 7)))
        assertEquals(1, com.lifora.core.model.records.QuranData(page = 21).para)
        assertEquals(2, com.lifora.core.model.records.QuranData(page = 22).para)
    }

    @Test fun meter() {
        val day = 86_400_000L
        val m = com.lifora.core.model.records.MeterData(readings = listOf(
            com.lifora.core.model.records.MeterReading(0, 1000.0), com.lifora.core.model.records.MeterReading(10 * day, 1050.0),
        ))
        assertEquals(5.0, m.perDay()!!, 0.001)
        assertEquals(50.0, m.monthly(java.time.ZoneOffset.UTC).first().second, 0.001)
    }
}
