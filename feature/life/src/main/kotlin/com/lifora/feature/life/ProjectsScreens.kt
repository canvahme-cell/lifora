package com.lifora.feature.life

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.LinkRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientBar
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.LinkRef
import com.lifora.core.model.records.ProjectData
import com.lifora.core.model.records.ProjectStatus
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.TagEditor
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.compose.ui.graphics.Color

internal fun pstatusLabel(s: String) = when (s) {
    "IDEA" -> R.string.pstatus_IDEA
    "PLANNING" -> R.string.pstatus_PLANNING
    "ON_HOLD" -> R.string.pstatus_ON_HOLD
    "DONE" -> R.string.pstatus_DONE
    else -> R.string.pstatus_IN_PROGRESS
}

@HiltViewModel
class ProjectsViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    val projects: StateFlow<List<Record>> = records.observeKind(RecordKind.PROJECT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tasks: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val ideas: StateFlow<List<Record>> = records.observeKind(RecordKind.IDEA).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addIdea(text: String, projectId: String?) = viewModelScope.launch {
        if (text.isNotBlank()) IdeaText.split(text).let { (t, b) -> records.save(Record("", RecordKind.IDEA, title = t, body = b, projectId = projectId)) }
    }

    fun ideaToTask(idea: Record) = viewModelScope.launch {
        records.save(Record("", RecordKind.TASK, title = idea.title, body = idea.body, projectId = idea.projectId, status = TaskStatus.TODO.name))
        records.moveToTrash(idea.id)
    }
}

@Composable
fun ProjectsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onOpenIdea: (String) -> Unit = {}, onNewIdea: (projectId: String?) -> Unit = {}, viewModel: ProjectsViewModel = hiltViewModel()) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val ideas by viewModel.ideas.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var idea by rememberSaveable { mutableStateOf("") }
    val shown = projects.filter { filter == null || it.status == filter }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.projects_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ChipSelector(
                        listOf(ChipOption<String?>(null, stringResource(R.string.tasks_all))) + ProjectStatus.entries.map { ChipOption<String?>(it.name, stringResource(pstatusLabel(it.name))) },
                        filter, { filter = it },
                    )
                }
                if (shown.isEmpty()) item { EmptyState(Icons.Outlined.Folder, stringResource(R.string.projects_empty_title), stringResource(R.string.projects_empty_msg)) }
                itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                    val pt = tasks.filter { it.projectId == p.id && it.parentId == null }
                    val done = pt.count { it.isDone() }
                    GlassCard(Modifier.fillMaxWidth().animateItem().reveal(i), onClick = { onOpen(p.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Pill(stringResource(pstatusLabel(p.status)), container = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), content = MaterialTheme.colorScheme.primary)
                        }
                        if (p.body.isNotBlank()) Text(p.body.lines().first().take(100), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        if (pt.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            GradientBar(done.toFloat() / pt.size)
                            Text(stringResource(R.string.project_progress, f.number(done.toLong()), f.number(pt.size.toLong())), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    SectionLabel(stringResource(R.string.ideas_loose))
                    NewIdeaButton { onNewIdea(null) }
                }
                items(ideas.filter { it.projectId == null }, key = { it.id }) { i -> IdeaRow(i, { viewModel.ideaToTask(i) }, { onOpenIdea(i.id) }) }
            }
        }
        GradientButton(stringResource(R.string.projects_new), onNew, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProjectDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val records: RecordRepository,
    links: LinkRepository,
    txns: TransactionRepository,
    finance: FinanceRepository,
) : ViewModel() {
    val id: String = checkNotNull(savedState.get<String>("id"))
    val project: StateFlow<Record?> = records.observe(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val items: StateFlow<List<Record>> = records.observeProject(id).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    /** Spending = expense transactions linked to the project (in base currency). */
    val spentMinor: StateFlow<Long> = links.observeLinked(LinkRef(EntityTypes.RECORD, id)).map { l ->
        l.filter { it.type == EntityTypes.TXN }.mapNotNull { txns.get(it.id) }.filter { it.type == TxnType.EXPENSE }
            .sumOf { catalog.value.toBase(it.amountMinor, it.currency) ?: 0 }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    fun setStatus(s: String) = viewModelScope.launch { project.value?.let { records.save(it.copy(status = s)) } }
    fun newSketch(title: String, then: (String) -> Unit) = viewModelScope.launch { then(records.save(Record("", RecordKind.NOTE, title = title, projectId = id))) }
    fun toggle(t: Record) = viewModelScope.launch { records.setTaskDone(t.id, !t.isDone()) }
    fun move(t: Record, to: TaskStatus) = viewModelScope.launch { records.setTaskStatus(t.id, to) }
    fun addTask(title: String) = viewModelScope.launch {
        if (title.isNotBlank()) records.save(Record("", RecordKind.TASK, title = title.trim(), projectId = id, status = TaskStatus.TODO.name))
    }
    fun addIdea(text: String) = viewModelScope.launch {
        if (text.isNotBlank()) IdeaText.split(text).let { (t, b) -> records.save(Record("", RecordKind.IDEA, title = t, body = b, projectId = id)) }
    }
    fun ideaToTask(idea: Record) = viewModelScope.launch {
        records.save(Record("", RecordKind.TASK, title = idea.title, body = idea.body, projectId = id, status = TaskStatus.TODO.name))
        records.moveToTrash(idea.id)
    }
}

@Composable
fun ProjectDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onNewNote: (projectId: String) -> Unit,
    onOpenIdea: (String) -> Unit = {},
    onNewIdea: (projectId: String?) -> Unit = {},
    onOpenSketch: (String) -> Unit = {},
    viewModel: ProjectDetailViewModel = hiltViewModel(),
) {
    val sketchTitle = stringResource(R.string.sketch_note_title, LocalAppFormatter.current.date(System.currentTimeMillis()))
    val p by viewModel.project.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val spent by viewModel.spentMinor.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var input by rememberSaveable { mutableStateOf("") }
    val project = p ?: return
    val tasks = items.filter { it.kind == RecordKind.TASK && it.parentId == null }
    val ideas = items.filter { it.kind == RecordKind.IDEA }
    val notes = items.filter { it.kind == RecordKind.NOTE }
    val pdata = runCatching { project.typed<ProjectData>() }.getOrDefault(ProjectData())

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(project.title, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
            GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.life_edit), { onEdit(project.id) })
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GradientCard(Modifier.fillMaxWidth()) {
                    Column {
                        val done = tasks.count { it.isDone() }
                        Text(stringResource(pstatusLabel(project.status)) + (pdata.businessUnitId?.let { cat.businessById[it] }?.let { " · " + it.label() } ?: ""), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
                        Text(stringResource(R.string.project_progress, f.number(done.toLong()), f.number(tasks.size.toLong())), color = Color.White, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        GradientBar(if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size)
                        if (project.amountMinor != null || spent > 0) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "${stringResource(R.string.project_spent)}: ${f.money(spent)}" + (project.amountMinor?.let { " / ${stringResource(R.string.project_budget)}: ${f.money(it)}" } ?: ""),
                                color = Color.White, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (pdata.goal.isNotBlank()) Text("🎯 " + pdata.goal, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item {
                ChipSelector(ProjectStatus.entries.map { ChipOption(it.name, stringResource(pstatusLabel(it.name))) }, project.status, viewModel::setStatus)
            }
            if (project.body.isNotBlank()) item { GlassCard(Modifier.fillMaxWidth()) { com.lifora.core.ui.MarkdownText(project.body) } }
            item {
                SegmentedTabs(
                    listOf(R.string.project_tab_tasks, R.string.project_tab_board, R.string.project_tab_ideas, R.string.project_tab_notes, R.string.project_tab_timeline, R.string.project_tab_more).map { stringResource(it) },
                    tab, { tab = it },
                )
            }
            when (tab) {
                0 -> {
                    item { QuickAdd(input, { input = it }, stringResource(R.string.project_add_task)) { viewModel.addTask(input); input = "" } }
                    items(tasks.sortedBy { it.isDone() }, key = { it.id }) { t ->
                        val subs = items.filter { it.parentId == t.id }
                        TaskRow(t, null, subs.count { it.isDone() }, subs.size, { viewModel.toggle(t) }, { onOpenTask(t.id) }, Modifier.animateItem())
                    }
                }
                1 -> item { Board(tasks, viewModel, onOpenTask) }
                2 -> {
                    item { NewIdeaButton { onNewIdea(project.id) } }
                    if (ideas.isEmpty()) item { Text(stringResource(R.string.ideas_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(ideas, key = { it.id }) { i -> IdeaRow(i, { viewModel.ideaToTask(i) }, { onOpenIdea(i.id) }) }
                }
                3 -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GradientButton(stringResource(R.string.project_add_note), { onNewNote(project.id) }, icon = Icons.Filled.Add, modifier = Modifier.weight(1f))
                            GradientButton("✏️ " + stringResource(com.lifora.core.recordui.R.string.sk_new), { viewModel.newSketch(sketchTitle, onOpenSketch) }, modifier = Modifier.weight(1f))
                        }
                    }
                    items(notes, key = { it.id }) { n ->
                        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenNote(n.id) }) {
                            Text(n.title.ifBlank { n.body.take(40) }, style = MaterialTheme.typography.titleMedium)
                            Text(n.body.take(120), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
                4 -> {
                    val events = (items.map { Triple(it.createdAt, R.string.timeline_created, it) } + items.filter { it.doneAt != null }.map { Triple(it.doneAt!!, R.string.timeline_done, it) })
                        .sortedByDescending { it.first }
                    items(events, key = { it.third.id + it.second }) { (at, what, r) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(f.date(at), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
                            Text("${stringResource(what)} · ${r.title}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                else -> item {
                    Text(stringResource(R.string.project_spending_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RecordExtras(EntityTypes.RECORD, project.id)
                }
            }
        }
    }
}

@Composable
private fun QuickAdd(value: String, onChange: (String) -> Unit, label: String, onAdd: () -> Unit) {
    LiforaTextField(value, onChange, label, trailing = { TextButton(onClick = onAdd) { Text(stringResource(R.string.life_add)) } })
}

/** Simple Kanban: To do / Doing / Done, with arrows to move cards. */
@Composable
private fun Board(tasks: List<Record>, vm: ProjectDetailViewModel, onOpen: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TaskStatus.entries.forEachIndexed { col, st ->
            val list = tasks.filter { (if (it.status.isBlank()) TaskStatus.TODO.name else it.status) == st.name }
            GlassCard(Modifier.width(250.dp)) {
                Text("${stringResource(statusLabel(st))} · ${list.size}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                list.forEach { t ->
                    GlassCard(Modifier.fillMaxWidth().padding(bottom = 6.dp), onClick = { onOpen(t.id) }, strong = true, contentPadding = PaddingValues(start = 10.dp, end = 0.dp, top = 6.dp, bottom = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2)
                            if (col > 0) ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.board_left), { vm.move(t, TaskStatus.entries[col - 1]) })
                            if (col < 2) ActionIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.board_right), { vm.move(t, TaskStatus.entries[col + 1]) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    var budget by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val p = r ?: return
    val data = runCatching { p.typed<ProjectData>() }.getOrDefault(ProjectData())
    if (budget == null) budget = p.amountMinor?.let { com.lifora.core.common.MoneyInput.fromMinor(it) }.orEmpty()
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) R.string.projects_new else R.string.project_edit), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleField(p.title, { v -> err = false; viewModel.update { it.copy(title = v) } }, stringResource(R.string.project_name), err)
            SectionLabel(stringResource(R.string.project_status))
            ChipSelector(ProjectStatus.entries.map { ChipOption(it.name, stringResource(pstatusLabel(it.name))) }, p.status, { s -> viewModel.update { it.copy(status = s) } })
            SectionLabel(stringResource(R.string.life_business))
            ChipSelector(
                listOf(ChipOption<String?>(null, stringResource(R.string.life_none))) + cat.businessUnits.filter { !it.archived }.map { ChipOption<String?>(it.id, it.label(), color = it.color) },
                data.businessUnitId, { b -> viewModel.update { it.withData(ProjectData.serializer(), data.copy(businessUnitId = b)) } },
            )
            LiforaTextField(data.goal, { g -> viewModel.update { it.withData(ProjectData.serializer(), data.copy(goal = g)) } }, stringResource(R.string.project_goal))
            GlassCard(Modifier.fillMaxWidth()) {
                AmountField(budget.orEmpty(), { v -> budget = v; viewModel.update { it.copy(amountMinor = com.lifora.core.common.MoneyInput.toMinor(v)) } }, "৳", label = stringResource(R.string.project_budget))
            }
            DateRow(stringResource(R.string.project_start), p.startAt, { v -> viewModel.update { it.copy(startAt = v) } }, clearable = true)
            DateRow(stringResource(R.string.project_end), p.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
            SectionLabel(stringResource(R.string.project_desc))
            MarkdownEditor(p.body, { v -> viewModel.update { it.copy(body = v) } })
            TagEditor(p.tags, { t -> viewModel.update { it.copy(tags = t) } })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { if (p.title.isBlank()) err = true else viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
}


/** Opens the full idea editor at once (text, photos, files, drawing, links), with a gentle glow to invite a thought. */
@Composable
internal fun NewIdeaButton(onClick: () -> Unit) {
    val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "idea").animateFloat(
        0.85f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400), androidx.compose.animation.core.RepeatMode.Reverse), label = "glow",
    )
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .then(androidx.compose.ui.Modifier.clip(shape))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFFF59E0B), androidx.compose.ui.graphics.Color(0xFFEC4899), androidx.compose.ui.graphics.Color(0xFF8B5CF6))), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Lightbulb, null, Modifier.size(30.dp).graphicsLayer { scaleX = glow; scaleY = glow; alpha = glow }, tint = androidx.compose.ui.graphics.Color.White)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.idea_new_btn), style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White)
            Text(stringResource(R.string.idea_new_sub), style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f))
        }
        Icon(Icons.Filled.Add, null, tint = androidx.compose.ui.graphics.Color.White)
    }
}
