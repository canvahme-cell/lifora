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

