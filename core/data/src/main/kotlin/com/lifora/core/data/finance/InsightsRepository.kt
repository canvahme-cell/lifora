package com.lifora.core.data.finance

import android.content.Context
import com.lifora.core.model.finance.Insight
import com.lifora.core.model.finance.Insights
import com.lifora.core.model.finance.Spend
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Home's money insights: bills paid every month, unusual spending, budget pace and last month's story.
 * Worked out on the phone from the user's own entries; nothing leaves it.
 */
@Singleton
class InsightsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val planning: PlanningRepository,
    private val cashflow: CashflowRepository,
    private val records: com.lifora.core.data.records.RecordRepository,
) {
    private val prefs = context.getSharedPreferences("insights", Context.MODE_PRIVATE)
    private val dismissed = MutableStateFlow(prefs.getStringSet("dismissed", emptySet()).orEmpty())
    private val zone = ZoneId.systemDefault()
    private fun since() = YearMonth.now(zone).minusMonths(7).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private val base: Flow<List<Insight>> = combine(
        txns.observeRange(since(), Long.MAX_VALUE), finance.catalog, planning.recurring, planning.budgets, dismissed,
    ) { list, cat, bills, budgets, gone ->
        val today = LocalDate.now(zone)
        val monthStart = YearMonth.from(today).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val spends = list.filter { it.type == TxnType.EXPENSE }.map { t ->
            Spend(cat.toBase(t.amountMinor, t.currency) ?: 0, t.categoryId, t.accountId, t.description, Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate())
        }
        val month = list.filter { it.occurredAt >= monthStart }
        val uses = budgets.map { b ->
            Insights.BudgetUse(b.id, b.categoryId, b.amountMinor, BudgetMath.spent(b, month, { cat.topCategoryOf(it) }) { cat.toBase(it.amountMinor, it.currency) ?: 0 })
        }
        Insights.compute(spends, uses, bills.map { it.name to it.amountMinor }, today, { cat.topCategoryOf(it) }, gone)
    }

    /** Money that may run short, and savings goals that fall behind, come first. */
    val insights: Flow<List<Insight>> = combine(base, cashflow.forecast, records.observeKind(com.lifora.core.model.records.RecordKind.GOAL), finance.catalog, dismissed) { list, f, goals, cat, gone ->
        val extra = ArrayList<Insight>()
        f.shortDay?.let { d ->
            extra += Insight.CashShort("cash:${YearMonth.from(d.date)}:${d.date.dayOfMonth / 7}", d.date, f.lowest?.balance ?: d.balance)
        }
        val today = LocalDate.now(zone)
        goals.forEach { g ->
            val data = runCatching { g.typed<com.lifora.core.model.records.GoalData>() }.getOrNull() ?: return@forEach
            if (!data.money) return@forEach
            val target = g.amountMinor ?: return@forEach
            val deadline = g.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: return@forEach
            val current = data.accountId?.let { id -> cat.accounts.firstOrNull { it.account.id == id }?.balanceMinor } ?: data.current
            val start = Instant.ofEpochMilli(g.createdAt).atZone(zone).toLocalDate()
            val p = com.lifora.core.model.finance.Goals.pace(target, current, start, deadline, today)
            if (p.behind && deadline.isAfter(today)) extra += Insight.GoalBehind("goal:${g.id}:${YearMonth.from(today)}", g.id, g.title, p.perWeek)
        }
        extra.filter { it.key !in gone } + list
    }

    suspend fun current(): List<Insight> = insights.first()

    fun dismiss(key: String) {
        val next = dismissed.value + key
        dismissed.value = next
        prefs.edit().putStringSet("dismissed", next).apply()
    }

    /** Keys already sent as a notification, so each is told once. */
    fun notified(key: String): Boolean = key in prefs.getStringSet("notified", emptySet()).orEmpty()

    fun markNotified(keys: Collection<String>) {
        prefs.edit().putStringSet("notified", (prefs.getStringSet("notified", emptySet()).orEmpty() + keys).toSet().let { s -> if (s.size > 200) s.toList().takeLast(200).toSet() else s }).apply()
    }
}
