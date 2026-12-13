package com.lifora.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.agenda.AgendaRepository
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.DailyLogRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.agenda.Agenda
import com.lifora.core.model.agenda.AgendaGroup
import com.lifora.core.model.agenda.AgendaItem
import com.lifora.core.model.agenda.AgendaKind
import com.lifora.core.model.agenda.AgendaRange
import com.lifora.core.model.agenda.AgendaStatus
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.MedStock
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle
import javax.inject.Inject

/** The all-in-one timeline (More → What's coming, and "See all" on the home card). */
@Serializable data object AgendaRoute

data class AgendaQuery(
    val status: AgendaStatus = AgendaStatus.UPCOMING,
    val range: AgendaRange = AgendaRange.H6,
    val groups: Set<AgendaGroup> = emptySet(),
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AgendaViewModel @Inject constructor(
    private val agenda: AgendaRepository,
    private val records: RecordRepository,
    private val log: DailyLogRepository,
    private val habits: HabitRepository,
    finance: FinanceRepository,
) : ViewModel() {
    private val _query = MutableStateFlow(AgendaQuery())
    val query: StateFlow<AgendaQuery> = _query.asStateFlow()

    /** Moves "now" on every minute, so what is coming stays current while the page is open. */
    private val minute = MutableStateFlow(System.currentTimeMillis())

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                minute.value = System.currentTimeMillis()
            }
        }
    }

    val showPrayers: StateFlow<Boolean> = agenda.showPrayers
    fun setShowPrayers(on: Boolean) = agenda.setShowPrayers(on)

    val items: StateFlow<List<AgendaItem>> = combine(_query, minute, agenda.showPrayers) { q, now, sp -> Triple(q, now, sp) }.flatMapLatest { (q, now, sp) ->
        val (from, to) = Agenda.window(q.range, q.status, now, ZoneId.systemDefault(), q.customFrom, q.customTo)
        agenda.observe(from, to, now).map { Agenda.select(it, q.status, from, to, q.groups, hidePrayers = !sp) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    /** The "Day" view: one day with everything on it, done, missed and coming. */
    val railDay = MutableStateFlow(LocalDate.now())
    val dayItems: StateFlow<List<AgendaItem>> = combine(railDay, minute, agenda.showPrayers, _query) { d, now, sp, q -> listOf(d, now, sp, q) }.flatMapLatest { (d, now, sp, q) ->
        val zone = ZoneId.systemDefault()
        val from = (d as LocalDate).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val groups = (q as AgendaQuery).groups
        agenda.observe(from, to, now as Long).map { l ->
            l.filter { it.at in from until to && (groups.isEmpty() || it.group in groups) && (sp as Boolean || it.group != AgendaGroup.PRAYER) }.sortedBy { it.at }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** How many things each day around the chosen one has (dots on the week strip). */
    val weekCounts: StateFlow<Map<LocalDate, Int>> = combine(railDay, agenda.showPrayers) { d, sp -> d to sp }.flatMapLatest { (d, sp) ->
        val zone = ZoneId.systemDefault()
        val from = d.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = d.plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli()
        agenda.observe(from, to, System.currentTimeMillis()).map { l ->
            l.filter { it.at in from until to && (sp || it.group != AgendaGroup.PRAYER) }.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.mapValues { it.value.size }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setStatus(s: AgendaStatus) = _query.update { it.copy(status = s) }
    fun setRange(r: AgendaRange) = _query.update { it.copy(range = r) }
    fun setCustom(from: LocalDate, to: LocalDate) = _query.update { it.copy(range = AgendaRange.CUSTOM, customFrom = from, customTo = to) }
    fun toggleGroup(g: AgendaGroup?) = _query.update { q -> q.copy(groups = if (g == null) emptySet() else if (g in q.groups) q.groups - g else q.groups + g) }

    /** The quick answer on a row: task done, medicine taken, habit ticked, prayer prayed. */
    fun done(i: AgendaItem) = viewModelScope.launch {
        when (i.kind) {
            AgendaKind.TASK, AgendaKind.CALL -> records.setTaskDone(i.refId, true)
            AgendaKind.MEDICINE -> {
                val med = records.get(i.refId)?.let { r -> runCatching { r.typed<HealthData>() }.getOrNull() }?.medicines?.firstOrNull { it.name == i.ref2 }
                val amount = med?.let { MedStock.amountAt(it, i.ref3) } ?: 1.0
                log.dose(i.refId, i.ref2, i.ref3, amount, scheduledAt = i.at)
                log.useStock(i.refId, i.ref2, i.ref3)
            }
            AgendaKind.HABIT -> habits.toggle(i.refId)
            AgendaKind.PRAYER -> log.prayed(i.ref2, "🕌 " + i.ref2, if (i.at <= System.currentTimeMillis()) System.currentTimeMillis() else i.at)
            else -> Unit
        }
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DONE, com.lifora.core.ui.R.string.fb_done, if (i.kind == AgendaKind.PRAYER) i.ref2 else i.title)
        minute.value = System.currentTimeMillis()
    }

    fun canAnswer(i: AgendaItem): Boolean = i.status != AgendaStatus.DONE && when (i.kind) {
        AgendaKind.TASK, AgendaKind.CALL, AgendaKind.HABIT -> true
        AgendaKind.MEDICINE -> i.at <= System.currentTimeMillis() + 3 * 3_600_000L
        AgendaKind.PRAYER -> i.at <= System.currentTimeMillis()
        else -> false
    }
}

internal fun AgendaKind.emoji(): String = when (this) {
    AgendaKind.TASK -> "✅"
    AgendaKind.CALL -> "📞"
    AgendaKind.MEDICINE -> "💊"
    AgendaKind.PRAYER -> "🕌"
    AgendaKind.JAMAAT -> "🕋"
    AgendaKind.DUE_IN, AgendaKind.PAYMENT_IN -> "💰"
    AgendaKind.DUE_OUT, AgendaKind.PAYMENT_OUT -> "💸"
    AgendaKind.BILL -> "🧾"
    AgendaKind.BILL_INCOME -> "💵"
    AgendaKind.GOAL -> "🎯"
    AgendaKind.PROJECT -> "📁"
    AgendaKind.VACCINE -> "💉"
    AgendaKind.VISIT, AgendaKind.APPOINTMENT -> "🩺"
    AgendaKind.DOCUMENT -> "📄"
    AgendaKind.WARRANTY -> "🛡️"
    AgendaKind.HABIT -> "🔥"
    AgendaKind.RENT -> "🏠"
    AgendaKind.EXAM -> "📝"
    AgendaKind.FESTIVAL -> "🎉"
    AgendaKind.BAZAR -> "🛒"
    AgendaKind.VEHICLE -> "🏍️"
}

@Composable
internal fun prayerName(name: String): String = stringResource(
    when (name) {
        "FAJR" -> R.string.ag_p_fajr
        "DHUHR" -> R.string.ag_p_dhuhr
        "ASR" -> R.string.ag_p_asr
        "MAGHRIB" -> R.string.ag_p_maghrib
        else -> R.string.ag_p_isha
    },
)

/** The words for one row: a title and a line under it. */
@Composable
internal fun agendaTexts(i: AgendaItem): Pair<String, String> {
    val f = LocalAppFormatter.current
    val money = i.amountMinor?.let { f.money(it, i.currency ?: com.lifora.core.model.Currencies.BASE_CODE) }
    return when (i.kind) {
        AgendaKind.TASK -> i.title to stringResource(R.string.ag_k_task)
        AgendaKind.CALL -> i.title to stringResource(R.string.ag_k_call) + (i.detail.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        AgendaKind.MEDICINE -> {
            val parts = i.detail.split('|')
            val dose = parts.getOrNull(0).orEmpty()
            val meal = when (parts.getOrNull(2)) { "before" -> stringResource(R.string.ag_meal_before); "after" -> stringResource(R.string.ag_meal_after); "empty" -> stringResource(R.string.ag_meal_empty); else -> null }
            val who = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
            val state = when {
                i.status == AgendaStatus.DONE && i.ref3 == "skipped" -> stringResource(R.string.ag_skipped)
                i.status == AgendaStatus.DONE -> stringResource(R.string.ag_taken)
                else -> null
            }
            i.title to listOfNotNull(state, dose.takeIf { it.isNotBlank() }?.let { f.digits(it) }, meal, who).joinToString(" · ")
        }
        AgendaKind.PRAYER -> prayerName(i.ref2) to (if (i.status == AgendaStatus.DONE) stringResource(R.string.ag_prayed) else i.detail.takeIf { it.isNotBlank() }?.let { stringResource(R.string.ag_jamaat_at, f.digits(it)) } ?: stringResource(R.string.ag_k_prayer))
        AgendaKind.JAMAAT -> stringResource(R.string.ag_jamaat_of, prayerName(i.ref2)) to stringResource(R.string.ag_k_jamaat)
        AgendaKind.DUE_IN -> stringResource(R.string.ag_due_in, i.title) to listOfNotNull(money, i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.DUE_OUT -> stringResource(R.string.ag_due_out, i.title) to listOfNotNull(money, i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.PAYMENT_IN -> stringResource(R.string.ag_pay_in, i.title) to money.orEmpty()
        AgendaKind.PAYMENT_OUT -> stringResource(R.string.ag_pay_out, i.title) to money.orEmpty()
        AgendaKind.BILL -> i.title to listOfNotNull(stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_bill_paid else R.string.ag_k_bill), money).joinToString(" · ")
        AgendaKind.BILL_INCOME -> i.title to listOfNotNull(stringResource(R.string.ag_k_income), money).joinToString(" · ")
        AgendaKind.GOAL -> i.title to stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_goal_done else R.string.ag_k_goal)
        AgendaKind.PROJECT -> i.title to stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_project_done else R.string.ag_k_project)
        AgendaKind.VACCINE -> i.title to listOfNotNull(stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_vaccine_given else R.string.ag_k_vaccine), i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.VISIT -> i.title to listOfNotNull(stringResource(R.string.ag_k_visit), i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.APPOINTMENT -> i.title to listOfNotNull(stringResource(R.string.ag_k_appointment), i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.DOCUMENT -> i.title to stringResource(if (i.status == AgendaStatus.MISSED) R.string.ag_doc_expired else R.string.ag_k_document)
        AgendaKind.WARRANTY -> i.title to stringResource(R.string.ag_k_warranty)
        AgendaKind.HABIT -> i.title to stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_habit_done else R.string.ag_k_habit)
        AgendaKind.RENT -> stringResource(R.string.ag_rent_from, i.title) to listOfNotNull(money, i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.EXAM -> i.title to listOfNotNull(stringResource(R.string.ag_k_exam), i.detail.ifBlank { null }).joinToString(" · ")
        AgendaKind.FESTIVAL -> i.title to stringResource(R.string.ag_k_festival)
        AgendaKind.BAZAR -> i.title to listOfNotNull(stringResource(if (i.status == AgendaStatus.DONE) R.string.ag_bazar_done else R.string.ag_k_bazar), money).joinToString(" · ")
        AgendaKind.VEHICLE -> i.title to stringResource(R.string.ag_k_vehicle)
    }
}

@Composable
private fun groupLabel(g: AgendaGroup): String = stringResource(
    when (g) {
        AgendaGroup.TASKS -> R.string.ag_g_tasks
        AgendaGroup.HEALTH -> R.string.ag_g_health
        AgendaGroup.PRAYER -> R.string.ag_g_prayer
        AgendaGroup.MONEY -> R.string.ag_g_money
        AgendaGroup.GOALS -> R.string.ag_g_goals
        AgendaGroup.OTHER -> R.string.ag_g_other
    },
)

@Composable
internal fun rangeLabel(r: AgendaRange): String = stringResource(
    when (r) {
        AgendaRange.H6 -> R.string.ag_r_6h
        AgendaRange.H12 -> R.string.ag_r_12h
        AgendaRange.TODAY -> R.string.ag_r_today
        AgendaRange.D3 -> R.string.ag_r_3d
        AgendaRange.D7 -> R.string.ag_r_7d
        AgendaRange.D30 -> R.string.ag_r_30d
        AgendaRange.CUSTOM -> R.string.ag_r_custom
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(onBack: () -> Unit, onOpen: (AgendaItem) -> Unit, viewModel: AgendaViewModel = hiltViewModel()) {
    val q by viewModel.query.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var picking by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ag_title), subtitle = stringResource(R.string.ag_subtitle), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
        SegmentedTabs(
            listOf(stringResource(R.string.ag_s_coming), stringResource(R.string.ag_s_done), stringResource(R.string.ag_s_missed)),
            q.status.ordinal, { viewModel.setStatus(AgendaStatus.entries[it]) },
            Modifier.padding(horizontal = 16.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AgendaRange.entries.forEach { r ->
                val label = if (r == AgendaRange.CUSTOM && q.range == AgendaRange.CUSTOM && q.customFrom != null) {
                    val a = f.date(q.customFrom!!.atStartOfDay(zone).toInstant().toEpochMilli(), FormatStyle.SHORT)
                    val b = f.date((q.customTo ?: q.customFrom!!).atStartOfDay(zone).toInstant().toEpochMilli(), FormatStyle.SHORT)
                    "📅 $a – $b"
                } else if (r == AgendaRange.CUSTOM) "📅 " + rangeLabel(r) else rangeLabel(r)
                FilterChip(q.range == r, { if (r == AgendaRange.CUSTOM) picking = true else viewModel.setRange(r) }, label = { Text(label) })
            }
        }
        val showPrayers by viewModel.showPrayers.collectAsStateWithLifecycle()
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Prayers come every day: they can be left out of "All" (the Prayer filter still shows them).
            FilterChip(showPrayers, { viewModel.setShowPrayers(!showPrayers) }, label = { Text("🕌 " + stringResource(if (showPrayers) R.string.ag_prayers_on else R.string.ag_prayers_off)) })
            FilterChip(q.groups.isEmpty(), { viewModel.toggleGroup(null) }, label = { Text(stringResource(R.string.ag_g_all)) })
            AgendaGroup.entries.forEach { g -> FilterChip(g in q.groups, { viewModel.toggleGroup(g) }, label = { Text(groupLabel(g)) }) }
        }
        // List (by status) or Day (one day on the timeline rail).
        var dayView by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(!dayView, { dayView = false }, label = { Text(stringResource(com.lifora.core.ui.R.string.rail_list)) })
            FilterChip(dayView, { dayView = true }, label = { Text("📅 " + stringResource(com.lifora.core.ui.R.string.rail_day)) })
        }
        if (dayView) {
            val railDay by viewModel.railDay.collectAsStateWithLifecycle()
            val dayItems by viewModel.dayItems.collectAsStateWithLifecycle()
            val now = System.currentTimeMillis()
            val next = com.lifora.core.model.agenda.RailMath.statuses(
                dayItems.map { com.lifora.core.model.agenda.RailInput(it.at, done = it.status == AgendaStatus.DONE, info = it.status == AgendaStatus.MISSED) }, now,
            )
            val doneWord = stringResource(com.lifora.core.ui.R.string.rail_done)
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp)) {
                item(key = "week") {
                    val counts by viewModel.weekCounts.collectAsStateWithLifecycle()
                    com.lifora.core.ui.WeekStrip(railDay, counts, { viewModel.railDay.value = it })
                }
                item(key = "rail") {
                    com.lifora.core.ui.TimelineRail(
                        dayItems.mapIndexed { idx, i ->
                            val status = when (i.status) {
                                AgendaStatus.DONE -> com.lifora.core.model.agenda.RailStatus.DONE
                                AgendaStatus.MISSED -> com.lifora.core.model.agenda.RailStatus.MISSED
                                AgendaStatus.UPCOMING -> if (next[idx] == com.lifora.core.model.agenda.RailStatus.NEXT) com.lifora.core.model.agenda.RailStatus.NEXT else com.lifora.core.model.agenda.RailStatus.UPCOMING
                            }
                            val answer = com.lifora.core.ui.RailAction(doneWord) { viewModel.done(i) }.takeIf { viewModel.canAnswer(i) && i.status != AgendaStatus.DONE }
                            com.lifora.core.ui.RailEntry(
                                i.key, i.at, if (i.allDay) stringResource(com.lifora.core.ui.R.string.rail_anytime) else f.pattern(i.at, "h:mm a"), i.title,
                                subtitle = listOfNotNull(i.detail.ifBlank { null }, i.amountMinor?.let { f.money(it, i.currency ?: cat.baseCurrency) }).joinToString(" · "),
                                status = status, chip = groupLabel(i.group), onClick = { onOpen(i) },
                                actions = listOfNotNull(answer), swipeRight = answer,
                            )
                        },
                        Modifier.padding(top = 8.dp), now = now, showNow = railDay == LocalDate.now(), empty = stringResource(R.string.ag_empty),
                    )
                }
            }
        } else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "summary") {
                val (inn, out) = Agenda.moneyTotals(items, cat.baseCurrency)
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), strong = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.number(items.size.toLong()), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(when (q.status) { AgendaStatus.UPCOMING -> R.string.ag_count_coming; AgendaStatus.DONE -> R.string.ag_count_done; AgendaStatus.MISSED -> R.string.ag_count_missed }),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (inn > 0) Column(horizontalAlignment = Alignment.End) {
                            Text("+" + f.money(inn, cat.baseCurrency), color = ext.income, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.ag_money_in), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (out > 0) Column(Modifier.padding(start = 14.dp), horizontalAlignment = Alignment.End) {
                            Text("−" + f.money(out, cat.baseCurrency), color = ext.expense, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.ag_money_out), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (items.isEmpty()) item(key = "empty") {
                EmptyState(Icons.Outlined.ViewTimeline, stringResource(R.string.ag_empty), stringResource(when (q.status) { AgendaStatus.UPCOMING -> R.string.ag_empty_coming; AgendaStatus.DONE -> R.string.ag_empty_done; AgendaStatus.MISSED -> R.string.ag_empty_missed }))
            }
            // One heading per day.
            val byDay = items.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
            byDay.forEach { (day, list) ->
                item(key = "d$day") { Text(dayLabel(day), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
                items(list, key = { it.key + it.status }) { i -> AgendaRow(i, viewModel.canAnswer(i), { viewModel.done(i) }, { onOpen(i) }) }
            }
        }
    }
    if (picking) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    val a = state.selectedStartDateMillis
                    if (a != null) {
                        val b = state.selectedEndDateMillis ?: a
                        fun ld(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                        viewModel.setCustom(ld(a), ld(b))
                    }
                    picking = false
                }) { Text(stringResource(R.string.ag_apply)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        ) {
            DateRangePicker(state, Modifier.height(480.dp), title = { Text(stringResource(R.string.ag_pick_dates), Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

@Composable
internal fun dayLabel(day: LocalDate): String {
    val f = LocalAppFormatter.current
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.ag_today)
        today.plusDays(1) -> stringResource(R.string.ag_tomorrow)
        today.minusDays(1) -> stringResource(R.string.ag_yesterday)
        else -> f.pattern(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "EEEE, d MMM")
    }
}

/** One line of the timeline: time, icon, what it is, the amount, and a quick answer when there is one. */
@Composable
internal fun AgendaRow(i: AgendaItem, canAnswer: Boolean, onAnswer: () -> Unit, onOpen: () -> Unit, compact: Boolean = false) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val (title, sub) = agendaTexts(i)
    val color = when (i.status) {
        AgendaStatus.MISSED -> ext.expense
        AgendaStatus.DONE -> ext.income
        AgendaStatus.UPCOMING -> MaterialTheme.colorScheme.primary
    }
    val content: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (i.allDay) stringResource(R.string.ag_all_day) else f.pattern(i.at, "h:mm"),
                    style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1,
                )
                if (!i.allDay) Text(f.pattern(i.at, "a"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (i.open) Text(f.date(i.at, FormatStyle.SHORT), style = MaterialTheme.typography.labelSmall, color = ext.expense, maxLines = 1)
            }
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Text(i.kind.emoji(), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            }
            if (canAnswer) {
                TextButton(onClick = onAnswer) {
                    Text(stringResource(when (i.kind) { AgendaKind.MEDICINE -> R.string.ag_take; AgendaKind.PRAYER -> R.string.ag_prayed_btn; else -> R.string.ag_done_btn }))
                }
            }
        }
    }
    if (compact) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).padding(vertical = 4.dp)) { content() }
    } else {
        GlassCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) { content() }
    }
}

/**
 * Home card: what is coming in the next few hours (or today / 3 days), from every section, with a quick answer.
 * "See all" opens the full timeline.
 */
@Composable
internal fun AgendaHomeCard(editing: Boolean, onSeeAll: () -> Unit, onOpen: (AgendaItem) -> Unit, viewModel: AgendaViewModel = hiltViewModel(key = "agenda-home")) {
    val q by viewModel.query.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (q.status != AgendaStatus.UPCOMING) viewModel.setStatus(AgendaStatus.UPCOMING) }
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else onSeeAll) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.lifora.core.designsystem.component.GradientIcon(Icons.Outlined.ViewTimeline, listOf(Color(0xFF6366F1), Color(0xFF14B8A6)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ag_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ag_home_sub, LocalAppFormatter.current.number(items.size.toLong()), rangeLabel(q.range)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val showPrayers by viewModel.showPrayers.collectAsStateWithLifecycle()
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(showPrayers, { viewModel.setShowPrayers(!showPrayers) }, label = { Text("🕌") })
            listOf(AgendaRange.H6, AgendaRange.H12, AgendaRange.TODAY, AgendaRange.D3, AgendaRange.D7).forEach { r ->
                FilterChip(q.range == r, { viewModel.setRange(r) }, label = { Text(rangeLabel(r)) })
            }
        }
        if (items.isEmpty()) {
            Text(stringResource(R.string.ag_home_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        } else {
            items.take(5).forEach { i ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (editing) Modifier else Modifier.clickableNoRipple { onOpen(i) })) {
                    AgendaRow(i, viewModel.canAnswer(i), { viewModel.done(i) }, { onOpen(i) }, compact = true)
                }
            }
            if (items.size > 5) TextButton(onClick = onSeeAll) { Text(stringResource(R.string.ag_see_all, LocalAppFormatter.current.number(items.size.toLong()))) }
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
