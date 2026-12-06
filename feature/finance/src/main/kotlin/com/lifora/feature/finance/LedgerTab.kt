package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color

@Composable
internal fun LedgerTab(state: FinanceHomeState, actions: FinanceActions) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var dir by rememberSaveable { mutableIntStateOf(0) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val list = state.dues.filter {
        (dir == 0 || (dir == 1) == (it.due.direction == DueDirection.RECEIVABLE)) && (showSettled || !it.settled)
    }.sortedWith(compareByDescending<DueState> { it.overdue(now) }.thenBy { it.settled }.thenBy { it.due.dueAt ?: Long.MAX_VALUE })

    // Per-business totals of what is still open.
    val perBusiness = state.dues.filter { !it.settled }.groupBy { it.due.businessUnitId }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "totals") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TotalBox(stringResource(R.string.fin_receivable), f.money(state.ledger.receivableBase), ext.income, ext.incomeContainer, Modifier.weight(1f))
                TotalBox(stringResource(R.string.fin_payable), f.money(state.ledger.payableBase), ext.expense, ext.expenseContainer, Modifier.weight(1f))
            }
        }
        if (perBusiness.size > 1) {
            item(key = "perbiz") {
                GlassCard(Modifier.fillMaxWidth()) {
                    perBusiness.forEach { (bu, l) ->
                        val name = bu?.let { state.catalog.businessById[it]?.label() } ?: stringResource(R.string.fin_no_business)
                        val rec = l.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { state.catalog.toBase(it.remainingMinor, it.due.currency) ?: 0 }
                        val pay = l.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { state.catalog.toBase(it.remainingMinor, it.due.currency) ?: 0 }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (rec > 0) Text("+" + f.money(rec), style = MaterialTheme.typography.titleSmall, color = ext.income)
                            if (pay > 0) Text("  −" + f.money(pay), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                        }
                    }
                }
            }
        }
        // Each person's balance: what they owe you minus what you owe them (open loans only).
        val perPerson = state.dues.filter { !it.settled }.groupBy { it.due.personId }.mapValues { (_, l) ->
            l.sumOf { d -> (state.catalog.toBase(d.remainingMinor, d.due.currency) ?: 0) * if (d.due.direction == DueDirection.RECEIVABLE) 1 else -1 }
        }.filterValues { it != 0L }.entries.sortedByDescending { kotlin.math.abs(it.value) }
        if (perPerson.isNotEmpty()) {
            item(key = "perperson") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_by_person), style = MaterialTheme.typography.titleSmall)
                    perPerson.take(6).forEach { (pid, net) ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.catalog.personById[pid]?.name ?: "?", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                stringResource(if (net > 0) R.string.fin_net_gets else R.string.fin_net_owes, f.money(kotlin.math.abs(net))),
                                style = MaterialTheme.typography.titleSmall, color = if (net > 0) ext.income else ext.expense,
                            )
                        }
                    }
                }
            }
        }
        item(key = "dir") {
            SegmentedTabs(
                listOf(stringResource(R.string.fin_all), stringResource(R.string.fin_receivable), stringResource(R.string.fin_payable)),
                dir,
                { dir = it },
            )
        }
        item(key = "settled") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fin_show_settled), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(showSettled, { showSettled = it })
            }
        }
        if (list.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    Icons.Outlined.Handshake,
                    stringResource(R.string.fin_ledger_empty_title),
                    stringResource(R.string.fin_ledger_empty_msg),
                    actionLabel = stringResource(R.string.fin_add_due),
                    onAction = actions::addDue,
                )
            }
        }
        itemsIndexed(list, key = { _, d -> d.due.id }) { i, d ->
            DueCard(d, state.catalog, now, Modifier.animateItem().reveal(i)) { actions.openDue(d.due.id) }
        }
    }
}

@Composable
private fun TotalBox(label: String, value: String, color: Color, container: Color, modifier: Modifier) {
    GlassCard(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).background(container, CircleShape))
    }
}

@Composable
internal fun DueCard(d: DueState, cat: FinanceCatalog, now: Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val receivable = d.due.direction == DueDirection.RECEIVABLE
    val color = if (receivable) ext.income else ext.expense
    val person = cat.personById[d.due.personId]?.name ?: "?"
    val overdue = d.overdue(now)
    GlassCard(modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).background(Brush.linearGradient(if (receivable) listOf(Color(0xFF10B981), Color(0xFF06B6D4)) else listOf(Color(0xFFF43F5E), Color(0xFFF97316))), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(person.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(person, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(
                    stringResource(if (receivable) R.string.fin_receivable else R.string.fin_payable),
                    d.due.businessUnitId?.let { cat.businessById[it]?.label() },
                    d.due.reason.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(f.money(d.remainingMinor, d.due.currency), style = MaterialTheme.typography.titleMedium, color = if (d.settled) MaterialTheme.colorScheme.onSurfaceVariant else color)
                Text(
                    f.money(d.due.principalMinor, d.due.currency),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        GradientBar(d.progress)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                d.settled -> Pill(stringResource(R.string.fin_settled), container = ext.incomeContainer, content = ext.income)
                overdue -> Pill(stringResource(R.string.fin_overdue), container = ext.expenseContainer, content = ext.expense)
                else -> Unit
            }
            Spacer(Modifier.weight(1f))
            Text(
                d.due.dueAt?.let { stringResource(R.string.fin_due_on, f.date(it)) } ?: stringResource(R.string.fin_no_due_date),
                style = MaterialTheme.typography.labelMedium,
                color = if (overdue) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
