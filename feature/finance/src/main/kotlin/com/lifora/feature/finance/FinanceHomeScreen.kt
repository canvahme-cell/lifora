package com.lifora.feature.finance

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.animatedLong
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs

interface FinanceActions {
    fun addTxn()
    fun openTxn(id: String)
    fun addDue()
    fun openDue(id: String)
    fun addAccount()
    fun openAccount(id: String)
    fun businessUnits()
    fun categories()
    fun rates()
    fun people()
    fun openBusiness(id: String) {}
    fun exportCsv() {}
    fun moneyDefaults() {}
    fun recurring() {}
    fun budgets() {}
    fun cashflow() {}
    fun receipts() {}
    fun family() {}
    fun billCalendar() {}
    fun legacy() {}
    fun importStatement() {}
    fun moneyTools() {}
    fun reconcile() {}
    fun audit() {}
    fun scanReceipt() {}
    fun openPerson(id: String) {}
    /** Open the Inbox, where money read from SMS / a bKash-Nagad screen waits to be added to Finance. */
    fun openInbox() {}
}

/** A tappable banner: bKash / Nagad / bank money read into the Inbox that is waiting to be added to Finance. */
@Composable
private fun PendingCaptures(count: Int, onOpen: () -> Unit) {
    GlassCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("💳", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.fin_captured_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(stringResource(R.string.fin_captured_sub, count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.fin_captured_action), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun FinanceHomeScreen(actions: FinanceActions, initialTab: Int = 0, viewModel: FinanceHomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val f = LocalAppFormatter.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(title = stringResource(R.string.fin_title)) {
                com.lifora.core.designsystem.component.GlassIconButton(
                    androidx.compose.material.icons.Icons.Outlined.DocumentScanner, stringResource(R.string.rc_scan), actions::scanReceipt,
                )
            }
            // Summary: total cash and net worth, always visible.
            GradientCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.fin_total_cash), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                        Text(f.money(animatedLong(state.catalog.totalCashBase)), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(stringResource(R.string.fin_net_worth), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                        Text(f.money(animatedLong(state.netWorthBase)), style = MaterialTheme.typography.titleLarge, color = Color.White)
                    }
                }
            }
            val pendingMoney by viewModel.pendingMoney.collectAsStateWithLifecycle()
            if (pendingMoney > 0) {
                Spacer(Modifier.height(12.dp))
                PendingCaptures(pendingMoney, actions::openInbox)
            }
            Spacer(Modifier.height(12.dp))
            SegmentedTabs(
                listOf(
                    stringResource(R.string.fin_tab_txns),
                    stringResource(R.string.fin_tab_ledger),
                    stringResource(R.string.fin_tab_reports),
                    stringResource(R.string.fin_tab_accounts),
                ),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "finTab", modifier = Modifier.weight(1f)) { t ->
                when (t) {
                    0 -> TransactionsTab(state, viewModel, actions)
                    1 -> LedgerTab(state, actions)
                    2 -> ReportsTab(state, viewModel)
                    else -> AccountsTab(state, actions, accountUse = viewModel.accountUse.collectAsStateWithLifecycle().value, onExport = { viewModel.exportCsv(context) }, onExportXlsx = { viewModel.exportXlsx(context) }, onExportWeb = { viewModel.exportWeb(context) })
                }
            }
        }
        val (label, action) = when (tab) {
            0 -> stringResource(R.string.fin_add_txn) to actions::addTxn
            1 -> stringResource(R.string.fin_add_due) to actions::addDue
            3 -> stringResource(R.string.fin_add_account) to actions::addAccount
            else -> null to null
        }
        if (label != null && action != null) {
            GradientButton(
                label,
                onClick = action,
                icon = Icons.Filled.Add,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}
