package com.lifora.feature.finance

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Zakat
import com.lifora.core.model.finance.ZakatInput
import com.lifora.core.model.records.AssetData
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The calculator's fields as typed (taka with decimals; grams). */
data class ZakatForm(
    val cash: String = "",
    val receivables: String = "",
    val goldGrams: String = "",
    val goldPrice: String = "",
    val silverGrams: String = "",
    val silverPrice: String = "",
    val jewellery: String = "",
    val business: String = "",
    val investments: String = "",
    val debts: String = "",
    val silverNisab: Boolean = true,
) {
    private fun m(s: String) = MoneyInput.toMinor(s) ?: 0
    private fun g(s: String) = s.replace(",", "").toDoubleOrNull() ?: 0.0
    fun input() = ZakatInput(
        cashMinor = m(cash), receivablesMinor = m(receivables),
        goldGrams = g(goldGrams), goldPricePerGramMinor = m(goldPrice),
        silverGrams = g(silverGrams), silverPricePerGramMinor = m(silverPrice),
        businessGoodsMinor = m(business), investmentsMinor = m(investments), otherMinor = m(jewellery),
        debtsDueMinor = m(debts), silverNisab = silverNisab,
    )
}

@HiltViewModel
class ZakatViewModel @Inject constructor(
    @ApplicationContext context: Context,
    finance: FinanceRepository,
    ledger: LedgerRepository,
    records: RecordRepository,
    txns: com.lifora.core.data.finance.TransactionRepository,
) : ViewModel() {
    private val prefs = context.getSharedPreferences("zakat", Context.MODE_PRIVATE)
    private val _form = MutableStateFlow(ZakatForm(goldPrice = prefs.getString("gold", "").orEmpty(), silverPrice = prefs.getString("silver", "").orEmpty()))
    val form: StateFlow<ZakatForm> = _form

    init {
        // Start from what Lifora already knows: cash in all accounts, money people owe you, what you owe, and gold / silver assets.
        viewModelScope.launch {
            val cat = finance.catalog.first()
            val dues = ledger.dues.first()
            fun sum(d: DueDirection) = dues.filter { it.due.direction == d }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
            val metals = records.observeKind(RecordKind.ASSET).first().filter {
                runCatching { it.typed<AssetData>().category }.getOrDefault("") in setOf("GOLD", "SILVER")
            }.sumOf { it.amountMinor ?: 0 }
            fun t(v: Long) = if (v > 0) MoneyInput.fromMinor(v) else ""
            _form.update {
                it.copy(cash = t(cat.totalCashBase.coerceAtLeast(0)), receivables = t(sum(DueDirection.RECEIVABLE)), debts = t(sum(DueDirection.PAYABLE)), jewellery = t(metals))
            }
        }
    }

    /** The day savings reached nisab (start of the zakat year), as an epoch day; 0 = not set. */
    val hawlStart = MutableStateFlow(prefs.getLong("hawl_start", 0L))
    fun setHawl(day: java.time.LocalDate?) {
        val v = day?.toEpochDay() ?: 0L
        hawlStart.value = v
        prefs.edit().putLong("hawl_start", v).apply()
    }

    /** Monthly sadaqah goal (minor units) and what went to charity this month. */
    val sadaqahGoal = MutableStateFlow(prefs.getLong("sadaqah_goal", 0L))
    fun setSadaqahGoal(v: Long) { sadaqahGoal.value = v; prefs.edit().putLong("sadaqah_goal", v).apply() }
    val givenThisMonth: StateFlow<Long> = kotlinx.coroutines.flow.combine(
        finance.catalog,
        txns.observeRange(java.time.YearMonth.now().atDay(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), Long.MAX_VALUE),
    ) { cat, list ->
        val charity = cat.categories.filter { it.systemKey in setOf("charity", "zakat") }.map { it.id }.toSet()
        list.filter { it.type == com.lifora.core.model.finance.TxnType.EXPENSE && (it.categoryId in charity || it.categoryId?.let { c -> cat.topCategoryOf(c) } in charity) }
            .sumOf { cat.toBase(it.amountMinor, it.currency) ?: 0 }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), 0L)

    fun set(f: ZakatForm) {
        _form.value = f
        prefs.edit().putString("gold", f.goldPrice).putString("silver", f.silverPrice).apply()
    }
}

@Composable
fun ZakatScreen(onBack: () -> Unit, viewModel: ZakatViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val r = Zakat.calculate(form.input())
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.zk_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.zk_due), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(f.money(r.dueMinor), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = if (r.payable) ext.income else MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                ZkLine(stringResource(R.string.zk_total), f.money(r.totalAssetsMinor))
                ZkLine(stringResource(R.string.zk_net), f.money(r.netMinor))
                ZkLine(stringResource(R.string.zk_nisab), if (r.nisabMinor > 0) f.money(r.nisabMinor) else stringResource(R.string.zk_need_price))
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        when {
                            r.nisabMinor == 0L -> R.string.zk_msg_price
                            r.payable -> R.string.zk_msg_due
                            else -> R.string.zk_msg_below
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.zk_nisab_by), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                com.lifora.core.designsystem.component.InfoTip(stringResource(R.string.zk_nisab), stringResource(R.string.zk_nisab_info))
            }
            ChipSelector(
                listOf(ChipOption(true, stringResource(R.string.zk_silver_nisab)), ChipOption(false, stringResource(R.string.zk_gold_nisab))),
                form.silverNisab, { viewModel.set(form.copy(silverNisab = it)) },
            )
            Text(stringResource(R.string.zk_prices), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(form.goldPrice, { viewModel.set(form.copy(goldPrice = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_gold_price), Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                LiforaTextField(form.silverPrice, { viewModel.set(form.copy(silverPrice = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_silver_price), Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            }
            Text(stringResource(R.string.zk_price_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.zk_have), style = MaterialTheme.typography.titleSmall)
            LiforaTextField(form.cash, { viewModel.set(form.copy(cash = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_cash), keyboardType = KeyboardType.Decimal)
            LiforaTextField(form.receivables, { viewModel.set(form.copy(receivables = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_receivables), keyboardType = KeyboardType.Decimal)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(form.goldGrams, { viewModel.set(form.copy(goldGrams = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_gold_g), Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                LiforaTextField(form.silverGrams, { viewModel.set(form.copy(silverGrams = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_silver_g), Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
            }
            LiforaTextField(form.jewellery, { viewModel.set(form.copy(jewellery = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_jewellery), keyboardType = KeyboardType.Decimal)
            LiforaTextField(form.business, { viewModel.set(form.copy(business = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_business), keyboardType = KeyboardType.Decimal)
            LiforaTextField(form.investments, { viewModel.set(form.copy(investments = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_investments), keyboardType = KeyboardType.Decimal)
            Text(stringResource(R.string.zk_owe), style = MaterialTheme.typography.titleSmall)
            LiforaTextField(form.debts, { viewModel.set(form.copy(debts = MoneyInput.sanitize(it))) }, stringResource(R.string.zk_debts), keyboardType = KeyboardType.Decimal)
            Text(stringResource(R.string.zk_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ZakatCalendarCard(viewModel)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ZkLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** Zakat year (from the day savings reached nisab), monthly sadaqah goal, and days to Ramadan. */
@Composable
private fun ZakatCalendarCard(viewModel: ZakatViewModel) {
    val f = LocalAppFormatter.current
    val start by viewModel.hawlStart.collectAsStateWithLifecycle()
    val goal by viewModel.sadaqahGoal.collectAsStateWithLifecycle()
    val given by viewModel.givenThisMonth.collectAsStateWithLifecycle()
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    fun ms(d: java.time.LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.zc_title), style = MaterialTheme.typography.titleMedium)
        com.lifora.core.ui.DateRow(
            stringResource(R.string.zc_nisab_day), start.takeIf { it > 0 }?.let { ms(java.time.LocalDate.ofEpochDay(it)) },
            { v -> viewModel.setHawl(v?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }) }, clearable = true,
        )
        if (start > 0) {
            val due = com.lifora.core.model.finance.IslamicCalendar.zakatDue(java.time.LocalDate.ofEpochDay(start))
            ZkLine(stringResource(R.string.zc_due), f.date(ms(due)))
        }
        val ramadan = com.lifora.core.model.finance.IslamicCalendar.ramadanStart(today)
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, ramadan)
        ZkLine(stringResource(R.string.zc_ramadan), if (days <= 0) stringResource(R.string.zc_ramadan_now) else stringResource(R.string.zc_ramadan_in, days.toInt(), f.date(ms(ramadan))))
        var typed by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(if (goal > 0) MoneyInput.fromMinor(goal) else "") }
        LiforaTextField(typed, { v -> typed = MoneyInput.sanitize(v); viewModel.setSadaqahGoal(MoneyInput.toMinor(typed) ?: 0) }, stringResource(R.string.zc_sadaqah_goal), keyboardType = KeyboardType.Decimal)
        if (goal > 0) {
            ZkLine(stringResource(R.string.zc_given), f.money(given) + " / " + f.money(goal))
            androidx.compose.material3.LinearProgressIndicator(progress = { (given.toFloat() / goal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        Text(stringResource(R.string.zc_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
