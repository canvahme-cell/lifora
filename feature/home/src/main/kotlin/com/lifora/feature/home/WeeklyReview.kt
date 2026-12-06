package com.lifora.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.DailyLogRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.DailyLog
import com.lifora.core.model.records.JournalData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.label
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object WeeklyReviewRoute

data class WeekStats(
    val spent: Long = 0, val earned: Long = 0, val spentBefore: Long = 0,
    val topCategories: List<Pair<String, Long>> = emptyList(),
    val tasksDone: Int = 0, val overdue: Int = 0, val dueNextWeek: List<String> = emptyList(),
    val habits: List<Pair<String, Int>> = emptyList(), val prayers: Int = 0,
)

@HiltViewModel
class WeeklyReviewViewModel @Inject constructor(
    private val records: RecordRepository,
    txns: TransactionRepository,
    habits: HabitRepository,
    finance: FinanceRepository,
    log: DailyLogRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val saved = MutableStateFlow(false)
    val catalog = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, com.lifora.core.data.finance.FinanceCatalog())

    val stats: StateFlow<WeekStats> = combine(
        records.observeKinds(listOf(RecordKind.TASK, RecordKind.HABIT)),
        txns.observeRange(ms(today.minusDays(13)), ms(today.plusDays(1))),
        habits.checks(14),
        finance.catalog,
        log.entries,
    ) { r, t, h, cat, logs ->
        val weekStart = ms(today.minusDays(6))
        val base: (com.lifora.core.model.finance.Transaction) -> Long = { cat.toBase(it.amountMinor, it.currency) ?: 0 }
        val now = Reports.summary(t.filter { it.occurredAt >= weekStart }, null, base)
        val before = Reports.summary(t.filter { it.occurredAt < weekStart }, null, base)
        val top = Reports.byCategory(t.filter { it.occurredAt >= weekStart }, TxnType.EXPENSE, { cat.topCategoryOf(it) }, base).take(3)
            .mapNotNull { c -> c.categoryId?.let { it to c.totalMinor } }
        val tasks = r.filter { it.kind == RecordKind.TASK && it.parentId == null }
        val end = ms(today.plusDays(1))
        WeekStats(
            spent = now.expenseMinor, earned = now.incomeMinor, spentBefore = before.expenseMinor, topCategories = top,
            tasksDone = tasks.count { (it.doneAt ?: 0) >= weekStart },
            overdue = tasks.count { it.doneAt == null && (it.dueAt ?: Long.MAX_VALUE) < ms(today) },
            dueNextWeek = tasks.filter { it.doneAt == null && (it.dueAt ?: -1) in end until ms(today.plusDays(8)) }.sortedBy { it.dueAt }.map { it.title },
            habits = r.filter { it.kind == RecordKind.HABIT }.map { hb -> hb.title to h[hb.id].orEmpty().count { it > today.toEpochDay() - 7 } },
            prayers = logs.count { DailyLog.PRAYER in it.tags && (it.startAt ?: it.createdAt) >= weekStart },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekStats())

    /** Keeps the reflection as a journal entry ("Weekly review — 6 Dec"). */
    fun save(title: String, good: String, better: String, focus: String, mood: Int) = viewModelScope.launch {
        val body = buildString {
            if (good.isNotBlank()) append("**✅**\n").append(good.trim()).append("\n\n")
            if (better.isNotBlank()) append("**🔧**\n").append(better.trim()).append("\n\n")
            if (focus.isNotBlank()) append("**🎯**\n").append(focus.trim())
        }.trim()
        records.save(Record("", RecordKind.JOURNAL, title = title, body = body, startAt = System.currentTimeMillis(), tags = listOf("weekly-review"))
            .withData(JournalData.serializer(), JournalData(mood)))
        saved.value = true
    }
}

/** Friday evening: the week in numbers, then three questions; saved to the journal. */
@Composable
fun WeeklyReviewScreen(onBack: () -> Unit, viewModel: WeeklyReviewViewModel = hiltViewModel()) {
    val s by viewModel.stats.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var good by rememberSaveable { mutableStateOf("") }
    var better by rememberSaveable { mutableStateOf("") }
    var focus by rememberSaveable { mutableStateOf("") }
    var mood by rememberSaveable { mutableStateOf(0) }
    val title = stringResource(R.string.wr_entry_title, f.date(System.currentTimeMillis()))
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.wr_title), onBack = onBack, backDescription = stringResource(R.string.rpt_back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("💰 " + stringResource(R.string.wr_money), style = MaterialTheme.typography.titleMedium)
                    Line(stringResource(R.string.rpt_spent), f.money(s.spent))
                    Line(stringResource(R.string.rpt_earned), f.money(s.earned))
                    if (s.spentBefore > 0) {
                        val pct = (s.spent - s.spentBefore) * 100 / s.spentBefore
                        Text(stringResource(if (pct > 0) R.string.wr_more else R.string.wr_less, f.number(kotlin.math.abs(pct))), color = if (pct > 0) ext.expense else ext.income, style = MaterialTheme.typography.bodyMedium)
                    }
                    s.topCategories.forEach { (id, v) -> cat.categoryById[id]?.let { c -> Line("• " + c.label(), f.money(v)) } }
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("✔️ " + stringResource(R.string.wr_tasks), style = MaterialTheme.typography.titleMedium)
                    Line(stringResource(R.string.wr_done), f.number(s.tasksDone.toLong()))
                    Line(stringResource(R.string.wr_overdue), f.number(s.overdue.toLong()))
                    if (s.dueNextWeek.isNotEmpty()) Text(stringResource(R.string.wr_next) + "\n" + s.dueNextWeek.take(6).joinToString("\n") { "• $it" }, style = MaterialTheme.typography.bodySmall)
                }
                if (s.habits.isNotEmpty() || s.prayers > 0) GlassCard(Modifier.fillMaxWidth()) {
                    Text("🔥 " + stringResource(R.string.wr_habits), style = MaterialTheme.typography.titleMedium)
                    s.habits.forEach { (n, d) -> Line(n, "${f.number(d.toLong())}/${f.number(7)}") }
                    if (s.prayers > 0) Line("🕌 " + stringResource(R.string.wr_prayers), "${f.number(s.prayers.toLong())}/${f.number(35)}")
                }
                Text(stringResource(R.string.wr_reflect), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("😞", "🙁", "😐", "🙂", "😄").forEachIndexed { i, e ->
                        androidx.compose.material3.FilterChip(mood == i + 1, { mood = i + 1 }, label = { Text(e) })
                    }
                }
                LiforaTextField(good, { good = it }, stringResource(R.string.wr_q_good), singleLine = false, minLines = 2)
                LiforaTextField(better, { better = it }, stringResource(R.string.wr_q_better), singleLine = false, minLines = 2)
                LiforaTextField(focus, { focus = it }, stringResource(R.string.wr_q_focus), singleLine = false, minLines = 2)
                if (saved) Text(stringResource(R.string.wr_saved), color = ext.income)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 90.dp))
            }
        }
        GradientButton(
            stringResource(R.string.wr_save), { viewModel.save(title, good, better, focus, mood) },
            enabled = !saved && (good.isNotBlank() || better.isNotBlank() || focus.isNotBlank()),
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
        )
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}
