package com.lifora.core.model

import com.lifora.core.model.agenda.Agenda
import com.lifora.core.model.agenda.AgendaGroup
import com.lifora.core.model.agenda.AgendaItem
import com.lifora.core.model.agenda.AgendaKind
import com.lifora.core.model.agenda.AgendaRange
import com.lifora.core.model.agenda.AgendaStatus
import com.lifora.core.model.finance.BillEvents
import com.lifora.core.model.records.DoseLogData
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.HealthType
import com.lifora.core.model.records.HealthTypes
import com.lifora.core.model.records.MedCourse
import com.lifora.core.model.records.Medicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AgendaAndHealthTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun windowsLookForwardForComingAndBackForDone() {
        val now = at(LocalDate.of(2026, 12, 7), 10)
        val (a, b) = Agenda.window(AgendaRange.H6, AgendaStatus.UPCOMING, now, zone)
        assertEquals(now, a)
        assertEquals(now + 6 * 3_600_000L, b)
        val (c, d) = Agenda.window(AgendaRange.H12, AgendaStatus.DONE, now, zone)
        assertEquals(now - 12 * 3_600_000L, c)
        assertEquals(now, d)
        val (e, g) = Agenda.window(AgendaRange.CUSTOM, AgendaStatus.UPCOMING, now, zone, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 8))
        assertEquals(at(LocalDate.of(2026, 12, 8), 0), e)
        assertEquals(at(LocalDate.of(2026, 12, 11), 0) - 1, g)
    }

    @Test
    fun overdueItemsStayUnderMissedAndFiltersWork() {
        val now = at(LocalDate.of(2026, 12, 7), 10)
        val old = AgendaItem("t", AgendaKind.TASK, now - 5 * 86_400_000L, "Old", AgendaStatus.MISSED, open = true)
        val dose = AgendaItem("d", AgendaKind.MEDICINE, now - 5 * 86_400_000L, "Napa", AgendaStatus.MISSED)
        val soon = AgendaItem("s", AgendaKind.DUE_IN, now + 3_600_000L, "Karim", AgendaStatus.UPCOMING, amountMinor = 50_000, currency = "BDT")
        val (f, t) = Agenda.window(AgendaRange.H6, AgendaStatus.MISSED, now, zone)
        assertEquals(listOf("t"), Agenda.select(listOf(old, dose, soon), AgendaStatus.MISSED, f, t, emptySet()).map { it.key })
        val (f2, t2) = Agenda.window(AgendaRange.H6, AgendaStatus.UPCOMING, now, zone)
        assertEquals(listOf("s"), Agenda.select(listOf(old, dose, soon), AgendaStatus.UPCOMING, f2, t2, setOf(AgendaGroup.MONEY)).map { it.key })
        assertTrue(Agenda.select(listOf(soon), AgendaStatus.UPCOMING, f2, t2, setOf(AgendaGroup.HEALTH)).isEmpty())
        assertEquals(50_000L to 0L, Agenda.moneyTotals(listOf(soon), "BDT"))
    }

    @Test
    fun healthTypesAreReadFromOldRecords() {
        assertEquals(HealthType.MEDICINE, HealthTypes.of(HealthData(medicines = listOf(Medicine("Napa")))))
        assertEquals(HealthType.VISIT, HealthTypes.of(HealthData(doctor = "Dr. Rahman", medicines = listOf(Medicine("Napa")))))
        assertEquals(HealthType.TEST, HealthTypes.of(HealthData(type = "TEST")))
    }

    @Test
    fun courseCountsTakenMissedAndStock() {
        val start = LocalDate.of(2026, 12, 1)
        val m = Medicine(
            "Napa", amounts = listOf(1.0, 0.0, 1.0), times = listOf("08:00", "21:00"), remind = true,
            until = start.plusDays(6).atStartOfDay(zone).toInstant().toEpochMilli(),
            startAt = start.atStartOfDay(zone).toInstant().toEpochMilli(),
            stock = 6.0, stockCounted = 10.0, stockCountedAt = at(start, 7),
        )
        val now = at(start.plusDays(2), 12) // Dec 3, noon: doses due so far = 2 + 2 + 1 = 5
        val logs = listOf(
            at(start, 8, 5) to DoseLogData("r", "Napa", "08:00", 1.0, scheduledAt = at(start, 8)),
            at(start, 21, 2) to DoseLogData("r", "Napa", "21:00", 1.0, scheduledAt = at(start, 21)),
            at(start.plusDays(1), 8, 30) to DoseLogData("r", "Napa", "08:00", 1.0, scheduledAt = at(start.plusDays(1), 8)),
            at(start.plusDays(2), 9) to DoseLogData("r", "Napa", "08:00", 1.0, skipped = true, scheduledAt = at(start.plusDays(2), 8)),
        )
        val s = MedCourse.summary(m, null, logs, now, zone)
        assertEquals(3, s.dayNumber)
        assertEquals(7, s.totalDays)
        assertEquals(5, s.dueSoFar)
        assertEquals(3, s.taken)
        assertEquals(1, s.skipped)
        assertEquals(1, s.missed) // Dec 2, 21:00
        assertEquals(14, s.plannedTotal)
        assertEquals(5.0, s.expectedStock!!, 0.001) // counted 10 minus 5 planned since
        assertEquals(60, s.adherence)
    }

    @Test
    fun billPostponeToEndOfMonth() {
        val from = at(LocalDate.of(2026, 12, 10), 0)
        assertEquals(at(LocalDate.of(2026, 12, 31), 0), BillEvents.postpone(from, null, zone))
        assertEquals(at(LocalDate.of(2026, 12, 17), 0), BillEvents.postpone(from, 7, zone))
    }
}
