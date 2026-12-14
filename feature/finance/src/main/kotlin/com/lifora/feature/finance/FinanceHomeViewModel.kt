package com.lifora.feature.finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.inbox.InboxRepository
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
import kotlinx.coroutines.flow.map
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
    /** This month's loans and paybacks (base currency): money that went out of / came into accounts through Dues. */
    val dueOutMonth: Long = 0,
    val dueInMonth: Long = 0,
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
    bazar: com.lifora.core.data.records.BazarRepository,
    inbox: InboxRepository,
) : ViewModel() {
    /** Money read from SMS or a bKash / Nagad screen that is sitting in the Inbox, waiting to be added to Finance. */
    val pendingMoney: StateFlow<Int> = inbox.items
        .map { list -> list.count { it.text.trimStart().startsWith("💳 ") } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Bazar expenses → their trip receipt, so one receipt shows as one stacked card in Transactions. */
    val bazarGroups: StateFlow<Map<String, com.lifora.core.data.records.BazarRepository.TxnGroup>> =
        bazar.txnGroups.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())


    /** For each account: the businesses that use it (accounts are shared), most used first; null = common money. */
    val accountUse: StateFlow<Map<String, List<String?>>> = txns.observeRange(0, Long.MAX_VALUE).map { all ->
        val byAccount = HashMap<String, MutableList<com.lifora.core.model.finance.Transaction>>()
        all.forEach { t ->
            byAccount.getOrPut(t.accountId) { ArrayList() }.add(t)
            val to = t.toAccountId
            if (t.type.isTransfer && to != null && to != t.accountId) byAccount.getOrPut(to) { ArrayList() }.add(t)
        }
        byAccount.mapValues { (id, l) -> com.lifora.core.model.finance.FinanceMath.businessesUsing(id, l) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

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

    /**
     * A one-file web page of your money (balances, dues, every transaction with search) to open in any browser on a
     * computer. It is made on the phone and needs no server; it is a snapshot, not a live copy.
     */
    fun exportWeb(context: android.content.Context) {
        viewModelScope.launch {
            val s = state.value
            val cat = s.catalog
            val rows = txns.allActive().sortedByDescending { it.occurredAt }.take(5000)
            fun esc(v: String?) = v.orEmpty().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
            fun money(minor: Long, cur: String = cat.baseCurrency): String {
                val d = com.lifora.core.model.Currencies.byCode(cur).minorDigits
                return com.lifora.core.model.Currencies.byCode(cur).symbol + " " + java.text.NumberFormat.getNumberInstance(java.util.Locale.ENGLISH).apply { maximumFractionDigits = d; minimumFractionDigits = 0 }.format(java.math.BigDecimal.valueOf(minor).movePointLeft(d))
            }
            fun name(n: String?, key: String?) = n?.takeIf { it.isNotBlank() } ?: key.orEmpty()
            val zone = ZoneId.systemDefault()
            val html = buildString {
                append("<!DOCTYPE html><html lang=\"bn\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Lifora</title><style>")
                append("body{font-family:system-ui,'Noto Sans Bengali',sans-serif;margin:0;background:#f5f6fb;color:#1e1b4b}header{background:linear-gradient(120deg,#6366f1,#9333ea,#db2777);color:#fff;padding:24px}")
                append("main{max-width:1000px;margin:auto;padding:16px}section{background:#fff;border-radius:16px;padding:16px;margin:12px 0;box-shadow:0 1px 4px #0001}")
                append("table{width:100%;border-collapse:collapse;font-size:14px}td,th{padding:6px 8px;border-bottom:1px solid #eee;text-align:left}td.n{text-align:right;white-space:nowrap}.in{color:#059669}.out{color:#dc2626}")
                append("input{width:100%;padding:10px;border-radius:10px;border:1px solid #ccd;font-size:15px;box-sizing:border-box}small{color:#667}</style></head><body>")
                append("<header><h1>Lifora</h1><small style=\"color:#fff\">").append(esc(java.time.LocalDateTime.now().toString().take(16).replace('T', ' '))).append(" · snapshot from the phone</small></header><main>")
                append("<section><h2>Accounts</h2><table>")
                cat.accounts.filter { !it.account.archived }.forEach { a -> append("<tr><td>").append(esc(name(a.account.name, a.account.systemKey))).append("</td><td class=n>").append(esc(money(a.balanceMinor, a.account.currency))).append("</td></tr>") }
                append("<tr><th>Total</th><th class=n>").append(esc(money(cat.totalCashBase))).append("</th></tr></table></section>")
                val open = s.dues.filter { !it.settled }
                if (open.isNotEmpty()) {
                    append("<section><h2>Dues</h2><table>")
                    open.forEach { d ->
                        val rec = d.due.direction == com.lifora.core.model.finance.DueDirection.RECEIVABLE
                        append("<tr><td>").append(esc(cat.personById[d.due.personId]?.name)).append("</td><td>").append(if (rec) "owes you" else "you owe").append("</td><td class=\"n ").append(if (rec) "in" else "out").append("\">").append(esc(money(d.remainingMinor, d.due.currency))).append("</td></tr>")
                    }
                    append("</table></section>")
                }
                append("<section><h2>Transactions</h2><input id=q placeholder=\"Search / খুঁজুন\" oninput=\"f()\"><table id=t><tr><th>Date</th><th>Details</th><th>Category</th><th>Account</th><th class=n>Amount</th></tr>")
                rows.forEach { t ->
                    val sign = when (t.type) {
                        com.lifora.core.model.finance.TxnType.INCOME, com.lifora.core.model.finance.TxnType.LOAN_TAKEN, com.lifora.core.model.finance.TxnType.REPAYMENT_RECEIVED, com.lifora.core.model.finance.TxnType.ADJUST_IN -> "in"
                        com.lifora.core.model.finance.TxnType.TRANSFER, com.lifora.core.model.finance.TxnType.BUSINESS_TRANSFER -> ""
                        else -> "out"
                    }
                    append("<tr><td>").append(java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()).append("</td><td>").append(esc(t.description.ifBlank { t.type.name.lowercase() }))
                        .append("</td><td>").append(esc(t.categoryId?.let { cat.categoryById[it] }?.let { name(it.name, it.systemKey) }))
                        .append("</td><td>").append(esc(cat.accountById[t.accountId]?.let { name(it.name, it.systemKey) }))
                        .append("</td><td class=\"n ").append(sign).append("\">").append(esc(money(t.amountMinor, t.currency))).append("</td></tr>")
                }
                append("</table></section><small>Made by the Lifora app on your phone. This page is a copy; changes here are not saved.</small></main>")
                append("<script>function f(){var q=document.getElementById('q').value.toLowerCase();document.querySelectorAll('#t tr').forEach(function(r,i){if(i)r.style.display=r.textContent.toLowerCase().indexOf(q)>=0?'':'none'})}</script></body></html>")
            }
            val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
            val file = java.io.File(dir, "lifora-web.html")
            file.writeText(html)
            runCatching { shareFile(context, file, "text/html") }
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
            dueOutMonth = rows.filter { it.type.isDueMove && !it.type.isInflow }.sumOf { cat.base(it) },
            dueInMonth = rows.filter { it.type.isDueMove && it.type.isInflow }.sumOf { cat.base(it) },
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
