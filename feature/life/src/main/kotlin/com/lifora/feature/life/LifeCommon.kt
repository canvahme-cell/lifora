package com.lifora.feature.life

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.ui.LocalAppFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle

internal val PriorityArgb = listOf(0xFF94A3B8, 0xFF0EA5E9, 0xFFF59E0B, 0xFFF43F5E)
internal val PriorityColors = PriorityArgb.map { Color(it) }

internal fun Record.isDone() = status == TaskStatus.DONE.name

internal fun Long.localDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun Record.hasTime(): Boolean = runCatching { typed<TaskData>().remindAtTime }.getOrDefault(false)

/** Round check button that fills with the accent gradient when done. */
@Composable
internal fun CheckCircle(done: Boolean, onToggle: () -> Unit, color: Color = MaterialTheme.colorScheme.primary) {
    val bg by animateColorAsState(if (done) color else Color.Transparent, label = "check")
    Box(
        Modifier
            .size(28.dp)
            .springClick(onClick = onToggle)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, if (done) color else MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun TaskRow(
    task: Record,
    projectName: String?,
    subDone: Int,
    subTotal: Int,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val done = task.isDone()
    val today = LocalDate.now()
    val overdue = !done && task.dueAt != null && task.dueAt!!.localDate() < today
    val repeat = runCatching { task.typed<TaskData>().repeat }.getOrDefault(Repeat.NONE)
    GlassCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(done, onToggle, PriorityColors[task.priority.coerceIn(0, 3)].takeIf { task.priority > 0 } ?: MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val parts = buildList {
                    task.dueAt?.let { add(if (task.hasTime()) f.dateTime(it) else f.date(it, FormatStyle.MEDIUM)) }
                    projectName?.let { add(it) }
                    if (subTotal > 0) add("☑ ${f.number(subDone.toLong())}/${f.number(subTotal.toLong())}")
                }
                if (parts.isNotEmpty() || repeat != Repeat.NONE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (repeat != Repeat.NONE) {
                            Icon(Icons.Outlined.Repeat, null, Modifier.size(14.dp).padding(end = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            parts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overdue) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            val phone = runCatching { task.typed<TaskData>().phone }.getOrDefault("")
            if (phone.isNotBlank() && !done) {
                val context = androidx.compose.ui.platform.LocalContext.current
                com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Call, stringResource(R.string.call_now), {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))) }
                })
            }
            if (task.priority > 0) Icon(Icons.Outlined.Flag, stringResource(R.string.task_priority), tint = PriorityColors[task.priority.coerceIn(0, 3)])
        }
    }
}
