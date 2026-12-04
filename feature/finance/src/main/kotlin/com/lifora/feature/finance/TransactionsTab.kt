package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import java.time.Instant
import java.time.ZoneId
import java.time.format.FormatStyle

@Composable
internal fun TransactionsTab(state: FinanceHomeState, vm: FinanceHomeViewModel, actions: FinanceActions) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val zone = ZoneId.systemDefault()
    val byDay = state.monthTxns.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
    val businessChips = listOf(ChipOption<String?>(null, stringResource(R.string.fin_all))) +
        state.catalog.businessUnits.filter { !it.archived }.map { ChipOption<String?>(it.id, it.label(), FinanceIcons.of(it.icon), it.color) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "month") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.fin_prev_month), vm::prevMonth)
                Text(
                    f.pattern(state.month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), "MMMM yyyy"),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                GlassIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.fin_next_month), vm::nextMonth)
            }
        }
        item(key = "summary") {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    SummaryCell(stringResource(R.string.fin_income), f.money(state.monthSummary.incomeMinor), ext.income, Modifier.weight(1f))
                    SummaryCell(stringResource(R.string.fin_expense), f.money(state.monthSummary.expenseMinor), ext.expense, Modifier.weight(1f))
                    SummaryCell(
                        stringResource(R.string.fin_net),
                        f.money(state.monthSummary.profitMinor),
                        if (state.monthSummary.profitMinor >= 0) ext.income else ext.expense,
                        Modifier.weight(1f),
                    )
                }
            }
        }
        if (state.catalog.businessUnits.size > 1) {
            item(key = "biz") { ChipSelector(businessChips, state.filter.businessId, vm::setBusinessFilter) }
        }
        item(key = "search") {
            LiforaTextField(state.filter.query, vm::setQuery, stringResource(R.string.fin_search), leading = Icons.Outlined.Search)
        }
        if (state.monthTxns.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = stringResource(R.string.fin_empty_title),
                    message = stringResource(R.string.fin_empty_msg),
                    actionLabel = stringResource(R.string.fin_add_txn),
                    onAction = actions::addTxn,
                )
            }
        }
        var index = 0
        byDay.forEach { (day, list) ->
            item(key = "d$day") {
                Text(
                    f.date(day.atStartOfDay(zone).toInstant().toEpochMilli(), FormatStyle.FULL),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp),
                )
            }
            items(list, key = { it.id }) { t ->
                TxnRow(t, state.catalog, onClick = { actions.openTxn(t.id) }, modifier = Modifier.animateItem().reveal(index++))
            }
        }
    }
}

@Composable
internal fun SummaryCell(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
    }
}

