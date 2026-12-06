package com.lifora.feature.finance

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.labelRes
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FilterList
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

    var showFilters by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showFilters) FilterSheet(state, vm::setExtraFilters) { showFilters = false }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiforaTextField(state.filter.query, vm::setQuery, stringResource(R.string.fin_search), Modifier.weight(1f), leading = Icons.Outlined.Search)
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.BadgedBox(badge = { if (state.filter.extraCount > 0) androidx.compose.material3.Badge { Text(f.number(state.filter.extraCount.toLong())) } }) {
                    GlassIconButton(Icons.Outlined.FilterList, stringResource(R.string.fin_filters), { showFilters = true })
                }
            }
        }
        item(key = "dues") {
            // Loans and paybacks live in Dues; they still move account balances. One tap shows them here too.
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.FilterChip(
                    selected = state.filter.showDues, onClick = { vm.setShowDues(!state.filter.showDues) },
                    label = { Text(stringResource(R.string.fin_show_dues)) },
                )
                com.lifora.core.designsystem.component.InfoTip(stringResource(R.string.fin_show_dues), stringResource(R.string.fin_show_dues_info))
            }
            if (!state.filter.showDues && (state.dueOutMonth > 0 || state.dueInMonth > 0)) {
                Text(
                    stringResource(R.string.fin_due_moves_month, f.money(state.dueOutMonth), f.money(state.dueInMonth)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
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



/** Account, type, category, person and amount filters for the month's transactions. */
@Composable
private fun FilterSheet(state: FinanceHomeState, onApply: (TxnFilter) -> Unit, onDismiss: () -> Unit) {
    val cat = state.catalog
    val start = state.filter
    var f by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(start) }
    var min by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(start.minMinor?.let { com.lifora.core.common.MoneyInput.fromMinor(it) }.orEmpty()) }
    var max by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(start.maxMinor?.let { com.lifora.core.common.MoneyInput.fromMinor(it) }.orEmpty()) }
    var pick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    com.lifora.core.ui.FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fin_filters)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.fin_type))
                ChipSelector(
                    listOf(ChipOption<TxnType?>(null, stringResource(R.string.fin_all))) +
                        listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER, TxnType.LOAN_GIVEN, TxnType.LOAN_TAKEN).map { ChipOption<TxnType?>(it, stringResource(it.labelRes())) },
                    f.type, { f = f.copy(type = it) },
                )
                Label(stringResource(R.string.fin_account))
                ChipSelector(
                    listOf(ChipOption<String?>(null, stringResource(R.string.fin_all))) +
                        cat.accounts.filter { !it.account.archived }.map { ChipOption<String?>(it.account.id, it.account.label(), FinanceIcons.of(it.account.type), FinanceIcons.accountColor(it.account.type)) },
                    f.accountId, { f = f.copy(accountId = it) },
                )
                com.lifora.core.ui.PickerRow(
                    stringResource(R.string.fin_category),
                    f.categoryId?.let { cat.categoryById[it]?.label() } ?: stringResource(R.string.fin_all),
                    Icons.Outlined.Category, onClick = { pick = "cat" },
                )
                com.lifora.core.ui.PickerRow(
                    stringResource(R.string.fin_person),
                    f.personId?.let { cat.personById[it]?.name } ?: stringResource(R.string.fin_all),
                    Icons.Outlined.Person, onClick = { pick = "person" },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(min, { min = com.lifora.core.common.MoneyInput.sanitize(it) }, stringResource(R.string.fin_min_amount), Modifier.weight(1f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    LiforaTextField(max, { max = com.lifora.core.common.MoneyInput.sanitize(it) }, stringResource(R.string.fin_max_amount), Modifier.weight(1f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onApply(f.copy(minMinor = com.lifora.core.common.MoneyInput.toMinor(min), maxMinor = com.lifora.core.common.MoneyInput.toMinor(max)))
                onDismiss()
            }) { Text(stringResource(R.string.fin_apply)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { onApply(TxnFilter()); onDismiss() }) { Text(stringResource(R.string.fin_clear_filters)) }
        },
    )
    when (pick) {
        "cat" -> com.lifora.core.ui.PickerSheet(
            stringResource(R.string.fin_category),
            listOf(com.lifora.core.ui.PickItem("", stringResource(R.string.fin_all))) + categoryItems(cat, com.lifora.core.model.finance.CategoryKind.EXPENSE) + categoryItems(cat, com.lifora.core.model.finance.CategoryKind.INCOME),
            f.categoryId ?: "", { f = f.copy(categoryId = it.ifEmpty { null }) }, { pick = null },
        )
        "person" -> com.lifora.core.ui.PickerSheet(
            stringResource(R.string.fin_person),
            listOf(com.lifora.core.ui.PickItem("", stringResource(R.string.fin_all))) + personItems(cat),
            f.personId ?: "", { f = f.copy(personId = it.ifEmpty { null }) }, { pick = null },
        )
    }
}
