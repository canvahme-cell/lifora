package com.lifora.feature.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.JournalData
import com.lifora.core.model.records.RecordKind
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.MarkdownText
import kotlinx.serialization.Serializable

/** Read-only page of a note, journal entry or logged activity; the pencil opens the editor. */
@Serializable data class NoteDetailRoute(val id: String, val sketch: Boolean = false)

@Composable
fun NoteDetailScreen(onBack: () -> Unit, onEdit: (String, String) -> Unit, startSketch: Boolean = false, viewModel: RecordDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    LaunchedEffect(closed) { if (closed) onBack() }
    val n = r ?: return
    // A locked note shows nothing until it is you.
    var unlocked by rememberSaveable { mutableStateOf(false) }
    val lockTitle = stringResource(R.string.note_lock_title)
    val lockSub = stringResource(R.string.docs_unlock_sub)
    LaunchedEffect(n.locked) { if (n.locked && !unlocked) context.confirmIdentity(lockTitle, lockSub) { unlocked = true } }
    // Back after being away: a locked note hides again and asks again.
    com.lifora.core.ui.RelockAfterAway { if (n.locked && unlocked) { unlocked = false; context.confirmIdentity(lockTitle, lockSub) { unlocked = true } } }
    val journal = n.kind == RecordKind.JOURNAL
    val title = when (n.kind) {
        RecordKind.JOURNAL -> stringResource(R.string.notes_tab_journal)
        RecordKind.ACTIVITY -> stringResource(R.string.notes_tab_activity)
        else -> stringResource(R.string.nd_note)
    }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(title, null, onBack, { onEdit(n.id, n.kind.name) }, viewModel::deleteNow)
        if (n.locked && !unlocked) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(LOCK_TAG, style = MaterialTheme.typography.displayMedium)
                Text(stringResource(R.string.note_locked_hidden), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
                GradientButton(stringResource(R.string.docs_unlock), { context.confirmIdentity(lockTitle, lockSub) { unlocked = true } })
            }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val tint = n.color?.let { Color(it) }
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tint?.copy(alpha = 0.28f) ?: Color.Transparent).padding(if (tint != null) 10.dp else 0.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (journal) {
                                val mood = runCatching { n.typed<JournalData>().mood }.getOrDefault(0)
                                if (mood in 1..5) Text(Moods[mood - 1], fontSize = 30.sp, modifier = Modifier.padding(end = 10.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    listOfNotNull(
                                        f.dateTime(n.startAt ?: n.createdAt),
                                        n.status.takeIf { n.kind == RecordKind.NOTE && it.isNotBlank() }?.let { "📁 $it" },
                                        if (n.pinned) "📌" else null,
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (n.updatedAt > n.createdAt + 60_000) Text(stringResource(R.string.nd_edited, f.dateTime(n.updatedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (n.body.isNotBlank()) {
                GlassCard(Modifier.fillMaxWidth()) {
                    // Ticking a checklist line works right here, without opening the editor.
                    MarkdownText(n.body, onToggleCheck = { line -> viewModel.toggleCheck(line) })
                }
            } else {
                Text(stringResource(R.string.nd_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val tags = n.tags.filter { it != LOCK_TAG }
            if (tags.isNotEmpty()) Text(tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (n.kind != RecordKind.ACTIVITY) {
                com.lifora.core.recordui.SketchButton(EntityTypes.RECORD, n.id, autoOpen = startSketch)
            }
            RecordExtras(EntityTypes.RECORD, n.id)
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().padding(16.dp)) {
            GradientButton(stringResource(R.string.nd_edit), { onEdit(n.id, n.kind.name) }, modifier = Modifier.weight(1f), icon = Icons.Outlined.Edit)
        }
    }
}

