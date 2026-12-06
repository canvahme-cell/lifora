package com.lifora.core.model.finance

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A known money event in the coming days (bill, salary, loan coming back, loan to repay). */
data class PlannedMoney(val date: LocalDate, val amountMinor: Long, val label: String)

/** One day of the forecast: the balance at the end of [date]. */
data class ForecastDay(val date: LocalDate, val balance: Long, val events: List<PlannedMoney>)

data class Forecast(val days: List<ForecastDay>, val dailySpend: Long) {
    val lowest: ForecastDay? get() = days.minByOrNull { it.balance }
    /** The first day the money runs out (below zero), if it does. */
    val shortDay: ForecastDay? get() = days.firstOrNull { it.balance < 0 }
}

object Cashflow {
    /**
     * Balance day by day for [days] days: today's [cash], known [planned] money in (+) and out (−), and everyday
     * spending at the usual daily rate (from [pastSpend]: expenses of the last [lookbackDays] days that are not bills).
     */
    fun forecast(cash: Long, planned: List<PlannedMoney>, pastSpend: Long, lookbackDays: Int, today: LocalDate, days: Int = 30): Forecast {
        val daily = if (lookbackDays <= 0) 0 else pastSpend / lookbackDays
        var bal = cash
        val out = (1..days).map { i ->
            val d = today.plusDays(i.toLong())
            val ev = planned.filter { it.date == d }
            bal += ev.sumOf { it.amountMinor } - daily
            ForecastDay(d, bal, ev)
        }
        return Forecast(out, daily)
    }

    /** Dates a monthly / weekly / yearly bill falls on from [first] until [until]. */
    fun occurrences(first: LocalDate, rule: RepeatRule, every: Int, until: LocalDate): List<LocalDate> {
        val n = every.coerceAtLeast(1).toLong()
        val out = ArrayList<LocalDate>()
        var d = first
        var guard = 0
        while (!d.isAfter(until) && guard++ < 400) {
            out += d
            d = when (rule) {
                RepeatRule.DAILY -> d.plusDays(n)
                RepeatRule.WEEKLY -> d.plusWeeks(n)
                RepeatRule.MONTHLY -> d.plusMonths(n)
                RepeatRule.YEARLY -> d.plusYears(n)
            }
        }
        return out
    }
}

/** How a savings goal is doing against its date. */
data class GoalPace(val remaining: Long, val weeksLeft: Long, val perWeek: Long, val expectedNow: Long, val behind: Boolean)

object Goals {
    /** Needed per week to reach [target] by [deadline], and whether [current] is behind a straight line from [start]. */
    fun pace(target: Long, current: Long, start: LocalDate, deadline: LocalDate, today: LocalDate): GoalPace {
        val remaining = (target - current).coerceAtLeast(0)
        val daysLeft = ChronoUnit.DAYS.between(today, deadline).coerceAtLeast(0)
        val weeksLeft = ((daysLeft + 6) / 7).coerceAtLeast(1)
        val total = ChronoUnit.DAYS.between(start, deadline).coerceAtLeast(1)
        val passed = ChronoUnit.DAYS.between(start, today).coerceIn(0, total)
        val expected = target * passed / total
        return GoalPace(remaining, weeksLeft, remaining / weeksLeft, expected, remaining > 0 && current + target / 20 < expected)
    }
}
