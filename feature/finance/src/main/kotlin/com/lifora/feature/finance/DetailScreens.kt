package com.lifora.feature.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.Doc
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.SalesRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

// ------------------------------------------------------------------ shared bits

@Composable
internal fun ActionTile(icon: ImageVector, label: String, colors: List<Color>, onClick: () -> Unit) {
    Column(
        Modifier.width(78.dp).springClick(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GradientIcon(icon, colors, size = 50.dp, iconSize = 24.dp, shape = RoundedCornerShape(16.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
internal fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

private val InColors = listOf(Color(0xFF10B981), Color(0xFF34D399))
private val OutColors = listOf(Color(0xFFF43F5E), Color(0xFFFB7185))
private val MoveColors = listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
private val SaleColors = listOf(Color(0xFF0EA5E9), Color(0xFF22D3EE))
private val BuyColors = listOf(Color(0xFFF59E0B), Color(0xFFF97316))
private val GreyColors = listOf(Color(0xFF64748B), Color(0xFF94A3B8))

// ------------------------------------------------------------------ Account page

@HiltViewModel
class AccountDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    finance: FinanceRepository,
    private val txns: TransactionRepository,
) : ViewModel() {
    val accountId: String = checkNotNull(savedState.get<String>("id"))
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val transactions: StateFlow<List<Transaction>> = txns.observeForAccount(accountId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Records a visible correction so the balance becomes [realText]. */
    fun adjust(realText: String, note: String): Boolean {
        val cat = catalog.value
        val a = cat.accounts.firstOrNull { it.account.id == accountId } ?: return false
        val real = MoneyInput.toMinor(realText, Currencies.byCode(a.account.currency).minorDigits) ?: return false
        viewModelScope.launch { txns.adjustBalance(accountId, a.account.currency, a.balanceMinor, real, System.currentTimeMillis(), note) }
        return true
    }
}

@Composable
fun AccountDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenTxn: (String) -> Unit,
    onNewTxn: (type: String, accountId: String, businessId: String) -> Unit,
    viewModel: AccountDetailViewModel = hiltViewModel(),
) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val txns by viewModel.transactions.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var adjusting by rememberSaveable { mutableStateOf(false) }
    // "" = all businesses; "-" = common money (no business); otherwise a business id.
    var only by rememberSaveable { mutableStateOf("") }
    val row = cat.accounts.firstOrNull { it.account.id == viewModel.accountId }
    val acc = row?.account
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(acc?.label().orEmpty(), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            GlassIconButton(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), { onEdit(viewModel.accountId) })
        }
        if (row == null || acc == null) return@Column
        val bu = acc.defaultBusinessUnitId.orEmpty()
        val zone = ZoneId.systemDefault()
        val monthStart = LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val month = txns.filter { it.occurredAt >= monthStart }
        val moneyIn = month.sumOf { FinanceMath.accountEffect(it, acc.id).coerceAtLeast(0) }
        val moneyOut = -month.sumOf { FinanceMath.accountEffect(it, acc.id).coerceAtMost(0) }
        // Running balance: newest first, so walk back from today's balance.
        var running = row.balanceMinor
        val withRunning = txns.map { t -> (t to running).also { running -= FinanceMath.accountEffect(t, acc.id) } }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                        .background(Brush.linearGradient(FinanceIcons.gradient(FinanceIcons.accountColor(acc.type))))
                        .padding(20.dp),
                ) {
                    Column {
                        Text(
                            listOfNotNull(stringResource(acc.type.labelRes()), acc.defaultBusinessUnitId?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_shared_account))
                                .joinToString(" · "),
                            color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge,
                        )
                        Text(f.money(row.balanceMinor, acc.currency), color = Color.White, style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Lock, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.fin_opening_locked, f.money(acc.openingBalanceMinor, acc.currency)),
                                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        SummaryCell(stringResource(R.string.fin_money_in_month), f.money(moneyIn, acc.currency), ext.income, Modifier.weight(1f))
                        SummaryCell(stringResource(R.string.fin_money_out_month), f.money(moneyOut, acc.currency), ext.expense, Modifier.weight(1f))
                    }
                }
            }
            item {
                // Where the balance comes from: opening + income − expenses ± dues ± transfers ± corrections.
                var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                fun part(pred: (Transaction) -> Boolean) = txns.filter(pred).sumOf { FinanceMath.accountEffect(it, acc.id) }
                val parts = listOf(
                    R.string.fin_bal_opening to acc.openingBalanceMinor,
                    R.string.fin_bal_income to part { it.type == TxnType.INCOME },
                    R.string.fin_bal_expense to part { it.type == TxnType.EXPENSE },
                    R.string.fin_bal_dues to part { it.type.isLedger },
                    R.string.fin_bal_transfers to part { it.type.isTransfer },
                    R.string.fin_bal_adjust to part { it.type == TxnType.ADJUST_IN || it.type == TxnType.ADJUST_OUT },
                )
                GlassCard(Modifier.fillMaxWidth(), onClick = { open = !open }) {
                    Text((if (open) "▾ " else "▸ ") + stringResource(R.string.fin_bal_where), style = MaterialTheme.typography.titleSmall)
                    if (open) {
                        parts.filter { it.second != 0L || it.first == R.string.fin_bal_opening }.forEach { (label, v) ->
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text((if (v > 0 && label != R.string.fin_bal_opening) "+" else if (v < 0) "−" else "") + f.money(kotlin.math.abs(v), acc.currency),
                                    color = if (label == R.string.fin_bal_opening) MaterialTheme.colorScheme.onSurface else if (v >= 0) ext.income else ext.expense,
                                    style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(stringResource(R.string.fin_bal_now), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(f.money(row.balanceMinor, acc.currency), style = MaterialTheme.typography.titleMedium)
                        }
                        Text(stringResource(R.string.fin_bal_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // One account, many businesses: how much of this balance belongs to each.
            val shares = FinanceMath.businessShares(acc, txns)
            if (shares.keys.any { it != null } || shares.size > 1) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fin_share_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.fin_share_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val total = shares.values.sumOf { kotlin.math.abs(it) }.coerceAtLeast(1)
                    shares.entries.sortedByDescending { it.value }.forEach { (b, v) ->
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(b?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_common_money), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(f.money(v, acc.currency), style = MaterialTheme.typography.titleSmall, color = if (v < 0) ext.expense else MaterialTheme.colorScheme.onSurface)
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (kotlin.math.abs(v).toFloat() / total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
                            color = if (v < 0) ext.expense else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { ActionTile(Icons.Outlined.RemoveCircleOutline, stringResource(TxnType.EXPENSE.labelRes()), OutColors) { onNewTxn("EXPENSE", acc.id, bu) } }
                    item { ActionTile(Icons.Outlined.AddCircleOutline, stringResource(TxnType.INCOME.labelRes()), InColors) { onNewTxn("INCOME", acc.id, bu) } }
                    item { ActionTile(Icons.Outlined.SwapHoriz, stringResource(R.string.fin_move_money), MoveColors) { onNewTxn("TRANSFER", acc.id, bu) } }
                    item { ActionTile(Icons.Outlined.Tune, stringResource(R.string.fin_adjust_balance), GreyColors) { adjusting = true } }
                }
            }
            item { SectionTitle(stringResource(R.string.fin_tab_txns)) }
            // Filter by business: each entry shows which business it was for.
            val used = (listOf<String?>(acc.defaultBusinessUnitId) + FinanceMath.businessesUsing(acc.id, txns)).distinct()
            if (used.size > 1) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { androidx.compose.material3.FilterChip(only.isEmpty(), { only = "" }, label = { Text(stringResource(R.string.fin_all_businesses)) }) }
                    used.forEach { b ->
                        val key = b ?: "-"
                        item(key = "f$key") {
                            androidx.compose.material3.FilterChip(only == key, { only = if (only == key) "" else key }, label = { Text(b?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_common_money)) })
                        }
                    }
                }
            }
            fun businessOf(t: Transaction): String? = if (t.type.isTransfer && t.toAccountId == acc.id && t.accountId != acc.id) t.toBusinessUnitId ?: t.businessUnitId else t.businessUnitId
            val shown = if (only.isEmpty()) withRunning else withRunning.filter { (t, _) -> (businessOf(t) ?: "-") == only }
            if (shown.isEmpty()) item { Text(stringResource(R.string.fin_empty_msg), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
            items(shown, key = { it.first.id }) { (t, bal) ->
                Column {
                    TxnRow(t, cat, onClick = { onOpenTxn(t.id) })
                    Text(
                        listOfNotNull(
                            businessOf(t)?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_common_money),
                            if (only.isEmpty()) stringResource(R.string.fin_balance_after, f.money(bal, acc.currency)) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End).padding(end = 12.dp, top = 2.dp),
                    )
                }
            }
        }
    }
    if (adjusting && acc != null) {
        AdjustSheet(row.balanceMinor, acc.currency, onSave = viewModel::adjust, onDismiss = { adjusting = false })
    }
}

@Composable
private fun AdjustSheet(current: Long, currency: String, onSave: (String, String) -> Boolean, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    val digits = Currencies.byCode(currency).minorDigits
    var real by rememberSaveable { mutableStateOf(MoneyInput.fromMinor(current, digits)) }
    var note by rememberSaveable { mutableStateOf("") }
    val diff = (MoneyInput.toMinor(real, digits) ?: current) - current
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fin_adjust_balance)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.fin_adjust_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AmountField(real, { real = it }, Currencies.byCode(currency).symbol, label = stringResource(R.string.fin_real_balance))
                Text(
                    stringResource(R.string.fin_adjust_diff, (if (diff > 0) "+" else if (diff < 0) "−" else "") + f.money(kotlin.math.abs(diff), currency)),
                    style = MaterialTheme.typography.titleSmall,
                )
                LiforaTextField(note, { note = it }, stringResource(R.string.fin_note))
            }
        },
        confirmButton = {
            TextButton(onClick = { if (onSave(real, note)) onDismiss() }, enabled = diff != 0L) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}

// ------------------------------------------------------------------ Business page

enum class BizPeriod { MONTH, YEAR, ALL }

@HiltViewModel
class BusinessDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    txns: TransactionRepository,
    ledger: LedgerRepository,
    sales: SalesRepository,
) : ViewModel() {
    val businessId: String = checkNotNull(savedState.get<String>("id"))
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val transactions: StateFlow<List<Transaction>> = txns.observeForBusiness(businessId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val dues: StateFlow<List<DueState>> = ledger.dues.map { l -> l.filter { it.due.businessUnitId == businessId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val docs: StateFlow<List<Doc>> = sales.docs.map { l -> l.filter { it.txn.businessUnitId == businessId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveBusiness(b: com.lifora.core.model.finance.BusinessUnit) = viewModelScope.launch {
        finance.saveBusinessUnit(b.id.ifEmpty { null }, b.name.orEmpty(), b.color, b.icon, b.archived, b.systemKey)
    }
}

internal fun BizPeriod.from(zone: ZoneId = ZoneId.systemDefault()): Long = when (this) {
    BizPeriod.MONTH -> LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
    BizPeriod.YEAR -> LocalDate.now(zone).withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
    BizPeriod.ALL -> Long.MIN_VALUE
}

@Composable
fun BusinessDetailScreen(
    onBack: () -> Unit,
    onOpenTxn: (String) -> Unit,
    onOpenAccount: (String) -> Unit,
    onNewAccount: (businessId: String) -> Unit,
    onNewTxn: (type: String, businessId: String) -> Unit,
    onNewDoc: (kind: String, businessId: String) -> Unit,
    onItems: (businessId: String) -> Unit,
    onOpenPerson: (String) -> Unit,
    viewModel: BusinessDetailViewModel = hiltViewModel(),
) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val all by viewModel.transactions.collectAsStateWithLifecycle()
    val dues by viewModel.dues.collectAsStateWithLifecycle()
    val docs by viewModel.docs.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var period by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val bu = cat.businessById[viewModel.businessId]
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(bu?.label().orEmpty(), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            GlassIconButton(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), { editing = true })
        }
        if (bu == null) return@Column
        val from = BizPeriod.entries[period].from()
        val txns = all.filter { it.occurredAt >= from }
        fun base(t: Transaction) = cat.toBase(t.amountMinor, t.currency) ?: 0
        val sum = Reports.summary(txns, bu.id, ::base)
        val openDues = dues.filter { !it.settled }
        val rec = openDues.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
        val pay = openDues.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
        val periodDocs = docs.filter { it.txn.occurredAt >= from }
        val salesDocs = periodDocs.filter { it.kind == DocKind.SALE }
        val buyDocs = periodDocs.filter { it.kind == DocKind.PURCHASE }
        // Accounts are shared: this business's money in each account (its own entries in it, plus the opening
        // balance of accounts usually used for it). Only accounts holding some of its money, or usually used for it.
        val shareByAccount = cat.accounts.associate { a -> a.account.id to (FinanceMath.businessShares(a.account, all.filter { t -> t.accountId == a.account.id || t.toAccountId == a.account.id })[bu.id] ?: 0L) }
        val accounts = cat.accounts.filter { a -> !a.account.archived && (a.account.defaultBusinessUnitId == bu.id || (shareByAccount[a.account.id] ?: 0L) != 0L) }
            .sortedByDescending { shareByAccount[it.account.id] ?: 0L }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SegmentedTabs(
                    listOf(stringResource(R.string.fin_period_this_month), stringResource(R.string.fin_period_this_year), stringResource(R.string.fin_all)),
                    period, { period = it },
                )
            }
            item {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(FinanceIcons.gradient(bu.color))).padding(20.dp)) {
                    Column {
                        Text(stringResource(if (sum.profitMinor >= 0) R.string.fin_profit else R.string.fin_loss), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        Text(f.money(kotlin.math.abs(sum.profitMinor)), color = Color.White, style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth()) {
                            HeroCell(stringResource(R.string.fin_income), f.money(sum.incomeMinor), Modifier.weight(1f))
                            HeroCell(stringResource(R.string.fin_expense), f.money(sum.expenseMinor), Modifier.weight(1f))
                            HeroCell(stringResource(R.string.fin_cash_here), f.money(accounts.sumOf { a -> cat.toBase(shareByAccount[a.account.id] ?: 0L, a.account.currency) ?: 0 }), Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { ActionTile(Icons.Outlined.PointOfSale, stringResource(R.string.fin_new_sale), SaleColors) { onNewDoc("SALE", bu.id) } }
                    item { ActionTile(Icons.Outlined.ShoppingCart, stringResource(R.string.fin_new_purchase), BuyColors) { onNewDoc("PURCHASE", bu.id) } }
                    item { ActionTile(Icons.Outlined.AddCircleOutline, stringResource(TxnType.INCOME.labelRes()), InColors) { onNewTxn("INCOME", bu.id) } }
                    item { ActionTile(Icons.Outlined.RemoveCircleOutline, stringResource(TxnType.EXPENSE.labelRes()), OutColors) { onNewTxn("EXPENSE", bu.id) } }
                    item { ActionTile(Icons.Outlined.SwapHoriz, stringResource(R.string.fin_move_money), MoveColors) { onNewTxn("TRANSFER", bu.id) } }
                    item { ActionTile(Icons.Outlined.Inventory2, stringResource(R.string.fin_items), GreyColors) { onItems(bu.id) } }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        SummaryCell(stringResource(R.string.fin_receivable), f.money(rec), ext.income, Modifier.weight(1f))
                        SummaryCell(stringResource(R.string.fin_payable), f.money(pay), ext.expense, Modifier.weight(1f))
                    }
                    if (sum.transferInMinor > 0 || sum.transferOutMinor > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.fin_capital_moves, f.money(sum.transferInMinor), f.money(sum.transferOutMinor)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (periodDocs.isNotEmpty()) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.fin_sales_purchases), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth()) {
                            SummaryCell(stringResource(R.string.fin_sales_total, f.number(salesDocs.size.toLong())), f.money(salesDocs.sumOf { base(it.txn) }), ext.income, Modifier.weight(1f))
                            SummaryCell(stringResource(R.string.fin_purchases_total, f.number(buyDocs.size.toLong())), f.money(buyDocs.sumOf { base(it.txn) }), ext.expense, Modifier.weight(1f))
                        }
                        val margin = salesDocs.sumOf { it.marginMinor }
                        if (margin != 0L) {
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.fin_margin) + ": " + f.money(margin), style = MaterialTheme.typography.bodyMedium, color = ext.income)
                        }
                        val topCustomers = salesDocs.filter { it.txn.personId != null }.groupBy { it.txn.personId!! }
                            .map { (pid, l) -> pid to l.sumOf { base(it.txn) } }.sortedByDescending { it.second }.take(3)
                        if (topCustomers.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.fin_top_customers), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            topCustomers.forEach { (pid, amt) ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).springClick { onOpenPerson(pid) }.padding(vertical = 4.dp)) {
                                    Text(cat.personById[pid]?.name.orEmpty(), modifier = Modifier.weight(1f))
                                    Text(f.money(amt), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                        val topItems = salesDocs.flatMap { it.lines }.groupBy { it.name.lowercase() }
                            .map { (_, l) -> l.first().name to l.sumOf { it.totalMinor } }.sortedByDescending { it.second }.take(3)
                        if (topItems.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.fin_top_items), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            topItems.forEach { (name, amt) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Text(name, modifier = Modifier.weight(1f))
                                    Text(f.money(amt), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.fin_accounts_of_business), stringResource(R.string.fin_add_account)) { onNewAccount(bu.id) } }
            if (accounts.isEmpty()) item { Text(stringResource(R.string.fin_no_accounts_for_business), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp)) }
            items(accounts, key = { "a" + it.account.id }) { a ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenAccount(a.account.id) }, contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(FinanceIcons.of(a.account.type), FinanceIcons.gradient(FinanceIcons.accountColor(a.account.type)), size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.account.label(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.fin_account_total, f.money(a.balanceMinor, a.account.currency)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(f.money(shareByAccount[a.account.id] ?: 0L, a.account.currency), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.fin_tab_txns)) }
            if (txns.isEmpty()) item { Text(stringResource(R.string.fin_empty_msg), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
            items(txns.take(60), key = { it.id }) { t -> TxnRow(t, cat, onClick = { onOpenTxn(t.id) }, modifier = Modifier.reveal(0)) }
        }
    }
    if (editing && bu != null) BusinessDialog(bu, onSave = viewModel::saveBusiness, onDismiss = { editing = false })
}

@Composable
private fun HeroCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
        Text(value, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}
