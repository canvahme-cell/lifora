package com.lifora.feature.life

import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class TimelineMathTest {
    @Test
    fun groupsADaysMoneyTasksAndNotes() {
        val day = LocalDate.of(2026, 12, 5)
        val at = day.atTime(10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val m = TimelineMath.build(
            YearMonth.of(2026, 12),
            listOf(
                Record("t", RecordKind.TASK, title = "Call bank", doneAt = at),
                Record("n", RecordKind.NOTE, title = "Idea", createdAt = at + 60_000),
                Record("o", RecordKind.NOTE, title = "Old", createdAt = day.minusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()),
            ),
            listOf(Transaction("x", TxnType.EXPENSE, 85000, "BDT", at - 60_000, "cash", description = "বাজার")),
            ZoneOffset.UTC,
        )
        assertEquals(listOf("x", "t", "n"), m.byDay[day]!!.map { it.id })
        assertEquals(1, m.byDay.size)
    }

    @Test
    fun nextIsTheFirstFutureEntryNotDone() {
        val now = 1_000_000L
        val items = listOf(
            com.lifora.core.model.agenda.RailInput(now - 3_000, done = true),
            com.lifora.core.model.agenda.RailInput(now - 2_000),
            com.lifora.core.model.agenda.RailInput(now - 1_000, skipped = true),
            com.lifora.core.model.agenda.RailInput(now + 1_000, done = true),
            com.lifora.core.model.agenda.RailInput(now + 2_000),
            com.lifora.core.model.agenda.RailInput(now + 3_000),
            com.lifora.core.model.agenda.RailInput(now + 500, info = true),
        )
        val s = com.lifora.core.model.agenda.RailMath.statuses(items, now)
        assertEquals(
            listOf(
                com.lifora.core.model.agenda.RailStatus.DONE, com.lifora.core.model.agenda.RailStatus.MISSED, com.lifora.core.model.agenda.RailStatus.SKIPPED,
                com.lifora.core.model.agenda.RailStatus.DONE, com.lifora.core.model.agenda.RailStatus.NEXT, com.lifora.core.model.agenda.RailStatus.UPCOMING,
                com.lifora.core.model.agenda.RailStatus.INFO,
            ),
            s,
        )
        assertEquals(4, com.lifora.core.model.agenda.RailMath.focusIndex(s, items.map { it.at }, now))
    }

    @Test
    fun graceKeepsAJustPassedDoseAsNext() {
        val now = 1_000_000L
        val s = com.lifora.core.model.agenda.RailMath.statuses(listOf(com.lifora.core.model.agenda.RailInput(now - 60_000), com.lifora.core.model.agenda.RailInput(now + 60_000)), now, graceMs = 120_000)
        assertEquals(listOf(com.lifora.core.model.agenda.RailStatus.NEXT, com.lifora.core.model.agenda.RailStatus.UPCOMING), s)
    }
}
