package com.lifora.feature.finance

import com.lifora.core.designsystem.component.ActionIcon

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
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.lifora.core.data.finance.DocInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.SalesRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.Item
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.TxnLine
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

data class LineDraft(
    val key: Long,
    val itemId: String? = null,
    val name: String = "",
    val qty: String = "1",
    val unit: String = "",
    val price: String = "",
    val cost: String = "",
)

enum class DocError { LINES, PERSON, ACCOUNT, TOTAL }

data class DocForm(
    val kind: DocKind = DocKind.SALE,
    val businessUnitId: String? = null,
    val personId: String? = null,
    val accountId: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val lines: List<LineDraft> = emptyList(),
    val discount: String = "",
    /** Null means "all paid now". */
    val paid: String? = null,
    val dueAt: Long? = null,
    val note: String = "",
    val error: DocError? = null,
    val savedId: String? = null,
)

internal fun qtyMilli(text: String): Long? =
    runCatching { BigDecimal(MoneyInput.sanitize(text, 3).trimEnd('.').ifEmpty { "0" }).movePointRight(3).longValueExact() }.getOrNull()

@HiltViewModel
class DocEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    private val sales: SalesRepository,
) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val items: StateFlow<List<Item>> = sales.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _form = MutableStateFlow(
        DocForm(
            kind = if (savedState.get<String>("kind") == "PURCHASE") DocKind.PURCHASE else DocKind.SALE,
            businessUnitId = savedState.get<String>("businessId")?.takeIf { it.isNotEmpty() },
            personId = savedState.get<String>("personId")?.takeIf { it.isNotEmpty() },
        ),
    )
    val form: StateFlow<DocForm> = _form.asStateFlow()
    private var nextKey = 1L

    init {
        viewModelScope.launch {
            val cat = finance.catalog.first()
            _form.update { f ->
                val bu = f.businessUnitId ?: cat.businessUnits.firstOrNull { it.systemKey != "personal" && !it.archived }?.id ?: cat.businessUnits.firstOrNull()?.id
                f.copy(businessUnitId = bu, accountId = accountsOf(cat, bu).firstOrNull()?.id)
            }
        }
    }

    fun update(block: (DocForm) -> DocForm) = _form.update { block(it).copy(error = null) }

    fun setBusiness(id: String) = update {
        val list = accountsOf(catalog.value, id)
        it.copy(businessUnitId = id, accountId = it.accountId?.takeIf { a -> list.any { x -> x.id == a } } ?: list.firstOrNull()?.id)
    }

    fun addLine(item: Item?) = update { f ->
        val digits = currencyDigits()
        val line = if (item == null) {
            LineDraft(nextKey++)
        } else {
            val price = if (f.kind == DocKind.SALE) item.salePriceMinor else item.costPriceMinor
            LineDraft(
                nextKey++, item.id, item.name, "1", item.unit,
                price.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty(),
                item.costPriceMinor.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty(),
            )
        }
        f.copy(lines = f.lines + line)
    }

    fun updateLine(key: Long, block: (LineDraft) -> LineDraft) = update { f -> f.copy(lines = f.lines.map { if (it.key == key) block(it) else it }) }
    fun removeLine(key: Long) = update { f -> f.copy(lines = f.lines.filterNot { it.key == key }) }

    fun addPerson(name: String, phone: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val role = if (_form.value.kind == DocKind.SALE) com.lifora.core.model.finance.PersonRole.CUSTOMER else com.lifora.core.model.finance.PersonRole.SUPPLIER
            val id = finance.savePerson(Person("", name, phone, roles = setOf(role)))
            update { it.copy(personId = id) }
        }
    }

    /**
     * Fills the sale from an order message: each line becomes an item (a saved item of the same name brings its
     * price), the customer is matched by phone or name, and the address goes into the note.
     */
    fun fromOrder(message: String) {
        val o = com.lifora.core.model.finance.OrderText.parse(message)
        val cat = catalog.value
        val digits = currencyDigits()
        val saved = items.value.filter { !it.archived }
        update { f ->
            val lines = o.lines.map { l ->
                val match = saved.firstOrNull { it.name.equals(l.name, true) }
                    ?: saved.firstOrNull { it.name.contains(l.name, true) || l.name.contains(it.name, true) }
                val price = l.price.ifEmpty { match?.salePriceMinor?.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty() }
                LineDraft(nextKey++, match?.id, match?.name ?: l.name, l.qty, l.unit.ifEmpty { match?.unit.orEmpty() }, price,
                    match?.costPriceMinor?.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty())
            }
            val digitsOnly = { s: String -> s.filter(Char::isDigit).takeLast(10) }
            val person = cat.people.firstOrNull { o.phone.isNotEmpty() && it.phone.isNotEmpty() && digitsOnly(it.phone) == digitsOnly(o.phone) }
                ?: cat.people.firstOrNull { o.customer.isNotBlank() && it.name.equals(o.customer, true) }
            val extra = listOfNotNull(
                o.customer.takeIf { it.isNotBlank() && person == null },
                o.phone.takeIf { it.isNotBlank() && person == null },
                o.address.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            f.copy(
                lines = f.lines.filter { it.name.isNotBlank() } + lines,
                personId = person?.id ?: f.personId,
                note = listOf(f.note, extra).filter { it.isNotBlank() }.joinToString("\n"),
            )
        }
    }

    internal fun currency(): String = _form.value.accountId?.let { catalog.value.accountById[it]?.currency } ?: catalog.value.baseCurrency
    private fun currencyDigits() = Currencies.byCode(currency()).minorDigits

    internal fun lineModels(f: DocForm = _form.value): List<TxnLine>? {
        val digits = currencyDigits()
        return f.lines.map { d ->
            val q = qtyMilli(d.qty) ?: return null
            val p = MoneyInput.toMinor(d.price, digits) ?: return null
            if (d.name.isBlank() || q <= 0 || p <= 0) return null
            TxnLine("", "", d.itemId, d.name, q, d.unit, p, if (f.kind == DocKind.SALE) MoneyInput.toMinor(d.cost, digits) ?: 0 else 0)
        }
    }

    fun totals(f: DocForm): Triple<Long, Long, Long> {
        val digits = currencyDigits()
        val gross = lineModels(f)?.sumOf { it.totalMinor } ?: f.lines.sumOf { d ->
            val q = qtyMilli(d.qty) ?: 0
            val p = MoneyInput.toMinor(d.price, digits) ?: 0
            p * q / 1000
        }
        val total = gross - (MoneyInput.toMinor(f.discount, digits) ?: 0)
        val paid = f.paid?.let { MoneyInput.toMinor(it, digits) ?: 0 } ?: total
        return Triple(gross, total, paid.coerceIn(0, total.coerceAtLeast(0)))
    }

    fun save() {
        val f = _form.value
        val lines = lineModels(f)
        val (_, total, paid) = totals(f)
        val error = when {
            lines == null || lines.isEmpty() -> DocError.LINES
            total <= 0 -> DocError.TOTAL
            f.accountId == null -> DocError.ACCOUNT
            paid < total && f.personId == null -> DocError.PERSON
            else -> null
        }
        if (error != null) {
            _form.update { it.copy(error = error) }
            return
        }
        viewModelScope.launch {
            val id = sales.save(
                DocInput(
                    kind = f.kind, businessUnitId = f.businessUnitId, accountId = f.accountId!!, currency = currency(), personId = f.personId,
                    occurredAt = f.occurredAt, lines = lines!!, discountMinor = MoneyInput.toMinor(f.discount, currencyDigits()) ?: 0,
                    paidMinor = paid, creditDueAt = f.dueAt, note = f.note,
                ),
            )
            _form.update { it.copy(savedId = id) }
        }
    }
}

@Composable
fun DocEditorScreen(onBack: () -> Unit, viewModel: DocEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var addPerson by rememberSaveable { mutableStateOf(false) }
    var pasting by rememberSaveable { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(form.savedId) { if (form.savedId != null) onBack() }
    if (pasting) {
        var text by androidx.compose.runtime.remember {
            mutableStateOf(context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty())
        }
        val preview = com.lifora.core.model.finance.OrderText.parse(text)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pasting = false },
            title = { Text(stringResource(R.string.ord_paste)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ord_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10)
                    if (preview.lines.isNotEmpty()) Text(stringResource(R.string.ord_found, preview.lines.size) + "\n" + preview.lines.joinToString("\n") { "• ${it.name} × ${it.qty} ${it.unit}" + if (it.price.isNotEmpty()) " @ ${it.price}" else "" },
                        style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(enabled = preview.lines.isNotEmpty(), onClick = { viewModel.fromOrder(text); pasting = false }) { Text(stringResource(R.string.ord_fill)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { pasting = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    val sale = form.kind == DocKind.SALE
    val cur = viewModel.currency()
    val symbol = Currencies.byCode(cur).symbol
    val (gross, total, paid) = viewModel.totals(form)
    val credit = (total - paid).coerceAtLeast(0)

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(if (sale) R.string.fin_new_sale else R.string.fin_new_purchase), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            if (sale) com.lifora.core.designsystem.component.GlassIconButton(Icons.Outlined.ContentPaste, stringResource(R.string.ord_paste), { pasting = true })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Label(stringResource(R.string.fin_business))
            ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, viewModel::setBusiness)
            PickerRow(
                stringResource(if (sale) R.string.fin_customer else R.string.fin_supplier),
                form.personId?.let { cat.personById[it]?.name } ?: stringResource(R.string.fin_no_person),
                Icons.Outlined.Person,
                onClick = { if (cat.people.isEmpty()) addPerson = true else sheet = "person" },
            )
            Label(stringResource(R.string.fin_items))
            form.lines.forEach { d ->
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiforaTextField(d.name, { v -> viewModel.updateLine(d.key) { it.copy(name = v) } }, stringResource(R.string.fin_item_name), Modifier.weight(1f))
                        ActionIcon(Icons.Outlined.Close, stringResource(R.string.fin_delete), { viewModel.removeLine(d.key) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiforaTextField(d.qty, { v -> viewModel.updateLine(d.key) { it.copy(qty = MoneyInput.sanitize(v, 3)) } }, stringResource(R.string.fin_qty), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, decimals = 3)
                        LiforaTextField(d.unit, { v -> viewModel.updateLine(d.key) { it.copy(unit = v) } }, stringResource(R.string.fin_unit), Modifier.weight(1f))
                        LiforaTextField(d.price, { v -> viewModel.updateLine(d.key) { it.copy(price = MoneyInput.sanitize(v)) } }, stringResource(R.string.fin_unit_price, symbol), Modifier.weight(1.3f), keyboardType = KeyboardType.Decimal)
                    }
                    if (sale) {
                        LiforaTextField(
                            d.cost, { v -> viewModel.updateLine(d.key) { it.copy(cost = MoneyInput.sanitize(v)) } },
                            stringResource(R.string.fin_unit_cost, symbol), keyboardType = KeyboardType.Decimal,
                            supporting = stringResource(R.string.fin_unit_cost_hint),
                        )
                    }
                }
            }
            if (form.error == DocError.LINES) ErrorText(stringResource(R.string.fin_err_lines))
            TextButton(onClick = { sheet = "item" }) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.fin_add_line))
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Row { Text(stringResource(R.string.fin_subtotal), Modifier.weight(1f)); Text(f.money(gross, cur)) }
                LiforaTextField(form.discount, { v -> viewModel.update { it.copy(discount = MoneyInput.sanitize(v)) } }, stringResource(R.string.fin_discount), keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(6.dp))
                Row { Text(stringResource(R.string.fin_total), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(f.money(total, cur), style = MaterialTheme.typography.titleLarge) }
                if (form.error == DocError.TOTAL) ErrorText(stringResource(R.string.fin_err_amount))
                Spacer(Modifier.height(8.dp))
                LiforaTextField(
                    form.paid ?: MoneyInput.fromMinor(total.coerceAtLeast(0), Currencies.byCode(cur).minorDigits),
                    { v -> viewModel.update { it.copy(paid = MoneyInput.sanitize(v)) } },
                    stringResource(if (sale) R.string.fin_received_now else R.string.fin_paid_now),
                    keyboardType = KeyboardType.Decimal,
                )
                if (credit > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(if (sale) R.string.fin_credit_sale else R.string.fin_credit_purchase, f.money(credit, cur)),
                        style = MaterialTheme.typography.bodyMedium, color = if (sale) ext.income else ext.expense,
                    )
                    DateRow(stringResource(R.string.fin_due_date), form.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
                }
                if (form.error == DocError.PERSON) ErrorText(stringResource(R.string.fin_err_credit_person))
            }
            Label(stringResource(if (sale) R.string.fin_received_into else R.string.fin_paid_from))
            ChipSelector(
                accountsOf(cat, form.businessUnitId, keep = form.accountId).map { com.lifora.core.ui.ChipOption(it.id, it.label(), com.lifora.core.ui.FinanceIcons.of(it.type), com.lifora.core.ui.FinanceIcons.accountColor(it.type)) } +
                    com.lifora.core.ui.ChipOption("__other__", stringResource(R.string.fin_other_account), androidx.compose.material.icons.Icons.Outlined.Inventory2, null),
                form.accountId,
                { id -> if (id == "__other__") sheet = "account" else viewModel.update { it.copy(accountId = id) } },
            )
            if (form.error == DocError.ACCOUNT) ErrorText(stringResource(R.string.fin_err_account))
            DateRow(stringResource(R.string.fin_date), form.occurredAt, { v -> v?.let { m -> viewModel.update { it.copy(occurredAt = m) } } })
            LiforaTextField(form.note, { v -> viewModel.update { it.copy(note = v) } }, stringResource(R.string.fin_note), singleLine = false)
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.fin_save), onClick = viewModel::save, modifier = Modifier.fillMaxWidth())
        }
    }
    when (sheet) {
        "person" -> PickerSheet(
            title = stringResource(if (sale) R.string.fin_customer else R.string.fin_supplier),
            items = listOf(PickItem("", stringResource(R.string.fin_no_person))) + personItems(cat),
            selected = form.personId ?: "",
            onPick = { id -> viewModel.update { it.copy(personId = id.ifEmpty { null }) } },
            onDismiss = { sheet = null },
            onAdd = { sheet = null; addPerson = true },
            addLabel = stringResource(R.string.fin_add_person),
        )
        "item" -> {
            val own = items.filter { !it.archived && (it.businessUnitId == form.businessUnitId || it.businessUnitId == null) }
            PickerSheet(
                title = stringResource(R.string.fin_add_line),
                items = own.map { PickItem(it.id, it.name, subtitle = itemSubtitle(it, cur)) },
                selected = null,
                onPick = { id -> viewModel.addLine(own.firstOrNull { it.id == id }) },
                onDismiss = { sheet = null },
                onAdd = { sheet = null; viewModel.addLine(null) },
                addLabel = stringResource(R.string.fin_new_item_line),
            )
        }
        "account" -> PickerSheet(
            title = stringResource(R.string.fin_all_accounts),
            items = allAccountItems(cat),
            selected = form.accountId,
            onPick = { id -> viewModel.update { it.copy(accountId = id) } },
            onDismiss = { sheet = null },
        )
    }
    if (addPerson) AddPersonDialog(onSave = viewModel::addPerson, onDismiss = { addPerson = false })
}

@Composable
private fun itemSubtitle(i: Item, currency: String): String? {
    val f = LocalAppFormatter.current
    return listOfNotNull(
        i.salePriceMinor.takeIf { it > 0 }?.let { stringResource(R.string.fin_sale_price) + " " + f.money(it, currency) },
        i.costPriceMinor.takeIf { it > 0 }?.let { stringResource(R.string.fin_cost_price) + " " + f.money(it, currency) },
        i.unit.ifBlank { null },
    ).joinToString(" · ").ifEmpty { null }
}

// ------------------------------------------------------------------ Items

@HiltViewModel
class ItemsViewModel @Inject constructor(savedState: SavedStateHandle, finance: FinanceRepository, private val sales: SalesRepository) : ViewModel() {
    val businessId: String? = savedState.get<String>("businessId")?.takeIf { it.isNotEmpty() }
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val items: StateFlow<List<Item>> = sales.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun save(i: Item) = viewModelScope.launch { sales.saveItem(i) }
    fun delete(id: String) = viewModelScope.launch { sales.deleteItem(id) }
}

@Composable
fun ItemsScreen(onBack: () -> Unit, viewModel: ItemsViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = items.filter { viewModel.businessId == null || it.businessUnitId == viewModel.businessId }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(
                stringResource(R.string.fin_items) + (viewModel.businessId?.let { cat.businessById[it]?.label() }?.let { " · $it" } ?: ""),
                onBack = onBack, backDescription = stringResource(UiR.string.action_back),
            )
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (shown.isEmpty()) item { EmptyState(Icons.Outlined.Inventory2, stringResource(R.string.fin_items), stringResource(R.string.fin_items_empty)) }
                items(shown, key = { it.id }) { i ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { editing = i.id }, contentPadding = PaddingValues(14.dp)) {
                        Text(i.name, style = MaterialTheme.typography.titleMedium)
                        itemSubtitle(i, cat.baseCurrency)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_new_item), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    editing?.let { id ->
        ItemSheet(items.firstOrNull { it.id == id }, viewModel.businessId, cat.baseCurrency, viewModel::save, { viewModel.delete(it) }) { editing = null }
    }
}

@Composable
private fun ItemSheet(existing: Item?, businessId: String?, currency: String, onSave: (Item) -> Unit, onDelete: (String) -> Unit, onDismiss: () -> Unit) {
    val digits = Currencies.byCode(currency).minorDigits
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(existing?.unit.orEmpty()) }
    var sale by rememberSaveable { mutableStateOf(existing?.salePriceMinor?.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty()) }
    var cost by rememberSaveable { mutableStateOf(existing?.costPriceMinor?.takeIf { it > 0 }?.let { MoneyInput.fromMinor(it, digits) }.orEmpty()) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.fin_new_item else R.string.fin_edit_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_item_name))
                LiforaTextField(unit, { unit = it }, stringResource(R.string.fin_unit))
                LiforaTextField(sale, { sale = MoneyInput.sanitize(it) }, stringResource(R.string.fin_sale_price), keyboardType = KeyboardType.Decimal)
                LiforaTextField(cost, { cost = MoneyInput.sanitize(it) }, stringResource(R.string.fin_cost_price), keyboardType = KeyboardType.Decimal)
                if (existing != null) {
                    TextButton(onClick = { onDelete(existing.id); onDismiss() }) {
                        Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.fin_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    Item(
                        existing?.id.orEmpty(), existing?.businessUnitId ?: businessId, name, unit,
                        MoneyInput.toMinor(sale, digits) ?: 0, MoneyInput.toMinor(cost, digits) ?: 0,
                    ),
                )
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
