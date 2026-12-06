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
}
