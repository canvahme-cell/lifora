package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import com.lifora.core.ui.R as UiR
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.TxnLine
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.LocalAppFormatter

private val EditorTypes = listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER)
private const val OTHER = "__other__"

@Composable
fun TxnEditorScreen(onBack: () -> Unit, onOpenDue: (String) -> Unit, viewModel: TxnEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val ext = LiforaThemeExtras.colors
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var addPerson by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(form.saved, form.deleted) { if (form.saved || form.deleted) onBack() }

    val account = form.accountId?.let { cat.accountById[it] }
    val currency = Currencies.byCode(account?.currency ?: cat.baseCurrency)
    val toAccount = form.toAccountId?.let { cat.accountById[it] }
    val ledgerOwned = form.dueId != null
    val isDoc = form.docKind != null

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(
            title = stringResource(
                when {
                    isDoc && form.docKind == DocKind.SALE -> R.string.fin_sale
                    isDoc -> R.string.fin_purchase
                    form.id.isEmpty() -> R.string.fin_new_txn
                    else -> R.string.fin_edit_txn
                },
            ),
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        ) {
            if (form.id.isNotEmpty() && !ledgerOwned) {
                GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.fin_delete), { confirmDelete = true })
            }
        }
        if (!form.loaded) return@Column
        if (ledgerOwned) {
            Column(Modifier.padding(16.dp)) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_ledger_txn_note), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    GradientButton(stringResource(R.string.fin_open_due), onClick = { onOpenDue(form.dueId!!) })
                }
            }
            return@Column
        }
        if (isDoc) {
            DocSummary(form, lines, cat, onOpenDue)
            return@Column
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(
                listOf(stringResource(TxnType.EXPENSE.labelRes()), stringResource(TxnType.INCOME.labelRes()), stringResource(R.string.fin_move_money)),
                if (form.type.isTransfer) 2 else EditorTypes.indexOf(form.type).coerceAtLeast(0),
                { viewModel.setType(EditorTypes[it]) },
            )
            val amountColor = when (form.type) {
                TxnType.INCOME -> ext.income
                TxnType.EXPENSE -> ext.expense
                else -> MaterialTheme.colorScheme.onSurface
            }
            GlassCard(Modifier.fillMaxWidth()) {
                AmountField(form.amount, { v -> viewModel.update { it.copy(amount = v) } }, currency.symbol, color = amountColor)
                if (form.error == TxnError.AMOUNT) ErrorText(stringResource(R.string.fin_err_amount))
            }

            if (form.type.isTransfer) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_move_from), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, viewModel::setBusiness)
                    Spacer(Modifier.height(6.dp))
                    AccountChooser(cat, form.businessUnitId, form.accountId, { viewModel.setAccount(it) }, { sheet = "from_other" })
                    if (form.error == TxnError.ACCOUNT) ErrorText(stringResource(R.string.fin_err_account))
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_move_to), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    ChipSelector(businessChips(cat, form.toBusinessUnitId), form.toBusinessUnitId, viewModel::setToBusiness)
                    Spacer(Modifier.height(6.dp))
                    AccountChooser(cat, form.toBusinessUnitId, form.toAccountId, { id -> viewModel.update { it.copy(toAccountId = id) } }, { sheet = "to_other" })
                    if (form.error == TxnError.SAME_ACCOUNT) ErrorText(stringResource(R.string.fin_err_same_account))
                }
                if (toAccount != null && account != null && toAccount.currency != account.currency) {
                    LiforaTextField(
                        form.toAmount,
                        { v -> viewModel.update { it.copy(toAmount = com.lifora.core.common.MoneyInput.sanitize(v)) } },
                        stringResource(R.string.fin_amount_received, toAccount.currency),
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                    )
                }
                MoveExplanation(cat, form.businessUnitId, form.toBusinessUnitId)
            } else {
                Label(stringResource(R.string.fin_business))
                ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, viewModel::setBusiness)
                Label(stringResource(if (form.type == TxnType.INCOME) R.string.fin_received_into else R.string.fin_paid_from))
                AccountChooser(cat, form.businessUnitId, form.accountId, { viewModel.setAccount(it) }, { sheet = "from_other" })
                if (form.error == TxnError.ACCOUNT) ErrorText(stringResource(R.string.fin_err_account))
                // Accounts are shared between businesses, so any business may use any account (no warning).
                val c = form.categoryId?.let { cat.categoryById[it] }
                PickerRow(
                    stringResource(R.string.fin_category),
                    c?.label() ?: stringResource(R.string.fin_choose_category),
                    c?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Category,
                    onClick = { sheet = "category" },
                    colors = c?.let { FinanceIcons.gradient(it.color) },
                )
                PickerRow(
                    stringResource(R.string.fin_person),
                    form.personId?.let { cat.personById[it]?.name } ?: stringResource(R.string.fin_no_person),
                    Icons.Outlined.Person,
                    onClick = { if (cat.people.isEmpty()) addPerson = true else sheet = "person" },
                )
            }
            DateRow(stringResource(R.string.fin_date), form.occurredAt, { v -> v?.let { m -> viewModel.update { it.copy(occurredAt = m) } } })
            LiforaTextField(form.description, { v -> viewModel.update { it.copy(description = v) } }, stringResource(R.string.fin_note), singleLine = false)
            // Receipt photos (and other files) kept with the transaction; they show in Finance → Receipts.
            if (form.id.isNotEmpty()) com.lifora.core.recordui.RecordExtras(com.lifora.core.model.records.EntityTypes.TXN, form.id, showLinks = false)
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.fin_save), onClick = viewModel::save, modifier = Modifier.fillMaxWidth())
        }
    }

    when (sheet) {
        "category" -> PickerSheet(
            title = stringResource(R.string.fin_category),
            items = categoryItems(cat, if (form.type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE),
            selected = form.categoryId,
            onPick = { id -> viewModel.update { it.copy(categoryId = id) } },
            onDismiss = { sheet = null },
        )
        "person" -> PickerSheet(
            title = stringResource(R.string.fin_person),
            items = listOf(PickItem("", stringResource(R.string.fin_no_person))) + personItems(cat),
            selected = form.personId ?: "",
            onPick = { id -> viewModel.update { it.copy(personId = id.ifEmpty { null }) } },
            onDismiss = { sheet = null },
            onAdd = {
                sheet = null
                addPerson = true
            },
            addLabel = stringResource(R.string.fin_add_person),
        )
        "from_other", "to_other" -> PickerSheet(
            title = stringResource(R.string.fin_all_accounts),
            items = allAccountItems(cat),
            selected = if (sheet == "from_other") form.accountId else form.toAccountId,
            onPick = { id -> if (sheet == "from_other") viewModel.setAccount(id) else viewModel.update { it.copy(toAccountId = id) } },
            onDismiss = { sheet = null },
        )
    }
    if (addPerson) AddPersonDialog(onSave = viewModel::addPerson, onDismiss = { addPerson = false })
    if (confirmDelete) {
        val plan by viewModel.deletePlan.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { viewModel.loadDeletePlan() }
        var keep by rememberSaveable { mutableStateOf(false) }
        val keptNote = stringResource(R.string.ft_kept_note)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.fin_delete) + "?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // What goes with it, shown before deleting.
                    plan?.let { p ->
                        val extra = p.related(listOf(form.id))
                        if (extra > 0) Text(stringResource(R.string.ft_goes_with, extra), style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(!keep, { keep = false })
                        Column { Text(stringResource(R.string.ft_del_balance)); Text(stringResource(R.string.ft_del_balance_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(keep, { keep = true })
                        Column { Text(stringResource(R.string.ft_del_keep)); Text(stringResource(R.string.ft_del_keep_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.delete(keep, keptNote) }) { Text(stringResource(R.string.fin_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
}

/** The business's accounts as chips, plus "Other account…" for money from another business or personal money. */
@Composable
private fun AccountChooser(cat: FinanceCatalog, businessId: String?, selected: String?, onPick: (String) -> Unit, onOther: () -> Unit) {
    val own = accountsOf(cat, businessId, keep = selected).map {
        ChipOption(it.id, it.label(), FinanceIcons.of(it.type), FinanceIcons.accountColor(it.type))
    }
    val other = ChipOption(OTHER, stringResource(R.string.fin_other_account), Icons.Outlined.MoreHoriz, null)
    ChipSelector(own + other, selected, { id -> if (id == OTHER) onOther() else onPick(id) })
    if (own.isEmpty()) {
        Text(stringResource(R.string.fin_no_accounts_for_business), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
internal fun allAccountItems(cat: FinanceCatalog): List<PickItem<String>> =
    cat.accounts.filter { !it.account.archived }.map { a ->
        PickItem(
            a.account.id, a.account.label(),
            subtitle = a.account.defaultBusinessUnitId?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_shared_account),
            icon = FinanceIcons.of(a.account.type), colors = FinanceIcons.gradient(FinanceIcons.accountColor(a.account.type)),
        )
    }

/** Explains what a move does to cash, capital and profit, so owner draws are never mistaken for income or expense. */
@Composable
private fun MoveExplanation(cat: FinanceCatalog, from: String?, to: String?) {
    val fromB = from?.let { cat.businessById[it] }
    val toB = to?.let { cat.businessById[it] }
    val text = when {
        fromB == null || toB == null || fromB.id == toB.id -> stringResource(R.string.fin_move_same)
        toB.systemKey == "personal" -> stringResource(R.string.fin_move_draw, fromB.label())
        fromB.systemKey == "personal" -> stringResource(R.string.fin_move_invest, toB.label())
        else -> stringResource(R.string.fin_move_between, fromB.label(), toB.label())
    }
    InfoCard(text)
}

@Composable
internal fun InfoCard(text: String) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row {
            Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 10.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Read-only view of a sale / purchase: lines, totals, the credit part, and delete. */
@Composable
private fun DocSummary(form: TxnForm, lines: List<TxnLine>, cat: FinanceCatalog, onOpenDue: (String) -> Unit) {
    val f = LocalAppFormatter.current
    val account = form.accountId?.let { cat.accountById[it] }
    val cur = account?.currency ?: cat.baseCurrency
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Text(
                listOfNotNull(form.businessUnitId?.let { cat.businessById[it]?.label() }, form.personId?.let { cat.personById[it]?.name }, f.date(form.occurredAt))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            lines.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${f.digits(qtyText(l.quantityMilli))} ${l.unit} × ${f.money(l.unitPriceMinor, cur)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(f.money(l.totalMinor, cur), style = MaterialTheme.typography.titleSmall)
                }
            }
            val gross = lines.sumOf { it.totalMinor }
            if (gross != form.amount.let { com.lifora.core.common.MoneyInput.toMinor(it, Currencies.byCode(cur).minorDigits) ?: gross }) {
                Text(stringResource(R.string.fin_discount) + ": " + f.money(gross - (com.lifora.core.common.MoneyInput.toMinor(form.amount, Currencies.byCode(cur).minorDigits) ?: gross), cur), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Text(stringResource(R.string.fin_total), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(f.money(com.lifora.core.common.MoneyInput.toMinor(form.amount, Currencies.byCode(cur).minorDigits) ?: 0, cur), style = MaterialTheme.typography.titleLarge)
            }
            if (form.docKind == DocKind.SALE && lines.any { it.unitCostMinor > 0 }) {
                val total = com.lifora.core.common.MoneyInput.toMinor(form.amount, Currencies.byCode(cur).minorDigits) ?: 0
                Text(stringResource(R.string.fin_margin) + ": " + f.money(total - lines.sumOf { it.costMinor }, cur), style = MaterialTheme.typography.bodyMedium, color = LiforaThemeExtras.colors.income)
            }
            account?.let { Text(stringResource(R.string.fin_account) + ": " + it.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        form.refDueId?.let { dueId ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenDue(dueId) }) {
                Text(stringResource(R.string.fin_doc_credit_note), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.fin_open_due), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            }
        }
        if (form.description.isNotBlank()) Text(form.description, style = MaterialTheme.typography.bodyMedium)
        if (form.docKind == DocKind.SALE && lines.isNotEmpty()) {
            // Cash memo: a PDF of this sale to send to the customer.
            val context = androidx.compose.ui.platform.LocalContext.current
            val labels = MemoLabels(
                stringResource(R.string.memo_title), stringResource(R.string.memo_customer), stringResource(R.string.memo_date), stringResource(R.string.memo_item),
                stringResource(R.string.memo_qty), stringResource(R.string.memo_amount), stringResource(R.string.fin_total), stringResource(R.string.memo_thanks),
            )
            val shop = form.businessUnitId?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.memo_shop)
            val customer = form.personId?.let { cat.personById[it]?.name }.orEmpty()
            val total = f.money(com.lifora.core.common.MoneyInput.toMinor(form.amount, Currencies.byCode(cur).minorDigits) ?: 0, cur)
            val paid = if (form.refDueId != null) stringResource(R.string.memo_part_credit) else stringResource(R.string.memo_paid)
            GradientButton(stringResource(R.string.memo_share), onClick = {
                CashMemo.share(context, Memo(shop, customer, f.date(form.occurredAt), form.id.takeLast(6).uppercase(), lines.map { Triple(it.name, CashMemo.qty(it), f.money(it.totalMinor, cur)) }, total, paid, labels))
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}

internal fun qtyText(milli: Long): String =
    java.math.BigDecimal.valueOf(milli).movePointLeft(3).stripTrailingZeros().toPlainString()

@Composable
internal fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}

@Composable
internal fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 4.dp))
}
