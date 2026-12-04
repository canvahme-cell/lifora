package com.lifora.feature.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.model.finance.BusinessTotal
import com.lifora.core.model.finance.CategoryTotal
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.PeriodSummary
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class ReportPeriod { THIS_MONTH, LAST_MONTH, THIS_YEAR, LAST_12_MONTHS }

data class TxnFilter(
    val businessId: String? = null,
    val accountId: String? = null,
    val query: String = "",
)

data class LedgerTotals(val receivableBase: Long, val payableBase: Long)

data class ReportData(
    val summary: PeriodSummary = PeriodSummary(0, 0, 0, 0, 0),
    val byBusiness: List<BusinessTotal> = emptyList(),
    val byCategory: List<CategoryTotal> = emptyList(),
    val trend: List<Pair<YearMonth, PeriodSummary>> = emptyList(),
)

data class FinanceHomeState(
    val catalog: FinanceCatalog = FinanceCatalog(),
    val month: YearMonth = YearMonth.now(),
    val filter: TxnFilter = TxnFilter(),
    val monthTxns: List<Transaction> = emptyList(),
    val monthSummary: PeriodSummary = PeriodSummary(0, 0, 0, 0, 0),
    val dues: List<DueState> = emptyList(),
    val ledger: LedgerTotals = LedgerTotals(0, 0),
    val period: ReportPeriod = ReportPeriod.THIS_MONTH,
    val reportBusiness: String? = null,
    val report: ReportData = ReportData(),
) {
    val netWorthBase: Long get() = FinanceMath.netWorth(catalog.totalCashBase, ledger.receivableBase, ledger.payableBase)
}

internal fun YearMonth.range(zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
    atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

internal fun ReportPeriod.months(now: YearMonth = YearMonth.now()): Pair<YearMonth, YearMonth> = when (this) {
    ReportPeriod.THIS_MONTH -> now to now
    ReportPeriod.LAST_MONTH -> now.minusMonths(1) to now.minusMonths(1)
    ReportPeriod.THIS_YEAR -> YearMonth.of(now.year, 1) to now
    ReportPeriod.LAST_12_MONTHS -> now.minusMonths(11) to now
}

/** Converts a transaction amount to the base currency (unknown currencies count as 0). */
internal fun FinanceCatalog.base(t: Transaction): Long = toBase(t.amountMinor, t.currency) ?: 0

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FinanceHomeViewModel @Inject constructor(
    finance: FinanceRepository,
    private val txns: TransactionRepository,
    ledger: LedgerRepository,
) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())
    private val filter = MutableStateFlow(TxnFilter())
    private val period = MutableStateFlow(ReportPeriod.THIS_MONTH)
    private val reportBusiness = MutableStateFlow<String?>(null)

    private val monthRows = month.flatMapLatest { m -> m.range().let { (a, b) -> txns.observeRange(a, b) } }

    // Report rows: the chosen period, or the last 6 months for the trend chart, whichever starts earlier.
    private val reportRows = period.flatMapLatest { p ->
        val (from, to) = p.months()
        val start = minOf(from, YearMonth.now().minusMonths(5))
        txns.observeRange(start.range().first, to.range().second)
    }

    val state: StateFlow<FinanceHomeState> = combine(
        finance.catalog,
        combine(month, filter, monthRows) { m, f, rows -> Triple(m, f, rows) },
        ledger.dues,
        combine(period, reportBusiness) { p, b -> p to b },
        reportRows,
    ) { cat, (m, f, rows), dues, (p, bu), repRows ->
        val filtered = rows.filter { t ->
            (f.businessId == null || t.businessUnitId == f.businessId || t.toBusinessUnitId == f.businessId) &&
                (f.accountId == null || t.accountId == f.accountId || t.toAccountId == f.accountId) &&
                (f.query.isBlank() || matches(t, f.query, cat))
        }
        val receivable = dues.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
        val payable = dues.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }

        val (from, to) = p.months()
        val (a, b) = from.range().first to to.range().second
        val inPeriod = repRows.filter { it.occurredAt in a until b }
        val scoped = if (bu == null) inPeriod else inPeriod.filter { it.businessUnitId == bu || it.toBusinessUnitId == bu }
        val trend = (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }.map { ym ->
            val (s, e) = ym.range()
            ym to Reports.summary(repRows.filter { it.occurredAt in s until e }, bu) { cat.base(it) }
        }
        FinanceHomeState(
            catalog = cat,
            month = m,
            filter = f,
            monthTxns = filtered,
            monthSummary = Reports.summary(filtered.filter { f.businessId == null || it.businessUnitId == f.businessId }) { cat.base(it) },
            dues = dues,
            ledger = LedgerTotals(receivable, payable),
            period = p,
            reportBusiness = bu,
            report = ReportData(
                summary = Reports.summary(scoped, bu) { cat.base(it) },
                byBusiness = Reports.byBusiness(inPeriod) { cat.base(it) },
                byCategory = Reports.byCategory(scoped, TxnType.EXPENSE, parentOf = { cat.topCategoryOf(it) }) { cat.base(it) },
                trend = trend,
            ),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FinanceHomeState())

    private fun matches(t: Transaction, q: String, cat: FinanceCatalog): Boolean {
        val needle = q.trim().lowercase()
        val parts = listOfNotNull(
            t.description,
            t.personId?.let { cat.personById[it]?.name },
            t.categoryId?.let { cat.categoryById[it]?.name },
            t.categoryId?.let { cat.categoryById[it]?.systemKey },
            (t.amountMinor / 100).toString(),
        )
        return parts.any { it.lowercase().contains(needle) }
    }

    fun prevMonth() = month.update { it.minusMonths(1) }
    fun nextMonth() = month.update { it.plusMonths(1) }
    fun setBusinessFilter(id: String?) = filter.update { it.copy(businessId = id) }
    fun setAccountFilter(id: String?) = filter.update { it.copy(accountId = id) }
    fun setQuery(q: String) = filter.update { it.copy(query = q) }
    fun setPeriod(p: ReportPeriod) { period.value = p }
    fun setReportBusiness(id: String?) { reportBusiness.value = id }
}
