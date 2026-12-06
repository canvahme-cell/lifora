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
) {
    private val prefs = context.getSharedPreferences("insights", Context.MODE_PRIVATE)
    private val dismissed = MutableStateFlow(prefs.getStringSet("dismissed", emptySet()).orEmpty())
    private val zone = ZoneId.systemDefault()
    private fun since() = YearMonth.now(zone).minusMonths(7).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val insights: Flow<List<Insight>> = combine(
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
