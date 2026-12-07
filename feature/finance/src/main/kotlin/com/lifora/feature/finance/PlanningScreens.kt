package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.BudgetMath
import com.lifora.core.data.finance.BudgetUse
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.Budget
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Recurring
import com.lifora.core.model.finance.RepeatRule
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@androidx.annotation.StringRes
internal fun RepeatRule.labelRes(): Int = when (this) {
    RepeatRule.DAILY -> R.string.rep_daily
    RepeatRule.WEEKLY -> R.string.rep_weekly
    RepeatRule.MONTHLY -> R.string.rep_monthly
    RepeatRule.YEARLY -> R.string.rep_yearly
}

// ------------------------------------------------------------------ Recurring list

@HiltViewModel
class RecurringViewModel @Inject constructor(finance: FinanceRepository, private val planning: PlanningRepository) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val items: StateFlow<List<Recurring>> = planning.recurring.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun markPaid(id: String, amountText: String?, currency: String) = viewModelScope.launch {
        val r = items.value.firstOrNull { it.id == id }
        val amount = amountText?.let { MoneyInput.toMinor(it, Currencies.byCode(currency).minorDigits) } ?: r?.amountMinor ?: 0
        planning.markPaid(id, amount)
        com.lifora.core.common.Feedback.show(if (r?.type == TxnType.INCOME) com.lifora.core.common.FeedbackKind.ADDED else com.lifora.core.common.FeedbackKind.PAID, if (r?.type == TxnType.INCOME) com.lifora.core.ui.R.string.fb_received else com.lifora.core.ui.R.string.fb_paid,
            Currencies.byCode(currency).symbol + " " + MoneyInput.fromMinor(amount, Currencies.byCode(currency).minorDigits), detail = r?.name.orEmpty())
    }
    fun skip(id: String) = viewModelScope.launch {
        planning.skip(id)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.INFO, R.string.fb_bill_skipped, items.value.firstOrNull { it.id == id }?.name.orEmpty())
    }
    fun postpone(id: String, days: Int?) = viewModelScope.launch {
        planning.postpone(id, days)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.INFO, R.string.fb_bill_postponed, items.value.firstOrNull { it.id == id }?.name.orEmpty())
    }
}

@Composable
fun RecurringScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: RecurringViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var paying by rememberSaveable { mutableStateOf<String?>(null) }
    var later by rememberSaveable { mutableStateOf<String?>(null) }
    // Overdue means the date has passed, not just the time of day.
    val now = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val monthTotal = items.filter { !it.paused && it.type == TxnType.EXPENSE }.sumOf { r ->
        val perMonth = when (r.rule) {
            RepeatRule.DAILY -> r.amountMinor * 30 / r.intervalN
            RepeatRule.WEEKLY -> r.amountMinor * 52 / 12 / r.intervalN
            RepeatRule.MONTHLY -> r.amountMinor / r.intervalN
            RepeatRule.YEARLY -> r.amountMinor / 12 / r.intervalN
        }
        cat.toBase(perMonth, r.currency) ?: 0
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_recurring), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (items.isEmpty()) {
                    item { EmptyState(Icons.Outlined.EventRepeat, stringResource(R.string.fin_recurring), stringResource(R.string.fin_recurring_empty)) }
                } else {
                    item {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.fin_recurring_monthly, f.money(monthTotal)), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                items(items, key = { it.id }) { r ->
                    val overdue = !r.paused && r.nextDueAt < now
                    GlassCard(Modifier.fillMaxWidth(), onClick = { onEdit(r.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOfNotNull(
                                        stringResource(r.rule.labelRes()),
                                        r.businessUnitId?.let { cat.businessById[it]?.label() },
                                        r.accountId?.let { cat.accountById[it]?.label() },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                f.money(r.amountMinor, r.currency),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (r.type == TxnType.INCOME) ext.income else ext.expense,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when {
                                r.paused -> Pill(stringResource(R.string.fin_paused), container = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), content = MaterialTheme.colorScheme.onSurfaceVariant)
                                overdue -> Pill(stringResource(R.string.fin_overdue) + " · " + f.date(r.nextDueAt), container = ext.expenseContainer, content = ext.expense)
                                else -> Text(stringResource(R.string.fin_next_on, f.date(r.nextDueAt)), style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.weight(1f))
                            if (!r.paused) {
                                TextButton(onClick = { viewModel.skip(r.id) }) { Text(stringResource(R.string.fin_skip)) }
                                TextButton(onClick = { later = r.id }) { Text(stringResource(R.string.fin_postpone)) }
                                TextButton(onClick = { paying = r.id }) {
                                    Text(stringResource(if (r.type == TxnType.INCOME) R.string.fin_mark_received else R.string.fin_mark_paid))
                                }
                            }
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_new_recurring), { onEdit("") }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    later?.let { id ->
        val r = items.firstOrNull { it.id == id } ?: return@let
        FormSheet(
            onDismissRequest = { later = null },
            title = { Text(stringResource(R.string.fin_postpone_title, r.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.fin_postpone_hint, f.date(r.nextDueAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf<Pair<Int?, String>>(
                        1 to stringResource(R.string.fin_postpone_days, f.number(1)),
                        3 to stringResource(R.string.fin_postpone_days, f.number(3)),
                        7 to stringResource(R.string.fin_postpone_days, f.number(7)),
                        15 to stringResource(R.string.fin_postpone_days, f.number(15)),
                        null to stringResource(R.string.fin_postpone_eom),
                    ).forEach { (days, label) ->
                        val to = com.lifora.core.model.finance.BillEvents.postpone(r.nextDueAt, days)
                        GlassCard(Modifier.fillMaxWidth(), onClick = { viewModel.postpone(id, days); later = null }, contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text("→ " + f.date(to), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { later = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    paying?.let { id ->
        val r = items.firstOrNull { it.id == id } ?: return@let
        var amount by rememberSaveable(id) { mutableStateOf(MoneyInput.fromMinor(r.amountMinor, Currencies.byCode(r.currency).minorDigits)) }
        FormSheet(
            onDismissRequest = { paying = null },
            title = { Text(r.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.fin_mark_paid_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AmountField(amount, { amount = it }, Currencies.byCode(r.currency).symbol)
                    if (r.accountId == null) ErrorText(stringResource(R.string.fin_err_account))
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.markPaid(id, amount, r.currency); paying = null }, enabled = r.accountId != null) {
                    Text(stringResource(UiR.string.action_save))
                }
            },
            dismissButton = { TextButton(onClick = { paying = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}

// ------------------------------------------------------------------ Recurring editor

data class RecurringForm(
    val id: String = "",
    val name: String = "",
    val type: TxnType = TxnType.EXPENSE,
    val amount: String = "",
    val businessUnitId: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val personId: String? = null,
    val rule: RepeatRule = RepeatRule.MONTHLY,
    val interval: String = "1",
    val nextDueAt: Long = System.currentTimeMillis(),
    val endAt: Long? = null,
    val remindDays: String = "1",
    val autoPost: Boolean = false,
    val paused: Boolean = false,
    val note: String = "",
    val error: Boolean = false,
    val loaded: Boolean = false,
    val done: Boolean = false,
)

@HiltViewModel
class RecurringEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    private val planning: PlanningRepository,
) : ViewModel() {
    private val editId = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    /** When this bill was paid, put off or skipped (newest first). */
    val history: StateFlow<List<Pair<Long, com.lifora.core.model.finance.BillEventData>>> =
        (editId?.let { planning.history(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _form = MutableStateFlow(RecurringForm())
    val form: StateFlow<RecurringForm> = _form.asStateFlow()

    init {
        viewModelScope.launch {
            val cat = finance.catalog.first()
            val r = editId?.let { id -> planning.recurring.first().firstOrNull { it.id == id } }
            _form.value = if (r != null) {
                RecurringForm(
                    r.id, r.name, r.type, MoneyInput.fromMinor(r.amountMinor, Currencies.byCode(r.currency).minorDigits), r.businessUnitId,
                    r.accountId, r.categoryId, r.personId, r.rule, r.intervalN.toString(), r.nextDueAt, r.endAt, r.remindDays.toString(),
                    r.autoPost, r.paused, r.note, loaded = true,
                )
            } else {
                val bu = cat.businessUnits.firstOrNull { !it.archived }?.id
                val startAccount = savedState.get<String>("accountId")?.takeIf { id -> id.isNotEmpty() && cat.accountById[id] != null }
                val day = savedState.get<Int>("day") ?: 0
                val next = if (day in 1..31) {
                    val today = java.time.LocalDate.now()
                    var d = today.withDayOfMonth(minOf(day, today.lengthOfMonth()))
                    if (!d.isAfter(today)) d = today.plusMonths(1).let { it.withDayOfMonth(minOf(day, it.lengthOfMonth())) }
                    d.atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                } else {
                    System.currentTimeMillis()
                }
                RecurringForm(
                    name = savedState.get<String>("name").orEmpty(), amount = savedState.get<String>("amount").orEmpty(),
                    categoryId = savedState.get<String>("categoryId")?.takeIf { it.isNotEmpty() },
                    businessUnitId = startAccount?.let { cat.accountById[it]?.defaultBusinessUnitId } ?: bu,
                    accountId = startAccount ?: accountsOf(cat, bu).firstOrNull()?.id, nextDueAt = next, loaded = true,
                )
            }
        }
    }

    fun update(block: (RecurringForm) -> RecurringForm) = _form.update { block(it).copy(error = false) }

    fun setBusiness(id: String) = update {
        val list = accountsOf(catalog.value, id)
        it.copy(businessUnitId = id, accountId = it.accountId?.takeIf { a -> list.any { x -> x.id == a } } ?: list.firstOrNull()?.id)
    }

    fun save() {
        val f = _form.value
        val cat = catalog.value
        val currency = f.accountId?.let { cat.accountById[it]?.currency } ?: cat.baseCurrency
        val amount = MoneyInput.toMinor(f.amount, Currencies.byCode(currency).minorDigits)
        if (f.name.isBlank() || amount == null || amount <= 0) {
            _form.update { it.copy(error = true) }
            return
        }
        viewModelScope.launch {
            planning.saveRecurring(
                Recurring(
                    f.id, f.name, f.type, amount, currency, f.accountId, f.businessUnitId, f.categoryId, f.personId, f.rule,
                    f.interval.toIntOrNull()?.coerceIn(1, 99) ?: 1, f.nextDueAt, f.endAt, f.remindDays.toIntOrNull()?.coerceIn(0, 30) ?: 1,
                    f.autoPost, f.paused, f.note,
                ),
            )
            _form.update { it.copy(done = true) }
        }
    }

    fun delete() = viewModelScope.launch {
        editId?.let { planning.deleteRecurring(it) }
        _form.update { it.copy(done = true) }
    }
}

@Composable
fun RecurringEditorScreen(onBack: () -> Unit, viewModel: RecurringEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(form.done) { if (form.done) onBack() }
    val currency = Currencies.byCode(form.accountId?.let { cat.accountById[it]?.currency } ?: cat.baseCurrency)
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(if (form.id.isEmpty()) R.string.fin_new_recurring else R.string.fin_edit_recurring), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            if (form.id.isNotEmpty()) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.fin_delete), viewModel::delete)
        }
        if (!form.loaded) return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SegmentedTabs(
                listOf(stringResource(TxnType.EXPENSE.labelRes()), stringResource(TxnType.INCOME.labelRes())),
                if (form.type == TxnType.INCOME) 1 else 0,
                { i -> viewModel.update { it.copy(type = if (i == 1) TxnType.INCOME else TxnType.EXPENSE, categoryId = null) } },
            )
            GlassCard(Modifier.fillMaxWidth()) {
                AmountField(form.amount, { v -> viewModel.update { it.copy(amount = v) } }, currency.symbol)
                if (form.error) ErrorText(stringResource(R.string.fin_err_amount))
            }
            LiforaTextField(form.name, { v -> viewModel.update { it.copy(name = v) } }, stringResource(R.string.fin_recurring_name), isError = form.error && form.name.isBlank())
            Label(stringResource(R.string.fin_business))
            ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, viewModel::setBusiness)
            Label(stringResource(if (form.type == TxnType.INCOME) R.string.fin_received_into else R.string.fin_paid_from))
            ChipSelector(
                accountsOf(cat, form.businessUnitId, keep = form.accountId).map { ChipOption(it.id, it.label(), FinanceIcons.of(it.type), FinanceIcons.accountColor(it.type)) },
                form.accountId, { id -> viewModel.update { it.copy(accountId = id) } },
            )
            val c = form.categoryId?.let { cat.categoryById[it] }
            PickerRow(stringResource(R.string.fin_category), c?.label() ?: stringResource(R.string.fin_choose_category), c?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Category, { sheet = "cat" })
            PickerRow(stringResource(R.string.fin_person), form.personId?.let { cat.personById[it]?.name } ?: stringResource(R.string.fin_no_person), Icons.Outlined.Person, { sheet = "person" })
            Label(stringResource(R.string.fin_repeat))
            ChipSelector(RepeatRule.entries.map { ChipOption(it, stringResource(it.labelRes())) }, form.rule, { r -> viewModel.update { it.copy(rule = r) } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(form.interval, { v -> viewModel.update { it.copy(interval = v.filter(Char::isDigit).take(2)) } }, stringResource(R.string.fin_every_n), Modifier.weight(1f), keyboardType = KeyboardType.Number)
                LiforaTextField(form.remindDays, { v -> viewModel.update { it.copy(remindDays = v.filter(Char::isDigit).take(2)) } }, stringResource(R.string.fin_remind_days), Modifier.weight(1f), keyboardType = KeyboardType.Number)
            }
            DateRow(stringResource(R.string.fin_next_due), form.nextDueAt, { v -> v?.let { m -> viewModel.update { it.copy(nextDueAt = m) } } })
            DateRow(stringResource(R.string.fin_end_date), form.endAt, { v -> viewModel.update { it.copy(endAt = v) } }, clearable = true)
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.fin_auto_post), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.fin_auto_post_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(form.autoPost, { v -> viewModel.update { it.copy(autoPost = v) } })
                }
                if (form.id.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fin_paused), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(form.paused, { v -> viewModel.update { it.copy(paused = v) } })
                    }
                }
            }
            LiforaTextField(form.note, { v -> viewModel.update { it.copy(note = v) } }, stringResource(R.string.fin_note))
            // The bill's history: paid (how much), put off (from → to), skipped.
            val history by viewModel.history.collectAsStateWithLifecycle()
            if (history.isNotEmpty()) {
                val f = LocalAppFormatter.current
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_bill_history), style = MaterialTheme.typography.titleSmall)
                    history.take(24).forEach { (at, e) ->
                        val text = when (e.event) {
                            com.lifora.core.model.finance.BillEvents.PAID -> stringResource(R.string.fin_bill_paid, f.money(e.amountMinor, e.currency.ifEmpty { cat.baseCurrency }), f.date(e.fromAt))
                            com.lifora.core.model.finance.BillEvents.POSTPONED -> stringResource(R.string.fin_bill_postponed, f.date(e.fromAt), f.date(e.toAt))
                            else -> stringResource(R.string.fin_bill_skipped, f.date(e.fromAt))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(f.date(at), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
                            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.fin_save), onClick = viewModel::save, modifier = Modifier.fillMaxWidth())
        }
    }
    when (sheet) {
        "cat" -> PickerSheet(
            stringResource(R.string.fin_category),
            categoryItems(cat, if (form.type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE),
            form.categoryId, { id -> viewModel.update { it.copy(categoryId = id) } }, { sheet = null },
        )
        "person" -> PickerSheet(
            stringResource(R.string.fin_person),
            listOf(PickItem("", stringResource(R.string.fin_no_person))) + personItems(cat),
            form.personId ?: "", { id -> viewModel.update { it.copy(personId = id.ifEmpty { null }) } }, { sheet = null },
        )
    }
}

// ------------------------------------------------------------------ Budgets

@HiltViewModel
class BudgetsViewModel @Inject constructor(finance: FinanceRepository, txns: TransactionRepository, private val planning: PlanningRepository) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val uses: StateFlow<List<BudgetUse>> = combine(
        planning.budgets,
        YearMonth.now().range().let { (a, b) -> txns.observeRange(a, b) },
        finance.catalog,
    ) { budgets, month, cat ->
        budgets.map { b -> BudgetUse(b, BudgetMath.spent(b, month, { cat.topCategoryOf(it) }) { cat.base(it) }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun save(b: Budget) = viewModelScope.launch { planning.saveBudget(b) }
    fun delete(id: String) = viewModelScope.launch { planning.deleteBudget(id) }
}

@Composable
fun BudgetsScreen(onBack: () -> Unit, viewModel: BudgetsViewModel = hiltViewModel()) {
    val uses by viewModel.uses.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_budgets), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (uses.isEmpty()) item { EmptyState(Icons.Outlined.Savings, stringResource(R.string.fin_budgets), stringResource(R.string.fin_budgets_empty)) }
                items(uses, key = { it.budget.id }) { u ->
                    GlassCard(Modifier.fillMaxWidth()) { BudgetBar(u, cat) { editing = u.budget.id } }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_new_budget), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    editing?.let { id ->
        val existing = uses.firstOrNull { it.budget.id == id }?.budget
        var amount by rememberSaveable(id) { mutableStateOf(existing?.amountMinor?.let { MoneyInput.fromMinor(it) }.orEmpty()) }
        var category by rememberSaveable(id) { mutableStateOf(existing?.categoryId) }
        var business by rememberSaveable(id) { mutableStateOf(existing?.businessUnitId) }
        var alert by rememberSaveable(id) { mutableStateOf((existing?.alertPct ?: 80).toString()) }
        var pick by rememberSaveable { mutableStateOf(false) }
        FormSheet(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (existing == null) R.string.fin_new_budget else R.string.fin_edit_budget)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(amount, { amount = it }, Currencies.byCode(cat.baseCurrency).symbol, label = stringResource(R.string.fin_budget_monthly))
                    PickerRow(
                        stringResource(R.string.fin_category),
                        category?.let { cat.categoryById[it]?.label() } ?: stringResource(R.string.fin_all_spending),
                        Icons.Outlined.Category, { pick = true },
                    )
                    Label(stringResource(R.string.fin_business))
                    ChipSelector(listOf(ChipOption<String?>(null, stringResource(R.string.fin_all))) + businessChips(cat, business).map { ChipOption<String?>(it.value, it.label, it.icon, it.color) }, business, { business = it })
                    LiforaTextField(alert, { alert = it.filter(Char::isDigit).take(3) }, stringResource(R.string.fin_alert_pct), keyboardType = KeyboardType.Number)
                    if (existing != null) {
                        TextButton(onClick = { viewModel.delete(existing.id); editing = null }) { Text(stringResource(R.string.fin_delete), color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            confirmButton = {
                val minor = MoneyInput.toMinor(amount)
                TextButton(onClick = {
                    viewModel.save(Budget(existing?.id.orEmpty(), category, business, minor ?: 0, alert.toIntOrNull()?.coerceIn(10, 100) ?: 80))
                    editing = null
                }, enabled = (minor ?: 0) > 0) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
        if (pick) {
            PickerSheet(
                stringResource(R.string.fin_category),
                listOf(PickItem("", stringResource(R.string.fin_all_spending))) + categoryItems(cat, CategoryKind.EXPENSE),
                category ?: "", { category = it.ifEmpty { null } }, { pick = false },
            )
        }
    }
}
