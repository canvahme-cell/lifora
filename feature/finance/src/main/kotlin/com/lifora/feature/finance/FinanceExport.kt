package com.lifora.feature.finance

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.lifora.core.common.Xlsx
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun FinanceCatalog.accountName(id: String?) = id?.let { accountById[it] }?.let { it.name ?: it.systemKey }.orEmpty()
private fun FinanceCatalog.businessName(id: String?) = id?.let { businessById[it] }?.let { it.name ?: it.systemKey }.orEmpty()
private fun FinanceCatalog.categoryName(id: String?) = id?.let { categoryById[it] }?.let { it.name ?: it.systemKey }.orEmpty()
private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toString()
private fun amount(minor: Long, currency: String): BigDecimal = BigDecimal.valueOf(minor).movePointLeft(Currencies.byCode(currency).minorDigits)

/** All money data as an Excel workbook: transactions, accounts, dues and a month-by-month summary. */
internal fun writeFinanceXlsx(context: Context, state: FinanceHomeState, rows: List<Transaction>): File {
    val cat = state.catalog
    val s: (Int) -> String = { context.getString(it) }
    val txSheet = listOf(
        listOf(s(R.string.xl_date), s(R.string.xl_type), s(R.string.xl_amount), s(R.string.xl_currency), s(R.string.xl_account), s(R.string.xl_to_account), s(R.string.xl_business), s(R.string.xl_category), s(R.string.xl_person), s(R.string.xl_note)),
    ) + rows.sortedBy { it.occurredAt }.map { t ->
        listOf(
            day(t.occurredAt), t.type.name, amount(t.amountMinor, t.currency), t.currency, cat.accountName(t.accountId), cat.accountName(t.toAccountId),
            cat.businessName(t.businessUnitId), cat.categoryName(t.categoryId), t.personId?.let { cat.personById[it]?.name }.orEmpty(), t.description,
        )
    }
    val accSheet = listOf(listOf(s(R.string.xl_account), s(R.string.xl_business), s(R.string.xl_currency), s(R.string.xl_balance), s(R.string.xl_balance_base))) +
        cat.accounts.filter { !it.account.archived }.map { a ->
            listOf(a.account.name ?: a.account.systemKey, cat.businessName(a.account.defaultBusinessUnitId), a.account.currency, amount(a.balanceMinor, a.account.currency), a.balanceBaseMinor?.let { amount(it, cat.baseCurrency) })
        }
    val dueSheet = listOf(listOf(s(R.string.xl_person), s(R.string.xl_direction), s(R.string.xl_amount), s(R.string.xl_paid), s(R.string.xl_remaining), s(R.string.xl_currency), s(R.string.xl_date), s(R.string.xl_due_date), s(R.string.xl_note))) +
        state.dues.map { d ->
            listOf(
                cat.personById[d.due.personId]?.name.orEmpty(), s(if (d.due.direction == DueDirection.RECEIVABLE) R.string.fin_receivable else R.string.fin_payable),
                amount(d.due.principalMinor, d.due.currency), amount(d.paidMinor, d.due.currency), amount(d.remainingMinor, d.due.currency), d.due.currency,
                day(d.due.givenAt), d.due.dueAt?.let(::day).orEmpty(), d.due.reason,
            )
        }
    val months = rows.map { YearMonth.from(Instant.ofEpochMilli(it.occurredAt).atZone(ZoneId.systemDefault())) }.distinct().sorted()
    val sumSheet = listOf(listOf(s(R.string.xl_month), s(R.string.fin_income), s(R.string.fin_expense), s(R.string.xl_net))) + months.map { ym ->
        val (a, b) = ym.range()
        val sum = Reports.summary(rows.filter { it.occurredAt in a until b }) { cat.base(it) }
        listOf(ym.toString(), amount(sum.incomeMinor, cat.baseCurrency), amount(sum.expenseMinor, cat.baseCurrency), amount(sum.incomeMinor - sum.expenseMinor, cat.baseCurrency))
    }
    val file = File(shareDir(context), "lifora-money.xlsx")
    file.outputStream().use { out ->
        Xlsx.write(
            out,
            listOf(
                Xlsx.Sheet(s(R.string.xl_sheet_txns), txSheet, listOf(12, 10, 14, 8, 18, 18, 16, 18, 18, 36)),
                Xlsx.Sheet(s(R.string.xl_sheet_accounts), accSheet, listOf(22, 18, 8, 16, 16)),
                Xlsx.Sheet(s(R.string.xl_sheet_dues), dueSheet, listOf(20, 12, 14, 14, 14, 8, 12, 12, 30)),
                Xlsx.Sheet(s(R.string.xl_sheet_summary), sumSheet, listOf(10, 16, 16, 16)),
            ),
        )
    }
    return file
}

/** A one-period A4 PDF report: totals, money by business, spending by category and every transaction. */
internal fun writeFinancePdf(context: Context, state: FinanceHomeState, rows: List<Transaction>, periodLabel: String, money: (Long) -> String): File {
    val cat = state.catalog
    val s: (Int) -> String = { context.getString(it) }
    val (from, to) = state.period.months()
    val (a, b) = from.range().first to to.range().second
    val inPeriod = rows.filter { it.occurredAt in a until b }.sortedBy { it.occurredAt }
    val sum = Reports.summary(inPeriod) { cat.base(it) }
    val byBusiness = Reports.byBusiness(inPeriod) { cat.base(it) }
    val byCategory = Reports.byCategory(inPeriod, TxnType.EXPENSE, parentOf = { cat.topCategoryOf(it) }) { cat.base(it) }

    val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = 0xFF1E1B4B.toInt() }
    val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = 0xFF4338CA.toInt() }
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = 0xFF111827.toInt() }
    val muted = Paint(body).apply { color = 0xFF6B7280.toInt(); textSize = 9f }
    val right = Paint(body).apply { textAlign = Paint.Align.RIGHT }
    val line = Paint().apply { color = 0xFFE5E7EB.toInt(); strokeWidth = 0.8f }

    val doc = PdfDocument()
    var pageNo = 0
    var page: PdfDocument.Page? = null
    var y = 0f
    fun finish() {
        page?.let { p ->
            p.canvas.drawText("Lifora · " + DateTimeFormatter.ISO_LOCAL_DATE.format(java.time.LocalDate.now()) + " · " + pageNo, 40f, 820f, muted)
            doc.finishPage(p)
        }
        page = null
    }
    fun newPage() {
        finish()
        pageNo++
        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
        y = 50f
    }
    fun need(h: Float) { if (page == null || y + h > 795f) newPage() }
    fun text(t: String, p: Paint, x: Float = 40f) = page!!.canvas.drawText(t.take(70), x, y, p)
    fun row(left: String, value: String, p: Paint = body) {
        need(16f)
        text(left, p)
        page!!.canvas.drawText(value, 555f, y, right)
        y += 16f
    }
    fun heading(t: String) {
        need(36f)
        y += 10f
        text(t, head)
        y += 6f
        page!!.canvas.drawLine(40f, y, 555f, y, line)
        y += 14f
    }

    need(0f)
    text(s(R.string.pdf_title), title); y += 20f
    text(periodLabel, muted); y += 10f
    heading(s(R.string.pdf_summary))
    row(s(R.string.fin_income), money(sum.incomeMinor))
    row(s(R.string.fin_expense), money(sum.expenseMinor))
    row(s(R.string.xl_net), money(sum.incomeMinor - sum.expenseMinor), Paint(body).apply { typeface = Typeface.DEFAULT_BOLD })
    row(s(R.string.fin_net_worth), money(state.netWorthBase))
    if (byBusiness.size > 1) {
        heading(s(R.string.pdf_by_business))
        byBusiness.forEach { row(cat.businessName(it.businessUnitId).ifEmpty { "—" }, "+${money(it.incomeMinor)}  −${money(it.expenseMinor)}  = ${money(it.profitMinor)}") }
    }
    if (byCategory.isNotEmpty()) {
        heading(s(R.string.pdf_by_category))
        byCategory.forEach { row(cat.categoryName(it.categoryId).ifEmpty { "—" }, money(it.totalMinor)) }
    }
    heading(context.getString(R.string.pdf_transactions, inPeriod.size))
    inPeriod.forEach { t ->
        val sign = when (t.type) { TxnType.INCOME -> "+"; TxnType.EXPENSE -> "−"; else -> "↔ " }
        val label = listOf(cat.categoryName(t.categoryId), t.description, cat.accountName(t.accountId)).filter { it.isNotBlank() }.joinToString(" · ")
        need(16f)
        text(day(t.occurredAt), muted)
        text(label, body, 105f)
        page!!.canvas.drawText(sign + money(cat.base(t)), 555f, y, right)
        y += 16f
    }
    if (inPeriod.isEmpty()) row(s(R.string.pdf_none), "")
    finish()
    val file = File(shareDir(context), "lifora-report.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}
