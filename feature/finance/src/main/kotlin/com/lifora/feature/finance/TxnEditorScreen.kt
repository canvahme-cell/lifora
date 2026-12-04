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

private val EditorTypes = listOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER, TxnType.BUSINESS_TRANSFER)

@Composable
fun TxnEditorScreen(onBack: () -> Unit, onOpenDue: (String) -> Unit, viewModel: TxnEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val ext = LiforaThemeExtras.colors
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var addPerson by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(form.saved, form.deleted) { if (form.saved || form.deleted) onBack() }

    val account = form.accountId?.let { cat.accountById[it] }
    val currency = Currencies.byCode(account?.currency ?: cat.baseCurrency)
    val toAccount = form.toAccountId?.let { cat.accountById[it] }
    val ledgerOwned = form.dueId != null

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(
            title = stringResource(if (form.id.isEmpty()) R.string.fin_new_txn else R.string.fin_edit_txn),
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
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(
                EditorTypes.map { stringResource(it.labelRes()) },
                EditorTypes.indexOf(form.type).coerceAtLeast(0),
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
            if (form.type == TxnType.BUSINESS_TRANSFER) {
                Text(stringResource(R.string.fin_owner_draw_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Label(stringResource(if (form.type.isTransfer) R.string.fin_from_account else R.string.fin_account))
            ChipSelector(accountChips(cat, form.accountId), form.accountId, viewModel::setAccount)
            if (form.error == TxnError.ACCOUNT) ErrorText(stringResource(R.string.fin_err_account))

            if (form.type.isTransfer) {
                Label(stringResource(R.string.fin_to_account))
                ChipSelector(accountChips(cat, form.toAccountId), form.toAccountId, { id -> viewModel.update { it.copy(toAccountId = id) } })
                if (form.error == TxnError.SAME_ACCOUNT) ErrorText(stringResource(R.string.fin_err_same_account))
                if (toAccount != null && account != null && toAccount.currency != account.currency) {
                    LiforaTextField(
                        form.toAmount,
                        { v -> viewModel.update { it.copy(toAmount = com.lifora.core.common.MoneyInput.sanitize(v)) } },
                        stringResource(R.string.fin_amount_received, toAccount.currency),
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                    )
                }
            }

            if (form.type != TxnType.TRANSFER) {
                Label(stringResource(if (form.type == TxnType.BUSINESS_TRANSFER) R.string.fin_from_business else R.string.fin_business))
                ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, { id -> viewModel.update { it.copy(businessUnitId = id) } })
            }
            if (form.type == TxnType.BUSINESS_TRANSFER) {
                Label(stringResource(R.string.fin_to_business))
                ChipSelector(businessChips(cat, form.toBusinessUnitId), form.toBusinessUnitId, { id -> viewModel.update { it.copy(toBusinessUnitId = id) } })
                if (form.error == TxnError.BUSINESS) ErrorText(stringResource(R.string.fin_err_business))
            }

            if (form.type.affectsProfit) {
                val c = form.categoryId?.let { cat.categoryById[it] }
                PickerRow(
                    stringResource(R.string.fin_category),
                    c?.label() ?: stringResource(R.string.fin_choose_category),
                    c?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Category,
                    onClick = { sheet = "category" },
                    colors = c?.let { FinanceIcons.gradient(it.color) },
                )
            }
            PickerRow(
                stringResource(R.string.fin_person),
                form.personId?.let { cat.personById[it]?.name } ?: stringResource(R.string.fin_no_person),
                Icons.Outlined.Person,
                onClick = { if (cat.people.isEmpty()) addPerson = true else sheet = "person" },
            )
            DateRow(stringResource(R.string.fin_date), form.occurredAt, { v -> v?.let { m -> viewModel.update { it.copy(occurredAt = m) } } })
            LiforaTextField(form.description, { v -> viewModel.update { it.copy(description = v) } }, stringResource(R.string.fin_note), singleLine = false)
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
    }
    if (addPerson) AddPersonDialog(onSave = viewModel::addPerson, onDismiss = { addPerson = false })
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.fin_delete) + "?",
            message = stringResource(com.lifora.core.ui.R.string.section_trash_desc),
            confirmLabel = stringResource(R.string.fin_delete),
            onConfirm = viewModel::delete,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
internal fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}

@Composable
internal fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 4.dp))
}
