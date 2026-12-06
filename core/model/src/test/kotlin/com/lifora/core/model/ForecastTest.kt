package com.lifora.core.model

import com.lifora.core.model.finance.Cashflow
import com.lifora.core.model.finance.Goals
import com.lifora.core.model.finance.PlannedMoney
import com.lifora.core.model.finance.RepeatRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ForecastTest {
    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun findsTheDayMoneyRunsOut() {
        val rent = PlannedMoney(today.plusDays(5), -1_500_000, "Rent")
        val salary = PlannedMoney(today.plusDays(20), 3_000_000, "Salary")
        val f = Cashflow.forecast(cash = 2_000_000, planned = listOf(rent, salary), pastSpend = 3_000_000, lookbackDays = 60, today = today)
        assertEquals(50_000L, f.dailySpend)
        assertEquals(today.plusDays(11), f.shortDay?.date)
        assertTrue(f.days.last().balance > f.lowest!!.balance)
        assertNull(Cashflow.forecast(10_000_000, emptyList(), 0, 30, today).shortDay)
    }

    @Test
    fun billDates() {
        assertEquals(3, Cashflow.occurrences(today, RepeatRule.MONTHLY, 1, today.plusDays(70)).size)
    }

    @Test
    fun goalPace() {
        val p = Goals.pace(target = 5_000_000, current = 1_000_000, start = today.minusDays(90), deadline = today.plusDays(90), today = today)
        assertTrue(p.behind)
        assertEquals(4_000_000L / 13, p.perWeek)
        assertFalse(Goals.pace(5_000_000, 3_000_000, today.minusDays(90), today.plusDays(90), today).behind)
    }
}
