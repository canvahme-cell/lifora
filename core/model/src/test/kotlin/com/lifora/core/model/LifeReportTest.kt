package com.lifora.core.model

import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.LifeReports
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class LifeReportTest {
    @Test
    fun countsTheMonth() {
        val m = YearMonth.of(2026, 11)
        val at = LocalDate.of(2026, 11, 10).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val r = LifeReports.build(
            m,
            listOf(
                Record("t1", RecordKind.TASK, title = "a", doneAt = at),
                Record("t2", RecordKind.TASK, title = "b", dueAt = at),
                Record("h", RecordKind.HABIT, title = "walk"),
                Record("n", RecordKind.IDEA, title = "x", createdAt = at),
            ),
            listOf(
                Transaction("1", TxnType.EXPENSE, 50000, "BDT", at, "c", categoryId = "food"),
                Transaction("2", TxnType.INCOME, 200000, "BDT", at, "c"),
            ),
            mapOf("h" to setOf(LocalDate.of(2026, 11, 1).toEpochDay(), LocalDate.of(2026, 11, 2).toEpochDay(), LocalDate.of(2026, 12, 1).toEpochDay())),
            ZoneOffset.UTC, { it.amountMinor },
        )
        assertEquals(50000L, r.spent)
        assertEquals(150000L, r.saved)
        assertEquals(50, r.taskRate)
        assertEquals(2, r.habitDays)
        assertEquals("food", r.topCategoryId)
        assertEquals(1, r.notes)
    }
}
