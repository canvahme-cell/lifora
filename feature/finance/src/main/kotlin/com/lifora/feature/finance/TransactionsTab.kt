package com.lifora.feature.finance

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val bazarGroups by vm.bazarGroups.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val zone = ZoneId.systemDefault()
    val byDay = state.monthTxns.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
    val businessChips = listOf(ChipOption<String?>(null, stringResource(R.string.fin_all))) +
        state.catalog.businessUnits.filter { !it.archived }.map { ChipOption<String?>(it.id, it.label(), FinanceIcons.of(it.icon), it.color) }

    var showFilters by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // Long-press entries to choose several, then delete them together (with the same three choices).
    val tools: FinanceToolsViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    var chosen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(setOf<String>()) }
    var deleting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val keptNote = stringResource(R.string.ft_kept_note)
    val chosenLabel = stringResource(R.string.ft_n_entries, chosen.size)
    androidx.compose.runtime.LaunchedEffect(deleting == -1) { if (deleting == -1) deleting = tools.related(chosen.toList()) }
    deleting?.takeIf { it >= 0 }?.let { rel ->
        DeleteTxnsDialog(chosen.size, rel, { way -> tools.delete(chosen.toList(), way, keptNote, chosenLabel); chosen = emptySet(); deleting = null }, { deleting = null })
    }
    // Each day as a timeline rail (money in green, money out red) instead of cards.
    var railView by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showFilters) FilterSheet(state, vm::setExtraFilters) { showFilters = false }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (chosen.isNotEmpty()) item(key = "chosen") {
            GlassCard(Modifier.fillMaxWidth(), strong = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ft_n_chosen, chosen.size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { chosen = emptySet() }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) }
                    androidx.compose.material3.TextButton(onClick = { deleting = -1 }) { Text(stringResource(R.string.fin_delete), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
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
                Spacer(Modifier.width(6.dp))
                androidx.compose.material3.FilterChip(railView, { railView = !railView }, label = { Text("🕒 " + stringResource(com.lifora.core.ui.R.string.rail_day)) })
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
        val groups = bazarGroups
        byDay.forEach { (day, list) ->
            item(key = "d$day") {
                Text(
                    f.date(day.atStartOfDay(zone).toInstant().toEpochMilli(), FormatStyle.FULL),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp),
                )
            }
            if (railView) {
                item(key = "rail$day") {
                    com.lifora.core.ui.TimelineRail(
                        list.sortedBy { it.occurredAt }.map { t ->
                            val inflow = t.type.isInflow
                            val acc = state.catalog.accountById[t.accountId]
                            com.lifora.core.ui.RailEntry(
                                t.id, t.occurredAt, f.pattern(t.occurredAt, "h:mm a"),
                                (if (t.type.isTransfer) "" else if (inflow) "+" else "−") + f.money(t.amountMinor, t.currency),
                                subtitle = listOfNotNull(t.categoryId?.let { state.catalog.categoryById[it]?.label() }, acc?.label(), t.description.ifBlank { null }).joinToString(" · "),
                                accent = when { t.type.isTransfer -> null; inflow -> ext.income; else -> ext.expense },
                                chip = stringResource(t.type.labelRes()),
                                onClick = { actions.openTxn(t.id) },
                            )
                        },
                        showNow = false,
                    )
                }
                return@forEach
            }
            // A bazar receipt (one expense per account and category) shows as one stacked card.
            val seen = HashSet<String>()
            list.forEach { t ->
                val g = groups[t.id]
                if (g == null) {
                    item(key = t.id) {
                        TxnRow(
                            t, state.catalog,
                            onClick = { if (chosen.isNotEmpty()) chosen = if (t.id in chosen) chosen - t.id else chosen + t.id else actions.openTxn(t.id) },
                            modifier = Modifier.animateItem().reveal(index++),
                            onLongClick = { chosen = if (t.id in chosen) chosen - t.id else chosen + t.id },
                            selected = t.id in chosen,
                        )
                    }
                } else if (seen.add(g.groupId)) {
                    val members = list.filter { groups[it.id]?.groupId == g.groupId }
                    item(key = "bz" + g.groupId) { BazarStackCard(g, members, state.catalog, onOpenTxn = { actions.openTxn(it) }, modifier = Modifier.animateItem()) }
                }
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

/**
 * One bazar receipt as a stack: "🛒 Friday bazar · Karwan Bazar #1 — ৳2,650", with its expenses (by account and
 * category) inside when opened. Keeps Transactions short while the categories stay apart for reports.
 */
@Composable
private fun BazarStackCard(g: com.lifora.core.data.records.BazarRepository.TxnGroup, members: List<com.lifora.core.model.finance.Transaction>, cat: com.lifora.core.data.finance.FinanceCatalog, onOpenTxn: (String) -> Unit, modifier: Modifier = Modifier) {
    val f = LocalAppFormatter.current
    var open by androidx.compose.runtime.saveable.rememberSaveable(g.groupId) { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth()) {
        // The layers behind give the "stack" look.
        if (!open) {
            androidx.compose.foundation.layout.Box(Modifier.matchParentSize().padding(horizontal = 14.dp).padding(top = 8.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), androidx.compose.foundation.shape.RoundedCornerShape(22.dp)))
        }
        com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth().padding(bottom = if (open) 0.dp else 6.dp), onClick = { open = !open }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🛒", style = MaterialTheme.typography.titleLarge)
                androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.trip.ifBlank { stringResource(R.string.fin_bazar) }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(listOfNotNull(g.shop.ifBlank { null }, "#" + f.number(g.number.toLong()), stringResource(R.string.fin_bazar_n, f.number(members.size.toLong()))).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("−" + f.money(members.sumOf { it.amountMinor }, members.firstOrNull()?.currency ?: cat.baseCurrency), style = MaterialTheme.typography.titleMedium, color = com.lifora.core.designsystem.theme.LiforaThemeExtras.colors.expense)
            }
            if (open) {
                members.forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenTxn(t.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("• " + listOfNotNull(t.categoryId?.let { cat.categoryById[it]?.label() }, cat.accountById[t.accountId]?.label()).joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(f.money(t.amountMinor, t.currency), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                androidx.compose.material3.TextButton(onClick = { com.lifora.core.common.BazarLink.openTrip(g.tripId) }) { Text(stringResource(R.string.fin_bazar_open)) }
            }
        }
    }
}
