package com.lifora.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.designsystem.theme.LocalReduceMotion
import com.lifora.core.model.agenda.RailStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** A quick action on a timeline card (Taken, Skip…). */
data class RailAction(val label: String, val onClick: () -> Unit)

/**
 * One entry on the timeline rail. [time] is shown big ("8:15 PM"); [status] sets the node, colour and chip. Swiping a
 * card right runs [swipeRight], left runs [swipeLeft] (e.g. Taken / Skip).
 */
data class RailEntry(
    val key: String,
    val at: Long,
    val time: String,
    val title: String,
    val subtitle: String = "",
    val status: RailStatus = RailStatus.INFO,
    val emoji: String = "",
    val accent: Color? = null,
    val chip: String? = null,
    val onClick: (() -> Unit)? = null,
    val actions: List<RailAction> = emptyList(),
    val swipeRight: RailAction? = null,
    val swipeLeft: RailAction? = null,
)

/** A status as colour (readable in light and dark). */
@Composable
fun railColor(s: RailStatus): Color = when (s) {
    RailStatus.NEXT -> MaterialTheme.colorScheme.primary
    RailStatus.UPCOMING -> MaterialTheme.colorScheme.onSurfaceVariant
    RailStatus.DONE -> LiforaThemeExtras.colors.income
    RailStatus.MISSED -> MaterialTheme.colorScheme.error
    RailStatus.SKIPPED -> MaterialTheme.colorScheme.outline
    RailStatus.INFO -> MaterialTheme.colorScheme.tertiary
}

@Composable
fun railLabel(s: RailStatus): String = stringResource(
    when (s) {
        RailStatus.NEXT -> R.string.rail_next
        RailStatus.UPCOMING -> R.string.rail_upcoming
        RailStatus.DONE -> R.string.rail_done
        RailStatus.MISSED -> R.string.rail_missed
        RailStatus.SKIPPED -> R.string.rail_skipped
        RailStatus.INFO -> R.string.rail_info
    },
)

/** The status as a small chip with its words (not only a colour). */
@Composable
fun StatusChip(status: RailStatus, label: String? = null, modifier: Modifier = Modifier) {
    val c = railColor(status)
    Text(
        label ?: railLabel(status),
        style = MaterialTheme.typography.labelSmall,
        color = c,
        modifier = modifier.background(c.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
        maxLines = 1,
    )
}

/**
 * The week as seven rounded pills (day letter and date); the chosen day is filled, a dot under days with something
 * on them ([marks]). Swipe sideways (or the arrows) for another week, tap the month for any date, "Today" to come
 * back. Weeks start on Saturday, as in Bangladesh; Friday is tinted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekStrip(selected: LocalDate, marks: Map<LocalDate, Int>, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier, highlightFriday: Boolean = true) {
    val f = LocalAppFormatter.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val start = selected.minusDays(((selected.dayOfWeek.value - DayOfWeek.SATURDAY.value + 7) % 7).toLong())
    var picking by remember { mutableStateOf(false) }
    fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onSelect(selected.minusWeeks(1)) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.rail_prev_week)) }
            Text(
                f.pattern(ms(selected), "MMMM yyyy"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.rail_pick_date)) { picking = true }.padding(vertical = 8.dp),
            )
            if (selected != today) TextButton(onClick = { onSelect(today) }) { Text(stringResource(R.string.rail_today)) }
            IconButton(onClick = { onSelect(selected.plusWeeks(1)) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.rail_next_week)) }
        }
        var drag by remember { mutableStateOf(0f) }
        Row(
            Modifier.fillMaxWidth().pointerInput(selected) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (drag > 80) onSelect(selected.minusWeeks(1)) else if (drag < -80) onSelect(selected.plusWeeks(1)); drag = 0f },
                    onHorizontalDrag = { _, d -> drag += d },
                )
            },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            (0..6).forEach { i ->
                val d = start.plusDays(i.toLong())
                val on = d == selected
                val friday = highlightFriday && d.dayOfWeek == DayOfWeek.FRIDAY
                val bg = when {
                    on -> MaterialTheme.colorScheme.primary
                    friday -> LiforaThemeExtras.colors.income.copy(alpha = 0.10f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
                val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Column(
                    Modifier.weight(1f).background(bg, RoundedCornerShape(18.dp))
                        .then(if (d == today && !on) Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(18.dp)) else Modifier)
                        .clickable(onClickLabel = f.date(ms(d))) { onSelect(d) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(f.pattern(ms(d), "EEE").take(3), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f), maxLines = 1)
                    Text(f.number(d.dayOfMonth.toLong()), style = MaterialTheme.typography.titleSmall, color = fg, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.padding(top = 3.dp).size(5.dp).background(if ((marks[d] ?: 0) > 0) (if (on) fg else MaterialTheme.colorScheme.primary) else Color.Transparent, CircleShape))
                }
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = selected.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onSelect(java.time.Instant.ofEpochMilli(it).atZone(ZoneId.of("UTC")).toLocalDate()) }
                    picking = false
                }) { Text(stringResource(R.string.rail_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}

/**
 * Entries on a vertical rail: a node per entry (next = blue clock, coming = grey, done = green tick, missed = red,
 * skipped = grey dash), joined by a line, with a "Now" line where the current time falls. The NEXT card has a blue
 * border and is scrolled into view when the rail first shows.
 */
@Composable
fun TimelineRail(entries: List<RailEntry>, modifier: Modifier = Modifier, now: Long = System.currentTimeMillis(), showNow: Boolean = true, empty: String? = null) {
    if (entries.isEmpty()) {
        empty?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(16.dp)) }
        return
    }
    val nowAt = if (showNow && entries.first().at < now && entries.last().at > now) entries.indexOfFirst { it.at > now } else -1
    Column(modifier.fillMaxWidth()) {
        entries.forEachIndexed { i, e ->
            if (i == nowAt) NowLine()
            RailRow(e, first = i == 0, last = i == entries.lastIndex)
        }
    }
}

@Composable
private fun NowLine() {
    val c = MaterialTheme.colorScheme.error
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(8.dp).background(c, CircleShape)) }
        HorizontalDivider(Modifier.weight(1f), color = c, thickness = 1.5.dp)
        Text(stringResource(R.string.rail_now), style = MaterialTheme.typography.labelSmall, color = c, modifier = Modifier.padding(start = 6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RailRow(e: RailEntry, first: Boolean, last: Boolean) {
    val color = e.accent ?: railColor(e.status)
    val bring = remember { BringIntoViewRequester() }
    if (e.status == RailStatus.NEXT) LaunchedEffect(e.key) { runCatching { bring.bringIntoView() } }
    val statusWords = railLabel(e.status)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).bringIntoViewRequester(bring)) {
        // The rail: line above, the node, line below.
        Column(Modifier.width(40.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(2.dp).height(14.dp).background(if (first) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
            Node(e.status, color)
            Box(Modifier.width(2.dp).weight(1f).background(if (last) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
        }
        Box(Modifier.weight(1f).padding(bottom = 8.dp)) {
            val card: @Composable () -> Unit = {
                GlassCard(
                    Modifier.fillMaxWidth()
                        .then(if (e.status == RailStatus.NEXT) Modifier.border(BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary), RoundedCornerShape(24.dp)) else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = listOf(e.time, e.title, e.subtitle, statusWords).filter { it.isNotBlank() }.joinToString(", ") },
                    onClick = e.onClick,
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(e.time, style = MaterialTheme.typography.titleMedium, color = if (e.status == RailStatus.NEXT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text((if (e.emoji.isNotBlank()) e.emoji + " " else "") + e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (e.subtitle.isNotBlank()) Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusChip(e.status, e.chip, Modifier.clearAndSetSemantics { })
                    }
                    if (e.actions.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        e.actions.forEach { a -> AssistChip(onClick = a.onClick, label = { Text(a.label) }) }
                    }
                }
            }
            if (e.swipeRight != null || e.swipeLeft != null) {
                val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                    when (v) {
                        SwipeToDismissBoxValue.StartToEnd -> e.swipeRight?.onClick?.invoke()
                        SwipeToDismissBoxValue.EndToStart -> e.swipeLeft?.onClick?.invoke()
                        else -> Unit
                    }
                    false
                })
                SwipeToDismissBox(
                    state, enableDismissFromStartToEnd = e.swipeRight != null, enableDismissFromEndToStart = e.swipeLeft != null,
                    backgroundContent = {
                        val right = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
                        Row(
                            Modifier.fillMaxWidth().fillMaxHeight().background((if (right) LiforaThemeExtras.colors.income else MaterialTheme.colorScheme.outline).copy(alpha = 0.2f), RoundedCornerShape(24.dp)).padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (right) Arrangement.Start else Arrangement.End,
                        ) { Text((if (right) e.swipeRight else e.swipeLeft)?.label.orEmpty(), style = MaterialTheme.typography.labelLarge) }
                    },
                ) { card() }
            } else card()
        }
    }
}

@Composable
private fun Node(s: RailStatus, color: Color) {
    val reduce = LocalReduceMotion.current
    val pulse = if (s == RailStatus.NEXT && !reduce) {
        val t = rememberInfiniteTransition(label = "next")
        t.animateFloat(1f, 1.15f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p").value
    } else 1f
    val icon: ImageVector? = when (s) {
        RailStatus.NEXT, RailStatus.UPCOMING -> Icons.Outlined.Schedule
        RailStatus.DONE -> Icons.Outlined.Check
        RailStatus.MISSED -> Icons.Outlined.Close
        RailStatus.SKIPPED -> Icons.Outlined.Remove
        RailStatus.INFO -> null
    }
    val filled = s == RailStatus.NEXT || s == RailStatus.DONE || s == RailStatus.MISSED
    Box(
        Modifier.size(26.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
            .background(if (filled) color else color.copy(alpha = 0.15f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = if (filled) Color.White else color, modifier = Modifier.size(16.dp))
        else Box(Modifier.size(8.dp).background(color, CircleShape))
    }
}
