package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.FinanceToolsRepository
import com.lifora.core.data.finance.FinanceUndo
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.ClosePlan
import com.lifora.core.model.finance.Issue
import com.lifora.core.model.finance.IssueKind
import com.lifora.core.model.finance.Reconcile
import com.lifora.core.model.finance.ReconcileMode
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@Serializable data object ReconcileRoute
@Serializable data object AuditRoute

@HiltViewModel
class FinanceToolsViewModel @Inject constructor(
    finance: FinanceRepository,
    val tools: FinanceToolsRepository,
) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val issues = MutableStateFlow<List<Issue>?>(null)
    val closePlan = MutableStateFlow<ClosePlan?>(null)

    fun runAudit() = viewModelScope.launch {
        val c = catalog.value
        issues.value = tools.audit(c.baseCurrency, c.rates.keys)
    }

    fun previewClose(cutoff: Long) = viewModelScope.launch { closePlan.value = tools.closePlan(cutoff) }

    /** Runs [block] and reports its Undo (null when nothing changed), then checks the books again. */
    fun act(block: suspend FinanceToolsRepository.() -> FinanceUndo?, done: (FinanceUndo?) -> Unit) = viewModelScope.launch {
        val u = tools.block()
        runAudit()
        done(u?.takeIf { !it.isEmpty })
    }

    fun undo(u: FinanceUndo) = viewModelScope.launch { tools.undo(u); runAudit() }

    /** What deleting [ids] takes with it (entries, dues, payments beyond those chosen). */
    suspend fun related(ids: List<String>): Int = tools.deletePlan(ids).related(ids)

    /** Deletes [ids] the chosen way; one Undo in the message brings them back. */
    fun delete(ids: List<String>, way: DeleteWay, note: String, label: String) = viewModelScope.launch {
        val undo = tools.delete(ids, way != DeleteWay.BALANCE_RETURNS, note, intoOpening = way == DeleteWay.KEEP_IN_OPENING)
        com.lifora.core.common.Feedback.show(
            com.lifora.core.common.FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, label,
            actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { tools.undo(undo) },
        )
    }
}

/**
 * Finance → Accounts → ⚖️ Match balances: each account's balance in Lifora, the real balance you type (starts equal)
 * and the difference, with how to put each right: a correction (default), a new opening balance, or a forgotten
 * income / expense. "Match all" does them together, with one Undo.
 */
@Composable
fun ReconcileScreen(onBack: () -> Unit, viewModel: FinanceToolsViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val real = remember { mutableStateMapOf<String, String>() }
    val modes = remember { mutableStateMapOf<String, ReconcileMode>() }
    val accounts = cat.accounts.filter { !it.account.archived }
    val balances = accounts.associate { it.account.id to it.balanceMinor }
    val typed = accounts.mapNotNull { a ->
        val digits = Currencies.byCode(a.account.currency).minorDigits
        real[a.account.id]?.takeIf { it.isNotBlank() }?.let { MoneyInput.toMinor(it, digits) }?.let { a.account.id to it }
    }.toMap()
    val plan = Reconcile.plan(accounts.map { it.account }, balances, typed, modes)
    val adjustNote = stringResource(R.string.ft_adjust_note)
    val forgotNote = stringResource(R.string.ft_forgot_note)
    val doneMsg = stringResource(R.string.ft_matched)
    val undoLabel = stringResource(UiR.string.fb_undo)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            LiforaTopBar(stringResource(R.string.ft_match_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back), actions = {
                InfoTip(stringResource(R.string.ft_match_title), stringResource(R.string.ft_match_info))
            })
            val summary = Reconcile.summary(plan, accounts.map { it.account })
            Text(
                if (plan.isEmpty()) "✓ " + stringResource(R.string.ft_all_match)
                else stringResource(R.string.ft_differ, plan.size, summary.entries.joinToString(" + ") { (c, v) -> f.money(v, c) }),
                style = MaterialTheme.typography.titleSmall,
                color = if (plan.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts, key = { it.account.id }) { a ->
                    val id = a.account.id
                    val diff = typed[id]?.let { it - a.balanceMinor } ?: 0L
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.account.label(), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(R.string.ft_in_app, f.money(a.balanceMinor, a.account.currency)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedTextField(
                                real[id] ?: "", { v -> real[id] = MoneyInput.sanitize(v) },
                                label = { Text(stringResource(R.string.ft_real)) },
                                placeholder = { Text(MoneyInput.fromMinor(a.balanceMinor, Currencies.byCode(a.account.currency).minorDigits)) },
                                singleLine = true, modifier = Modifier.width(140.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                        }
                        if (diff != 0L) {
                            Text(
                                stringResource(R.string.ft_difference, (if (diff > 0) "+" else "−") + f.money(kotlin.math.abs(diff), a.account.currency)),
                                style = MaterialTheme.typography.labelLarge, color = if (diff > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(ReconcileMode.ADJUST to R.string.ft_mode_adjust, ReconcileMode.OPENING to R.string.ft_mode_opening, ReconcileMode.FORGOTTEN to R.string.ft_mode_forgot).forEach { (m, l) ->
                                    FilterChip((modes[id] ?: ReconcileMode.ADJUST) == m, { modes[id] = m }, label = { Text(stringResource(l)) })
                                }
                            }
                            Text(
                                stringResource(
                                    when (modes[id] ?: ReconcileMode.ADJUST) {
                                        ReconcileMode.ADJUST -> R.string.ft_mode_adjust_desc
                                        ReconcileMode.OPENING -> R.string.ft_mode_opening_desc
                                        ReconcileMode.FORGOTTEN -> R.string.ft_mode_forgot_desc
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                GradientButton(
                    stringResource(R.string.ft_match_all),
                    onClick = {
                        viewModel.act({ reconcile(plan, adjustNote, forgotNote) }) { u ->
                            real.clear(); modes.clear()
                            if (u != null) scope.launch {
                                if (snackbar.showSnackbar(doneMsg, actionLabel = undoLabel, withDismissAction = true) == SnackbarResult.ActionPerformed) viewModel.undo(u)
                            }
                        }
                    },
                    enabled = plan.isNotEmpty(), modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp))
    }
}

/**
 * Finance → Check the books: what does not add up (a transaction without its account, a sale whose due is in Trash,
 * a payment without its transaction, overpaid dues, possible duplicates, a missing rate, cash below zero, a transfer
 * to the same account), each with its fix; "Fix the safe ones" does those that lose nothing. Below: close old
 * history before a date while keeping today's balances.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AuditScreen(
    onBack: () -> Unit, onOpenTxn: (String) -> Unit, onExport: () -> Unit = {},
    onOpenRates: () -> Unit = {}, onReconcile: () -> Unit = {}, onOpenDue: (String) -> Unit = {},
    viewModel: FinanceToolsViewModel = hiltViewModel(),
) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val issues by viewModel.issues.collectAsStateWithLifecycle()
    val close by viewModel.closePlan.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var moving by remember { mutableStateOf<Issue?>(null) }
    var closeYears by remember { mutableStateOf<Int?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    val doneMsg = stringResource(R.string.ft_fixed)
    val undoLabel = stringResource(UiR.string.fb_undo)
    LaunchedEffect(Unit) { viewModel.runAudit() }
    fun report(u: FinanceUndo?) {
        if (u != null) scope.launch { if (snackbar.showSnackbar(doneMsg, actionLabel = undoLabel, withDismissAction = true) == SnackbarResult.ActionPerformed) viewModel.undo(u) }
    }
    val zone = ZoneId.systemDefault()
    val cutoff = closeYears?.let { y -> LocalDate.now(zone).withDayOfYear(1).minusYears(y.toLong() - 1).atStartOfDay(zone).toInstant().toEpochMilli() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.ft_audit_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val list = issues
                item(key = "head") {
                    when {
                        list == null -> Text(stringResource(R.string.ft_checking), style = MaterialTheme.typography.bodyMedium)
                        list.isEmpty() -> Text("✓ " + stringResource(R.string.ft_clean), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        else -> Column {
                            Text(stringResource(R.string.ft_found, list.size), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                            if (list.any { it.safe }) {
                                GradientButton(stringResource(R.string.ft_fix_safe, list.count { it.safe }), onClick = { viewModel.act({ fixSafe(list) }, ::report) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                            }
                        }
                    }
                }
                items(list.orEmpty(), key = { it.kind.name + it.txnIds.joinToString() + it.dueId + it.paymentId + it.accountId }) { i ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(issueTitle(i.kind), style = MaterialTheme.typography.titleSmall)
                        Text(issueText(i.kind), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val acc = i.accountId?.let { cat.accountById[it] }
                        Text(
                            listOfNotNull(acc?.label(), if (i.amountMinor > 0) f.money(i.amountMinor, acc?.currency ?: cat.baseCurrency) else null).joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            i.txnIds.take(3).forEach { id -> AssistChip({ onOpenTxn(id) }, { Text(stringResource(R.string.ft_open)) }) }
                            when (i.kind) {
                                IssueKind.MISSING_ACCOUNT -> {
                                    AssistChip({ moving = i }, { Text(stringResource(R.string.ft_move)) })
                                    AssistChip({ viewModel.act({ trashTxns(i.txnIds) }, ::report) }, { Text(stringResource(R.string.ft_trash)) })
                                }
                                IssueKind.DUE_TRASHED_TXN_ACTIVE, IssueKind.SELF_TRANSFER, IssueKind.LEDGER_TXN_NO_PAYMENT ->
                                    AssistChip({ viewModel.act({ trashTxns(i.txnIds) }, ::report) }, { Text(stringResource(R.string.ft_trash)) })
                                IssueKind.TXN_TRASHED_DUE_ACTIVE -> AssistChip({ viewModel.act({ restoreTxns(i.txnIds) }, ::report) }, { Text(stringResource(R.string.ft_restore)) })
                                IssueKind.PAYMENT_TXN_MISSING -> i.paymentId?.let { p -> AssistChip({ viewModel.act({ trashPayment(p) }, ::report) }, { Text(stringResource(R.string.ft_remove_payment)) }) }
                                IssueKind.DUPLICATE -> AssistChip({ viewModel.act({ trashTxns(i.txnIds.drop(1)) }, ::report) }, { Text(stringResource(R.string.ft_keep_one)) })
                                // Overpaid: open the due to fix a payment or note the extra as returned.
                                IssueKind.OVERPAID -> i.dueId?.let { d -> AssistChip({ onOpenDue(d) }, { Text(stringResource(R.string.ft_open_due)) }) }
                                IssueKind.NO_RATE -> AssistChip(onOpenRates, { Text(stringResource(R.string.ft_add_rate)) })
                                IssueKind.NEGATIVE_CASH -> AssistChip(onReconcile, { Text(stringResource(R.string.ft_match_title)) })
                                else -> Unit
                            }
                        }
                    }
                }
                // Close old history: rows before a date go, their effect moves into the opening balances.
                item(key = "close") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.ft_close_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.ft_close_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 2, 3).forEach { y ->
                                FilterChip(closeYears == y, {
                                    closeYears = y
                                    viewModel.previewClose(LocalDate.now(zone).withDayOfYear(1).minusYears(y - 1L).atStartOfDay(zone).toInstant().toEpochMilli())
                                }, label = { Text(stringResource(R.string.ft_before_year, LocalDate.now(zone).year - y + 1)) })
                            }
                        }
                        close?.takeIf { closeYears != null }?.let { p ->
                            Text(stringResource(R.string.ft_close_plan, p.txnIds.size, p.kept.size), style = MaterialTheme.typography.bodyMedium)
                            Row {
                                TextButton(onClick = onExport) { Text(stringResource(R.string.ft_export_first)) }
                                TextButton(onClick = { confirmClose = true }, enabled = p.txnIds.isNotEmpty()) { Text(stringResource(R.string.ft_close_now)) }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    moving?.let { i ->
        com.lifora.core.ui.PickerSheet(
            title = stringResource(R.string.ft_move),
            items = cat.accounts.filter { !it.account.archived }.map { com.lifora.core.ui.PickItem(it.account.id, it.account.label()) },
            selected = null,
            onPick = { to -> viewModel.act({ moveTxns(i.txnIds, i.accountId, to) }, ::report) },
            onDismiss = { moving = null },
        )
    }
    if (confirmClose && cutoff != null) {
        ConfirmDialog(
            stringResource(R.string.ft_close_title), stringResource(R.string.ft_close_warn), stringResource(R.string.ft_close_now),
            onConfirm = { confirmClose = false; closeYears = null; viewModel.act({ closeBefore(cutoff).second }, ::report) },
            onDismiss = { confirmClose = false },
        )
    }
}

@Composable
private fun issueTitle(k: IssueKind): String = stringResource(
    when (k) {
        IssueKind.MISSING_ACCOUNT -> R.string.fi_missing_account
        IssueKind.DUE_TRASHED_TXN_ACTIVE -> R.string.fi_due_trashed
        IssueKind.TXN_TRASHED_DUE_ACTIVE -> R.string.fi_txn_trashed
        IssueKind.PAYMENT_TXN_MISSING -> R.string.fi_payment_no_txn
        IssueKind.LEDGER_TXN_NO_PAYMENT -> R.string.fi_txn_no_payment
        IssueKind.OVERPAID -> R.string.fi_overpaid
        IssueKind.DUPLICATE -> R.string.fi_duplicate
        IssueKind.NO_RATE -> R.string.fi_no_rate
        IssueKind.NEGATIVE_CASH -> R.string.fi_negative
        IssueKind.SELF_TRANSFER -> R.string.fi_self_transfer
    },
)

@Composable
private fun issueText(k: IssueKind): String = stringResource(
    when (k) {
        IssueKind.MISSING_ACCOUNT -> R.string.fi_missing_account_d
        IssueKind.DUE_TRASHED_TXN_ACTIVE -> R.string.fi_due_trashed_d
        IssueKind.TXN_TRASHED_DUE_ACTIVE -> R.string.fi_txn_trashed_d
        IssueKind.PAYMENT_TXN_MISSING -> R.string.fi_payment_no_txn_d
        IssueKind.LEDGER_TXN_NO_PAYMENT -> R.string.fi_txn_no_payment_d
        IssueKind.OVERPAID -> R.string.fi_overpaid_d
        IssueKind.DUPLICATE -> R.string.fi_duplicate_d
        IssueKind.NO_RATE -> R.string.fi_no_rate_d
        IssueKind.NEGATIVE_CASH -> R.string.fi_negative_d
        IssueKind.SELF_TRANSFER -> R.string.fi_self_transfer_d
    },
)

/** How deleting entries treats the balance. */
enum class DeleteWay { BALANCE_RETURNS, KEEP_WITH_CORRECTION, KEEP_IN_OPENING }

/**
 * The delete question for one or more entries: what goes with them, then delete with the balance coming back
 * (default), only remove them from history with a correction entry, or only remove them and move their effect into
 * the opening balance (nothing new in history).
 */
@Composable
internal fun DeleteTxnsDialog(count: Int, related: Int, onDelete: (DeleteWay) -> Unit, onDismiss: () -> Unit) {
    var way by remember { mutableStateOf(DeleteWay.BALANCE_RETURNS) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (count > 1) stringResource(R.string.ft_delete_n, count) else stringResource(R.string.fin_delete) + "?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (related > 0) Text(stringResource(R.string.ft_goes_with, related), style = MaterialTheme.typography.bodyMedium)
                listOf(
                    Triple(DeleteWay.BALANCE_RETURNS, R.string.ft_del_balance, R.string.ft_del_balance_d),
                    Triple(DeleteWay.KEEP_WITH_CORRECTION, R.string.ft_del_keep, R.string.ft_del_keep_d),
                    Triple(DeleteWay.KEEP_IN_OPENING, R.string.ft_del_opening, R.string.ft_del_opening_d),
                ).forEach { (w, t, d) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(way == w, { way = w })
                        Column { Text(stringResource(t)); Text(stringResource(d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDelete(way) }) { Text(stringResource(R.string.fin_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
