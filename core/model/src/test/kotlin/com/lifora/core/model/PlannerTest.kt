package com.lifora.core.model

import com.lifora.core.model.finance.Settle
import com.lifora.core.model.finance.SharedExpense
import com.lifora.core.model.records.DailyLog
import com.lifora.core.model.records.Priorities
import com.lifora.core.model.records.Quadrant
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PlannerTest {
    @Test
    fun matrixAndTopThree() {
        val now = 1_000_000_000_000L
        val soon = now + 3_600_000
        val a = Record("a", RecordKind.TASK, title = "urgent+important", dueAt = soon, priority = 2)
        val b = Record("b", RecordKind.TASK, title = "important", priority = 2)
        val c = Record("c", RecordKind.TASK, title = "urgent", dueAt = soon)
        val d = Record("d", RecordKind.TASK, title = "later")
        assertEquals(Quadrant.DO_NOW, Priorities.quadrant(a, now))
        assertEquals(Quadrant.PLAN, Priorities.quadrant(b, now))
        assertEquals(Quadrant.DELEGATE, Priorities.quadrant(c, now))
        assertEquals(listOf("a", "b", "c"), Priorities.topThree(listOf(d, c, b, a), now).map { it.id })
    }

    @Test
    fun streakAndCustomShares() {
        val t = LocalDate.of(2026, 12, 6)
        assertEquals(2, DailyLog.streak(mapOf(t to 5, t.minusDays(1) to 5, t.minusDays(2) to 3), 5, t))
        assertEquals(1, DailyLog.streak(mapOf(t to 2, t.minusDays(1) to 5), 5, t))
        val b = Settle.balances(listOf("A", "B"), listOf(SharedExpense("1", "A", 1000, "x", 0, shares = mapOf("A" to 300, "B" to 700))))
        assertEquals(mapOf("A" to 700L, "B" to -700L), b)
    }
}
