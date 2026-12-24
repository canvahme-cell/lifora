package com.lifora.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lifora.core.model.smart.LockAsk
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle

/** The week from Saturday, as in the rest of the app. */
private val WEEK = (0L..6L).map { DayOfWeek.SATURDAY.plus(it) }

/** When the phone will lock, or what is called off, in one short line. */
@Composable
fun lockText(a: LockAsk): String {
    val f = LocalAppFormatter.current
    val time = a.time?.let { f.time12(it) }
    val minutes = a.minutes
    return when {
        a.off && a.regular -> if (time == null) stringResource(R.string.pl_all_off) else stringResource(R.string.pl_time_off, time)
        a.off -> if (time == null) stringResource(R.string.pl_skip_next) else stringResource(R.string.pl_skip_time, time)
        a.regular -> listOfNotNull(if (a.days.isEmpty()) stringResource(R.string.pl_every_day) else WEEK.filter { it.value in a.days }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, f.locale) }, time).joinToString(" · ")
        minutes == 0 -> stringResource(R.string.pl_now)
        minutes != null && minutes < 60 -> stringResource(R.string.pl_after_min, f.number(minutes.toLong()))
        minutes != null && minutes % 60 == 0 -> stringResource(R.string.pl_after_hours, f.number(minutes / 60L))
        minutes != null -> stringResource(R.string.pl_after_both, f.number(minutes / 60L), f.number(minutes % 60L))
        time != null -> listOfNotNull(a.day?.let { f.date(it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) }, time).joinToString(" · ")
        else -> stringResource(R.string.pl_when)
    }
}

/** The seven days to choose from; none chosen means every day. */
@Composable
fun WeekDays(days: Set<Int>, onChange: (Set<Int>) -> Unit, modifier: Modifier = Modifier) {
    val f = LocalAppFormatter.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        WEEK.forEach { d ->
            val on = d.value in days
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = if (on) 1f else 0.08f))
                    .clickable { onChange((if (on) days - d.value else days + d.value).takeIf { it.size < 7 }.orEmpty()) }
                    .semantics { contentDescription = d.getDisplayName(TextStyle.FULL, f.locale); selected = on },
                contentAlignment = Alignment.Center,
            ) {
                // "বৃহস্পতি" is too long for its circle.
                Text(
                    if (f.isBangla) d.getDisplayName(TextStyle.SHORT, f.locale).removeSuffix("স্পতি") else d.getDisplayName(TextStyle.NARROW, f.locale),
                    style = if (f.isBangla) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
