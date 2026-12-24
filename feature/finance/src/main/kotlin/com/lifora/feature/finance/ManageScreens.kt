package com.lifora.feature.finance

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DeleteOutline
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import java.math.BigDecimal
import com.lifora.core.ui.R as UiR

// ------------------------------------------------------------------ Account editor

@Composable
fun AccountEditorScreen(onBack: () -> Unit, onOpenTxn: (String) -> Unit, viewModel: AccountEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    var pickCurrency by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var moveTo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(form.done) { if (form.done) onBack() }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(
            title = stringResource(if (form.id.isEmpty()) R.string.fin_new_account else R.string.fin_edit_account),
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        )
        if (!form.loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val placeholder = cat.accountById[form.id]?.takeIf { form.systemKey != null }?.label()
            LiforaTextField(
                form.name,
                { v -> viewModel.update { it.copy(name = v) } },
                placeholder ?: stringResource(R.string.fin_account_name),
                isError = form.errorName,
                supporting = if (form.errorName) stringResource(R.string.fin_err_name) else null,
            )
            Label(stringResource(R.string.fin_account_type))
            ChipSelector(
                AccountType.entries.map { ChipOption(it, stringResource(it.labelRes()), FinanceIcons.of(it), FinanceIcons.accountColor(it)) },
                form.type,
                { t -> viewModel.update { it.copy(type = t) } },
            )
            PickerRow(stringResource(R.string.fin_currency), "${form.currency} (${Currencies.byCode(form.currency).symbol})", Icons.Outlined.CurrencyExchange, { pickCurrency = true })
            if (form.inUse) {
                // Changing the opening balance later would silently rewrite every total; corrections go through "Adjust balance".
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_opening_balance) + ": " + LocalAppFormatter.current.money(
                        com.lifora.core.common.MoneyInput.toMinor(form.opening.ifEmpty { "0" }, Currencies.byCode(form.currency).minorDigits) ?: 0, form.currency,
                    ), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.fin_opening_locked_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LiforaTextField(
                    form.opening,
                    { v -> viewModel.update { it.copy(opening = com.lifora.core.common.MoneyInput.sanitize(v)) } },
                    stringResource(R.string.fin_opening_balance),
                    keyboardType = KeyboardType.Decimal,
                )
            }
            // Accounts are shared by all businesses; this only says which business usually uses it (or none: common cash).
            Label(stringResource(R.string.fin_account_business))
            ChipSelector(
                listOf(ChipOption("", stringResource(R.string.fin_common_money))) + businessChips(cat, form.defaultBusinessUnitId),
                form.defaultBusinessUnitId ?: "",
                { id -> viewModel.update { it.copy(defaultBusinessUnitId = id.ifEmpty { null }) } },
            )
            Text(stringResource(R.string.fin_account_shared_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LiforaTextField(form.note, { v -> viewModel.update { it.copy(note = v) } }, stringResource(R.string.fin_note))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.fin_archived), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(form.archived, { v -> viewModel.update { it.copy(archived = v) } })
                }
                if (form.inUse) Text(stringResource(R.string.fin_account_in_use), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (recent.isNotEmpty()) {
                Label(stringResource(R.string.fin_tab_txns))
                recent.forEach { t -> TxnRow(t, cat, onClick = { onOpenTxn(t.id) }) }
            }
            if (form.id.isNotEmpty()) {
                androidx.compose.material3.OutlinedButton(onClick = { removing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ft_remove_account), color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.fin_save), onClick = viewModel::save, modifier = Modifier.fillMaxWidth())
        }
    }
    val keptNote = stringResource(R.string.ft_kept_note)
    val accName = form.name.ifBlank { cat.accountById[form.id]?.label().orEmpty() }
    if (removing) {
        // Archive (as before), to Trash with its transactions, or move its transactions to another account first.
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(R.string.ft_remove_account) + "?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.TextButton(onClick = { removing = false; viewModel.update { it.copy(archived = true) }; viewModel.save() }) {
                        Text(stringResource(R.string.ft_rm_archive))
                    }
                    Text(stringResource(R.string.ft_rm_archive_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.TextButton(onClick = { removing = false; viewModel.deleteAccount(com.lifora.core.data.finance.AccountDeleteMode.TRASH_WITH_TXNS, null, keptNote, accName) }) {
                        Text(stringResource(R.string.ft_rm_trash), color = MaterialTheme.colorScheme.error)
                    }
                    Text(stringResource(R.string.ft_rm_trash_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.TextButton(onClick = { removing = false; moveTo = true }) { Text(stringResource(R.string.ft_rm_move)) }
                    Text(stringResource(R.string.ft_rm_move_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { removing = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (moveTo) {
        PickerSheet(
            stringResource(R.string.ft_rm_move),
            cat.accounts.filter { it.account.id != form.id && !it.account.archived && it.account.currency == form.currency }.map { PickItem(it.account.id, it.account.label()) },
            null,
            { to -> viewModel.deleteAccount(com.lifora.core.data.finance.AccountDeleteMode.MOVE_TXNS, to, keptNote, accName) },
            { moveTo = false },
        )
    }
    if (pickCurrency) {
        PickerSheet(
            stringResource(R.string.fin_currency),
            Currencies.all.map { PickItem(it.code, "${it.code} (${it.symbol})") },
            form.currency,
            { c -> viewModel.update { it.copy(currency = c) } },
            { pickCurrency = false },
        )
    }
}

// ------------------------------------------------------------------ Icon + colour pickers

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorIconPicker(color: Long, icon: String, onColor: (Long) -> Unit, onIcon: (String) -> Unit) {
    Label(stringResource(R.string.fin_color))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FinanceIcons.colors.forEach { c ->
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .then(if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { onColor(c) },
            )
        }
    }
    Label(stringResource(R.string.fin_icon))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FinanceIcons.all.forEach { (key, vector) ->
            val on = key == icon
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Color(color) else MaterialTheme.colorScheme.primary.copy(alpha = 0.06f))
                    .clickable { onIcon(key) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(vector, key, tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ Business units

@Composable
fun BusinessUnitsScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}, viewModel: CatalogViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_manage_business), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cat.businessUnits, key = { it.id }) { b ->
                    GlassCard(Modifier.fillMaxWidth().reveal(cat.businessUnits.indexOf(b)), onClick = { onOpen(b.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GradientIcon(FinanceIcons.of(b.icon), FinanceIcons.gradient(b.color), size = 42.dp, iconSize = 21.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(b.label(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (b.archived) Text(stringResource(R.string.fin_archived).substringBefore(" ("), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_new_business), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    editing?.let { id ->
        val existing = cat.businessById[id]
        BusinessDialog(existing, onSave = viewModel::saveBusiness, onDismiss = { editing = null })
    }
}

@Composable
internal fun BusinessDialog(existing: BusinessUnit?, onSave: (BusinessUnit) -> Unit, onDismiss: () -> Unit) {
    val shownName = existing?.label().orEmpty()
    var name by rememberSaveable { mutableStateOf(existing?.name ?: if (existing?.systemKey != null) shownName else "") }
    var color by rememberSaveable { mutableLongStateOf(existing?.color ?: FinanceIcons.colors.first()) }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: "store") }
    var archived by rememberSaveable { mutableStateOf(existing?.archived ?: false) }
    FormSheet(
        onDismissRequest = onDismiss,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        title = { Text(stringResource(if (existing == null) R.string.fin_new_business else R.string.fin_edit_business)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_business_name))
                ColorIconPicker(color, icon, { color = it }, { icon = it })
                if (existing != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fin_archived), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(archived, { archived = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val keepKey = existing?.systemKey?.takeIf { existing.name == null && name == shownName }
                onSave(BusinessUnit(existing?.id.orEmpty(), name.takeIf { keepKey == null }, keepKey, color, icon, archived, existing?.sort ?: 0))
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}

// ------------------------------------------------------------------ Categories

@Composable
fun CategoriesScreen(onBack: () -> Unit, viewModel: CatalogViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var kindTab by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = if (kindTab == 0) CategoryKind.EXPENSE else CategoryKind.INCOME
    val list = categoryItems(cat, kind, includeArchived = true)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_manage_categories), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            SegmentedTabs(
                listOf(stringResource(R.string.fin_expense_categories), stringResource(R.string.fin_income_categories)),
                kindTab,
                { kindTab = it },
                Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list, key = { it.value }) { item ->
                    val c = cat.categoryById[item.value]
                    GlassCard(
                        Modifier.fillMaxWidth().padding(start = if (item.indent) 28.dp else 0.dp),
                        onClick = { editing = item.value },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GradientIcon(item.icon!!, item.colors!!, size = 34.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(item.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), color = if (c?.archived == true) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_new_category), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    editing?.let { id ->
        CategoryDialog(cat.categoryById[id], kind, cat.categories.filter { it.kind == kind && it.parentId == null && it.id != id }, viewModel::saveCategory) { editing = null }
    }
}

@Composable
private fun CategoryDialog(existing: Category?, kind: CategoryKind, parents: List<Category>, onSave: (Category) -> Unit, onDismiss: () -> Unit) {
    val shownName = existing?.label().orEmpty()
    var name by rememberSaveable { mutableStateOf(if (existing != null) shownName else "") }
    var color by rememberSaveable { mutableLongStateOf(existing?.color ?: FinanceIcons.colors.first()) }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: "more") }
    var parent by rememberSaveable { mutableStateOf(existing?.parentId) }
    var archived by rememberSaveable { mutableStateOf(existing?.archived ?: false) }
    var pickParent by rememberSaveable { mutableStateOf(false) }
    val parentName = parent?.let { p -> parents.firstOrNull { it.id == p } }?.label() ?: stringResource(R.string.fin_top_level)
    FormSheet(
        onDismissRequest = onDismiss,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        title = { Text(stringResource(if (existing == null) R.string.fin_new_category else R.string.fin_edit_category)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_category_name))
                PickerRow(stringResource(R.string.fin_parent), parentName, FinanceIcons.of(icon), { pickParent = true })
                ColorIconPicker(color, icon, { color = it }, { icon = it })
                if (existing != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fin_archived), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(archived, { archived = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val keepKey = existing?.systemKey?.takeIf { existing.name == null && name == shownName }
                onSave(Category(existing?.id.orEmpty(), name.takeIf { keepKey == null }, keepKey, kind, parent, icon, color, archived, existing?.sort ?: 999))
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
    if (pickParent) {
        val top = stringResource(R.string.fin_top_level)
        PickerSheet(
            stringResource(R.string.fin_parent),
            listOf(PickItem("", top)) + parents.map { PickItem(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) },
            parent ?: "",
            { parent = it.ifEmpty { null } },
            { pickParent = false },
        )
    }
}

// ------------------------------------------------------------------ Exchange rates

@Composable
fun ExchangeRatesScreen(onBack: () -> Unit, viewModel: CatalogViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val history by viewModel.fxHistory.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    var pickCurrency by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_manage_rates), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(stringResource(R.string.fin_rates_note, cat.baseCurrency), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (cat.rates.isEmpty()) {
                    item { EmptyState(Icons.Outlined.CurrencyExchange, stringResource(R.string.fin_manage_rates), stringResource(R.string.fin_rates_empty)) }
                }
                items(cat.rates.values.toList(), key = { it.currency }) { r ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { adding = r.currency }, contentPadding = PaddingValues(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.fin_rate_line, r.currency, f.digits(BigDecimal.valueOf(r.ratePerUnitMicros).movePointLeft(6).stripTrailingZeros().toPlainString()), cat.baseCurrency),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.fin_delete), { viewModel.deleteRate(r.currency) })
                        }
                        val past = history.filter { it.currency == r.currency }.drop(1).take(5)
                        if (past.isNotEmpty()) {
                            Text(stringResource(R.string.fin_rate_history), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            past.forEach { h ->
                                Text(
                                    f.date(h.at) + " · " + f.digits(BigDecimal.valueOf(h.ratePerUnitMicros).movePointLeft(6).stripTrailingZeros().toPlainString()) + " " + cat.baseCurrency,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_add_rate), { pickCurrency = true }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (pickCurrency) {
        PickerSheet(
            stringResource(R.string.fin_currency),
            Currencies.all.filter { it.code != cat.baseCurrency }.map { PickItem(it.code, "${it.code} (${it.symbol})") },
            null,
            { adding = it },
            { pickCurrency = false },
        )
    }
    adding?.let { code ->
        var text by rememberSaveable(code) {
            mutableStateOf(cat.rates[code]?.let { BigDecimal.valueOf(it.ratePerUnitMicros).movePointLeft(6).stripTrailingZeros().toPlainString() }.orEmpty())
        }
        var error by rememberSaveable { mutableStateOf(false) }
        FormSheet(
            onDismissRequest = { adding = null },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.fin_rate_value, code, cat.baseCurrency)) },
            text = { LiforaTextField(text, { text = it; error = false }, cat.baseCurrency, keyboardType = KeyboardType.Decimal, decimals = 6, isError = error) },
            confirmButton = {
                TextButton(onClick = { if (viewModel.saveRate(code, text)) adding = null else error = true }) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}
