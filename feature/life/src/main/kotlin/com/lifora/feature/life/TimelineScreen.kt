package com.lifora.feature.life

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.labelRes
import com.lifora.core.ui.LocalEntityOpener
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.FormatStyle
import javax.inject.Inject

@Serializable data object TimelineRoute

/** One thing that happened (or is due) on a day. */
data class TimelineEntry(val at: Long, val type: String, val id: String, val kind: String, val title: String, val amount: Long? = null, val currency: String? = null, val money: TxnType? = null)

data class TimelineMonth(val month: YearMonth, val byDay: Map<LocalDate, List<TimelineEntry>>)

object TimelineMath {
    private val SHOWN = setOf(RecordKind.TASK, RecordKind.NOTE, RecordKind.IDEA, RecordKind.JOURNAL, RecordKind.HEALTH, RecordKind.ACTIVITY, RecordKind.DOCUMENT, RecordKind.GOAL)

    /** When a record belongs on the timeline: done tasks on their done day, journal/activity on their date, others when made. */
    fun whenOf(r: Record): Long = when (r.kind) {
        RecordKind.TASK -> r.doneAt ?: r.dueAt ?: r.createdAt
        RecordKind.JOURNAL, RecordKind.ACTIVITY, RecordKind.HEALTH -> r.startAt ?: r.createdAt
        else -> r.createdAt
    }

    fun build(month: YearMonth, records: List<Record>, txns: List<com.lifora.core.model.finance.Transaction>, zone: ZoneId): TimelineMonth {
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val entries = records.filter { it.kind in SHOWN }.map { r -> TimelineEntry(whenOf(r), EntityTypes.RECORD, r.id, r.kind.name, r.title.ifBlank { r.body.take(60) }) } +
            txns.map { t -> TimelineEntry(t.occurredAt, EntityTypes.TXN, t.id, t.type.name, t.description.ifBlank { t.type.name }, t.amountMinor, t.currency, t.type) }
        val byDay = entries.filter { YearMonth.from(day(it.at)) == month }.groupBy { day(it.at) }.mapValues { (_, l) -> l.sortedBy { it.at } }
        return TimelineMonth(month, byDay)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(records: RecordRepository, txns: TransactionRepository) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    val month = MutableStateFlow(YearMonth.now())
    val day = MutableStateFlow(LocalDate.now())
    val data: StateFlow<TimelineMonth?> = month.flatMapLatest { m ->
        val from = m.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = m.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        combine(records.observeKinds(RecordKind.entries.toList()), txns.observeRange(from, to)) { r, t -> TimelineMath.build(m, r, t, zone) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shift(by: Long) {
        month.value = month.value.plusMonths(by)
        day.value = month.value.atDay(1).let { if (YearMonth.now() == month.value) LocalDate.now() else it }
    }
}

/** Any day of your life on one page: money, tasks done, notes, ideas, journal and health — with a month heatmap. */
@Composable
fun TimelineScreen(onBack: () -> Unit, viewModel: TimelineViewModel = hiltViewModel()) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val day by viewModel.day.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val open = LocalEntityOpener.current
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.tl_title), onBack = onBack, backDescription = stringResource(R.string.idea_back))
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.tl_prev), { viewModel.shift(-1) })
                        Text(f.pattern(month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "MMMM yyyy"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                        ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.tl_next), { viewModel.shift(1) })
                    }
                    MonthHeat(month, data?.byDay.orEmpty().mapValues { it.value.size }, day) { viewModel.day.value = it }
                }
            }
            item {
                Text(f.date(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), FormatStyle.FULL), style = MaterialTheme.typography.titleMedium)
            }
            val list = data?.byDay?.get(day).orEmpty()
            if (list.isEmpty()) item { EmptyState(Icons.Outlined.Timeline, stringResource(R.string.tl_empty_title), stringResource(R.string.tl_empty_msg)) }
            val spent = list.filter { it.money == TxnType.EXPENSE }.sumOf { it.amount ?: 0 }
            val earned = list.filter { it.money == TxnType.INCOME }.sumOf { it.amount ?: 0 }
            if (spent > 0 || earned > 0) item {
                Text(stringResource(R.string.tl_money, f.money(spent), f.money(earned)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // The day's entries on the same rail as everywhere else: income green, spending red, the rest as information.
            if (list.isNotEmpty()) item(key = "rail") {
                val green = com.lifora.core.designsystem.theme.LiforaThemeExtras.colors.income
                val red = MaterialTheme.colorScheme.error
                com.lifora.core.ui.TimelineRail(
                    list.map { e ->
                        com.lifora.core.ui.RailEntry(
                            e.type + e.id, e.at, f.pattern(e.at, "h:mm a"), e.title,
                            subtitle = e.amount?.let { f.money(it, e.currency ?: "BDT") }.orEmpty(),
                            status = if (e.kind == RecordKind.TASK.name) com.lifora.core.model.agenda.RailStatus.DONE else com.lifora.core.model.agenda.RailStatus.INFO,
                            emoji = emojiOf(e),
                            accent = when (e.money) { TxnType.INCOME -> green; TxnType.EXPENSE -> red; else -> null },
                            chip = kindWord(e),
                            onClick = { open(EntityRef(e.type, e.id, e.kind)) },
                        )
                    },
                    showNow = day == LocalDate.now(),
                )
            }
        }
    }
}

private fun emojiOf(e: TimelineEntry): String = when (e.kind) {
    "EXPENSE" -> "💸"; "INCOME" -> "💰"; RecordKind.TASK.name -> "✅"; RecordKind.IDEA.name -> "💡"; RecordKind.JOURNAL.name -> "📖"
    RecordKind.HEALTH.name -> "❤️"; RecordKind.NOTE.name -> "📝"; RecordKind.GOAL.name -> "🎯"; else -> if (e.money != null) "💱" else "•"
}

@androidx.compose.runtime.Composable
private fun kindWord(e: TimelineEntry): String? = e.money?.let { androidx.compose.ui.res.stringResource(it.labelRes()) }

@Suppress("unused")
private fun style(e: TimelineEntry): Pair<ImageVector, List<Color>> = when (e.kind) {
    "EXPENSE" -> Icons.Outlined.Payments to listOf(Color(0xFFF43F5E), Color(0xFFF97316))
    "INCOME" -> Icons.Outlined.Savings to listOf(Color(0xFF10B981), Color(0xFF06B6D4))
    RecordKind.TASK.name -> Icons.Outlined.CheckCircle to listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
    RecordKind.IDEA.name -> Icons.Outlined.Lightbulb to listOf(Color(0xFFA855F7), Color(0xFFEC4899))
    RecordKind.JOURNAL.name -> Icons.AutoMirrored.Outlined.MenuBook to listOf(Color(0xFFF59E0B), Color(0xFFEAB308))
    RecordKind.HEALTH.name -> Icons.Outlined.Favorite to listOf(Color(0xFFEF4444), Color(0xFFEC4899))
    else -> Icons.Outlined.EditNote to listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))
}

/** A month as a calendar: busier days are darker; tap a day to see it. Weeks start on Saturday. */
@Composable
private fun MonthHeat(month: YearMonth, counts: Map<LocalDate, Int>, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val first = month.atDay(1)
    val offset = (first.dayOfWeek.value + 1) % 7
    val max = (counts.values.maxOrNull() ?: 1).coerceAtLeast(1)
    val color = MaterialTheme.colorScheme.primary
    val cells = offset + month.lengthOfMonth()
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (0 until (cells + 6) / 7).forEach { w ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { d ->
                    val i = w * 7 + d - offset
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (i in 0 until month.lengthOfMonth()) {
                            val date = month.atDay(i + 1)
                            val n = counts[date] ?: 0
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))
                                    .background(if (n == 0) color.copy(alpha = 0.06f) else color.copy(alpha = 0.15f + 0.6f * n / max))
                                    .then(if (date == selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(6.dp)) else Modifier)
                                    .clickable { onPick(date) },
                                contentAlignment = Alignment.Center,
                            ) { Text("${i + 1}", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
        }
    }
}
