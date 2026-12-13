package com.lifora.app

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.data.reminders.AlarmService
import com.lifora.core.data.reminders.ReminderReceiver
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.data.reminders.RingingStore
import com.lifora.core.model.records.Ringing

/**
 * While an alarm rings (or rests before ringing again), Lifora shows it at the top: Done / Taken / Prayed, Later and
 * Stop. Tapping it opens the reminder card. It stays until the alarm is answered.
 */
@Composable
fun RingingBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val list by RingingStore.flow(context).collectAsState()
    val r = list.orEmpty().lastOrNull()
    Box(modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(r != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            val a = r ?: return@AnimatedVisibility
            val kind = a.key.removePrefix("snooze:").substringBefore(':')
            val doneLabel = when (kind) {
                "med" -> R.string.pop_taken
                "prayer", "jamaat" -> R.string.pop_prayed
                "task", "habit", "call" -> R.string.pop_done
                else -> null
            }
            val more = list.orEmpty().size - 1
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(20.dp))
                    .clickable(onClickLabel = stringResource(R.string.ring_open), role = Role.Button) {
                        runCatching { context.startActivity(ReminderScheduler.popupIntent(context, a.id, a.key, a.title, a.text)) }
                    }
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Icon(Icons.Outlined.Alarm, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "⏰ " + stringResource(R.string.ring_banner, a.title),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (more > 0) {
                        Text(stringResource(R.string.pop_more_ringing, more), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f))
                    }
                }
                doneLabel?.let { l -> TextButton(onClick = { answer(context, a, ReminderScheduler.ACTION_DONE) }) { Text(stringResource(l)) } }
                TextButton(onClick = { answer(context, a, ReminderScheduler.ACTION_SNOOZE) }) { Text(stringResource(R.string.ring_later)) }
                TextButton(onClick = { answer(context, a, ReminderScheduler.ACTION_STOP_SOUND) }) { Text(stringResource(R.string.ring_stop)) }
            }
        }
    }
}

private fun answer(context: Context, a: Ringing, action: String) {
    AlarmService.stop(context, a.id)
    context.sendBroadcast(
        Intent(context, ReminderReceiver::class.java).setAction(action)
            .putExtra(ReminderScheduler.EXTRA_ID, a.id).putExtra(ReminderScheduler.EXTRA_KEY, a.key)
            .putExtra(ReminderScheduler.EXTRA_TITLE, a.title).putExtra(ReminderScheduler.EXTRA_TEXT, a.text),
    )
}
