package com.lifora.feature.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Cashflow
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object BillCalendarRoute

/** A money date: a bill (−), income (+), money to get back (+) or to repay (−). */
data class MoneyDate(val date: LocalDate, val label: String, val amountMinor: Long, val kind: Kind) {
    enum class Kind { BILL, INCOME, GET, PAY }
}

@HiltViewModel
class BillCalendarViewModel @Inject constructor(finance: FinanceRepository, planning: PlanningRepository, ledger: LedgerRepository) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val month = MutableStateFlow(YearMonth.now())
    val day = MutableStateFlow(LocalDate.now())
    val events: StateFlow<List<MoneyDate>> = combine(month, finance.catalog, planning.recurring, ledger.dues) { m, cat, bills, dues ->
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val out = ArrayList<MoneyDate>()
        bills.filter { !it.paused }.forEach { b ->
            val inc = b.type == TxnType.INCOME
            val amt = cat.toBase(b.amountMinor, b.currency) ?: 0
            Cashflow.occurrences(d(b.nextDueAt), b.rule, b.intervalN, m.atEndOfMonth()).filter { YearMonth.from(it) == m }.forEach {
                out += MoneyDate(it, b.name, amt, if (inc) MoneyDate.Kind.INCOME else MoneyDate.Kind.BILL)
            }
        }
        dues.filter { !it.settled && it.due.dueAt != null }.forEach { s ->
            val date = d(s.due.dueAt!!)
            if (YearMonth.from(date) == m) {
                val who = cat.personById[s.due.personId]?.name ?: ""
                out += MoneyDate(date, who, cat.toBase(s.remainingMinor, s.due.currency) ?: 0, if (s.due.direction == DueDirection.RECEIVABLE) MoneyDate.Kind.GET else MoneyDate.Kind.PAY)
            }
        }
        out.sortedBy { it.date }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

private val IN = Color(0xFF10B981)
private val OUT = Color(0xFFF43F5E)

/** Every bill, income and loan date of the month on one calendar; tap a day for the list. */
@Composable
fun BillCalendarScreen(onBack: () -> Unit, viewModel: BillCalendarViewModel = hiltViewModel()) {
    val events by viewModel.events.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val day by viewModel.day.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val byDay = events.groupBy { it.date }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.bc_title), onBack = onBack, backDescription = stringResource(R.string.cf_back))
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.bc_prev), { viewModel.month.value = month.minusMonths(1) })
                        Text(f.pattern(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "MMMM yyyy"), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                        ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.bc_next), { viewModel.month.value = month.plusMonths(1) })
                    }
                    val first = month.atDay(1)
                    val offset = (first.dayOfWeek.value + 1) % 7
                    val cells = offset + month.lengthOfMonth()
                    (0 until (cells + 6) / 7).forEach { w ->
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (0 until 7).forEach { c ->
                                val i = w * 7 + c - offset
                                Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                    if (i in 0 until month.lengthOfMonth()) {
                                        val date = month.atDay(i + 1)
                                        val ev = byDay[date].orEmpty()
                                        Column(
                                            Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                                .then(if (date == day) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                                                .clickable { viewModel.day.value = date },
                                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium)
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                if (ev.any { it.kind == MoneyDate.Kind.BILL || it.kind == MoneyDate.Kind.PAY }) Box(Modifier.size(6.dp).clip(CircleShape).background(OUT))
                                                if (ev.any { it.kind == MoneyDate.Kind.INCOME || it.kind == MoneyDate.Kind.GET }) Box(Modifier.size(6.dp).clip(CircleShape).background(IN))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val list = byDay[day].orEmpty()
            item { Text(f.date(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()), style = MaterialTheme.typography.titleSmall) }
            if (list.isEmpty()) item { Text(stringResource(R.string.bc_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list) { e ->
                val plus = e.kind == MoneyDate.Kind.INCOME || e.kind == MoneyDate.Kind.GET
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.label.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(when (e.kind) { MoneyDate.Kind.BILL -> R.string.bc_bill; MoneyDate.Kind.INCOME -> R.string.bc_income; MoneyDate.Kind.GET -> R.string.bc_get; MoneyDate.Kind.PAY -> R.string.bc_pay }),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (plus) "+" else "−") + f.money(e.amountMinor), color = if (plus) ext.income else ext.expense, style = MaterialTheme.typography.titleSmall)
                }
            }
            val out = events.filter { it.kind == MoneyDate.Kind.BILL || it.kind == MoneyDate.Kind.PAY }.sumOf { it.amountMinor }
            val inc = events.filter { it.kind == MoneyDate.Kind.INCOME || it.kind == MoneyDate.Kind.GET }.sumOf { it.amountMinor }
            item { Text(stringResource(R.string.bc_month_total, f.money(out), f.money(inc)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
        }
    }
}
