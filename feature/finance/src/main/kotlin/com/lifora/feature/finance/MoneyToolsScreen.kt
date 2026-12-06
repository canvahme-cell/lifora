package com.lifora.feature.finance

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.finance.BdTax
import com.lifora.core.model.finance.PayFirst
import com.lifora.core.model.finance.Recurring
import com.lifora.core.model.finance.Subscriptions
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object MoneyToolsRoute

@HiltViewModel
class MoneyToolsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    finance: FinanceRepository,
    txns: TransactionRepository,
    planning: PlanningRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val prefs = context.getSharedPreferences("money_tools", Context.MODE_PRIVATE)
    /** Bangladesh income year: 1 July – 30 June. */
    private val fyStart: LocalDate = LocalDate.now(zone).let { d -> if (d.monthValue >= 7) LocalDate.of(d.year, 7, 1) else LocalDate.of(d.year - 1, 7, 1) }
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val yearTxns: StateFlow<List<Transaction>> = txns.observeRange(fyStart.minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli(), Long.MAX_VALUE)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val bills: StateFlow<List<Recurring>> = planning.recurring.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val fyLabel = "${fyStart.year}-${(fyStart.year + 1) % 100}"
    fun fyStartMs() = fyStart.atStartOfDay(zone).toInstant().toEpochMilli()

    val percent = MutableStateFlow(prefs.getInt("percent", 20))
    val saveAccount = MutableStateFlow(prefs.getString("account", null))
    fun setPercent(p: Int) { percent.value = p; prefs.edit().putInt("percent", p).apply() }
    fun setAccount(id: String?) { saveAccount.value = id; prefs.edit().putString("account", id).apply() }
    fun monthStartMs() = YearMonth.now(zone).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

/** Tax estimate (Bangladesh), "pay yourself first", and subscriptions — small planning tools in one place. */
@Composable
fun MoneyToolsScreen(onBack: () -> Unit, viewModel: MoneyToolsViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.mt_title), onBack = onBack, backDescription = stringResource(R.string.cf_back))
        SegmentedTabs(listOf(stringResource(R.string.mt_tax), stringResource(R.string.mt_payfirst), stringResource(R.string.mt_subs)), tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                0 -> TaxTab(viewModel)
                1 -> PayFirstTab(viewModel)
                else -> SubsTab(viewModel)
            }
        }
    }
}

@Composable
private fun TaxTab(vm: MoneyToolsViewModel) {
    val f = LocalAppFormatter.current
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val txns by vm.yearTxns.collectAsStateWithLifecycle()
    val recorded = txns.filter { it.type == TxnType.INCOME && it.occurredAt >= vm.fyStartMs() }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
    var income by rememberSaveable { mutableStateOf("") }
    var invest by rememberSaveable { mutableStateOf("") }
    var payer by rememberSaveable { mutableStateOf(BdTax.Payer.GENERAL) }
    var area by rememberSaveable { mutableStateOf(BdTax.Area.DHAKA_CTG_CITY) }
    val inc = MoneyInput.toMinor(income) ?: recorded
    val r = BdTax.estimate(inc, payer, area, MoneyInput.toMinor(invest) ?: 0)
    Row { Text(stringResource(R.string.mt_tax_year, vm.fyLabel), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); InfoTip(stringResource(R.string.mt_tax), stringResource(R.string.mt_tax_info)) }
    LiforaTextField(income, { income = MoneyInput.sanitize(it) }, stringResource(R.string.mt_income, f.money(recorded)), keyboardType = KeyboardType.Decimal)
    LiforaTextField(invest, { invest = MoneyInput.sanitize(it) }, stringResource(R.string.mt_invest), keyboardType = KeyboardType.Decimal)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(BdTax.Payer.GENERAL to R.string.mt_p_general, BdTax.Payer.WOMAN_OR_SENIOR to R.string.mt_p_woman, BdTax.Payer.DISABLED to R.string.mt_p_disabled, BdTax.Payer.FREEDOM_FIGHTER to R.string.mt_p_ff)
            .forEach { (p, l) -> FilterChip(payer == p, { payer = p }, label = { Text(stringResource(l)) }) }
    }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(BdTax.Area.DHAKA_CTG_CITY to R.string.mt_a_dhaka, BdTax.Area.OTHER_CITY to R.string.mt_a_city, BdTax.Area.ELSEWHERE to R.string.mt_a_other)
            .forEach { (a, l) -> FilterChip(area == a, { area = a }, label = { Text(stringResource(l)) }) }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Line(stringResource(R.string.mt_tax_free), f.money(r.taxFree))
        Line(stringResource(R.string.mt_gross), f.money(r.grossTax))
        Line(stringResource(R.string.mt_rebate), "− " + f.money(r.rebate))
        if (r.minimum > 0) Line(stringResource(R.string.mt_minimum), f.money(r.minimum))
        Line(stringResource(R.string.mt_payable), f.money(r.payable), bold = true)
    }
}

@Composable
private fun PayFirstTab(vm: MoneyToolsViewModel) {
    val f = LocalAppFormatter.current
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val txns by vm.yearTxns.collectAsStateWithLifecycle()
    val percent by vm.percent.collectAsStateWithLifecycle()
    val acc by vm.saveAccount.collectAsStateWithLifecycle()
    val month = txns.filter { it.occurredAt >= vm.monthStartMs() }
    val income = month.filter { it.type == TxnType.INCOME }.sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
    val saved = if (acc == null) 0 else month.filter { it.toAccountId == acc }.sumOf { cat.toBase(it.toAmountMinor ?: it.amountMinor, it.currency) ?: 0 }
    val m = PayFirst.month(income, percent, saved)
    Row { Text(stringResource(R.string.mt_payfirst), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); InfoTip(stringResource(R.string.mt_payfirst), stringResource(R.string.mt_payfirst_info)) }
    Text(stringResource(R.string.mt_percent), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(10, 20, 30, 40).forEach { p -> FilterChip(percent == p, { vm.setPercent(p) }, label = { Text("$p%") }) } }
    Text(stringResource(R.string.mt_save_into), style = MaterialTheme.typography.labelLarge)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cat.accounts.filter { !it.account.archived }.forEach { a -> FilterChip(acc == a.account.id, { vm.setAccount(a.account.id) }, label = { Text(a.account.label()) }) }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Line(stringResource(R.string.mt_income_month), f.money(m.income))
        Line(stringResource(R.string.mt_target), f.money(m.target))
        Line(stringResource(R.string.mt_saved), f.money(m.saved))
        if (m.target > 0) LinearProgressIndicator(progress = { (m.saved.toFloat() / m.target).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        Text(
            if (m.done) stringResource(R.string.mt_done) else if (acc == null) stringResource(R.string.mt_pick_account) else stringResource(R.string.mt_left, f.money(m.left)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SubsTab(vm: MoneyToolsViewModel) {
    val f = LocalAppFormatter.current
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val bills by vm.bills.collectAsStateWithLifecycle()
    val txns by vm.yearTxns.collectAsStateWithLifecycle()
    val subs = bills.filter { !it.paused && Subscriptions.isSubscription(it.name) }
    // Paid services seen in transactions but not set up as bills yet.
    val seen = txns.filter { it.type == TxnType.EXPENSE && Subscriptions.isSubscription(it.description) }
        .groupBy { it.description.lowercase().split(' ').take(2).joinToString(" ") }
        .filterKeys { k -> subs.none { s -> s.name.lowercase().contains(k.split(' ').first()) } }
    Row { Text(stringResource(R.string.mt_subs), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f)); InfoTip(stringResource(R.string.mt_subs), stringResource(R.string.mt_subs_info)) }
    val yearly = subs.sumOf { Subscriptions.yearly(cat.toBase(it.amountMinor, it.currency) ?: 0, it.rule, it.intervalN) }
    GlassCard(Modifier.fillMaxWidth()) {
        Line(stringResource(R.string.mt_subs_year), f.money(yearly), bold = true)
        if (subs.isEmpty()) Text(stringResource(R.string.mt_subs_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        subs.forEach { s -> Line(s.name + " · " + f.date(s.nextDueAt), f.money(s.amountMinor, s.currency)) }
    }
    if (seen.isNotEmpty()) {
        GlassCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.mt_subs_seen), style = MaterialTheme.typography.titleSmall)
            seen.values.forEach { l -> val last = l.maxBy { it.occurredAt }; Line(last.description.take(40), f.money(last.amountMinor, last.currency)) }
            Text(stringResource(R.string.mt_subs_seen_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Line(k: String, v: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, Modifier.weight(1f), style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
        Text(v, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
    }
}
