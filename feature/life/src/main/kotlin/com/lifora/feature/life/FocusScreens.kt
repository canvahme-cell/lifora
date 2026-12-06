package com.lifora.feature.life

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.records.DailyLogRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.Priorities
import com.lifora.core.model.records.Quadrant
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object MatrixRoute
@Serializable data object FocusRoute

@HiltViewModel
class MatrixViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    val open: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).map { l -> l.filter { it.doneAt == null && it.status != "DONE" } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun done(id: String) = viewModelScope.launch { records.setTaskDone(id, true) }
}

/** Urgent / important in four boxes, and today's three most needed tasks. Priority High or tag "important" = important. */
@Composable
fun MatrixScreen(onBack: () -> Unit, onOpenTask: (String) -> Unit, viewModel: MatrixViewModel = hiltViewModel()) {
    val tasks by viewModel.open.collectAsStateWithLifecycle()
    val now = remember { System.currentTimeMillis() }
    val top = Priorities.topThree(tasks, now)
    val groups = tasks.groupBy { Priorities.quadrant(it, now) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.mx_title), onBack = onBack, backDescription = stringResource(R.string.idea_back), actions = {
            InfoTip(stringResource(R.string.mx_title), stringResource(R.string.mx_info))
        })
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.mx_top3), style = MaterialTheme.typography.titleMedium)
                    if (top.isEmpty()) Text(stringResource(R.string.mx_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    top.forEachIndexed { i, t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}. " + t.title, Modifier.weight(1f).padding(vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { viewModel.done(t.id) }) { Text("✓") }
                        }
                    }
                }
            }
            val boxes = listOf(
                Quadrant.DO_NOW to (R.string.mx_do to Color(0xFFEF4444)), Quadrant.PLAN to (R.string.mx_plan to Color(0xFF6366F1)),
                Quadrant.DELEGATE to (R.string.mx_delegate to Color(0xFFF59E0B)), Quadrant.LATER to (R.string.mx_later to Color(0xFF64748B)),
            )
            items(boxes) { (q, meta) ->
                val list = groups[q].orEmpty()
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(meta.first) + " (${list.size})", style = MaterialTheme.typography.titleSmall, color = meta.second)
                    list.take(8).forEach { t -> TextButton(onClick = { onOpenTask(t.id) }) { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                }
            }
        }
    }
}

@HiltViewModel
class FocusViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val log: DailyLogRepository,
    private val reminders: ReminderScheduler,
    records: RecordRepository,
) : ViewModel() {
    val tasks: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).map { l -> l.filter { it.doneAt == null && it.status != "DONE" }.take(12) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val until = kotlinx.coroutines.flow.MutableStateFlow(NotificationCenter.focusUntil(context))
    private val prefs = context.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun start(minutes: Int, what: String, doneTitle: String) {
        val end = System.currentTimeMillis() + minutes * 60_000L
        NotificationCenter.setFocusUntil(context, end)
        prefs.edit().putInt("minutes", minutes).putString("what", what).apply()
        reminders.notifyAt("focus:end", doneTitle, what, end)
        until.value = end
    }

    /** Ends the session; a finished (or nearly finished) one is kept in the daily log. */
    fun stop(finished: Boolean) = viewModelScope.launch {
        if (finished) log.focused(prefs.getInt("minutes", 25), prefs.getString("what", "").orEmpty())
        NotificationCenter.setFocusUntil(context, 0)
        reminders.cancelNotifyAt("focus:end")
        until.value = 0
    }
}

/** A focus timer (25 / 45 / 60 minutes) on one task; Lifora's notifications stay silent meanwhile (prayer and medicine still sound). */
@Composable
fun FocusScreen(onBack: () -> Unit, viewModel: FocusViewModel = hiltViewModel()) {
    val until by viewModel.until.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    var minutes by rememberSaveable { mutableStateOf(25) }
    var what by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) { while (until > now) { delay(1000); now = System.currentTimeMillis() } }
    val doneTitle = stringResource(R.string.fc_done_title)
    val running = until > now
    LaunchedEffect(running) { if (!running && until > 0) viewModel.stop(finished = true) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.fc_title), onBack = onBack, backDescription = stringResource(R.string.idea_back), actions = {
            InfoTip(stringResource(R.string.fc_title), stringResource(R.string.fc_info))
        })
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (running) {
                val left = ((until - now) / 1000).coerceAtLeast(0)
                Box(contentAlignment = Alignment.Center) {
                    val total = minutes * 60f
                    CircularProgressIndicator(progress = { 1f - left / total }, modifier = Modifier.size(220.dp), strokeWidth = 10.dp)
                    Text("%02d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.displayMedium)
                }
                if (what.isNotBlank()) Text(what, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.fc_silent), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { viewModel.stop(finished = false) }) { Text(stringResource(R.string.fc_stop)) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(25, 45, 60).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(stringResource(R.string.fc_min, m)) }) } }
                Text(stringResource(R.string.fc_on_what), style = MaterialTheme.typography.labelLarge)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tasks.forEach { t -> FilterChip(what == t.title, { what = if (what == t.title) "" else t.title }, label = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
                }
                GradientButton(stringResource(R.string.fc_start), { viewModel.start(minutes, what, doneTitle) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
