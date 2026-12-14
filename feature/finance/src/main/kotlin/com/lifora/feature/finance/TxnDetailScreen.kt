package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@HiltViewModel
class TxnDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    finance: FinanceRepository,
    private val txns: TransactionRepository,
) : ViewModel() {
    val id: String = checkNotNull(savedState.get<String>("id"))
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val txn: StateFlow<Transaction?> = txns.observe(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun moveToTrash(onDone: () -> Unit) = viewModelScope.launch {
        txns.moveToTrash(id)
        com.lifora.core.common.Feedback.show(
            com.lifora.core.common.FeedbackKind.DELETED, UiR.string.fb_trashed, "",
            actionRes = UiR.string.fb_undo, action = com.lifora.core.common.Feedback.later { txns.restore(id) },
        )
        onDone()
    }
}

/** A read-only view of one transaction, opened by tapping it in history. Edit opens the editor. */
@Composable
fun TxnDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: TxnDetailViewModel = hiltViewModel()) {
    val t by viewModel.txn.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.txd_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back), actions = {
            t?.let {
                ActionIcon(Icons.Outlined.Edit, stringResource(R.string.txd_edit), { onEdit(viewModel.id) })
                ActionIcon(Icons.Outlined.Delete, stringResource(R.string.txd_delete), { viewModel.moveToTrash(onBack) })
            }
        })
        val txn = t ?: return
        fun account(id: String?) = id?.let { cat.accountById[it] }?.let { it.name ?: it.systemKey } ?: "—"
        val currency = cat.accountById[txn.accountId]?.currency ?: cat.baseCurrency
        val inflow = txn.type.isInflow
        val sign = if (txn.type.isTransfer) "" else if (inflow) "+" else "−"
        val color = if (txn.type.isTransfer) MaterialTheme.colorScheme.onSurface else if (inflow) ext.income else ext.expense

        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(sign + f.money(txn.amountMinor, currency), style = MaterialTheme.typography.displaySmall, color = color, fontWeight = FontWeight.Bold)
                Text(typeLabel(txn.type), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(f.dateTime(txn.occurredAt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (txn.type.isTransfer) {
                        DetailRow(stringResource(R.string.txd_from), account(txn.accountId))
                        DetailRow(stringResource(R.string.txd_to), account(txn.toAccountId))
                    } else {
                        DetailRow(stringResource(R.string.txd_account), account(txn.accountId))
                    }
                    txn.businessUnitId?.let { cat.businessById[it]?.label() }?.let { DetailRow(stringResource(R.string.txd_business), it) }
                    txn.categoryId?.let { cat.categoryById[it] }?.let { DetailRow(stringResource(R.string.txd_category), it.name ?: it.systemKey ?: "—") }
                    txn.personId?.let { cat.personById[it]?.name }?.let { DetailRow(stringResource(R.string.txd_person), it) }
                    txn.description.takeIf { it.isNotBlank() }?.let { DetailRow(stringResource(R.string.txd_note), it) }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Spacer(Modifier.height(0.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun typeLabel(type: TxnType): String = stringResource(
    when {
        type.isTransfer -> R.string.fin_move_money
        type == TxnType.INCOME -> R.string.txd_type_income
        type == TxnType.EXPENSE -> R.string.txd_type_expense
        else -> R.string.txd_type_other
    },
)
