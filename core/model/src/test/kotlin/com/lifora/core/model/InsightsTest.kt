package com.lifora.core.model

import com.lifora.core.model.finance.Insight
import com.lifora.core.model.finance.Insights
import com.lifora.core.model.finance.Spend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InsightsTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test
    fun findsMonthlyPaymentsButNotKnownBills() {
        val net = (1..4L).map { Spend(120_000, "internet", "cash", "Internet bill Link3 ${it}", today.minusMonths(it).withDayOfMonth(5 + it.toInt() % 2)) }
        val noise = listOf(Spend(5_000, "food", "cash", "চা", today.minusDays(3)))
        val found = Insights.recurring(net + noise, emptyList(), today)
        assertEquals(1, found.size)
        assertEquals(120_000L, found.single().amountMinor)
        assertTrue(Insights.recurring(net, listOf("Internet Link3" to 120_000L), today).isEmpty())
    }

    @Test
    fun warnsAboutPaceAndUnusualSpending() {
        val pace = Insights.budgetPace(listOf(Insights.BudgetUse("b1", "food", limit = 1_000_000, spent = 700_000)), today)
        assertEquals(1, pace.size)
        assertTrue(pace.single().crossDay in 16..31)
        val past = (1..3L).map { Spend(500_000, "food", "cash", "বাজার", today.minusMonths(it)) }
        val now = listOf(Spend(900_000, "food", "cash", "বাজার", today.minusDays(1)))
        val u = Insights.unusual(past + now, today) { it }.single()
        assertEquals(80, u.percentMore)
    }

    @Test
    fun tellsLastMonthsStoryEarlyInTheMonth() {
        val d = LocalDate.of(2026, 12, 2)
        val s = listOf(Spend(300_000, "food", "c", "x", LocalDate.of(2026, 11, 10)), Spend(200_000, "food", "c", "y", LocalDate.of(2026, 10, 10)))
        val story = Insights.monthStory(s, d) { it }!!
        assertEquals(50, story.change)
        assertEquals("food", story.topCategoryId)
        assertEquals(null, Insights.monthStory(s, LocalDate.of(2026, 12, 20)) { it })
        assertTrue(Insights.compute(s, emptyList(), emptyList(), d, dismissed = setOf(story.key)).none { it is Insight.MonthStory })
    }
}
