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
import com.lifora.core.model.finance.isDueMove
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class ReportPeriod { THIS_MONTH, LAST_MONTH, THIS_YEAR, LAST_12_MONTHS }

data class TxnFilter(
    val businessId: String? = null,
    val accountId: String? = null,
    val query: String = "",
    val categoryId: String? = null,
    val personId: String? = null,
    val type: TxnType? = null,
    val minMinor: Long? = null,
    val maxMinor: Long? = null,
    /** Show loans and repayments too (they live in Dues; hidden here by default). */
    val showDues: Boolean = false,
) {
    /** How many of the extra filters (behind the Filters button) are on. */
    val extraCount: Int get() = listOfNotNull(accountId, categoryId, personId, type, minMinor, maxMinor).size
}

data class LedgerTotals(val receivableBase: Long, val payableBase: Long)

/** Money in / out of one account during the report period (transfers included). */
data class AccountFlow(val accountId: String, val inMinor: Long, val outMinor: Long)

data class ReportData(
    val previous: PeriodSummary = PeriodSummary(0, 0, 0, 0, 0),
    val cashFlow: List<AccountFlow> = emptyList(),
    val budgets: List<com.lifora.core.data.finance.BudgetUse> = emptyList(),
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
    /** Assets the user counts in net worth (gold, vehicles, gadgets...). */
    val assetsBase: Long = 0,
) {
    val netWorthBase: Long get() = FinanceMath.netWorth(catalog.totalCashBase, ledger.receivableBase, ledger.payableBase) + assetsBase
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
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    ledger: LedgerRepository,
    planning: com.lifora.core.data.finance.PlanningRepository,
    records: com.lifora.core.data.records.RecordRepository,
) : ViewModel() {

    /** Excel workbook of all money data, shared to any app. */
    fun exportXlsx(context: android.content.Context) {
        viewModelScope.launch {
            val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { writeFinanceXlsx(context, state.value, txns.allActive()) }
            runCatching { shareFile(context, file, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
        }
    }

    /** PDF report for the period chosen on the Reports tab. */
    fun exportPdf(context: android.content.Context, periodLabel: String, money: (Long) -> String) {
        viewModelScope.launch {
            val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { writeFinancePdf(context, state.value, txns.allActive(), periodLabel, money) }
            runCatching { shareFile(context, file, "application/pdf") }
        }
    }

    /** Writes every transaction to a CSV file (opens in Excel / Google Sheets) and shares it. */
    fun exportCsv(context: android.content.Context) {
        viewModelScope.launch {
            val cat = state.value.catalog
            val rows = txns.allActive()
            fun q(v: String?) = "\"" + v.orEmpty().replace("\"", "\"\"") + "\""
            fun acc(id: String?) = id?.let { cat.accountById[it] }?.let { it.name ?: it.systemKey }
            val csv = buildString {
                appendLine("date,type,amount,currency,account,to_account,business,to_business,category,person,note")
                rows.forEach { t ->
                    val digits = com.lifora.core.model.Currencies.byCode(t.currency).minorDigits
                    appendLine(
                        listOf(
                            q(java.time.Instant.ofEpochMilli(t.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()),
                            q(t.type.name),
                            java.math.BigDecimal.valueOf(t.amountMinor).movePointLeft(digits).toPlainString(),
                            q(t.currency), q(acc(t.accountId)), q(acc(t.toAccountId)),
                            q(t.businessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey }),
                            q(t.toBusinessUnitId?.let { cat.businessById[it] }?.let { it.name ?: it.systemKey }),
                            q(t.categoryId?.let { cat.categoryById[it] }?.let { it.name ?: it.systemKey }),
                            q(t.personId?.let { cat.personById[it]?.name }), q(t.description),
                        ).joinToString(","),
                    )
                }
            }
            val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
            val file = java.io.File(dir, "lifora-transactions.csv")
            file.writeText("\uFEFF" + csv) // BOM so Excel shows Bangla correctly
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private val month = MutableStateFlow(YearMonth.now())
    private val filter = MutableStateFlow(TxnFilter())
    private val period = MutableStateFlow(ReportPeriod.THIS_MONTH)
    private val reportBusiness = MutableStateFlow<String?>(null)

    /** This calendar month's transactions, for budgets. */
    private fun monthRowsForBudget() = YearMonth.now().range().let { (a, b) -> txns.observeRange(a, b) }

    private val monthRows = month.flatMapLatest { m -> m.range().let { (a, b) -> txns.observeRange(a, b) } }

    // Report rows: the chosen period, or the last 6 months for the trend chart, whichever starts earlier.
    private val reportRows = period.flatMapLatest { p ->
        val (from, to) = p.months()
        val length = (to.year - from.year) * 12L + (to.monthValue - from.monthValue) + 1
        val start = minOf(from.minusMonths(length), YearMonth.now().minusMonths(5))
        txns.observeRange(start.range().first, to.range().second)
    }

    val state: StateFlow<FinanceHomeState> = combine(
        finance.catalog,
        combine(month, filter, monthRows) { m, f, rows -> Triple(m, f, rows) },
        combine(ledger.dues, records.observeKind(com.lifora.core.model.records.RecordKind.ASSET)) { d, a -> d to a },
        combine(period, reportBusiness, planning.budgets, monthRowsForBudget()) { p, b, bs, cur -> Triple(p to b, bs, cur) },
        reportRows,
    ) { cat, (m, f, rows), (dues, assets), (pb, budgets, curMonth), repRows ->
        val (p, bu) = pb
        val filtered = rows.filter { t ->
            (f.businessId == null || t.businessUnitId == f.businessId || t.toBusinessUnitId == f.businessId) &&
                (f.accountId == null || t.accountId == f.accountId || t.toAccountId == f.accountId) &&
                (f.categoryId == null || t.categoryId == f.categoryId || t.categoryId?.let { c -> cat.categoryById[c]?.parentId } == f.categoryId) &&
                (f.personId == null || t.personId == f.personId) &&
                (f.type == null || t.type == f.type || (f.type == TxnType.TRANSFER && t.type.isTransfer)) &&
                (f.showDues || f.type != null || f.personId != null || !t.type.isDueMove) &&
                (f.minMinor == null || cat.base(t) >= f.minMinor) &&
                (f.maxMinor == null || cat.base(t) <= f.maxMinor) &&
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
            assetsBase = assets.sumOf { r ->
                val counted = runCatching { r.typed<com.lifora.core.model.records.AssetData>().countInNetWorth }.getOrDefault(true)
                if (counted) cat.toBase(r.amountMinor ?: 0, r.currency ?: "BDT") ?: 0 else 0
            },
            period = p,
            reportBusiness = bu,
            report = ReportData(
                summary = Reports.summary(scoped, bu) { cat.base(it) },
                byBusiness = Reports.byBusiness(inPeriod) { cat.base(it) },
                byCategory = Reports.byCategory(scoped, TxnType.EXPENSE, parentOf = { cat.topCategoryOf(it) }) { cat.base(it) },
                trend = trend,
                previous = run {
                    val len = (to.year - from.year) * 12L + (to.monthValue - from.monthValue) + 1
                    val ps = from.minusMonths(len).range().first
                    val pe = from.range().first
                    val prev = repRows.filter { it.occurredAt in ps until pe }
                    Reports.summary(if (bu == null) prev else prev.filter { it.businessUnitId == bu || it.toBusinessUnitId == bu }, bu) { cat.base(it) }
                },
                cashFlow = cat.accounts.filter { !it.account.archived }.mapNotNull { a ->
                    val effects = scoped.map { FinanceMath.accountEffect(it, a.account.id) }.filter { it != 0L }
                    if (effects.isEmpty()) null
                    else AccountFlow(a.account.id, effects.filter { it > 0 }.sum(), -effects.filter { it < 0 }.sum())
                },
                budgets = budgets.map { b ->
                    com.lifora.core.data.finance.BudgetUse(
                        b, com.lifora.core.data.finance.BudgetMath.spent(b, curMonth, { cat.topCategoryOf(it) }) { cat.base(it) },
                    )
                },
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
    fun setShowDues(on: Boolean) = filter.update { it.copy(showDues = on) }
    fun setQuery(q: String) = filter.update { it.copy(query = q) }
    fun setExtraFilters(f: TxnFilter) = filter.update { it.copy(accountId = f.accountId, categoryId = f.categoryId, personId = f.personId, type = f.type, minMinor = f.minMinor, maxMinor = f.maxMinor) }
    fun setPeriod(p: ReportPeriod) { period.value = p }
    fun setReportBusiness(id: String?) { reportBusiness.value = id }
}
