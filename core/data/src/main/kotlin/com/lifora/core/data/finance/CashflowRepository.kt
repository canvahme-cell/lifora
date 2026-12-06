package com.lifora.core.data.finance

import com.lifora.core.model.finance.Cashflow
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Forecast
import com.lifora.core.model.finance.PlannedMoney
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The next 30 days of money: today's cash, bills and income that repeat, loans due to come back or to be repaid, and
 * everyday spending at the usual rate. Worked out on the phone.
 */
@Singleton
class CashflowRepository @Inject constructor(
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val planning: PlanningRepository,
    private val ledger: LedgerRepository,
) {
    private val zone = ZoneId.systemDefault()

    val forecast: Flow<Forecast> = combine(
        finance.catalog, planning.recurring, ledger.dues,
        txns.observeRange(System.currentTimeMillis() - LOOKBACK * 86_400_000L, Long.MAX_VALUE),
    ) { cat, bills, dues, recent ->
        val today = LocalDate.now(zone)
        val until = today.plusDays(DAYS.toLong())
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val planned = ArrayList<PlannedMoney>()
        bills.filter { !it.paused && (it.type == TxnType.EXPENSE || it.type == TxnType.INCOME) }.forEach { b ->
            val sign = if (b.type == TxnType.INCOME) 1 else -1
            val amount = (cat.toBase(b.amountMinor, b.currency) ?: 0) * sign
            Cashflow.occurrences(day(b.nextDueAt), b.rule, b.intervalN, until).filter { it.isAfter(today) }.forEach { d ->
                if (b.endAt == null || !d.isAfter(day(b.endAt!!))) planned += PlannedMoney(d, amount, b.name)
            }
        }
        dues.filter { !it.settled && it.due.dueAt != null }.forEach { s ->
            val d = day(s.due.dueAt!!)
            if (d.isAfter(today) && !d.isAfter(until)) {
                val sign = if (s.due.direction == DueDirection.RECEIVABLE) 1 else -1
                val who = cat.personById[s.due.personId]?.name ?: ""
                planned += PlannedMoney(d, (cat.toBase(s.remainingMinor, s.due.currency) ?: 0) * sign, who)
            }
        }
        // Everyday spending: expenses of the last 60 days, less what the bills above take each month.
        val spent = recent.filter { it.type == TxnType.EXPENSE }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        val monthlyBills = bills.filter { !it.paused && it.type == TxnType.EXPENSE }.sumOf { b ->
            val base = cat.toBase(b.amountMinor, b.currency) ?: 0
            when (b.rule) {
                com.lifora.core.model.finance.RepeatRule.DAILY -> base * 30 / b.intervalN.coerceAtLeast(1)
                com.lifora.core.model.finance.RepeatRule.WEEKLY -> base * 4 / b.intervalN.coerceAtLeast(1)
                com.lifora.core.model.finance.RepeatRule.MONTHLY -> base / b.intervalN.coerceAtLeast(1)
                com.lifora.core.model.finance.RepeatRule.YEARLY -> base / 12 / b.intervalN.coerceAtLeast(1)
            }
        }
        val everyday = (spent - monthlyBills * LOOKBACK / 30).coerceAtLeast(0)
        Cashflow.forecast(cat.totalCashBase, planned.sortedBy { it.date }, everyday, LOOKBACK, today, DAYS)
    }

    suspend fun current(): Forecast = forecast.first()

    companion object {
        const val DAYS = 30
        const val LOOKBACK = 60
    }
}
