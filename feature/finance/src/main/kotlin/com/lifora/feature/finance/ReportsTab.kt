package com.lifora.feature.finance

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.BarGroup
import com.lifora.core.designsystem.component.DonutChart
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GroupedBarChart
import com.lifora.core.designsystem.component.HBar
import com.lifora.core.designsystem.component.HorizontalBars
import com.lifora.core.designsystem.component.Slice
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import java.time.ZoneId

@Composable
internal fun ReportsTab(state: FinanceHomeState, vm: FinanceHomeViewModel) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val cat = state.catalog
    val r = state.report
    val periods = listOf(
        ChipOption(ReportPeriod.THIS_MONTH, stringResource(R.string.fin_period_this_month)),
        ChipOption(ReportPeriod.LAST_MONTH, stringResource(R.string.fin_period_last_month)),
        ChipOption(ReportPeriod.THIS_YEAR, stringResource(R.string.fin_period_this_year)),
        ChipOption(ReportPeriod.LAST_12_MONTHS, stringResource(R.string.fin_period_12)),
    )
    val businessChips = listOf(ChipOption<String?>(null, stringResource(R.string.fin_all))) +
        cat.businessUnits.filter { !it.archived }.map { ChipOption<String?>(it.id, it.label(), FinanceIcons.of(it.icon), it.color) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "period") { ChipSelector(periods, state.period, vm::setPeriod) }
        item(key = "export") {
            val context = androidx.compose.ui.platform.LocalContext.current
            val label = periods.first { it.value == state.period }.label
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.lifora.core.designsystem.component.GlassButton(stringResource(R.string.fin_export_pdf), { vm.exportPdf(context, label) { f.money(it) } }, Modifier.weight(1f))
                com.lifora.core.designsystem.component.GlassButton(stringResource(R.string.fin_export_xlsx), { vm.exportXlsx(context) }, Modifier.weight(1f))
            }
        }
        if (cat.businessUnits.size > 1) item(key = "biz") { ChipSelector(businessChips, state.reportBusiness, vm::setReportBusiness) }
        item(key = "sum") {
            GlassCard(Modifier.fillMaxWidth().reveal(0)) {
                Row(Modifier.fillMaxWidth()) {
                    SummaryCell(stringResource(R.string.fin_income), f.money(r.summary.incomeMinor), ext.income, Modifier.weight(1f))
                    SummaryCell(stringResource(R.string.fin_expense), f.money(r.summary.expenseMinor), ext.expense, Modifier.weight(1f))
                    val profit = r.summary.profitMinor
                    SummaryCell(
                        stringResource(if (profit >= 0) R.string.fin_profit else R.string.fin_loss),
                        f.money(kotlin.math.abs(profit)),
                        if (profit >= 0) ext.income else ext.expense,
                        Modifier.weight(1f),
                    )
                }
                if (state.reportBusiness != null && (r.summary.transferInMinor > 0 || r.summary.transferOutMinor > 0)) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${stringResource(R.string.fin_to_business)}: +${f.money(r.summary.transferInMinor)}   ${stringResource(R.string.fin_from_business)}: −${f.money(r.summary.transferOutMinor)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "compare") {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.fin_compare_prev), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                CompareRow(stringResource(R.string.fin_income), r.summary.incomeMinor, r.previous.incomeMinor, goodWhenUp = true)
                CompareRow(stringResource(R.string.fin_expense), r.summary.expenseMinor, r.previous.expenseMinor, goodWhenUp = false)
                CompareRow(stringResource(R.string.fin_profit), r.summary.profitMinor, r.previous.profitMinor, goodWhenUp = true)
            }
        }
        if (r.budgets.isNotEmpty()) {
            item(key = "budgets") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_budgets_this_month), style = MaterialTheme.typography.titleMedium)
                    r.budgets.forEach { u -> BudgetBar(u, cat) }
                }
            }
        }
        if (r.cashFlow.isNotEmpty()) {
            item(key = "cashflow") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_cash_flow), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    r.cashFlow.forEach { a ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(cat.accountById[a.accountId]?.label().orEmpty(), Modifier.weight(1f), maxLines = 1)
                            Text("+" + f.money(a.inMinor), color = ext.income, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(10.dp))
                            Text("−" + f.money(a.outMinor), color = ext.expense, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        if (r.summary.count == 0 && r.trend.all { it.second.count == 0 }) {
            item(key = "empty") { EmptyState(Icons.Outlined.Insights, stringResource(R.string.fin_tab_reports), stringResource(R.string.fin_reports_empty)) }
            return@LazyColumn
        }
        item(key = "trend") {
            GlassCard(Modifier.fillMaxWidth().reveal(1)) {
                Text(stringResource(R.string.fin_trend), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend(ext.income, stringResource(R.string.fin_income))
                    Spacer(Modifier.width(14.dp))
                    Legend(ext.expense, stringResource(R.string.fin_expense))
                }
                Spacer(Modifier.height(12.dp))
                val zone = ZoneId.systemDefault()
                GroupedBarChart(
                    r.trend.map { (ym, s) -> BarGroup(f.pattern(ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), "MMM"), listOf(s.incomeMinor, s.expenseMinor)) },
                    listOf(ext.income, ext.expense),
                )
            }
        }
        if (state.reportBusiness == null && r.byBusiness.size > 1) {
            item(key = "biz_bars") {
                GlassCard(Modifier.fillMaxWidth().reveal(2)) {
                    Text(stringResource(R.string.fin_by_business), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    HorizontalBars(
                        r.byBusiness.map { b ->
                            val bu = b.businessUnitId?.let { cat.businessById[it] }
                            HBar(
                                bu?.label() ?: stringResource(R.string.fin_no_business),
                                b.profitMinor,
                                f.money(b.profitMinor),
                                FinanceIcons.gradient(bu?.color ?: 0xFF64748B),
                            )
                        },
                    )
                }
            }
        }
        if (r.byCategory.isNotEmpty()) {
            item(key = "cats") {
                GlassCard(Modifier.fillMaxWidth().reveal(3)) {
                    Text(stringResource(R.string.fin_by_category), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    val top = r.byCategory.take(6)
                    val rest = r.byCategory.drop(6).sumOf { it.totalMinor }
                    val others = stringResource(R.string.fin_others)
                    val none = stringResource(R.string.fin_uncategorised)
                    val slices = top.map { c ->
                        val category = c.categoryId?.let { cat.categoryById[it] }
                        Slice(category?.label() ?: none, c.totalMinor, Color(category?.color ?: 0xFF94A3B8), f.money(c.totalMinor))
                    } + if (rest > 0) listOf(Slice(others, rest, Color(0xFFCBD5E1), f.money(rest))) else emptyList()
                    DonutChart(slices, stringResource(R.string.fin_expense), f.money(r.summary.expenseMinor))
                }
            }
        }
        item(key = "networth") {
            GlassCard(Modifier.fillMaxWidth().reveal(4)) {
                Text(stringResource(R.string.fin_networth_breakdown), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Line(stringResource(R.string.fin_total_cash), f.money(cat.totalCashBase))
                Line(stringResource(R.string.fin_receivable), "+" + f.money(state.ledger.receivableBase), ext.income)
                Line(stringResource(R.string.fin_payable), "−" + f.money(state.ledger.payableBase), ext.expense)
                if (state.assetsBase != 0L) Line(stringResource(R.string.fin_assets), "+" + f.money(state.assetsBase), ext.income)
                Spacer(Modifier.height(4.dp))
                Line(stringResource(R.string.fin_net_worth), f.money(state.netWorthBase), MaterialTheme.colorScheme.primary, bold = true)
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
    Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Line(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = if (bold) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, color = color)
    }
}


@Composable
private fun CompareRow(label: String, now: Long, before: Long, goodWhenUp: Boolean) {
    val f = com.lifora.core.ui.LocalAppFormatter.current
    val ext = com.lifora.core.designsystem.theme.LiforaThemeExtras.colors
    val diff = now - before
    val pct = if (before != 0L) (diff * 100 / kotlin.math.abs(before)) else null
    val good = (diff >= 0) == goodWhenUp
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f))
        Text(f.money(before), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text("  →  ", style = MaterialTheme.typography.bodySmall)
        Text(f.money(now), style = MaterialTheme.typography.bodyMedium)
        if (diff != 0L) {
            Text(
                "  " + (if (diff > 0) "▲" else "▼") + (pct?.let { " " + f.number(kotlin.math.abs(it)) + "%" } ?: ""),
                color = if (good) ext.income else ext.expense, style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
internal fun BudgetBar(u: com.lifora.core.data.finance.BudgetUse, cat: com.lifora.core.data.finance.FinanceCatalog, onClick: (() -> Unit)? = null) {
    val f = com.lifora.core.ui.LocalAppFormatter.current
    val ext = com.lifora.core.designsystem.theme.LiforaThemeExtras.colors
    val b = u.budget
    val name = listOfNotNull(
        b.categoryId?.let { cat.categoryById[it]?.label() },
        b.businessUnitId?.let { cat.businessById[it]?.label() },
    ).joinToString(" · ").ifEmpty { stringResource(R.string.fin_all_spending) }
    val color = when {
        u.ratio >= 1f -> ext.expense
        u.ratio * 100 >= b.alertPct -> androidx.compose.ui.graphics.Color(0xFFF59E0B)
        else -> ext.income
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text("${f.money(u.spentMinor)} / ${f.money(b.amountMinor)}", style = MaterialTheme.typography.bodySmall, color = color)
        }
        Spacer(Modifier.height(4.dp))
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth().height(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(u.ratio.coerceIn(0f, 1f)).height(8.dp).background(color))
        }
    }
}
