package com.lifora.feature.life

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Schedules
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.GoalData
import com.lifora.core.model.records.HabitData
import com.lifora.core.model.records.HabitMath
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordJson
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.core.ui.kindStyle
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

// ------------------------------------------------------------------ Calendar

/** One thing on a day. [type] / [id] open it; [kind] picks its icon and colour. */
data class CalEvent(val day: LocalDate, val type: String, val id: String, val kind: String, val title: String, val sub: String = "", val time: Long? = null)

@HiltViewModel
class CalendarViewModel @Inject constructor(
    records: RecordRepository,
    ledger: LedgerRepository,
    planning: PlanningRepository,
    finance: FinanceRepository,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val month = MutableStateFlow(YearMonth.now())
    val selected = MutableStateFlow(LocalDate.now())

    val events: StateFlow<Map<LocalDate, List<CalEvent>>> = combine(
        records.observeKinds(listOf(RecordKind.TASK, RecordKind.PROJECT, RecordKind.DOCUMENT, RecordKind.GOAL, RecordKind.JOURNAL)),
        ledger.dues,
        planning.recurring,
        finance.catalog,
        month,
    ) { recs, dues, bills, cat, m ->
        val start = m.atDay(1)
        val end = m.atEndOfMonth()
        fun d(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun inMonth(ms: Long?) = ms != null && d(ms).let { !it.isBefore(start) && !it.isAfter(end) }
        val out = ArrayList<CalEvent>()
        recs.forEach { r ->
            when (r.kind) {
                RecordKind.TASK -> if (inMonth(r.dueAt) && r.doneAt == null) out += CalEvent(d(r.dueAt!!), EntityTypes.RECORD, r.id, r.kind.name, r.title, time = r.dueAt.takeIf { r.hasTime() })
                RecordKind.PROJECT -> {
                    if (inMonth(r.startAt)) out += CalEvent(d(r.startAt!!), EntityTypes.RECORD, r.id, r.kind.name, r.title, "▶")
                    if (inMonth(r.dueAt)) out += CalEvent(d(r.dueAt!!), EntityTypes.RECORD, r.id, r.kind.name, r.title, "⚑")
                }
                RecordKind.DOCUMENT, RecordKind.GOAL -> if (inMonth(r.dueAt)) out += CalEvent(d(r.dueAt!!), EntityTypes.RECORD, r.id, r.kind.name, r.title)
                RecordKind.JOURNAL -> if (inMonth(r.startAt)) out += CalEvent(d(r.startAt!!), EntityTypes.RECORD, r.id, r.kind.name, r.title.ifBlank { r.body.take(40) })
                else -> Unit
            }
        }
        dues.filter { !it.settled && inMonth(it.due.dueAt) }.forEach { s ->
            val who = cat.personById[s.due.personId]?.name.orEmpty()
            out += CalEvent(d(s.due.dueAt!!), EntityTypes.DUE, s.due.id, if (s.due.direction == DueDirection.RECEIVABLE) "DUE_IN" else "DUE_OUT", who, s.due.reason)
        }
        bills.filter { !it.paused }.forEach { b ->
            var at = b.nextDueAt
            var guard = 0
            while (guard++ < 40 && !d(at).isAfter(end)) {
                if (!d(at).isBefore(start) && (b.endAt == null || at <= (b.endAt ?: Long.MAX_VALUE))) {
                    out += CalEvent(d(at), "recurring", b.id, if (b.type == TxnType.INCOME) "BILL_IN" else "BILL", b.name)
                }
                at = Schedules.next(at, b.rule, b.intervalN, zone)
            }
        }
        out.groupBy { it.day }.mapValues { (_, v) -> v.sortedBy { it.time ?: Long.MAX_VALUE } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
}

@Composable
private fun eventColor(kind: String): Color = when (kind) {
    "DUE_IN", "BILL_IN" -> LiforaThemeExtras.colors.income
    "DUE_OUT", "BILL" -> LiforaThemeExtras.colors.expense
    else -> kindStyle(EntityTypes.RECORD, kind).colors.first()
}

@Composable
fun CalendarScreen(onBack: () -> Unit, onNewTask: (Long) -> Unit, onOpenRecurring: (String) -> Unit, viewModel: CalendarViewModel = hiltViewModel()) {
    val month by viewModel.month.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val opener = LocalEntityOpener.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
            item { LiforaTopBar(stringResource(UiR.string.section_calendar), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.cal_prev), { viewModel.month.value = month.minusMonths(1) })
                    Text(f.pattern(month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), "MMMM yyyy"), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    GlassIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.cal_next), { viewModel.month.value = month.plusMonths(1) })
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth().padding(16.dp), contentPadding = PaddingValues(8.dp)) {
                    // Week starts on Saturday, as is common in Bangladesh.
                    val order = listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
                    Row(Modifier.fillMaxWidth()) {
                        order.forEach { dow ->
                            Text(
                                f.pattern(LocalDate.of(2026, 1, 3).plusDays(order.indexOf(dow).toLong()).atStartOfDay(zone).toInstant().toEpochMilli(), "EEEEE"),
                                Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val first = month.atDay(1)
                    val lead = order.indexOf(first.dayOfWeek)
                    val cells = lead + month.lengthOfMonth()
                    (0 until (cells + 6) / 7).forEach { w ->
                        Row(Modifier.fillMaxWidth()) {
                            (0 until 7).forEach { c ->
                                val idx = w * 7 + c - lead
                                if (idx < 0 || idx >= month.lengthOfMonth()) {
                                    Spacer(Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val day = first.plusDays(idx.toLong())
                                    val evs = events[day].orEmpty()
                                    val isSel = day == selected
                                    Column(
                                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(12.dp))
                                            .background(if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                                            .then(if (day == today) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
                                            .clickable { viewModel.selected.value = day },
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(f.number(day.dayOfMonth.toLong()), style = MaterialTheme.typography.bodyMedium, fontWeight = if (day == today) FontWeight.Bold else null)
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            evs.take(3).forEach { e -> Box(Modifier.size(5.dp).clip(CircleShape).background(eventColor(e.kind))) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    f.date(selected.atStartOfDay(zone).toInstant().toEpochMilli(), java.time.format.FormatStyle.FULL),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            val list = events[selected].orEmpty()
            if (list.isEmpty()) item { Text(stringResource(R.string.cal_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)) }
            items(list, key = { it.type + it.id + it.sub }) { e ->
                GlassCard(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    onClick = { if (e.type == "recurring") onOpenRecurring(e.id) else opener(EntityRef(e.type, e.id, e.kind)) },
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(eventColor(e.kind)))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(listOf(e.sub.takeIf { it.length <= 2 }, e.title).filterNotNull().joinToString(" "), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Text(
                                listOfNotNull(eventLabel(e.kind), e.time?.let { f.pattern(it, "h:mm a") }, e.sub.takeIf { it.length > 2 }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        GradientButton(
            stringResource(R.string.cal_add_task), { onNewTask(selected.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()) },
            icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
        )
    }
}

@Composable
private fun eventLabel(kind: String): String = when (kind) {
    "DUE_IN" -> stringResource(R.string.cal_due_in)
    "DUE_OUT" -> stringResource(R.string.cal_due_out)
    "BILL" -> stringResource(R.string.cal_bill)
    "BILL_IN" -> stringResource(R.string.cal_bill_in)
    else -> stringResource(kindStyle(EntityTypes.RECORD, kind).label)
}

// ------------------------------------------------------------------ Habits

data class HabitRow(val habit: Record, val data: HabitData, val days: Set<Long>, val streak: Int, val best: Int, val score: Float)

@HiltViewModel
class HabitsViewModel @Inject constructor(private val records: RecordRepository, private val habits: HabitRepository) : ViewModel() {
    val today: Long = habits.today()
    val rows: StateFlow<List<HabitRow>> = combine(records.observeKind(RecordKind.HABIT), habits.checks()) { list, checks ->
        list.map { h ->
            val data = runCatching { h.typed<HabitData>() }.getOrDefault(HabitData())
            val days = checks[h.id].orEmpty()
            HabitRow(h, data, days, HabitMath.currentStreak(days, today), HabitMath.bestStreak(days), HabitMath.score(days, today, data.perWeek))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun toggle(id: String, day: Long = today) = viewModelScope.launch {
        habits.toggle(id, day)
        records.onTimedChange?.invoke()
    }

    fun save(existing: Record?, title: String, data: HabitData) = viewModelScope.launch {
        val base = existing ?: Record(id = "", kind = RecordKind.HABIT)
        records.save(base.copy(title = title, data = RecordJson.encodeToString(HabitData.serializer(), data)))
    }

    fun delete(id: String) = viewModelScope.launch { records.moveToTrash(id) }
}

@Composable
fun HabitsScreen(onBack: () -> Unit, viewModel: HabitsViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val f = LocalAppFormatter.current
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { LiforaTopBar(stringResource(R.string.habits_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) }
            if (rows.isEmpty()) item { EmptyState(Icons.Outlined.LocalFireDepartment, stringResource(R.string.habits_title), stringResource(R.string.habits_empty)) }
            items(rows, key = { it.habit.id }) { r ->
                val color = Color(r.data.color)
                val done = viewModel.today in r.days
                GlassCard(Modifier.fillMaxWidth(), onClick = { editing = r.habit.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.habit.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.habits_stats, f.number(r.streak.toLong()), f.number(r.best.toLong()), f.number((r.score * 100).toLong())),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val doneLabel = stringResource(R.string.habits_done_today)
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(if (done) color else color.copy(alpha = 0.12f))
                                .border(2.dp, color, CircleShape).clickable { viewModel.toggle(r.habit.id) }
                                .semantics { contentDescription = doneLabel; stateDescription = if (done) "✓" else "" },
                            contentAlignment = Alignment.Center,
                        ) { if (done) Icon(Icons.Filled.Check, null, tint = Color.White) }
                    }
                    Spacer(Modifier.height(10.dp))
                    HeatMap(r.days, viewModel.today, color) { day -> viewModel.toggle(r.habit.id, day) }
                }
            }
        }
        GradientButton(stringResource(R.string.habits_new), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    editing?.let { id ->
        val row = rows.firstOrNull { it.habit.id == id }
        var title by rememberSaveable(id) { mutableStateOf(row?.habit?.title.orEmpty()) }
        var perWeek by rememberSaveable(id) { mutableStateOf((row?.data?.perWeek ?: 7).toString()) }
        var time by rememberSaveable(id) { mutableStateOf(row?.data?.remindTime.orEmpty()) }
        var color by rememberSaveable(id) { mutableLongStateOf(row?.data?.color ?: 0xFF10B981) }
        FormSheet(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (row == null) R.string.habits_new else R.string.habits_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(title, { title = it }, stringResource(R.string.habits_name))
                    LiforaTextField(perWeek, { perWeek = it.filter(Char::isDigit).take(1) }, stringResource(R.string.habits_per_week), keyboardType = KeyboardType.Number)
                    LiforaTextField(time, { time = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, stringResource(R.string.habits_time), supporting = stringResource(R.string.habits_time_hint))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0xFF10B981, 0xFF6366F1, 0xFFF59E0B, 0xFFEC4899, 0xFF0EA5E9, 0xFFEF4444).forEach { c ->
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                                    .then(if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { color = c },
                            )
                        }
                    }
                    if (row != null) TextButton(onClick = { viewModel.delete(row.habit.id); editing = null }) { Text(stringResource(R.string.life_delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.save(row?.habit, title.trim(), HabitData(perWeek.toIntOrNull()?.coerceIn(1, 7) ?: 7, time.trim(), color))
                    editing = null
                }, enabled = title.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}

/** The last 18 weeks as a grid of days (columns are weeks); tap a day to mark it. */
@Composable
private fun HeatMap(days: Set<Long>, today: Long, color: Color, onToggle: (Long) -> Unit) {
    val weeks = 18
    val todayDate = LocalDate.ofEpochDay(today)
    val offset = (todayDate.dayOfWeek.value + 1) % 7 // Saturday = 0
    val start = today - offset - (weeks - 1) * 7
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        (0 until weeks).forEach { w ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                (0 until 7).forEach { d ->
                    val day = start + w * 7 + d
                    val future = day > today
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    future -> Color.Transparent
                                    day in days -> color
                                    else -> color.copy(alpha = 0.10f)
                                },
                            )
                            .then(if (!future) Modifier.clickable { onToggle(day) } else Modifier),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Goals

data class GoalRow(val goal: Record, val data: GoalData, val current: Long, val target: Long) {
    val ratio: Float get() = if (target <= 0) 0f else (current.toFloat() / target).coerceIn(0f, 1f)
}

@HiltViewModel
class GoalsViewModel @Inject constructor(private val records: RecordRepository, finance: FinanceRepository) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val rows: StateFlow<List<GoalRow>> = combine(records.observeKind(RecordKind.GOAL), finance.catalog) { list, cat ->
        list.map { g ->
            val d = runCatching { g.typed<GoalData>() }.getOrDefault(GoalData())
            val current = d.accountId?.let { id -> cat.accounts.firstOrNull { it.account.id == id }?.balanceMinor } ?: d.current
            GoalRow(g, d, current, g.amountMinor ?: 0)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun save(existing: Record?, title: String, target: Long, deadline: Long?, data: GoalData) = viewModelScope.launch {
        val base = existing ?: Record(id = "", kind = RecordKind.GOAL)
        records.save(base.copy(title = title, amountMinor = target, currency = "BDT", dueAt = deadline, data = RecordJson.encodeToString(GoalData.serializer(), data)))
    }

    fun addProgress(row: GoalRow, amount: Long) = viewModelScope.launch {
        records.save(row.goal.copy(data = RecordJson.encodeToString(GoalData.serializer(), row.data.copy(current = row.data.current + amount))))
    }

    fun delete(id: String) = viewModelScope.launch { records.moveToTrash(id) }
}

@Composable
fun GoalsScreen(onBack: () -> Unit, viewModel: GoalsViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    fun fmt(v: Long, d: GoalData) = if (d.money) f.money(v) else f.number(v) + (d.unit.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { LiforaTopBar(stringResource(R.string.goals_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) }
            if (rows.isEmpty()) item { EmptyState(Icons.Outlined.Flag, stringResource(R.string.goals_title), stringResource(R.string.goals_empty)) }
            items(rows, key = { it.goal.id }) { r ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { editing = r.goal.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.goal.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(f.number((r.ratio * 100).toLong()) + "%", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))) {
                        Box(Modifier.fillMaxWidth(r.ratio).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOfNotNull(
                                "${fmt(r.current, r.data)} / ${fmt(r.target, r.data)}",
                                r.goal.dueAt?.let { stringResource(R.string.goals_by, f.date(it)) },
                                r.data.accountId?.let { id -> cat.accountById[id]?.label() },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        if (r.data.accountId == null) TextButton(onClick = { adding = r.goal.id }) { Text(stringResource(R.string.goals_add_progress)) }
                    }
                    // Pace: how much a week is needed from now, and whether it is on track.
                    r.goal.dueAt?.let { due ->
                        val zone = java.time.ZoneId.systemDefault()
                        val today = java.time.LocalDate.now(zone)
                        val end = java.time.Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
                        if (r.current < r.target && end.isAfter(today)) {
                            val p = com.lifora.core.model.finance.Goals.pace(r.target, r.current, java.time.Instant.ofEpochMilli(r.goal.createdAt).atZone(zone).toLocalDate(), end, today)
                            Text(
                                stringResource(if (p.behind) R.string.goals_pace_behind else R.string.goals_pace_ok, fmt(p.perWeek, r.data)),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.behind) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.goals_new), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    adding?.let { id ->
        val row = rows.firstOrNull { it.goal.id == id } ?: return@let
        var amount by rememberSaveable(id) { mutableStateOf("") }
        FormSheet(
            onDismissRequest = { adding = null },
            title = { Text(row.goal.title) },
            text = { LiforaTextField(amount, { amount = MoneyInput.sanitize(it) }, stringResource(R.string.goals_add_amount), keyboardType = KeyboardType.Decimal) },
            confirmButton = {
                TextButton(onClick = {
                    val v = if (row.data.money) MoneyInput.toMinor(amount) else amount.toBigDecimalOrNull()?.toLong()
                    v?.let { viewModel.addProgress(row, it) }
                    adding = null
                }, enabled = amount.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    editing?.let { id ->
        val row = rows.firstOrNull { it.goal.id == id }
        var title by rememberSaveable(id) { mutableStateOf(row?.goal?.title.orEmpty()) }
        var money by rememberSaveable(id) { mutableStateOf(row?.data?.money ?: true) }
        var target by rememberSaveable(id) {
            mutableStateOf(row?.let { if (it.data.money) MoneyInput.fromMinor(it.target) else it.target.toString() }.orEmpty())
        }
        var unit by rememberSaveable(id) { mutableStateOf(row?.data?.unit.orEmpty()) }
        var account by rememberSaveable(id) { mutableStateOf(row?.data?.accountId) }
        var deadline by rememberSaveable(id) { mutableStateOf(row?.goal?.dueAt) }
        FormSheet(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (row == null) R.string.goals_new else R.string.goals_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(title, { title = it }, stringResource(R.string.goals_name))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.goals_money), Modifier.weight(1f))
                        Switch(money, { money = it })
                    }
                    LiforaTextField(target, { target = if (money) MoneyInput.sanitize(it) else it.filter(Char::isDigit) }, stringResource(R.string.goals_target), keyboardType = KeyboardType.Decimal)
                    if (!money) LiforaTextField(unit, { unit = it }, stringResource(R.string.goals_unit))
                    if (money) {
                        Text(stringResource(R.string.goals_track_account), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ChipSelector(
                            listOf(ChipOption<String?>(null, stringResource(R.string.goals_manual))) +
                                cat.accounts.filter { !it.account.archived }.map { ChipOption<String?>(it.account.id, it.account.label()) },
                            account, { account = it },
                        )
                    }
                    DateRow(stringResource(R.string.goals_deadline), deadline, { deadline = it }, clearable = true)
                    if (row != null) TextButton(onClick = { viewModel.delete(row.goal.id); editing = null }) { Text(stringResource(R.string.life_delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                val t = if (money) MoneyInput.toMinor(target) else target.toLongOrNull()
                TextButton(onClick = {
                    viewModel.save(row?.goal, title.trim(), t ?: 0, deadline, (row?.data ?: GoalData()).copy(money = money, unit = unit, accountId = if (money) account else null))
                    editing = null
                }, enabled = title.isNotBlank() && (t ?: 0) > 0) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}
