package com.lifora.feature.life

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ConfirmDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data class IdeaRoute(val id: String)

/** Splits a long idea: the first line (or first ~80 letters) is the title, the whole thought is kept in the details. */
internal object IdeaText {
    fun split(text: String): Pair<String, String> {
        val t = text.trim()
        val first = t.lineSequence().first().trim()
        if (first.length <= 100) return first to t.substringAfter(first, "").trim()
        val cut = first.take(80).let { s -> s.substringBeforeLast(' ', s) }.trimEnd(',', '।', ' ')
        return "$cut…" to t
    }

    /** The full text of an idea, without repeating a shortened title. */
    fun full(r: Record): String = when {
        r.body.isBlank() -> r.title
        r.title.endsWith("…") && r.body.startsWith(r.title.removeSuffix("…")) -> r.body
        else -> r.title + "\n\n" + r.body
    }
}

@HiltViewModel
class IdeaViewModel @Inject constructor(savedState: SavedStateHandle, private val records: RecordRepository) : ViewModel() {
    private val id: String = checkNotNull(savedState.get<String>("id"))
    val idea: StateFlow<Record?> = records.observe(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val projects: StateFlow<List<Record>> = records.observeKind(RecordKind.PROJECT).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val closed = MutableStateFlow(false)

    init {
        // Ideas saved before had the whole text as the title: split it once into a short title and the details.
        viewModelScope.launch {
            val r = records.get(id) ?: return@launch
            if (r.title.length > 100 && r.body.isBlank()) IdeaText.split(r.title).let { (t, b) -> records.save(r.copy(title = t, body = b)) }
        }
    }

    fun toTask() = viewModelScope.launch {
        val i = idea.value ?: return@launch
        records.save(Record("", RecordKind.TASK, title = i.title, body = i.body, projectId = i.projectId, status = TaskStatus.TODO.name))
        records.moveToTrash(i.id)
        closed.value = true
    }

    fun toNote() = viewModelScope.launch {
        val i = idea.value ?: return@launch
        records.save(Record("", RecordKind.NOTE, title = i.title, body = i.body, projectId = i.projectId))
        records.moveToTrash(i.id)
        closed.value = true
    }

    fun moveTo(projectId: String?) = viewModelScope.launch { idea.value?.let { records.save(it.copy(projectId = projectId)) } }

    fun delete() = viewModelScope.launch {
        idea.value?.let { records.moveToTrash(it.id) }
        closed.value = true
    }
}

/** One idea in a list: a two-line preview; tap to open it in full. */
@Composable
internal fun IdeaRow(idea: Record, onToTask: () -> Unit, onOpen: () -> Unit = {}) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lightbulb, null, tint = Color(0xFFF59E0B))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(idea.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (idea.body.isNotBlank() && !idea.title.endsWith("…")) {
                    Text(idea.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            TextButton(onClick = onToTask) { Text(stringResource(R.string.idea_to_task)) }
        }
    }
}

/** An idea in full: read and select the whole text, copy, share, edit, move to a project, turn into a task or note. */
@Composable
fun IdeaScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: IdeaViewModel = hiltViewModel()) {
    val idea by viewModel.idea.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onBack() }
    val context = LocalContext.current
    var moving by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var copied by rememberSaveable { mutableStateOf(false) }
    val i = idea ?: return
    val text = IdeaText.full(i)
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(
            stringResource(R.string.idea_title), onBack = onBack, backDescription = stringResource(R.string.idea_back),
            actions = {
                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.idea_copy), {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("idea", text))
                    copied = true
                })
                ActionIcon(Icons.Outlined.Share, stringResource(R.string.idea_share), {
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
                })
                ActionIcon(Icons.Outlined.Edit, stringResource(R.string.idea_edit), { onEdit(i.id) })
            },
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val project = projects.firstOrNull { it.id == i.projectId }
            Text(
                project?.let { stringResource(R.string.idea_in_project, it.title) } ?: stringResource(R.string.idea_loose),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
            GlassCard(Modifier.fillMaxWidth()) {
                // Long-press to select any part; the copy button copies all of it.
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
            }
            if (copied) {
                Text(stringResource(R.string.idea_copied), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(2500); copied = false }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = viewModel::toTask) { Icon(Icons.Outlined.CheckCircle, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.idea_to_task)) }
                TextButton(onClick = viewModel::toNote) { Text(stringResource(R.string.idea_to_note)) }
                TextButton(onClick = { moving = true }) { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.idea_move)) }
            }
            com.lifora.core.recordui.SketchButton(EntityTypes.RECORD, i.id)
            // Photos, drawings, files and links.
            RecordExtras(EntityTypes.RECORD, i.id)
            TextButton(onClick = { deleting = true }) {
                Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.idea_delete), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (moving) {
        AlertDialog(
            onDismissRequest = { moving = false },
            title = { Text(stringResource(R.string.idea_move)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { viewModel.moveTo(null); moving = false }) { Text(stringResource(R.string.idea_loose)) }
                    projects.forEach { p -> TextButton(onClick = { viewModel.moveTo(p.id); moving = false }) { Text(p.title) } }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = false }) { Text(stringResource(R.string.idea_cancel)) } },
        )
    }
    if (deleting) {
        ConfirmDialog(stringResource(R.string.idea_delete_q), stringResource(R.string.idea_delete_msg), stringResource(R.string.idea_delete), viewModel::delete, { deleting = false })
    }
}
