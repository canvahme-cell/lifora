package com.lifora.feature.life

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.ui.SegmentedTabs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class TasksViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    val tasks: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val projects: StateFlow<List<Record>> = records.observeKind(RecordKind.PROJECT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Adds a task from everyday words: "কাল সকাল ১০টায় ব্যাংকে যেতে হবে" is due tomorrow at 10 with a reminder,
     * "প্রতি শুক্রবার বাজার" repeats weekly. Without a day or time it is due today.
     */
    fun quickAdd(title: String) = viewModelScope.launch {
        if (title.isBlank()) return@launch
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val draft = com.lifora.core.model.smart.SmartRules.task(title, today)
        val day = draft.date ?: today
        val due = (draft.time?.let { day.atTime(it) } ?: day.atTime(23, 59)).atZone(zone).toInstant().toEpochMilli()
        val data = com.lifora.core.model.records.TaskData(repeat = draft.repeat ?: com.lifora.core.model.records.Repeat.NONE, remindAtTime = draft.time != null)
        records.save(
            Record("", RecordKind.TASK, title = title.trim(), status = TaskStatus.TODO.name, dueAt = due)
                .withData(com.lifora.core.model.records.TaskData.serializer(), data),
        )
        val f = java.time.format.DateTimeFormatter.ofPattern("d MMM" + if (draft.time != null) ", h:mm a" else "")
        com.lifora.core.common.Feedback.show(
            com.lifora.core.common.FeedbackKind.CREATED, com.lifora.core.ui.R.string.fb_created, title.trim(),
            detail = if (draft.date != null || draft.time != null || draft.repeat != null) "📅 " + java.time.Instant.ofEpochMilli(due).atZone(zone).format(f) + (draft.repeat?.let { " · 🔁" } ?: "") else "",
        )
    }

    fun toggle(t: Record) = viewModelScope.launch {
        val done = !t.isDone()
        records.setTaskDone(t.id, done)
        com.lifora.core.common.Feedback.show(if (done) com.lifora.core.common.FeedbackKind.DONE else com.lifora.core.common.FeedbackKind.INFO, if (done) com.lifora.core.ui.R.string.fb_done else com.lifora.core.ui.R.string.fb_reopened, t.title,
            actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { records.setTaskDone(t.id, !done) })
    }
}

/** Filters for the Tasks tab. Top-level tasks only; sub-tasks show inside their task. */
internal fun filterTasks(all: List<Record>, tab: Int): List<Record> {
    val today = LocalDate.now()
    val top = all.filter { it.parentId == null }
    val open = top.filter { !it.isDone() }
    return when (tab) {
        0 -> open.filter { it.dueAt != null && it.dueAt!!.localDate() <= today }
        1 -> open.filter { it.dueAt != null && it.dueAt!!.localDate() > today }
        2 -> open.filter { it.dueAt != null && it.dueAt!!.localDate() < today }
        3 -> open
        else -> top.filter { it.isDone() }.sortedByDescending { it.doneAt ?: 0 }
    }.let { l -> if (tab == 4) l else l.sortedWith(compareBy<Record> { it.dueAt ?: Long.MAX_VALUE }.thenByDescending { it.priority }) }
}

@Composable
fun TasksScreen(onOpenTask: (String) -> Unit, onNewTask: () -> Unit, onNewCall: () -> Unit = {}, onProjects: () -> Unit, onMatrix: () -> Unit = {}, onFocus: () -> Unit = {}, viewModel: TasksViewModel = hiltViewModel()) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var quick by rememberSaveable { mutableStateOf("") }
    val shown = filterTasks(tasks, tab)
    val projectNames = projects.associate { it.id to it.title }
    val c = LiforaThemeExtras.colors
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.tasks_title))
            // The task tools, named so they are easy to find.
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                val tools = listOf(
                    Triple(Icons.Outlined.Call, R.string.call_new, onNewCall),
                    Triple(Icons.Outlined.GridView, R.string.mx_title, onMatrix),
                    Triple(Icons.Outlined.Timer, R.string.fc_title, onFocus),
                    Triple(Icons.Outlined.Folder, R.string.projects_title, onProjects),
                )
                items(tools.size) { i ->
                    val (icon, label, go) = tools[i]
                    androidx.compose.material3.AssistChip(
                        onClick = go, label = { Text(stringResource(label)) },
                        leadingIcon = { androidx.compose.material3.Icon(icon, null, Modifier.size(18.dp)) },
                    )
                }
            }
            SegmentedTabs(
                listOf(R.string.tasks_today, R.string.tasks_upcoming, R.string.tasks_overdue, R.string.tasks_all, R.string.tasks_done).map { stringResource(it) },
                tab,
                { tab = it },
                Modifier.padding(horizontal = 16.dp),
            )
            OutlinedTextField(
                quick,
                { quick = it },
                placeholder = { Text(stringResource(R.string.tasks_quick_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.quickAdd(quick); quick = "" }),
                trailingIcon = {
                    Row {
                        // Say it instead of typing (Bangla or English); the words become the task.
                        val speak = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { res ->
                            res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { quick = it }
                        }
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        ActionIcon(Icons.Outlined.Mic, stringResource(R.string.tasks_speak), {
                            val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, if (ctx.resources.configuration.locales[0].language == "bn") "bn-BD" else "en-US")
                            runCatching { speak.launch(i) }
                        })
                        ActionIcon(Icons.Filled.Add, stringResource(R.string.life_add), { viewModel.quickAdd(quick); quick = "" })
                    }
                },
                supportingText = { Text(stringResource(R.string.tasks_quick_example), style = MaterialTheme.typography.labelSmall) },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = c.glassFillStrong, unfocusedContainerColor = c.glassFill, unfocusedBorderColor = c.glassBorder),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidthCompat(),
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shown.isEmpty()) {
                    item { EmptyState(Icons.Outlined.CheckCircle, stringResource(R.string.tasks_empty_title), stringResource(R.string.tasks_empty_msg)) }
                }
                itemsIndexed(shown, key = { _, t -> t.id }) { i, t ->
                    val subs = tasks.filter { it.parentId == t.id }
                    TaskRow(
                        t, t.projectId?.let { projectNames[it] }, subs.count { it.isDone() }, subs.size,
                        onToggle = { viewModel.toggle(t) },
                        onOpen = { onOpenTask(t.id) },
                        modifier = Modifier.animateItem().reveal(i),
                    )
                }
            }
        }
        GradientButton(stringResource(R.string.tasks_new), onNewTask, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
}

private fun Modifier.fillMaxWidthCompat() = this.fillMaxWidth()

