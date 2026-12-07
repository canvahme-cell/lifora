package com.lifora.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.agenda.AgendaRepository
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.BazarRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.agenda.AgendaItem
import com.lifora.core.model.agenda.AgendaKind
import com.lifora.core.model.agenda.AgendaStatus
import com.lifora.core.model.finance.DailyAllowance
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.DuaLibrary
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

/** Today's and tomorrow's timeline, the month's spending and the overall budget, and the bazar list size. */
data class BriefState(
    val today: List<AgendaItem> = emptyList(),
    val tomorrow: List<AgendaItem> = emptyList(),
    val spentToday: Long = 0,
    val allowance: Long? = null,
    val bazarCount: Int = 0,
)

@HiltViewModel
class BriefViewModel @Inject constructor(
    agenda: AgendaRepository,
    txns: TransactionRepository,
    planning: PlanningRepository,
    finance: FinanceRepository,
    bazar: BazarRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.now(zone)
    private fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    val state: StateFlow<BriefState> = combine(
        agenda.observe(ms(day), ms(day.plusDays(2)) - 1),
        txns.observeRange(ms(day.withDayOfMonth(1)), ms(day.plusDays(1)) - 1),
        planning.budgets,
        finance.catalog,
        bazar.list.map { it.size },
    ) { items, month, budgets, cat, bazarCount ->
        val todayEnd = ms(day.plusDays(1))
        fun base(t: Transaction) = cat.toBase(t.amountMinor, t.currency) ?: 0
        val spend = month.filter { it.type == TxnType.EXPENSE }
        val spentToday = spend.filter { it.occurredAt >= ms(day) }.sumOf(::base)
        val before = spend.filter { it.occurredAt < ms(day) }.sumOf(::base)
        // The overall budget: one without a category or business.
        val overall = budgets.filter { it.categoryId == null && it.businessUnitId == null }.sumOf { it.amountMinor }.takeIf { it > 0 }
        val daysLeft = day.lengthOfMonth() - day.dayOfMonth + 1
        BriefState(
            today = items.filter { it.at < todayEnd },
            tomorrow = items.filter { it.at >= todayEnd },
            spentToday = spentToday,
            allowance = overall?.let { DailyAllowance.today(it, before, spentToday, daysLeft) },
            bazarCount = bazarCount,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BriefState())
}

/**
 * A dua or zikr that fits the time of day (morning and evening adhkar, the day's zikr, before sleep), a different
 * one each day.
 */
internal fun duaOfDay(day: LocalDate = LocalDate.now(), hour: Int = LocalTime.now().hour): com.lifora.core.model.records.Dua {
    val groups = when (hour) {
        in 3..10 -> setOf(com.lifora.core.model.records.DuaGroups.MORNING_EVENING, com.lifora.core.model.records.DuaGroups.DAILY)
        in 11..16 -> setOf(com.lifora.core.model.records.DuaGroups.DAILY, com.lifora.core.model.records.DuaGroups.SALAH)
        in 17..20 -> setOf(com.lifora.core.model.records.DuaGroups.MORNING_EVENING, com.lifora.core.model.records.DuaGroups.DAILY)
        else -> setOf(com.lifora.core.model.records.DuaGroups.SLEEP)
    }
    val pool = DuaLibrary.all.filter { it.group in groups }.ifEmpty { DuaLibrary.all }
    return pool[(day.dayOfYear - 1) % pool.size]
}

/**
 * The day at a glance. Morning to late afternoon: what is ahead (next prayer, doses, tasks, money due, bazar list,
 * what can still be spent today). From the evening: how the day went (done / missed, spent) and tomorrow's first
 * thing. With the dua of the day. Tap to open the timeline.
 */
@Composable
internal fun BriefHomeCard(editing: Boolean, onOpen: () -> Unit, viewModel: BriefViewModel = hiltViewModel(key = "brief-home")) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    val hour = LocalTime.now().hour
    val evening = hour >= 18 || hour < 3
    val icon = when (hour) {
        in 3..11 -> "🌅"
        in 12..15 -> "☀️"
        in 16..17 -> "🌤️"
        else -> "🌙"
    }
    fun kind(vararg k: AgendaKind) = s.today.filter { it.kind in k }
    val colors = if (evening) listOf(Color(0xFF312E81), Color(0xFF6D28D9)) else listOf(Color(0xFFF59E0B), Color(0xFFEC4899))
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else onOpen, contentPadding = PaddingValues(0.dp)) {
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(colors)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // The page already greets; the card says what it is.
            Text("$icon " + stringResource(if (evening) R.string.br_review else R.string.br_ahead), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val count = s.today.count { it.status != AgendaStatus.DONE && it.kind != AgendaKind.PRAYER && it.kind != AgendaKind.JAMAAT }
            Text(if (count > 0) stringResource(R.string.br_count, f.number(count.toLong())) else stringResource(R.string.br_free), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val prayers = kind(AgendaKind.PRAYER)
            val meds = kind(AgendaKind.MEDICINE)
            val tasks = kind(AgendaKind.TASK, AgendaKind.CALL)
            val habits = kind(AgendaKind.HABIT)
            val money = kind(AgendaKind.BILL, AgendaKind.DUE_OUT, AgendaKind.DUE_IN, AgendaKind.RENT).filter { it.status != AgendaStatus.DONE }
            if (!evening) {
                prayers.firstOrNull { it.status == AgendaStatus.UPCOMING && it.at >= now }?.let {
                    Line("🕌", stringResource(R.string.br_next_prayer, prayerName(it.title), f.pattern(it.at, "h:mm a")))
                }
                val medsLeft = meds.count { it.status == AgendaStatus.UPCOMING }
                val medsMissed = meds.count { it.status == AgendaStatus.MISSED }
                if (medsLeft + medsMissed > 0) Line("💊", stringResource(R.string.br_doses, f.number(medsLeft.toLong())) + if (medsMissed > 0) " · " + stringResource(R.string.br_missed, f.number(medsMissed.toLong())) else "", medsMissed > 0)
                val open = tasks.count { it.status != AgendaStatus.DONE }
                if (open > 0) Line("✅", stringResource(R.string.br_tasks, f.number(open.toLong())) + (tasks.firstOrNull { it.status != AgendaStatus.DONE }?.let { " · " + it.title } ?: ""))
                if (money.isNotEmpty()) Line("💸", stringResource(R.string.br_money, f.number(money.size.toLong())) + " · " + money.first().title)
                if (s.bazarCount > 0) Line("🛒", stringResource(R.string.br_bazar, f.number(s.bazarCount.toLong())))
            } else {
                val doneTasks = tasks.count { it.status == AgendaStatus.DONE }
                if (tasks.isNotEmpty()) Line("✅", stringResource(R.string.br_tasks_done, f.number(doneTasks.toLong()), f.number(tasks.size.toLong())), doneTasks < tasks.size)
                if (meds.isNotEmpty()) Line("💊", stringResource(R.string.br_doses_done, f.number(meds.count { it.status == AgendaStatus.DONE }.toLong()), f.number(meds.size.toLong())), meds.any { it.status == AgendaStatus.MISSED })
                if (prayers.isNotEmpty()) Line("🕌", stringResource(R.string.br_prayers_done, f.number(prayers.count { it.status == AgendaStatus.DONE }.toLong()), f.number(prayers.size.toLong())))
                if (habits.isNotEmpty()) Line("🔥", stringResource(R.string.br_habits_done, f.number(habits.count { it.status == AgendaStatus.DONE }.toLong()), f.number(habits.size.toLong())))
                s.tomorrow.firstOrNull { it.kind == AgendaKind.TASK || it.kind == AgendaKind.CALL || it.kind == AgendaKind.BILL || it.kind == AgendaKind.APPOINTMENT || it.kind == AgendaKind.VISIT }?.let {
                    Line("➡️", stringResource(R.string.br_tomorrow, it.title))
                }
            }
            // Money today, and what can still be spent to stay inside the month's budget.
            val spent = stringResource(R.string.br_spent, f.money(s.spentToday))
            Line("💰", s.allowance?.let { a ->
                spent + " · " + if (a >= 0) stringResource(R.string.br_left_today, f.money(a)) else stringResource(R.string.br_over_today, f.money(-a))
            } ?: spent, (s.allowance ?: 0) < 0)
            DuaOfDay()
        }
    }
}

@Composable
private fun Line(icon: String, text: String, warn: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Text(icon, modifier = Modifier.width(28.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DuaOfDay() {
    val d = remember(LocalTime.now().hour / 4) { duaOfDay() }
    val bn = LocalConfiguration.current.locales[0].language == "bn"
    var open by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("📿", modifier = Modifier.width(28.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.br_dua), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (bn) d.titleBn else d.titleEn, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = { open = !open }) { Text(stringResource(if (open) R.string.br_hide else R.string.br_read)) }
    }
    if (open) {
        val step = d.steps.first()
        Text(step.arabic, fontSize = 22.sp, lineHeight = 38.sp, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl))
        Text(step.say, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Text(if (bn) d.meaningBn else d.meaningEn, style = MaterialTheme.typography.bodySmall)
        Text("📚 " + d.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
