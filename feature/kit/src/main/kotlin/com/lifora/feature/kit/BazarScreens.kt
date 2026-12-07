package com.lifora.feature.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Ids
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.BazarRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.PersonRole
import com.lifora.core.model.records.Bazar
import com.lifora.core.model.records.BazarData
import com.lifora.core.model.records.BazarItem
import com.lifora.core.model.records.BazarPayment
import com.lifora.core.model.records.Record
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BazarViewModel @Inject constructor(
    private val bazar: BazarRepository,
    private val records: RecordRepository,
    finance: FinanceRepository,
) : ViewModel() {
    val trips: StateFlow<List<Record>> = bazar.trips.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    fun trip(id: String): Flow<Record?> = records.observe(id)
    fun data(r: Record): BazarData = bazar.data(r)

    suspend fun create(title: String, at: Long?): String = bazar.newTrip(title, at)
    fun save(r: Record, d: BazarData) = viewModelScope.launch { bazar.save(r, d) }
    fun rename(r: Record, title: String, at: Long?) = viewModelScope.launch { records.save(r.copy(title = title, dueAt = at)) }
    fun addFromList(r: Record, d: BazarData) = viewModelScope.launch { bazar.save(r, d.copy(items = d.items + bazar.fromShoppingList(d.items))) }
    fun delete(r: Record) = viewModelScope.launch { records.moveToTrash(r.id) }
    suspend fun finish(id: String, creditAccount: String?): Boolean = bazar.finish(id, creditAccount)
}

private fun stageLabel(s: String) = when (s) {
    Bazar.SHOP -> R.string.bz_stage_shop
    Bazar.DONE -> R.string.bz_stage_done
    else -> R.string.bz_stage_plan
}

/** All trips: the ones still open, then the finished ones with what they cost. */
@Composable
internal fun BazarListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: BazarViewModel = hiltViewModel()) {
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val open = trips.filter { viewModel.data(it).stage != Bazar.DONE }.sortedBy { it.dueAt ?: it.createdAt }
    val done = trips.filter { viewModel.data(it).stage == Bazar.DONE }.sortedByDescending { it.doneAt ?: it.updatedAt }
    ToolScaffold(stringResource(R.string.kt_shopspend), onBack, addLabel = stringResource(R.string.bz_new), onAdd = { creating = true }) {
        item { SegmentedTabs(listOf(stringResource(R.string.bz_tab_open), stringResource(R.string.bz_tab_done)), tab, { tab = it }) }
        if (tab == 1 && done.isNotEmpty()) item {
            val zone = java.time.ZoneId.systemDefault()
            val monthStart = java.time.LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text(stringResource(R.string.bz_month_total, f.money(done.filter { (it.doneAt ?: 0) >= monthStart }.sumOf { it.amountMinor ?: 0 }, cat.baseCurrency)), style = MaterialTheme.typography.titleMedium)
            }
        }
        val list = if (tab == 0) open else done
        if (list.isEmpty()) item { EmptyTool("🛒", stringResource(if (tab == 0) R.string.bz_empty else R.string.bz_empty_done), stringResource(R.string.bz_empty_msg)) }
        list.forEach { r ->
            item(key = r.id) {
                val d = viewModel.data(r)
                val bought = d.items.count { it.bought }
                GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🛒", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title.ifBlank { stringResource(R.string.bz_untitled) }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    stringResource(stageLabel(d.stage)),
                                    (r.doneAt ?: r.dueAt)?.let { f.date(it) },
                                    d.shop.ifBlank { null },
                                    stringResource(R.string.bz_items_n, f.number(bought.toLong()), f.number(d.items.size.toLong())),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(f.money(if (d.stage == Bazar.DONE) r.amountMinor ?: 0 else Bazar.expected(d), cat.baseCurrency), style = MaterialTheme.typography.titleMedium,
                            color = if (d.stage == Bazar.DONE) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.primary)
                    }
                    if (d.stage != Bazar.DONE && d.items.isNotEmpty()) LinearProgressIndicator(progress = { bought.toFloat() / d.items.size }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }
    if (creating) {
        val scope = rememberCoroutineScope()
        val defTitle = stringResource(R.string.bz_default_title, f.date(System.currentTimeMillis()))
        var title by rememberSaveable { mutableStateOf("") }
        var at by rememberSaveable { mutableStateOf<Long?>(System.currentTimeMillis()) }
        FormSheet(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(R.string.bz_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(title, { title = it }, stringResource(R.string.bz_title), supporting = stringResource(R.string.bz_title_hint))
                    DateRow(stringResource(R.string.bz_when), at, { at = it })
                    Text(stringResource(R.string.bz_new_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val id = viewModel.create(title.ifBlank { defTitle }, at)
                        creating = false
                        onOpen(id)
                    }
                }) { Text(stringResource(R.string.bz_create)) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
}

/**
 * One trip in three steps: the list (what to buy and roughly for how much), at the shop (tick each thing with its
 * real price, or several bought together for one price), and paying (from one or more accounts; the rest on the
 * shop's credit). Finishing records it all in Finance.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BazarTripScreen(id: String, onBack: () -> Unit, viewModel: BazarViewModel = hiltViewModel()) {
    val flow = androidx.compose.runtime.remember(id) { viewModel.trip(id) }
    val rec by flow.collectAsStateWithLifecycle(null)
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val scope = rememberCoroutineScope()
    val r = rec ?: run {
        ToolScaffold(stringResource(R.string.kt_shopspend), onBack) {}
        return
    }
    val d = viewModel.data(r)
    fun set(n: BazarData) = viewModel.save(r, n)
    var step by rememberSaveable { mutableStateOf(when (d.stage) { Bazar.SHOP -> 1; else -> 0 }) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var catFor by rememberSaveable { mutableStateOf<String?>(null) }
    var payAdd by rememberSaveable { mutableStateOf(false) }
    var pickCredit by rememberSaveable { mutableStateOf(false) }
    var creditAccount by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val spent = Bazar.spent(d)
    val expected = Bazar.expected(d)
    val paid = Bazar.paid(d)
    val credit = Bazar.credit(d)
    val base = cat.baseCurrency
    fun money(v: Long) = f.money(v, base)
    @Composable fun catName(id: String?): String = id?.let { cat.categoryById[it]?.label() } ?: cat.categoryById["cat_groceries"]?.label().orEmpty()

    ToolScaffold(r.title.ifBlank { stringResource(R.string.bz_untitled) }, onBack, actions = {
        if (d.stage != Bazar.DONE) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.kt_delete), { deleting = true })
    }) {
        // Totals: the guess, what it really cost so far, paid and on credit.
        item {
            GlassCard(Modifier.fillMaxWidth(), strong = true, onClick = if (d.stage != Bazar.DONE) ({ editing = true }) else null) {
                Text(listOfNotNull(stringResource(stageLabel(d.stage)), (r.doneAt ?: r.dueAt)?.let { f.date(it) }, d.shop.ifBlank { null }).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Total(stringResource(R.string.bz_expected), money(expected), Modifier.weight(1f))
                    Total(stringResource(R.string.bz_spent), money(spent), Modifier.weight(1f), ext.expense)
                    if (d.stage != Bazar.PLAN || paid > 0) Total(stringResource(R.string.bz_paid), money(paid), Modifier.weight(1f), ext.income)
                }
                if (d.budgetMinor > 0) {
                    val left = d.budgetMinor - maxOf(spent, expected)
                    Text(stringResource(if (left >= 0) R.string.bz_budget_left else R.string.bz_budget_over, money(kotlin.math.abs(left))),
                        style = MaterialTheme.typography.bodySmall, color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else ext.expense, modifier = Modifier.padding(top = 6.dp))
                }
                if (d.items.isNotEmpty()) {
                    val n = d.items.count { it.bought }
                    LinearProgressIndicator(progress = { n.toFloat() / d.items.size }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(stringResource(R.string.bz_items_n, f.number(n.toLong()), f.number(d.items.size.toLong())), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (d.stage == Bazar.DONE) {
            // What finishing made: per account (or credit) and category.
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.bz_recorded), style = MaterialTheme.typography.titleSmall)
                    d.breakdown.groupBy { it.accountId to it.credit }.forEach { (key, l) ->
                        val (acc, isCredit) = key
                        Text(
                            if (isCredit) stringResource(R.string.bz_on_credit, d.creditPersonId?.let { cat.personById[it]?.name }.orEmpty()) else acc?.let { cat.accountById[it]?.label() }.orEmpty(),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp),
                        )
                        l.forEach { s ->
                            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                                Text(catName(s.categoryId), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(money(s.amountMinor), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    Text(stringResource(R.string.bz_recorded_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.bz_by_category), style = MaterialTheme.typography.titleSmall)
                    d.breakdown.groupBy { it.categoryId }.forEach { (c, l) ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(catName(c), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(money(l.sumOf { it.amountMinor }), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            d.items.forEach { i ->
                item(key = i.id) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (i.bought) "✓ " else "✗ ") + Bazar.label(i), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            color = if (i.bought) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (i.bought && (i.actualMinor ?: 0) > 0) Text(money(i.actualMinor ?: 0), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            return@ToolScaffold
        }
        item {
            SegmentedTabs(listOf(stringResource(R.string.bz_step_list), stringResource(R.string.bz_step_shop), stringResource(R.string.bz_step_pay)), step, { s ->
                step = s
                if (s >= 1 && d.stage == Bazar.PLAN) set(d.copy(stage = Bazar.SHOP))
            })
        }
        when (step) {
            0 -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { adding = true }) { Text("+ " + stringResource(R.string.bz_add_item)) }
                        TextButton(onClick = { viewModel.addFromList(r, d) }) { Text("📝 " + stringResource(R.string.bz_from_list)) }
                    }
                }
                if (d.items.isEmpty()) item { EmptyTool("📝", stringResource(R.string.bz_no_items), stringResource(R.string.bz_no_items_msg)) }
                d.items.forEach { i ->
                    item(key = i.id) {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(Bazar.label(i), style = MaterialTheme.typography.titleSmall)
                                    Text(listOfNotNull(catName(i.categoryId), i.medName?.let { "💊" }, if (i.expectedMinor > 0) "~" + money(i.expectedMinor) else null).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { catFor = i.id }) { Text(stringResource(R.string.bz_category)) }
                                ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(items = d.items.filter { it.id != i.id })) })
                            }
                        }
                    }
                }
                if (d.items.isNotEmpty()) item {
                    GradientButton(stringResource(R.string.bz_go_shop), { step = 1; set(d.copy(stage = Bazar.SHOP)) }, modifier = Modifier.fillMaxWidth())
                }
            }
            1 -> {
                item { Text(stringResource(R.string.bz_shop_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                d.items.sortedBy { it.bought }.forEach { i ->
                    item(key = i.id) {
                        val group = i.groupId?.let { g -> d.items.filter { it.groupId == g } }
                        GlassCard(Modifier.fillMaxWidth(), onClick = { pricing = i.id }, contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(i.bought, { b -> if (b) pricing = i.id else set(d.copy(items = d.items.map { if (it.id == i.id) it.copy(bought = false) else it })) })
                                Column(Modifier.weight(1f)) {
                                    Text(Bazar.label(i), style = MaterialTheme.typography.titleSmall, textDecoration = if (i.bought) TextDecoration.LineThrough else null)
                                    if (group != null && group.size > 1) Text("🔗 " + stringResource(R.string.bz_together, group.filter { it.id != i.id }.joinToString(", ") { it.name }),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (i.expectedMinor > 0) Text("~" + money(i.expectedMinor), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (i.bought) Text(money(i.actualMinor ?: i.expectedMinor), style = MaterialTheme.typography.titleSmall,
                                    color = if ((i.actualMinor ?: 0) > i.expectedMinor && i.expectedMinor > 0 && group == null) ext.expense else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                item { TextButton(onClick = { adding = true }) { Text("+ " + stringResource(R.string.bz_add_item)) } }
                item { GradientButton(stringResource(R.string.bz_go_pay), { step = 2 }, modifier = Modifier.fillMaxWidth(), enabled = spent > 0) }
            }
            else -> {
                item { Text(stringResource(R.string.bz_pay_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                d.payments.forEachIndexed { idx, p ->
                    item(key = "p$idx") {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(cat.accountById[p.accountId]?.label().orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                Text(money(p.amountMinor), style = MaterialTheme.typography.titleSmall, color = ext.income)
                                ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(payments = d.payments.filterIndexed { j, _ -> j != idx })) })
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { payAdd = true }) { Text("+ " + stringResource(R.string.bz_add_payment)) }
                    }
                }
                if (Bazar.overpaid(d) > 0) item { Text(stringResource(R.string.bz_overpaid, money(Bazar.overpaid(d))), color = ext.expense, style = MaterialTheme.typography.bodyMedium) }
                if (credit > 0) item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.bz_credit_left, money(credit)), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                        Text(stringResource(R.string.bz_credit_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { pickCredit = true }) {
                            Text(d.creditPersonId?.let { cat.personById[it]?.name }?.let { stringResource(R.string.bz_credit_to, it) } ?: stringResource(R.string.bz_credit_pick))
                        }
                        DateRow(stringResource(R.string.bz_credit_due), d.creditDueAt, { set(d.copy(creditDueAt = it)) }, clearable = true)
                        if (d.payments.isEmpty()) {
                            Text(stringResource(R.string.bz_credit_account), style = MaterialTheme.typography.labelLarge)
                            ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label()) }, creditAccount, { creditAccount = it })
                        }
                    }
                }
                // What will be recorded: one expense per payment, split by category.
                val charges = Bazar.allocate(Bazar.lots(d), d.payments, credit)
                if (charges.isNotEmpty()) item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.bz_will_record), style = MaterialTheme.typography.titleSmall)
                        charges.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Text((if (c.credit) "🤝 " else "💳 ") + (c.accountId?.let { cat.accountById[it]?.label() } ?: stringResource(R.string.bz_credit_short)) + " · " + catName(c.categoryId),
                                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(money(c.totalMinor), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                if (failed) item { Text(stringResource(R.string.bz_finish_failed), color = ext.expense, style = MaterialTheme.typography.bodyMedium) }
                item {
                    val ready = spent > 0 && Bazar.overpaid(d) == 0L && (credit == 0L || (d.creditPersonId != null && (d.payments.isNotEmpty() || creditAccount != null)))
                    GradientButton(stringResource(R.string.bz_finish), {
                        scope.launch { failed = !viewModel.finish(r.id, creditAccount) }
                    }, modifier = Modifier.fillMaxWidth(), enabled = ready)
                }
            }
        }
    }

    if (adding) AddItemSheet(cat, onAdd = { name, qty, unit, expected, catId ->
        set(d.copy(items = d.items + BazarItem(Ids.newId(System.currentTimeMillis()), name.trim(), qty.ifBlank { "1" }, unit, expected, categoryId = catId)))
    }, onDismiss = { adding = false })

    pricing?.let { pid ->
        val i = d.items.firstOrNull { it.id == pid } ?: return@let
        PriceSheet(i, d, onSave = { price, qty, together ->
            // Bought together: one price for the group, kept on this item; the others count 0.
            val g = if (together.isEmpty()) null else (i.groupId ?: "g" + i.id)
            set(d.copy(items = d.items.map { o ->
                when {
                    o.id == i.id -> o.copy(bought = true, actualMinor = price, quantity = qty.ifBlank { o.quantity }, groupId = g)
                    o.id in together -> o.copy(bought = true, actualMinor = 0, groupId = g)
                    g == null && o.groupId != null && o.groupId == i.groupId -> o.copy(groupId = null)
                    else -> o
                }
            }))
        }, onDismiss = { pricing = null })
    }

    catFor?.let { iid ->
        PickerSheet(
            stringResource(R.string.bz_category),
            cat.categories.filter { it.kind == CategoryKind.EXPENSE && !it.archived }.map { PickItem(it.id, it.label(), indent = it.parentId != null) },
            d.items.firstOrNull { it.id == iid }?.categoryId,
            { c -> set(d.copy(items = d.items.map { if (it.id == iid) it.copy(categoryId = c) else it })) },
            { catFor = null },
        )
    }

    if (payAdd) {
        var acc by rememberSaveable { mutableStateOf(cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
        val rest = (spent - paid).coerceAtLeast(0)
        var amount by rememberSaveable { mutableStateOf(MoneyInput.fromMinor(rest)) }
        FormSheet(
            onDismissRequest = { payAdd = false },
            title = { Text(stringResource(R.string.bz_add_payment)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(amount, { amount = it }, com.lifora.core.model.Currencies.byCode(base).symbol)
                    ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label()) }, acc, { acc = it })
                    Text(stringResource(R.string.bz_pay_rest, money(rest)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = MoneyInput.toMinor(amount)
                    val a = acc
                    if (m != null && m > 0 && a != null) {
                        set(d.copy(payments = d.payments + BazarPayment(a, m)))
                        payAdd = false
                    }
                }) { Text(stringResource(R.string.bz_add)) }
            },
            dismissButton = { TextButton(onClick = { payAdd = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    if (pickCredit) {
        PickerSheet(
            stringResource(R.string.bz_credit_pick),
            cat.people.sortedByDescending { PersonRole.SHOP in it.roles || PersonRole.SUPPLIER in it.roles }.map { PickItem(it.id, it.name, it.phone.ifBlank { null }) },
            d.creditPersonId,
            { p -> set(d.copy(creditPersonId = p)) },
            { pickCredit = false },
        )
    }

    if (editing) {
        var title by rememberSaveable { mutableStateOf(r.title) }
        var shop by rememberSaveable { mutableStateOf(d.shop) }
        var budget by rememberSaveable { mutableStateOf(if (d.budgetMinor > 0) MoneyInput.fromMinor(d.budgetMinor) else "") }
        var at by rememberSaveable { mutableStateOf(r.dueAt) }
        var bu by rememberSaveable { mutableStateOf(d.businessUnitId) }
        FormSheet(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.bz_details)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(title, { title = it }, stringResource(R.string.bz_title))
                    LiforaTextField(shop, { shop = it }, stringResource(R.string.bz_shop))
                    DateRow(stringResource(R.string.bz_when), at, { at = it }, clearable = true)
                    LiforaTextField(budget, { budget = MoneyInput.sanitizeExpression(it) }, stringResource(R.string.bz_budget), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    if (cat.businessUnits.size > 1) {
                        Text(stringResource(R.string.bz_business), style = MaterialTheme.typography.labelLarge)
                        ChipSelector(cat.businessUnits.filter { !it.archived }.map { ChipOption(it.id, it.label()) }, bu, { bu = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val nr = r.copy(title = title.trim(), dueAt = at)
                    viewModel.save(nr, d.copy(shop = shop.trim(), budgetMinor = MoneyInput.toMinor(budget) ?: 0, businessUnitId = bu))
                    editing = false
                }) { Text(stringResource(com.lifora.core.ui.R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    if (deleting) ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), { viewModel.delete(r); onBack() }, { deleting = false })
}

@Composable
private fun Total(label: String, value: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val UNITS = listOf("kg", "g", "L", "ml", "pcs", "dozen", "pack")

/** Name, how much, roughly for how much, and the category (groceries by default). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddItemSheet(cat: FinanceCatalog, onAdd: (String, String, String, Long, String?) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("1") }
    var unit by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var catId by rememberSaveable { mutableStateOf<String?>(null) }
    val quick = listOf("cat_groceries", "cat_medicine", "cat_snacks").mapNotNull { id -> cat.categoryById[id]?.let { ChipOption(id, it.label()) } }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bz_add_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.bz_item_name))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_qty), Modifier.weight(1f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    LiforaTextField(price, { price = MoneyInput.sanitizeExpression(it) }, stringResource(R.string.bz_guess), Modifier.weight(1.3f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { UNITS.forEach { u -> FilterChip(unit == u, { unit = if (unit == u) "" else u }, label = { Text(u) }) } }
                if (quick.isNotEmpty()) ChipSelector(quick, catId, { catId = if (catId == it) null else it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    onAdd(name, qty, unit, MoneyInput.toMinor(price) ?: 0, catId)
                    name = ""; qty = "1"; unit = ""; price = ""
                }
            }) { Text(stringResource(R.string.bz_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bz_done_adding)) } },
    )
}

/** The real price at the shop; optionally the other things bought together for this one price. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceSheet(i: BazarItem, d: BazarData, onSave: (Long, String, Set<String>) -> Unit, onDismiss: () -> Unit) {
    var price by rememberSaveable { mutableStateOf((i.actualMinor?.takeIf { it > 0 } ?: i.expectedMinor).takeIf { it > 0 }?.let { MoneyInput.fromMinor(it) }.orEmpty()) }
    var qty by rememberSaveable { mutableStateOf(i.quantity) }
    var together by rememberSaveable { mutableStateOf(d.items.filter { it.groupId != null && it.groupId == i.groupId && it.id != i.id }.map { it.id }.toSet()) }
    val others = d.items.filter { it.id != i.id && (!it.bought || it.groupId == i.groupId && i.groupId != null) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(Bazar.label(i)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(price, { price = it }, "৳", label = stringResource(if (together.isEmpty()) R.string.bz_real_price else R.string.bz_group_price))
                LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_real_qty), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal, supporting = i.unit.ifBlank { null })
                if (others.isNotEmpty()) {
                    Text(stringResource(R.string.bz_together_q), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { o -> FilterChip(o.id in together, { together = if (o.id in together) together - o.id else together + o.id }, label = { Text(o.name) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = MoneyInput.toMinor(price)
                if (m != null && m >= 0) {
                    onSave(m, qty, together)
                    onDismiss()
                }
            }) { Text(stringResource(R.string.bz_bought)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}
