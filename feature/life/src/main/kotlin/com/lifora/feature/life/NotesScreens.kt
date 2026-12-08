package com.lifora.feature.life

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.JournalData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.TagEditor
import com.lifora.core.ui.TagLine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.FormatStyle
import javax.inject.Inject

internal val NoteColors = listOf<Long?>(null, 0xFFFDE68A, 0xFFBBF7D0, 0xFFBFDBFE, 0xFFFBCFE8, 0xFFDDD6FE, 0xFFFED7AA)
internal val Moods = listOf("😞", "😕", "😐", "🙂", "😄")

@HiltViewModel
class NotesViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    val notes: StateFlow<List<Record>> = records.observeKind(RecordKind.NOTE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val journal: StateFlow<List<Record>> = records.observeKind(RecordKind.JOURNAL).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val activity: StateFlow<List<Record>> = records.observeKind(RecordKind.ACTIVITY).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A new note to draw in; [then] gets its id (the note's page opens with the board). */
    fun newSketch(title: String, then: (String) -> Unit) = viewModelScope.launch { then(records.save(Record("", RecordKind.NOTE, title = title))) }

    fun logActivity(text: String) = viewModelScope.launch {
        if (text.isNotBlank()) records.save(Record("", RecordKind.ACTIVITY, title = text.trim(), startAt = System.currentTimeMillis()))
    }
    fun deleteActivity(r: Record) = viewModelScope.launch { records.moveToTrash(r.id) }
    fun togglePin(r: Record) = viewModelScope.launch { records.setPinned(r.id, !r.pinned) }
}

@Composable
fun NotesScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onNewNote: () -> Unit,
    onNewJournal: () -> Unit,
    onOpenSketch: (String) -> Unit = {},
    viewModel: NotesViewModel = hiltViewModel(),
) {
    val sketchTitle = stringResource(R.string.sketch_note_title, LocalAppFormatter.current.date(System.currentTimeMillis()))
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val journal by viewModel.journal.collectAsStateWithLifecycle()
    val activity by viewModel.activity.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var log by rememberSaveable { mutableStateOf("") }
    val f = LocalAppFormatter.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.notes_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            SegmentedTabs(listOf(R.string.notes_tab_notes, R.string.notes_tab_journal, R.string.notes_tab_activity).map { stringResource(it) }, tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> {
                    val folders = notes.map { it.status }.filter { it.isNotBlank() }.distinct().sorted()
                    val shown = notes.filter { n ->
                        (folder == null || n.status == folder) &&
                            (query.isBlank() || (n.title + " " + (if (n.locked) "" else n.body) + " " + n.tags.joinToString(" ")).contains(query, true))
                    }.sortedWith(compareByDescending<Record> { it.pinned }.thenByDescending { it.updatedAt })
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        LiforaTextField(query, { query = it }, stringResource(R.string.life_search), leading = Icons.Outlined.Search)
                        if (folders.isNotEmpty()) ChipSelector(listOf(ChipOption<String?>(null, stringResource(R.string.notes_all_folders))) + folders.map { ChipOption<String?>(it, it) }, folder, { folder = it })
                    }
                    if (shown.isEmpty()) {
                        EmptyState(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.notes_empty_title), stringResource(R.string.notes_empty_msg))
                    } else {
                        LazyVerticalStaggeredGrid(
                            StaggeredGridCells.Adaptive(160.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalItemSpacing = 10.dp,
                        ) {
                            itemsIndexed(shown, key = { _, n -> n.id }) { i, n -> NoteCard(n, Modifier.reveal(i), { onOpen(n.id) }, { viewModel.togglePin(n) }) }
                        }
                    }
                }
                1 -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val today = LocalDate.now()
                    val todays = journal.firstOrNull { it.startAt?.localDate() == today }
                    item {
                        GradientButton(stringResource(R.string.journal_today), { if (todays != null) onOpen(todays.id) else onNewJournal() }, icon = Icons.Filled.Add, modifier = Modifier.fillMaxWidth())
                    }
                    val past = journal.filter { j -> j.startAt?.localDate()?.let { it.monthValue == today.monthValue && it.dayOfMonth == today.dayOfMonth && it.year < today.year } == true }
                    if (past.isNotEmpty()) {
                        item {
                            GradientCard(Modifier.fillMaxWidth()) {
                                Column {
                                    Text(stringResource(R.string.journal_on_this_day), style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    past.forEach { p ->
                                        val years = today.year - p.startAt!!.localDate().year
                                        Text(
                                            stringResource(R.string.journal_years_ago, f.number(years.toLong())) + " · " + p.body.take(80),
                                            color = Color.White, style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.clickable { onOpen(p.id) }.padding(vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (journal.isEmpty()) item { EmptyState(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.notes_tab_journal), stringResource(R.string.journal_empty)) }
                    items(journal.sortedByDescending { it.startAt ?: it.createdAt }, key = { it.id }) { j ->
                        val mood = runCatching { j.typed<JournalData>().mood }.getOrDefault(0)
                        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(j.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(f.date(j.startAt ?: j.createdAt, FormatStyle.FULL), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                if (mood in 1..5) Text(Moods[mood - 1], fontSize = 22.sp)
                            }
                            Text(j.body.ifBlank { j.title }, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        LiforaTextField(log, { log = it }, stringResource(R.string.activity_hint), trailing = {
                            TextButton(onClick = { viewModel.logActivity(log); log = "" }) { Text(stringResource(R.string.life_add)) }
                        })
                    }
                    if (activity.isEmpty()) item { Text(stringResource(R.string.activity_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                    val byDay = activity.sortedByDescending { it.startAt ?: it.createdAt }.groupBy { (it.startAt ?: it.createdAt).localDate() }
                    byDay.forEach { (day, list) ->
                        item(key = "d$day") { SectionLabel(f.date(list.first().startAt ?: list.first().createdAt, FormatStyle.FULL)) }
                        items(list, key = { it.id }) { a ->
                            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), onClick = { onOpen(a.id) }) {
                                Row {
                                    Text(f.pattern(a.startAt ?: a.createdAt, "h:mm a"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(72.dp))
                                    Text(a.title, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tab == 0) Row(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GradientButton("✏️ " + stringResource(com.lifora.core.recordui.R.string.sk_new), { viewModel.newSketch(sketchTitle, onOpenSketch) })
            GradientButton(stringResource(R.string.notes_new), onNewNote, icon = Icons.Filled.Add)
        }
    }
}

@Composable
private fun NoteCard(n: Record, modifier: Modifier, onOpen: () -> Unit, onPin: () -> Unit) {
    val bg = n.color?.let { Color(it).copy(alpha = 0.55f) }
    GlassCard(modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(14.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().then(if (bg != null) Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(6.dp) else Modifier),
            ) {
                if (n.title.isNotBlank()) Text((if (n.locked) "$LOCK_TAG " else "") + n.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                if (n.locked) Text(stringResource(R.string.note_locked_hidden), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text(n.body.take(220), style = MaterialTheme.typography.bodySmall, maxLines = 8, overflow = TextOverflow.Ellipsis)
                TagLine(n.tags)
            }
            Icon(
                if (n.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                stringResource(R.string.note_pin),
                tint = if (n.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.align(Alignment.TopEnd).size(20.dp).clickable(onClick = onPin),
            )
        }
    }
}

/** Editor for notes, journal entries and activity items. */
@Composable
fun NoteEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onBack() }
    val n = r ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    // A locked note stays hidden until it is you; it was opened locked, so a lock added now does not hide it.
    var unlocked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val wasLocked = androidx.compose.runtime.remember { n.locked && savedId.isNotEmpty() }
    val lockTitle = stringResource(R.string.note_lock_title)
    val lockSub = stringResource(R.string.docs_unlock_sub)
    LaunchedEffect(wasLocked) { if (wasLocked && !unlocked) context.confirmIdentity(lockTitle, lockSub) { unlocked = true } }
    // Back after being away: the locked note being edited hides again and asks again.
    com.lifora.core.ui.RelockAfterAway { if (wasLocked && unlocked) { unlocked = false; context.confirmIdentity(lockTitle, lockSub) { unlocked = true } } }
    if (wasLocked && !unlocked) {
        Column(Modifier.fillMaxSize()) {
            EditorTopBar(stringResource(R.string.note_edit), onBack, false, {})
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(LOCK_TAG, style = MaterialTheme.typography.displayMedium)
                Text(stringResource(R.string.note_locked_hidden), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
                GradientButton(stringResource(R.string.docs_unlock), { context.confirmIdentity(lockTitle, lockSub) { unlocked = true } })
            }
        }
        return
    }
    val journal = n.kind == RecordKind.JOURNAL
    val title = when (n.kind) {
        RecordKind.JOURNAL -> stringResource(R.string.notes_tab_journal)
        RecordKind.ACTIVITY -> stringResource(R.string.notes_tab_activity)
        else -> stringResource(R.string.note_edit)
    }
    var sketching by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(title, onBack, savedId.isNotEmpty(), viewModel::delete) {
            if (n.kind == RecordKind.NOTE || n.kind == RecordKind.JOURNAL) {
                GlassIconButton(
                    if (n.locked) Icons.Filled.Lock else Icons.Outlined.LockOpen,
                    stringResource(if (n.locked) R.string.note_unlock else R.string.note_lock),
                    { viewModel.update { it.withLock(!it.locked) } },
                )
            }
            if (n.kind == RecordKind.NOTE || n.kind == RecordKind.IDEA) NoteTextTools(n.body, { v -> viewModel.update { it.copy(body = v) } })
            if (n.kind == RecordKind.NOTE) {
                GlassIconButton(if (n.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, stringResource(R.string.note_pin), { viewModel.update { it.copy(pinned = !it.pinned) } })
            }
            if (n.kind != RecordKind.ACTIVITY) {
                // The sketch board, even before the first save (the note is saved first, then the board opens).
                GlassIconButton(Icons.Outlined.Draw, stringResource(com.lifora.core.recordui.R.string.extras_draw), {
                    if (savedId.isEmpty()) viewModel.save(close = false)
                    sketching = true
                })
            }
        }
        com.lifora.core.recordui.SketchLauncher(EntityTypes.RECORD, savedId, sketching, onClose = { sketching = false })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (journal || n.kind == RecordKind.ACTIVITY) {
                DateRow(stringResource(R.string.life_date), n.startAt, { v -> v?.let { m -> viewModel.update { it.copy(startAt = m) } } })
            }
            if (journal) {
                val mood = runCatching { n.typed<JournalData>().mood }.getOrDefault(0)
                SectionLabel(stringResource(R.string.journal_mood))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Moods.forEachIndexed { i, m ->
                        val on = mood == i + 1
                        Box(
                            Modifier.size(50.dp).clip(CircleShape)
                                .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                                .border(if (on) 2.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable { viewModel.update { it.withData(JournalData.serializer(), JournalData(i + 1)) } },
                            contentAlignment = Alignment.Center,
                        ) { Text(m, fontSize = 26.sp, textAlign = TextAlign.Center) }
                    }
                }
            } else {
                TitleField(n.title, { v -> viewModel.update { it.copy(title = v) } }, stringResource(R.string.life_title))
            }
            // Reading happens on the note's page; here it opens ready to write.
            if (n.kind != RecordKind.ACTIVITY) MarkdownEditor(n.body, { v -> viewModel.update { it.copy(body = v) } })
            if (n.kind == RecordKind.NOTE) {
                LiforaTextField(n.status, { v -> viewModel.update { it.copy(status = v.trim()) } }, stringResource(R.string.note_folder))
                SectionLabel(stringResource(R.string.life_color))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoteColors.forEach { c ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(c?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant)
                                .border(if (n.color == c) 3.dp else 1.dp, if (n.color == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .clickable { viewModel.update { it.copy(color = c) } },
                        )
                    }
                }
            }
            TagEditor(n.tags, { t -> viewModel.update { it.copy(tags = t) } })
            RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = {
                if (journal && n.title.isBlank()) viewModel.update { it.copy(title = it.body.lineSequence().firstOrNull { l -> l.isNotBlank() }?.take(60).orEmpty()) }
                viewModel.save()
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}
