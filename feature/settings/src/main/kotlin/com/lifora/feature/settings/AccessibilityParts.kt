package com.lifora.feature.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.accessibility.HabitApp
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

/** The habits for "Habits done by app time". */
@HiltViewModel
class AccessibilityViewModel @Inject constructor(records: RecordRepository) : ViewModel() {
    val habits: StateFlow<List<Record>> = records.observeKind(RecordKind.HABIT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** An app on the home screen: package and name. */
internal data class LaunchApp(val pkg: String, val label: String)

/** The apps on the home screen, by name (Lifora itself left out). */
internal fun launcherApps(c: Context): List<LaunchApp> = runCatching {
    val pm = c.packageManager
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { LaunchApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != c.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
}.getOrDefault(emptyList())

/** Choose apps (several, or one with [single]), with a search. */
@Composable
internal fun AppPickerDialog(title: String, apps: List<LaunchApp>, selected: Set<String>, single: Boolean, onDone: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }
    val shown = apps.filter { query.isBlank() || it.label.contains(query, true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.ax_search_apps)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.pkg }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (single) { onDone(setOf(a.pkg)); return@clickable }
                                chosen = if (a.pkg in chosen) chosen - a.pkg else chosen + a.pkg
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!single) Checkbox(a.pkg in chosen, null)
                            Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { if (!single) TextButton(onClick = { onDone(chosen) }) { Text(stringResource(R.string.ax_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}

/** Link a habit to an app and minutes, or remove the link. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HabitLinkDialog(habit: Record, current: HabitApp?, apps: List<LaunchApp>, onSave: (HabitApp?) -> Unit, onDismiss: () -> Unit) {
    var pkg by remember { mutableStateOf(current?.pkg) }
    var minutes by remember { mutableStateOf(current?.minutes ?: 10) }
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        AppPickerDialog(stringResource(R.string.ax_habit_app), apps, setOfNotNull(pkg), single = true, onDone = { pkg = it.firstOrNull(); picking = false }, onDismiss = { picking = false })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(habit.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ax_habit_how), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { picking = true }) {
                    Text("📱 " + (apps.firstOrNull { it.pkg == pkg }?.label ?: pkg ?: stringResource(R.string.ax_habit_app)))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20, 30, 45, 60).forEach { m ->
                        FilterChip(minutes == m, { minutes = m }, label = { Text(stringResource(R.string.ax_min, m)) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(pkg?.let { HabitApp(it, minutes) }) }, enabled = pkg != null) { Text(stringResource(R.string.ax_done)) } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.ax_unlink)) }
                TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) }
            }
        },
    )
}
