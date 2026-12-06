package com.lifora.feature.life

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.TagEditor

@Composable
fun TaskEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val subs by viewModel.children.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var titleError by rememberSaveable { mutableStateOf(false) }
    var pickProject by rememberSaveable { mutableStateOf(false) }
    var sub by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(closed) { if (closed) onBack() }
    val task = r ?: return
    val data = runCatching { task.typed<TaskData>() }.getOrDefault(TaskData())
    fun setData(d: TaskData) = viewModel.update { it.withData(TaskData.serializer(), d) }

    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) R.string.tasks_new else R.string.task_edit), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckCircle(task.isDone(), { viewModel.setDone(!task.isDone()) })
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) { TitleField(task.title, { v -> titleError = false; viewModel.update { it.copy(title = v) } }, stringResource(R.string.life_title), titleError) }
            }
            CallRow(data.phone, autoPick = viewModel.isCall && savedId.isEmpty(), onPicked = { name, number ->
                setData(data.copy(phone = number, remindAtTime = data.remindAtTime || task.dueAt != null, alert = data.alert ?: com.lifora.core.model.records.AlertStyle.ALARM))
                if (task.title.isBlank() && name.isNotBlank()) viewModel.update { it.copy(title = name) }
            }, onChange = { setData(data.copy(phone = it)) })
            DateRow(stringResource(R.string.task_due), task.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
            if (task.dueAt != null) TimeRow(task.dueAt, data.remindAtTime) { m, has -> viewModel.update { it.copy(dueAt = m) }; setData(data.copy(remindAtTime = has)) }
            if (task.dueAt != null && data.remindAtTime) {
                // Important: the reminder keeps coming back until Done (or a later time is chosen).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.task_insist), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.task_insist_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(data.insist, { setData(data.copy(insist = it)) })
                }
                AlertChoice(data.alert) { setData(data.copy(alert = it)) }
            }
            SectionLabel(stringResource(R.string.task_repeat))
            ChipSelector(
                Repeat.entries.map { ChipOption(it, stringResource(repeatLabel(it))) },
                data.repeat, { setData(data.copy(repeat = it)) },
            )
            SectionLabel(stringResource(R.string.task_priority))
            ChipSelector(
                (0..3).map { ChipOption(it, stringResource(prioLabel(it)), color = PriorityArgb[it]) },
                task.priority, { p -> viewModel.update { it.copy(priority = p) } },
            )
            SectionLabel(stringResource(R.string.task_status))
            ChipSelector(
                TaskStatus.entries.map { ChipOption(it.name, stringResource(statusLabel(it))) },
                task.status, { s -> if (s == TaskStatus.DONE.name) viewModel.setDone(true) else viewModel.update { it.copy(status = s, doneAt = null) } },
            )
            PickerRow(
                stringResource(R.string.task_project),
                task.projectId?.let { id -> projects.firstOrNull { it.id == id }?.title } ?: stringResource(R.string.task_no_project),
                Icons.Outlined.Folder,
                { pickProject = true },
            )
            if (task.parentId == null) {
                SectionLabel(stringResource(R.string.task_subtasks))
                subs.forEach { s ->
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CheckCircle(s.isDone(), { viewModel.toggleChild(s) })
                            Spacer(Modifier.width(10.dp))
                            Text(s.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, textDecoration = if (s.isDone()) TextDecoration.LineThrough else null)
                            ActionIcon(Icons.Outlined.Close, stringResource(R.string.life_delete), { viewModel.deleteChild(s) })
                        }
                    }
                }
                LiforaTextField(sub, { sub = it }, stringResource(R.string.task_add_subtask), trailing = {
                    androidx.compose.material3.TextButton(onClick = { viewModel.addChild(sub); sub = "" }) { Text(stringResource(R.string.life_add)) }
                })
            }
            SectionLabel(stringResource(R.string.life_notes))
            MarkdownEditor(task.body, { v -> viewModel.update { it.copy(body = v) } }, startInPreview = savedId.isNotEmpty())
            TagEditor(task.tags, { t -> viewModel.update { it.copy(tags = t) } })
            RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = {
                if (task.title.isBlank()) titleError = true else viewModel.save()
            }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (pickProject) {
        PickerSheet(
            stringResource(R.string.task_project),
            listOf(PickItem("", stringResource(R.string.task_no_project))) + projects.map { PickItem(it.id, it.title) },
            task.projectId ?: "",
            { id -> viewModel.update { it.copy(projectId = id.ifEmpty { null }) } },
            { pickProject = false },
        )
    }
}

internal fun repeatLabel(r: Repeat) = when (r) {
    Repeat.NONE -> R.string.repeat_NONE
    Repeat.DAILY -> R.string.repeat_DAILY
    Repeat.WEEKLY -> R.string.repeat_WEEKLY
    Repeat.MONTHLY -> R.string.repeat_MONTHLY
    Repeat.YEARLY -> R.string.repeat_YEARLY
}

internal fun prioLabel(p: Int) = when (p) {
    1 -> R.string.prio_1
    2 -> R.string.prio_2
    3 -> R.string.prio_3
    else -> R.string.prio_0
}

internal fun statusLabel(s: TaskStatus) = when (s) {
    TaskStatus.TODO -> R.string.status_TODO
    TaskStatus.DOING -> R.string.status_DOING
    TaskStatus.DONE -> R.string.status_DONE
}

/** A phone number to call from the reminder; the contact picker needs no permission. */
@Composable
private fun CallRow(phone: String, autoPick: Boolean, onPicked: (String, String) -> Unit, onChange: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val titleFmt = stringResource(R.string.call_title)
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        val (name, number) = CallContacts.read(context, uri)
        onPicked(if (name.isBlank()) "" else titleFmt.format(name), number)
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoPick) { if (autoPick && !asked) { asked = true; runCatching { pick.launch(CallContacts.pickIntent()) } } }
    LiforaTextField(phone, onChange, stringResource(R.string.call_phone), trailing = {
        ActionIcon(Icons.Outlined.Contacts, stringResource(R.string.call_pick), { runCatching { pick.launch(CallContacts.pickIntent()) } })
    }, keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
}
