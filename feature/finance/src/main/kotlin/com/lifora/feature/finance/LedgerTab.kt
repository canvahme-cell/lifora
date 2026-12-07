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
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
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

/** How the Dues tab sorts: by date due, by the amount left, or the oldest first. */
private enum class DueSort { DUE, AMOUNT, OLDEST }

/** Filters for both views; [person] narrows the timeline to one person. */
private enum class DueFilter { ALL, IN, OUT, OVERDUE }

/**
 * Dues like an ERP ledger: totals, then either a timeline of every due (overdue, this week, later, no date) or one
 * line per person (what they owe / you owe, how many dues, since when). Search, filters and sort work on both, so
 * hundreds of people stay tidy. A person's line opens their page; "Dues" shows only their dues in the timeline.
 */
@Composable
internal fun LedgerTab(state: FinanceHomeState, actions: FinanceActions) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val cat = state.catalog
    var view by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf(DueFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(DueSort.DUE) }
    var query by rememberSaveable { mutableStateOf("") }
    var business by rememberSaveable { mutableStateOf<String?>(null) }
    var role by rememberSaveable { mutableStateOf<String?>(null) }
    var person by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var showBiz by rememberSaveable { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val zone = java.time.ZoneId.systemDefault()
    val weekEnd = java.time.LocalDate.now(zone).plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
    fun base(d: DueState) = cat.toBase(d.remainingMinor, d.due.currency) ?: 0
    fun matches(d: DueState): Boolean {
        val p = cat.personById[d.due.personId]
        return (showSettled || !d.settled) &&
            (person == null || d.due.personId == person) &&
            (business == null || d.due.businessUnitId == business || (business == "-" && d.due.businessUnitId == null)) &&
            (role == null || p?.roles?.any { it.name == role } == true) &&
            when (filter) {
                DueFilter.ALL -> true
                DueFilter.IN -> d.due.direction == DueDirection.RECEIVABLE
                DueFilter.OUT -> d.due.direction == DueDirection.PAYABLE
                DueFilter.OVERDUE -> d.overdue(now)
            } &&
            (query.isBlank() || (p?.name?.contains(query, true) == true) || d.due.reason.contains(query, true) || d.due.note.contains(query, true) || (p?.phone?.contains(query) == true))
    }
    val list = state.dues.filter(::matches).let { l ->
        when (sort) {
            DueSort.DUE -> l.sortedWith(compareBy<DueState> { it.settled }.thenBy { it.due.dueAt ?: Long.MAX_VALUE })
            DueSort.AMOUNT -> l.sortedByDescending { base(it) }
            DueSort.OLDEST -> l.sortedBy { it.due.givenAt }
        }
    }
    val roles = cat.people.flatMap { it.roles }.distinct()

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
        // Per-business totals, folded away.
        val perBusiness = state.dues.filter { !it.settled }.groupBy { it.due.businessUnitId }
        if (perBusiness.size > 1) {
            item(key = "perbiz") {
                GlassCard(Modifier.fillMaxWidth(), onClick = { showBiz = !showBiz }) {
                    Text((if (showBiz) "▾ " else "▸ ") + stringResource(R.string.fin_due_by_business), style = MaterialTheme.typography.titleSmall)
                    if (showBiz) perBusiness.forEach { (bu, l) ->
                        val name = bu?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_no_business)
                        val rec = l.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf(::base)
                        val pay = l.filter { it.due.direction == DueDirection.PAYABLE }.sumOf(::base)
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (rec > 0) Text("+" + f.money(rec), style = MaterialTheme.typography.titleSmall, color = ext.income)
                            if (pay > 0) Text("  −" + f.money(pay), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                        }
                    }
                }
            }
        }
        item(key = "view") {
            SegmentedTabs(listOf(stringResource(R.string.fin_due_timeline), stringResource(R.string.fin_due_people)), view, { view = it })
        }
        item(key = "search") {
            com.lifora.core.ui.LiforaTextField(query, { query = it }, stringResource(R.string.fin_due_search), leading = Icons.Outlined.Search,
                trailing = { if (query.isNotEmpty()) com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { query = "" }) })
        }
        item(key = "filters") {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DueFilter.ALL to R.string.fin_all, DueFilter.IN to R.string.fin_receivable, DueFilter.OUT to R.string.fin_payable, DueFilter.OVERDUE to R.string.fin_overdue_short).forEach { (k, l) ->
                    item(key = "f$k") { FilterChip(filter == k, { filter = k }, label = { Text(stringResource(l)) }) }
                }
                if (perBusiness.size > 1) {
                    cat.businessUnits.filter { !it.archived && perBusiness.containsKey(it.id) }.forEach { b ->
                        item(key = "b" + b.id) { FilterChip(business == b.id, { business = if (business == b.id) null else b.id }, label = { Text(b.label()) }) }
                    }
                }
                roles.forEach { r ->
                    item(key = "r" + r.name) { FilterChip(role == r.name, { role = if (role == r.name) null else r.name }, label = { Text(stringResource(r.labelRes())) }) }
                }
            }
        }
        item(key = "sort") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fin_sort), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                listOf(DueSort.DUE to R.string.fin_sort_due, DueSort.AMOUNT to R.string.fin_sort_amount, DueSort.OLDEST to R.string.fin_sort_oldest).forEach { (k, l) ->
                    FilterChip(sort == k, { sort = k }, label = { Text(stringResource(l)) }, modifier = Modifier.padding(end = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                Switch(showSettled, { showSettled = it })
            }
            Text(stringResource(R.string.fin_show_settled), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        person?.let { pid ->
            item(key = "person") {
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fin_due_only, cat.personById[pid]?.name ?: "?"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { actions.openPerson(pid) }) { Text(stringResource(R.string.fin_due_open_person)) }
                        com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { person = null })
                    }
                }
            }
        }
        if (list.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    Icons.Outlined.Handshake,
                    stringResource(if (state.dues.isEmpty()) R.string.fin_ledger_empty_title else R.string.fin_due_none_match),
                    stringResource(if (state.dues.isEmpty()) R.string.fin_ledger_empty_msg else R.string.fin_due_none_match_msg),
                    actionLabel = stringResource(R.string.fin_add_due),
                    onAction = actions::addDue,
                )
            }
        }
        if (view == 0) {
            // Timeline: grouped by when (for the "due date" sort); a flat list for the other sorts.
            val groups: List<Pair<Int?, List<DueState>>> = if (sort == DueSort.DUE) listOf(
                R.string.fin_due_g_overdue to list.filter { !it.settled && it.overdue(now) },
                R.string.fin_due_g_week to list.filter { !it.settled && !it.overdue(now) && (it.due.dueAt ?: Long.MAX_VALUE) < weekEnd },
                R.string.fin_due_g_later to list.filter { !it.settled && !it.overdue(now) && it.due.dueAt != null && it.due.dueAt!! >= weekEnd },
                R.string.fin_due_g_nodate to list.filter { !it.settled && it.due.dueAt == null },
                R.string.fin_due_g_settled to list.filter { it.settled },
            ).filter { it.second.isNotEmpty() }.map { (a, b) -> a as Int? to b } else listOf(null to list)
            groups.forEach { (title, l) ->
                if (title != null) item(key = "h$title") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = if (title == R.string.fin_due_g_overdue) ext.expense else MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        Text(f.number(l.size.toLong()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                itemsIndexed(l, key = { _, d -> d.due.id }) { i, d ->
                    DueCard(d, cat, now, Modifier.animateItem().reveal(i)) { actions.openDue(d.due.id) }
                }
            }
        } else {
            // People: one line each — net balance, number of open dues, oldest date.
            val byPerson = list.groupBy { it.due.personId }.map { (pid, l) ->
                val open = l.filter { !it.settled }
                val net = open.sumOf { d -> base(d) * if (d.due.direction == DueDirection.RECEIVABLE) 1 else -1 }
                PersonDues(pid, net, open.size, open.minOfOrNull { it.due.givenAt }, open.any { it.overdue(now) })
            }.let { l ->
                when (sort) {
                    DueSort.AMOUNT, DueSort.DUE -> l.sortedWith(compareByDescending<PersonDues> { it.overdue }.thenByDescending { kotlin.math.abs(it.net) })
                    DueSort.OLDEST -> l.sortedBy { it.since ?: Long.MAX_VALUE }
                }
            }
            item(key = "pcount") {
                Text(stringResource(R.string.fin_due_people_count, f.number(byPerson.size.toLong())), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            }
            itemsIndexed(byPerson, key = { _, p -> "p" + p.personId }) { i, p ->
                val who = cat.personById[p.personId]
                GlassCard(Modifier.fillMaxWidth().animateItem().reveal(i), onClick = { actions.openPerson(p.personId) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(if (p.net >= 0) listOf(ext.income, ext.income.copy(alpha = 0.6f)) else listOf(ext.expense, ext.expense.copy(alpha = 0.6f)))), contentAlignment = Alignment.Center) {
                            Text((who?.name ?: "?").take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(who?.name ?: "?", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    who?.roles?.firstOrNull()?.let { stringResource(it.labelRes()) },
                                    stringResource(R.string.fin_due_n_open, f.number(p.count.toLong())),
                                    p.since?.let { stringResource(R.string.fin_due_since, f.date(it)) },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.overdue) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (p.net != 0L) Text(
                                stringResource(if (p.net > 0) R.string.fin_net_gets else R.string.fin_net_owes, f.money(kotlin.math.abs(p.net))),
                                style = MaterialTheme.typography.titleSmall, color = if (p.net > 0) ext.income else ext.expense,
                            )
                            TextButton(onClick = { person = p.personId; view = 0 }) { Text(stringResource(R.string.fin_due_show_dues)) }
                        }
                    }
                }
            }
        }
    }
}

private data class PersonDues(val personId: String, val net: Long, val count: Int, val since: Long?, val overdue: Boolean)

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
