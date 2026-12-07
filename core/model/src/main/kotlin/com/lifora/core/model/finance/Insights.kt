package com.lifora.core.model.finance

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.ceil

/** One spending entry in the base currency, as the insights see it. */
data class Spend(val amountMinor: Long, val categoryId: String?, val accountId: String, val text: String, val date: LocalDate)

/** Something worth telling the user about their money. Worked out on the phone, no AI. */
sealed interface Insight {
    /** Stable for the month, so a dismissed or already-notified insight is not shown again. */
    val key: String

    /** Paid about the same every month: offer to make it a bill. */
    data class RecurringFound(
        override val key: String, val name: String, val amountMinor: Long, val dayOfMonth: Int,
        val categoryId: String?, val accountId: String, val months: Int,
    ) : Insight

    /** A category is well above its usual monthly spend. */
    data class Unusual(override val key: String, val categoryId: String, val thisMonth: Long, val usual: Long) : Insight {
        val percentMore: Int get() = if (usual <= 0) 100 else ((thisMonth - usual) * 100 / usual).toInt()
    }

    /** At this pace a budget will run out before the month ends. */
    data class BudgetPace(override val key: String, val categoryId: String?, val spent: Long, val limit: Long, val projected: Long, val crossDay: Int) : Insight

    /** At the usual pace the money runs out on [date] (lowest [lowest]); see the forecast. */
    data class CashShort(override val key: String, val date: LocalDate, val lowest: Long) : Insight

    /** A savings goal is behind: about [perWeek] a week is needed to reach it in time. */
    data class GoalBehind(override val key: String, val goalId: String, val name: String, val perWeek: Long) : Insight

    /** Last month in one line: total, change from the month before, biggest category. */
    data class MonthStory(
        override val key: String, val month: YearMonth, val total: Long, val previous: Long, val topCategoryId: String?, val topAmount: Long,
    ) : Insight {
        val change: Int? get() = if (previous <= 0) null else ((total - previous) * 100 / previous).toInt()
    }
}

object Insights {
    /** Budget as the pace check needs it: [spent] so far this month. */
    data class BudgetUse(val id: String, val categoryId: String?, val limit: Long, val spent: Long)

    /**
     * [spends] should cover the last ~7 months of expenses. [knownBills] are names and amounts of bills that already
     * exist, so they are not suggested again. [topOf] maps a category to its top category.
     */
    fun compute(
        spends: List<Spend>,
        budgets: List<BudgetUse>,
        knownBills: List<Pair<String, Long>>,
        today: LocalDate,
        topOf: (String) -> String? = { it },
        dismissed: Set<String> = emptySet(),
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        out += budgetPace(budgets, today)
        out += unusual(spends, today, topOf)
        out += recurring(spends, knownBills, today)
        monthStory(spends, today, topOf)?.let { out += it }
        return out.filter { it.key !in dismissed }
    }

    fun budgetPace(budgets: List<BudgetUse>, today: LocalDate): List<Insight.BudgetPace> {
        val day = today.dayOfMonth
        val days = today.lengthOfMonth()
        if (day < 5) return emptyList()
        return budgets.mapNotNull { b ->
            if (b.limit <= 0 || b.spent <= 0 || b.spent >= b.limit) return@mapNotNull null
            val projected = b.spent * days / day
            if (projected <= b.limit * 105 / 100) return@mapNotNull null
            val perDay = b.spent.toDouble() / day
            val cross = ceil(b.limit / perDay).toInt().coerceIn(day + 1, days)
            Insight.BudgetPace("pace:${b.id}:${YearMonth.from(today)}", b.categoryId, b.spent, b.limit, projected, cross)
        }
    }

    fun unusual(spends: List<Spend>, today: LocalDate, topOf: (String) -> String?): List<Insight.Unusual> {
        val ym = YearMonth.from(today)
        if (today.dayOfMonth < 7) return emptyList()
        val byCat = spends.filter { it.categoryId != null }.groupBy { topOf(it.categoryId!!) ?: it.categoryId }
        return byCat.mapNotNull { (cat, list) ->
            val now = list.filter { YearMonth.from(it.date) == ym }.sumOf { it.amountMinor }
            val past = (1..3).map { m -> list.filter { YearMonth.from(it.date) == ym.minusMonths(m.toLong()) }.sumOf { it.amountMinor } }
            val months = past.count { it > 0 }
            if (months < 2 || cat == null) return@mapNotNull null
            val usual = past.sum() / months
            // At least half again as much as usual, and a real amount (৳1,000+).
            if (now >= usual * 3 / 2 && now - usual >= 100_000) Insight.Unusual("unusual:$cat:$ym", cat, now, usual) else null
        }.sortedByDescending { it.thisMonth - it.usual }.take(2)
    }

    /** A short, comparable name for a payment: first words without numbers. */
    fun phrase(text: String): String = text.lowercase()
        .replace(Regex("""[\d০-৯৳.,:/#()\-]+"""), " ")
        .replace(Regex("""\b(tk|bdt|taka|টাকা|paid|payment|bill|দিলাম|দিয়েছি)\b"""), " ")
        .split(Regex("""\s+""")).filter { it.length >= 2 }.take(3).joinToString(" ")

    fun recurring(spends: List<Spend>, knownBills: List<Pair<String, Long>>, today: LocalDate): List<Insight.RecurringFound> {
        val since = YearMonth.from(today).minusMonths(6)
        val recent = spends.filter { !YearMonth.from(it.date).isBefore(since) }
        val known = knownBills.map { phrase(it.first) to it.second }
        return recent.groupBy { phrase(it.text) to it.categoryId }
            .filter { (k, _) -> k.first.isNotEmpty() }
            .mapNotNull { (k, list) ->
                val perMonth = list.groupBy { YearMonth.from(it.date) }.mapValues { (_, l) -> l.maxBy { it.amountMinor } }
                if (perMonth.size < 3) return@mapNotNull null
                val amounts = perMonth.values.map { it.amountMinor }.sorted()
                val median = amounts[amounts.size / 2]
                if (median <= 0 || amounts.any { abs(it - median) * 100 > median * 15 }) return@mapNotNull null
                val days = perMonth.values.map { it.date.dayOfMonth }
                if (days.max() - days.min() > 6) return@mapNotNull null
                if (known.any { (n, a) -> n == k.first || (abs(a - median) * 100 <= median * 10 && n.split(' ').any { it in k.first.split(' ') }) }) return@mapNotNull null
                val last = perMonth.values.maxBy { it.date }
                Insight.RecurringFound(
                    "recurring:${k.first}:${k.second}", last.text.lines().first().take(40).trim(), median, days.sorted()[days.size / 2],
                    k.second, last.accountId, perMonth.size,
                )
            }.sortedByDescending { it.amountMinor }.take(3)
    }

    fun monthStory(spends: List<Spend>, today: LocalDate, topOf: (String) -> String?): Insight.MonthStory? {
        val last = YearMonth.from(today).minusMonths(1)
        // Shown in the first week of the month.
        if (today.dayOfMonth > 7) return null
        val inLast = spends.filter { YearMonth.from(it.date) == last }
        if (inLast.isEmpty()) return null
        val prev = spends.filter { YearMonth.from(it.date) == last.minusMonths(1) }.sumOf { it.amountMinor }
        val top = inLast.filter { it.categoryId != null }.groupBy { topOf(it.categoryId!!) ?: it.categoryId }
            .mapValues { (_, l) -> l.sumOf { it.amountMinor } }.maxByOrNull { it.value }
        return Insight.MonthStory("story:$last", last, inLast.sumOf { it.amountMinor }, prev, top?.key, top?.value ?: 0)
    }
}

/**
 * How much can still be spent today to stay inside the month's overall budget: what is left of the budget before
 * today, shared over the days left (today included), minus what was already spent today. Negative = over.
 */
object DailyAllowance {
    fun today(budgetMinor: Long, spentBeforeTodayMinor: Long, spentTodayMinor: Long, daysLeftInclToday: Int): Long {
        val days = daysLeftInclToday.coerceAtLeast(1)
        val perDay = (budgetMinor - spentBeforeTodayMinor) / days
        return perDay - spentTodayMinor
    }
}
