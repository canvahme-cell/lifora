package com.lifora.feature.life

import com.lifora.core.ui.time12
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.DailyLogRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.AlertStyle
import com.lifora.core.model.records.AssetData
import com.lifora.core.model.records.Dose
import com.lifora.core.model.records.DocumentData
import com.lifora.core.model.records.DoseLogData
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.HealthType
import com.lifora.core.model.records.HealthTypes
import com.lifora.core.model.records.MedCourse
import com.lifora.core.model.records.MedStock
import com.lifora.core.model.records.Medicine
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.MarkdownText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

/** Read-only page of any task (tap in a list → this page; the pencil opens the editor). */
@Serializable data class TaskDetailRoute(val id: String)

/** Read-only page of a health record: prescription, test, vaccine; a medicine record opens its medicine page. */
@Serializable data class HealthDetailRoute(val id: String)

/** One medicine inside a health record (older records hold several). */
@Serializable data class MedicineDetailRoute(val id: String, val name: String)

/** Read-only page of a document or a valuable thing. */
@Serializable data class RecordDetailRoute(val id: String)

@HiltViewModel
class RecordDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val records: RecordRepository,
    finance: FinanceRepository,
    private val log: DailyLogRepository,
) : ViewModel() {
    val id: String = savedState.get<String>("id").orEmpty()
    val medName: String = savedState.get<String>("name").orEmpty()

    val record: StateFlow<Record?> = records.observe(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val children: StateFlow<List<Record>> = records.observeChildren(id).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val projects: StateFlow<List<Record>> = records.observeKind(RecordKind.PROJECT).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val health: StateFlow<List<Record>> = records.observeKind(RecordKind.HEALTH).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val doseLogs: StateFlow<List<Pair<Long, DoseLogData>>> = log.doseLogs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed.asStateFlow()
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    fun setDone(done: Boolean) = viewModelScope.launch {
        records.setTaskDone(id, done)
        com.lifora.core.common.Feedback.show(if (done) com.lifora.core.common.FeedbackKind.DONE else com.lifora.core.common.FeedbackKind.INFO, if (done) UiR.string.fb_done else UiR.string.fb_reopened, record.value?.title.orEmpty())
    }
    fun toggleChild(child: Record) = viewModelScope.launch {
        val done = child.status != com.lifora.core.model.records.TaskStatus.DONE.name
        records.setTaskDone(child.id, done)
        if (done) com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DONE, UiR.string.fb_done, child.title)
    }
    fun delete() = viewModelScope.launch {
        records.moveToTrash(id)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DELETED, UiR.string.fb_trashed, record.value?.title.orEmpty(), actionRes = UiR.string.fb_undo, action = com.lifora.core.common.Feedback.later { records.restore(id) })
        _closed.value = true
    }

    /** For callbacks that want nothing back. */
    fun deleteNow() { delete() }

    /** Ticks or unticks the checklist line [line] ("- [ ] " ↔ "- [x] ") of the note's text. */
    fun toggleCheck(line: Int) = viewModelScope.launch {
        val r = records.get(id) ?: return@launch
        val lines = r.body.lines().toMutableList()
        val l = lines.getOrNull(line) ?: return@launch
        lines[line] = when {
            l.trimStart().startsWith("- [ ] ") -> l.replaceFirst("- [ ] ", "- [x] ")
            l.trimStart().startsWith("- [x] ") || l.trimStart().startsWith("- [X] ") -> l.replaceFirst(Regex("- \\[[xX]] "), "- [ ] ")
            else -> return@launch
        }
        records.save(r.copy(body = lines.joinToString("\n")))
    }

    /** A dose of [m] answered now from the page (taken or skipped), for the reminder time [slot]. */
    fun dose(recordId: String, m: Medicine, slot: String, skipped: Boolean, scheduledAt: Long?) = viewModelScope.launch {
        val amount = MedStock.amountAt(m, slot)
        log.dose(recordId, m.name, slot, amount, skipped, scheduledAt)
        val low = if (!skipped) log.useStock(recordId, m.name, slot) else null
        com.lifora.core.common.Feedback.show(if (skipped) com.lifora.core.common.FeedbackKind.INFO else com.lifora.core.common.FeedbackKind.DONE, if (skipped) R.string.fb_dose_skipped else R.string.fb_dose_taken, m.name, Dose.amount(amount))
        if (low != null) com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.WARNING, R.string.md_low_added, detail = m.name, actionRes = UiR.string.fb_open, action = openBazarList)
    }

    fun setStock(recordId: String, name: String, count: Double) = viewModelScope.launch {
        log.setStock(recordId, name, count)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.SAVED, R.string.fb_stock_counted, name, Dose.amount(count))
    }

    fun addToShopping(recordId: String, name: String, quantity: String) = viewModelScope.launch {
        val added = log.addToShopping(name, quantity, com.lifora.core.model.records.ShoppingSource.MEDICINE, recordId, name)
        com.lifora.core.common.Feedback.show(
            if (added) com.lifora.core.common.FeedbackKind.ADDED else com.lifora.core.common.FeedbackKind.INFO,
            if (added) R.string.fb_added_bazar else R.string.fb_more_bazar, name, quantity,
            actionRes = UiR.string.fb_open, action = openBazarList,
        )
    }

    /** Opens the bazar list from a message's button (set by the app; see [BazarLink]). */
    private val openBazarList: () -> Unit = { com.lifora.core.common.BazarLink.open() }

    /** Ends the course today (reminders stop after today). */
    fun stopCourse(recordId: String, name: String) = viewModelScope.launch {
        val r = records.get(recordId) ?: return@launch
        val h = runCatching { r.typed<HealthData>() }.getOrNull() ?: return@launch
        val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        records.save(r.withData(HealthData.serializer(), h.copy(medicines = h.medicines.map { if (it.name == name) it.copy(until = today) else it })))
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.INFO, R.string.fb_course_stopped, name)
    }
}

// ------------------------------------------------------------------ Shared parts

/** A label and its value on one line; nothing is shown when the value is blank. */
@Composable
internal fun InfoLine(label: String, value: String?, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(128.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, modifier = Modifier.weight(1f))
    }
}

/** A card with a small heading. */
@Composable
internal fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

/** A small number with its label, for a row of figures. */
@Composable
internal fun Figure(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/** Top bar of a detail page: back, edit, delete (with a confirmation). */
@Composable
internal fun DetailTopBar(title: String, subtitle: String?, onBack: () -> Unit, onEdit: (() -> Unit)?, onDelete: (() -> Unit)?) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    LiforaTopBar(title, subtitle = subtitle, onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
        onEdit?.let { GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.dt_edit), it) }
        if (onDelete != null) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.life_delete), { confirm = true })
    }
    if (confirm && onDelete != null) ConfirmDialog(stringResource(R.string.life_delete_q), stringResource(R.string.life_trash_msg), stringResource(R.string.life_delete), onDelete, { confirm = false })
}

@Composable
private fun alertText(a: AlertStyle?): String = stringResource(
    when (a) {
        null -> R.string.alert_default
        AlertStyle.ALARM -> R.string.alert_alarm
        AlertStyle.POPUP -> R.string.alert_popup
        AlertStyle.SOUND -> R.string.alert_sound
        AlertStyle.SILENT -> R.string.alert_silent
    },
)

// ------------------------------------------------------------------ Task

@Composable
fun TaskDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onOpenTask: (String) -> Unit, onOpenProject: (String) -> Unit, viewModel: RecordDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val subs by viewModel.children.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    LaunchedEffect(closed) { if (closed) onBack() }
    val t = r ?: return
    val data = runCatching { t.typed<TaskData>() }.getOrDefault(TaskData())
    val done = t.isDone()
    val overdue = !done && t.dueAt != null && t.dueAt!!.localDate() < LocalDate.now()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DetailTopBar(stringResource(R.string.dt_task), null, onBack, { onEdit(t.id) }, viewModel::delete)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCard(Modifier.fillMaxWidth(), strong = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CheckCircle(done, { viewModel.setDone(!done) }, PriorityColors[t.priority.coerceIn(0, 3)].takeIf { t.priority > 0 } ?: MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(t.title, style = MaterialTheme.typography.titleLarge, textDecoration = if (done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(stringResource(statusLabel(com.lifora.core.model.records.TaskStatus.entries.firstOrNull { it.name == t.status } ?: com.lifora.core.model.records.TaskStatus.TODO)), MaterialTheme.colorScheme.primary)
                        if (t.priority > 0) StatusPill(stringResource(prioLabel(t.priority)), PriorityColors[t.priority.coerceIn(0, 3)])
                        if (overdue) StatusPill(stringResource(R.string.dt_overdue), LiforaThemeExtras.colors.expense)
                        if (data.repeat != Repeat.NONE) StatusPill("↻ " + stringResource(repeatLabel(data.repeat)), MaterialTheme.colorScheme.tertiary)
                    }
                }
                DetailSection(stringResource(R.string.dt_when)) {
                    InfoLine(stringResource(R.string.task_due), t.dueAt?.let { if (data.remindAtTime) f.dateTime(it) else f.date(it, FormatStyle.MEDIUM) } ?: stringResource(UiR.string.form_no_date),
                        if (overdue) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.onSurface)
                    if (t.dueAt != null && data.remindAtTime) {
                        InfoLine(stringResource(R.string.dt_reminder), alertText(data.alert) + if (data.insist) " · " + stringResource(R.string.dt_insists) else "")
                    }
                    InfoLine(stringResource(R.string.task_project), t.projectId?.let { id -> projects.firstOrNull { it.id == id }?.title })
                    InfoLine(stringResource(R.string.dt_created), f.dateTime(t.createdAt))
                    t.doneAt?.let { InfoLine(stringResource(R.string.dt_done_at), f.dateTime(it), LiforaThemeExtras.colors.income) }
                    t.projectId?.let { p -> TextButton(onClick = { onOpenProject(p) }) { Text(stringResource(R.string.dt_open_project)) } }
                }
                if (data.phone.isNotBlank()) {
                    DetailSection(stringResource(R.string.call_phone)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(data.phone, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            GradientButton(stringResource(R.string.call_now), {
                                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + data.phone.filter { it.isDigit() || it == '+' }))) }
                            }, icon = Icons.Outlined.Call)
                        }
                    }
                }
                if (subs.isNotEmpty()) {
                    val n = subs.count { it.isDone() }
                    DetailSection(stringResource(R.string.task_subtasks) + " · " + f.number(n.toLong()) + "/" + f.number(subs.size.toLong())) {
                        LinearProgressIndicator(progress = { n.toFloat() / subs.size }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        subs.forEach { s ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                CheckCircle(s.isDone(), { viewModel.toggleChild(s) })
                                Spacer(Modifier.width(10.dp))
                                Text(s.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (s.isDone()) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onOpenTask(s.id) }) { Text(stringResource(R.string.dt_open)) }
                            }
                        }
                    }
                }
                if (t.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(t.body) }
                if (t.tags.isNotEmpty()) Text(t.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                RecordExtras(EntityTypes.RECORD, t.id)
                Spacer(Modifier.height(90.dp))
            }
        }
        GradientButton(
            stringResource(if (done) R.string.dt_reopen else R.string.dt_mark_done), { viewModel.setDone(!done) },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
        )
    }
}

@Composable
internal fun StatusPill(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

// ------------------------------------------------------------------ Health

/** A health record's page: a medicine record shows its medicine, others show the visit, test or vaccine. */
@Composable
fun HealthDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenHealth: (String) -> Unit,
    onOpenMedicine: (String, String) -> Unit,
    onNewLinked: (prescriptionId: String, personId: String, type: HealthType) -> Unit,
    viewModel: RecordDetailViewModel = hiltViewModel(),
) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    val d = runCatching { rec.typed<HealthData>() }.getOrDefault(HealthData())
    when (HealthTypes.of(d)) {
        HealthType.MEDICINE -> if (d.medicines.size == 1) MedicineContent(rec, d.medicines.first().name, onBack, onEdit, onOpenHealth, viewModel)
            else VisitContent(rec, d, onBack, onEdit, onOpenHealth, onOpenMedicine, onNewLinked, viewModel)
        HealthType.TEST -> TestContent(rec, d, onBack, onEdit, onOpenHealth, viewModel)
        HealthType.VACCINE -> VaccineContent(rec, d, onBack, onEdit, viewModel)
        else -> VisitContent(rec, d, onBack, onEdit, onOpenHealth, onOpenMedicine, onNewLinked, viewModel)
    }
}

/** A medicine inside any health record (by name). */
@Composable
fun MedicineDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onOpenHealth: (String) -> Unit, viewModel: RecordDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    MedicineContent(rec, viewModel.medName, onBack, onEdit, onOpenHealth, viewModel)
}

@Composable
private fun personName(rec: Record, cat: FinanceCatalog): String =
    rec.personId?.takeIf { it.isNotBlank() }?.let { cat.personById[it]?.name } ?: stringResource(R.string.health_me)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicineContent(rec: Record, name: String, onBack: () -> Unit, onEdit: (String) -> Unit, onOpenHealth: (String) -> Unit, vm: RecordDetailViewModel) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val logsAll by vm.doseLogs.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val d = runCatching { rec.typed<HealthData>() }.getOrDefault(HealthData())
    val m = d.medicines.firstOrNull { it.name == name } ?: d.medicines.firstOrNull() ?: return
    val ownRecord = HealthTypes.of(d) == HealthType.MEDICINE
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val logs = remember(logsAll, rec.id, m.name) { MedCourse.logsFor(logsAll, rec.id, m.name) }
    val s = remember(m, logs, rec.startAt) { MedCourse.summary(m, rec.startAt, logs, now, zone) }
    var counting by rememberSaveable { mutableStateOf(false) }
    var buying by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    val ext = LiforaThemeExtras.colors
    val unit = m.unit.ifBlank { null }?.let { stringResource(unitLabel(it)) }
    fun amt(v: Double) = f.digits(Dose.amount(v)) + (unit?.let { " $it" } ?: "")
    val prescription = (m.prescriptionId ?: if (!ownRecord) rec.id else null)?.let { id -> health.firstOrNull { it.id == id } }

    Column(Modifier.fillMaxSize()) {
        DetailTopBar(m.name, personName(rec, cat), onBack, { onEdit(rec.id) }, if (ownRecord) ({ vm.delete(); Unit }) else null)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            message?.let { msg ->
                GlassCard(Modifier.fillMaxWidth(), onClick = vm::clearMessage, contentPadding = PaddingValues(12.dp)) {
                    Text(stringResource(msg), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            // What it is and how to take it.
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("💊", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleLarge)
                        Text(listOfNotNull(m.dose.ifBlank { null }, unit).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(stringResource(if (s.active) R.string.hh_active else R.string.hh_done), if (s.active) ext.income else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                val freq = m.amounts.takeIf { it.isNotEmpty() }?.let { Dose.frequency(it) } ?: m.frequency
                InfoLine(stringResource(R.string.md_how), listOfNotNull(
                    freq.ifBlank { null }?.let { f.digits(it) },
                    when (m.meal) { "before" -> stringResource(R.string.md_meal_before); "after" -> stringResource(R.string.md_meal_after); "empty" -> stringResource(R.string.md_meal_empty); else -> null },
                ).joinToString(" · "))
                InfoLine(stringResource(R.string.md_per_day), MedCourse.slots(m).sumOf { it.second }.takeIf { it > 0 }?.let { amt(it) })
                InfoLine(stringResource(R.string.md_times), if (m.remind) m.times.joinToString(", ") { with(f) { time12(it) } } + " · " + alertText(m.alert) else stringResource(R.string.md_no_reminder))
                InfoLine(stringResource(R.string.md_for), personName(rec, cat))
            }
            // The course: where it is now.
            DetailSection(stringResource(R.string.md_course)) {
                InfoLine(stringResource(R.string.md_started), f.date(s.startDay.atStartOfDay(zone).toInstant().toEpochMilli()))
                InfoLine(stringResource(R.string.md_ends), s.endDay?.let { f.date(it.atStartOfDay(zone).toInstant().toEpochMilli()) } ?: stringResource(R.string.md_no_end))
                s.totalDays?.let { total ->
                    val day = s.dayNumber.coerceAtMost(total)
                    Text(stringResource(R.string.md_day_of, f.number(day.toLong()), f.number(total.toLong())), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                    LinearProgressIndicator(progress = { (day.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    s.plannedTotal?.let { InfoLine(stringResource(R.string.md_planned_total), f.number(it.toLong())) }
                    s.unitsStillNeeded?.let { InfoLine(stringResource(R.string.md_still_needed), amt(it)) }
                }
                if (s.totalDays == null) Text(stringResource(R.string.md_day_n, f.number(s.dayNumber.toLong())), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            }
            // Today's doses with Taken / Skip.
            val todayDoses = remember(m, rec.startAt) { MedCourse.planned(m, rec.startAt, LocalDate.now(zone), LocalDate.now(zone), zone) }
            if (todayDoses.isNotEmpty()) {
                val answered = logs.filter { (at, l) -> java.time.Instant.ofEpochMilli(l.scheduledAt ?: at).atZone(zone).toLocalDate() == LocalDate.now(zone) }
                DetailSection(stringResource(R.string.md_today)) {
                    todayDoses.forEachIndexed { i, pd ->
                        val ans = answered.getOrNull(i)
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f.digits(pd.slot), style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(64.dp))
                            Text(amt(pd.amount), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            when {
                                ans != null && !ans.second.skipped -> Text("✓ " + stringResource(R.string.md_taken), color = ext.income, style = MaterialTheme.typography.labelLarge)
                                ans != null -> Text("⏭ " + stringResource(R.string.md_skipped), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                                else -> {
                                    TextButton(onClick = { vm.dose(rec.id, m, pd.slot, skipped = true, scheduledAt = pd.at(zone)) }) { Text(stringResource(R.string.md_skip)) }
                                    TextButton(onClick = { vm.dose(rec.id, m, pd.slot, skipped = false, scheduledAt = pd.at(zone)) }) { Text(stringResource(R.string.md_take)) }
                                }
                            }
                        }
                    }
                }
            }
            // How regularly it was taken.
            DetailSection(stringResource(R.string.md_history)) {
                Row(Modifier.fillMaxWidth()) {
                    Figure(f.number(s.taken.toLong()), stringResource(R.string.md_taken), Modifier.weight(1f), ext.income)
                    Figure(f.number(s.skipped.toLong()), stringResource(R.string.md_skipped), Modifier.weight(1f))
                    Figure(f.number(s.missed.toLong()), stringResource(R.string.md_missed), Modifier.weight(1f), if (s.missed > 0) ext.expense else MaterialTheme.colorScheme.onSurface)
                    Figure(s.adherence?.let { f.digits("$it%") } ?: "—", stringResource(R.string.md_regular), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                DoseCalendar(MedCourse.byDay(m, rec.startAt, logs, now, 28, zone))
                if (logs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    // The latest answers on the timeline rail (taken / skipped).
                    com.lifora.core.ui.TimelineRail(
                        logs.take(8).map { (at, l) ->
                            com.lifora.core.ui.RailEntry(
                                "$at${l.slot}", at, f.dateTime(at), m.name, subtitle = l.slot.takeIf { it.isNotBlank() }?.let { f.digits(it) }.orEmpty(),
                                status = if (l.skipped) com.lifora.core.model.agenda.RailStatus.SKIPPED else com.lifora.core.model.agenda.RailStatus.DONE,
                            )
                        },
                        showNow = false,
                    )
                }
            }
            // Stock at home.
            DetailSection(stringResource(R.string.md_stock)) {
                if (m.stock == null && s.expectedStock == null) {
                    Text(stringResource(R.string.md_stock_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val low = MedStock.low(m)
                    InfoLine(stringResource(R.string.md_stock_app), m.stock?.let { amt(it) }, if (low) ext.expense else MaterialTheme.colorScheme.onSurface)
                    InfoLine(stringResource(R.string.md_stock_plan), s.expectedStock?.let { amt(it) })
                    InfoLine(stringResource(R.string.md_stock_counted), m.stockCountedAt?.let { f.date(it) })
                    InfoLine(stringResource(R.string.md_runs_out), s.runsOutOn?.let { f.date(it.atStartOfDay(zone).toInstant().toEpochMilli()) }, if (low) ext.expense else MaterialTheme.colorScheme.onSurface)
                    if (s.unitsStillNeeded != null && m.stock != null && s.unitsStillNeeded!! > m.stock!!) {
                        Text(stringResource(R.string.md_buy_more, amt(s.unitsStillNeeded!! - m.stock!!)), color = ext.expense, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { counting = true }) { Text(stringResource(R.string.md_count)) }
                    TextButton(onClick = { buying = true }) { Text("🛒 " + stringResource(R.string.md_add_shopping)) }
                }
            }
            // What the medicine guide says, and care with this person's other medicines.
            val othersOfPerson = health.filter { (it.personId ?: "") == (rec.personId ?: "") }.flatMap { o ->
                runCatching { o.typed<HealthData>() }.getOrNull()?.medicines.orEmpty().filter { x -> x.name != m.name && (x.until == null || x.until!! >= now) }.map { it.name }
            }
            GuideForMedicine(m.name, othersOfPerson)
            // Where it came from.
            if (prescription != null || m.prescriptionId != null) {
                DetailSection(stringResource(R.string.md_prescribed)) {
                    prescription?.let { p ->
                        val pd = runCatching { p.typed<HealthData>() }.getOrDefault(HealthData())
                        InfoLine(stringResource(R.string.health_doctor), pd.doctorId?.let { cat.personById[it]?.name } ?: pd.doctor)
                        InfoLine(stringResource(R.string.life_date), (p.startAt ?: p.createdAt).let { f.date(it) })
                        InfoLine(stringResource(R.string.health_diagnosis), pd.diagnosis)
                        if (p.id != rec.id) TextButton(onClick = { onOpenHealth(p.id) }) { Text(stringResource(R.string.md_open_prescription)) }
                    }
                }
            }
            if (rec.body.isNotBlank() && ownRecord) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
            if (ownRecord) RecordExtras(EntityTypes.RECORD, rec.id)
            if (s.active && m.until == null || (s.endDay != null && !LocalDate.now(zone).isAfter(s.endDay))) {
                TextButton(onClick = { stopping = true }) { Text(stringResource(R.string.md_stop), color = ext.expense) }
            }
            Disclaimer()
            Spacer(Modifier.height(24.dp))
        }
    }
    if (counting) {
        var v by rememberSaveable { mutableStateOf(m.stock?.let { Dose.amount(it).replace("½", ".5") }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { counting = false },
            title = { Text(stringResource(R.string.md_count)) },
            text = {
                Column {
                    Text(stringResource(R.string.md_count_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LiforaTextField(v, { v = com.lifora.core.common.MoneyInput.sanitize(it, 1) }, stringResource(R.string.med_stock), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal, decimals = 1)
                }
            },
            confirmButton = { TextButton(onClick = { v.toDoubleOrNull()?.let { vm.setStock(rec.id, m.name, it) }; counting = false }) { Text(stringResource(R.string.life_save)) } },
            dismissButton = { TextButton(onClick = { counting = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (buying) {
        val suggested = s.unitsStillNeeded?.let { need -> (need - (m.stock ?: 0.0)).coerceAtLeast(0.0) }?.takeIf { it > 0 }
            ?: MedCourse.slots(m).sumOf { it.second }.takeIf { it > 0 }?.let { it * 10 } ?: 10.0
        var q by rememberSaveable { mutableStateOf(Dose.amount(kotlin.math.ceil(suggested)).replace("½", ".5")) }
        AlertDialog(
            onDismissRequest = { buying = false },
            title = { Text(stringResource(R.string.md_add_shopping)) },
            text = {
                Column {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    LiforaTextField(q, { q = com.lifora.core.common.MoneyInput.sanitize(it, 1) }, stringResource(R.string.md_quantity), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal, decimals = 1,
                        supporting = unit)
                }
            },
            confirmButton = { TextButton(onClick = { vm.addToShopping(rec.id, m.name, q.ifBlank { "1" } + (m.unit.ifBlank { null }?.let { " $it" } ?: "")); buying = false }) { Text(stringResource(R.string.life_add)) } },
            dismissButton = { TextButton(onClick = { buying = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (stopping) ConfirmDialog(stringResource(R.string.md_stop), stringResource(R.string.md_stop_msg), stringResource(R.string.md_stop), { vm.stopCourse(rec.id, m.name) }, { stopping = false })
}

/** The last weeks as small squares: green = all doses taken, amber = some, red = none, grey = nothing planned. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoseCalendar(days: List<Triple<LocalDate, Int, Int>>) {
    val ext = LiforaThemeExtras.colors
    val f = LocalAppFormatter.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { (day, got, planned) ->
            val c = when {
                planned == 0 -> MaterialTheme.colorScheme.surfaceVariant
                got >= planned -> ext.income
                got > 0 -> Color(0xFFF59E0B)
                day == LocalDate.now() -> MaterialTheme.colorScheme.outlineVariant
                else -> ext.expense
            }
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(c.copy(alpha = if (planned == 0) 0.6f else 0.85f)), contentAlignment = Alignment.Center) {
                Text(f.digits(day.dayOfMonth.toString()), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VisitContent(
    rec: Record,
    d: HealthData,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenHealth: (String) -> Unit,
    onOpenMedicine: (String, String) -> Unit,
    onNewLinked: (String, String, HealthType) -> Unit,
    vm: RecordDetailViewModel,
) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    // Medicines and tests made from this prescription (each its own record), plus any kept inside it (older records).
    val linked = health.filter { it.id != rec.id }.mapNotNull { r ->
        val hd = runCatching { r.typed<HealthData>() }.getOrNull() ?: return@mapNotNull null
        val from = hd.prescriptionId == rec.id || hd.medicines.any { it.prescriptionId == rec.id }
        if (from) r to hd else null
    }
    val linkedMeds = linked.filter { HealthTypes.of(it.second) == HealthType.MEDICINE }
    val linkedTests = linked.filter { HealthTypes.of(it.second) == HealthType.TEST }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(rec.title.ifBlank { stringResource(R.string.hh_prescription) }, personName(rec, cat), onBack, { onEdit(rec.id) }, vm::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text("🩺 " + rec.title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                InfoLine(stringResource(R.string.md_for), personName(rec, cat))
                InfoLine(stringResource(R.string.life_date), f.date(rec.startAt ?: rec.createdAt))
                InfoLine(stringResource(R.string.health_doctor), d.doctorId?.let { cat.personById[it]?.name } ?: d.doctor)
                InfoLine(stringResource(R.string.health_hospital), d.hospital)
                d.nextVisitAt?.let { InfoLine(stringResource(R.string.hp_next_visit), f.date(it), if (it < today) ext.expense else MaterialTheme.colorScheme.primary) }
            }
            if (d.symptoms.isNotBlank() || d.diagnosis.isNotBlank() || d.outcome.isNotBlank()) {
                DetailSection(stringResource(R.string.hp_problem)) {
                    InfoLine(stringResource(R.string.health_symptoms), d.symptoms)
                    InfoLine(stringResource(R.string.health_diagnosis), d.diagnosis)
                    InfoLine(stringResource(R.string.health_outcome), d.outcome)
                }
            }
            DetailSection(stringResource(R.string.health_medicines)) {
                if (linkedMeds.isEmpty() && d.medicines.isEmpty()) Text(stringResource(R.string.hp_no_meds), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                linkedMeds.forEach { (r, hd) -> hd.medicines.firstOrNull()?.let { m -> MedLine(m, f) { onOpenHealth(r.id) } } }
                d.medicines.forEach { m -> MedLine(m, f) { onOpenMedicine(rec.id, m.name) } }
                TextButton(onClick = { onNewLinked(rec.id, rec.personId.orEmpty(), HealthType.MEDICINE) }) { Text("+ " + stringResource(R.string.health_add_medicine)) }
            }
            DetailSection(stringResource(R.string.health_tests)) {
                if (linkedTests.isEmpty() && d.tests.isEmpty()) Text(stringResource(R.string.hp_no_tests), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                linkedTests.forEach { (r, hd) ->
                    hd.tests.firstOrNull()?.let { t ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("🧪 " + t.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(if (t.done) t.result.ifBlank { "✓" } else stringResource(R.string.ht_pending), style = MaterialTheme.typography.labelMedium,
                                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFF59E0B))
                            TextButton(onClick = { onOpenHealth(r.id) }) { Text(stringResource(R.string.dt_open)) }
                        }
                    }
                }
                d.tests.forEach { t -> InfoLine("🧪 " + t.name, t.result.ifBlank { "—" }) }
                TextButton(onClick = { onNewLinked(rec.id, rec.personId.orEmpty(), HealthType.TEST) }) { Text("+ " + stringResource(R.string.health_add_test)) }
            }
            if (d.vaccines.isNotEmpty()) DetailSection(stringResource(R.string.health_vaccines)) {
                d.vaccines.forEach { v -> InfoLine("💉 " + v.name, listOfNotNull(v.givenAt?.let { f.date(it) }, v.nextDueAt?.let { "→ " + f.date(it) }).joinToString(" ")) }
            }
            if (rec.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
            RecordExtras(EntityTypes.RECORD, rec.id)
            Disclaimer()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MedLine(m: Medicine, f: com.lifora.core.ui.AppFormatter, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("💊", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val freq = m.amounts.takeIf { it.isNotEmpty() }?.let { Dose.frequency(it) } ?: m.frequency
            Text(f.digits(listOf(m.dose, freq, m.days).filter { it.isNotBlank() }.joinToString(" · ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onOpen) { Text(stringResource(R.string.dt_open)) }
    }
}

@Composable
private fun TestContent(rec: Record, d: HealthData, onBack: () -> Unit, onEdit: (String) -> Unit, onOpenHealth: (String) -> Unit, vm: RecordDetailViewModel) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val t = d.tests.firstOrNull() ?: com.lifora.core.model.records.LabTest(rec.title)
    val same = remember(health, t.name, rec.personId) {
        health.filter { it.id != rec.id && (it.personId ?: "") == (rec.personId ?: "") }.flatMap { r ->
            runCatching { r.typed<HealthData>() }.getOrDefault(HealthData()).tests.filter { it.name.equals(t.name, true) && it.done }.map { (it.date ?: r.startAt ?: r.createdAt) to it }
        }.sortedByDescending { it.first }
    }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(t.name.ifBlank { rec.title }, personName(rec, cat), onBack, { onEdit(rec.id) }, vm::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🧪", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.name.ifBlank { rec.title }, style = MaterialTheme.typography.titleLarge)
                        Text(if (t.done) t.result.ifBlank { "—" } + (t.unit.takeIf { it.isNotBlank() }?.let { " $it" } ?: "") else stringResource(R.string.ht_pending),
                            style = MaterialTheme.typography.headlineSmall, color = if (t.done) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B))
                    }
                }
                InfoLine(stringResource(R.string.ht_range), t.range)
                InfoLine(stringResource(R.string.md_for), personName(rec, cat))
                InfoLine(stringResource(R.string.life_date), (t.date ?: rec.startAt ?: rec.createdAt).let { f.date(it) })
                InfoLine(stringResource(R.string.ht_lab), t.lab)
            }
            d.prescriptionId?.let { p -> health.firstOrNull { it.id == p } }?.let { p ->
                DetailSection(stringResource(R.string.md_prescribed)) {
                    InfoLine(stringResource(R.string.health_doctor), runCatching { p.typed<HealthData>() }.getOrNull()?.let { pd -> pd.doctorId?.let { cat.personById[it]?.name } ?: pd.doctor })
                    TextButton(onClick = { onOpenHealth(p.id) }) { Text(stringResource(R.string.md_open_prescription)) }
                }
            }
            if (same.isNotEmpty()) DetailSection(stringResource(R.string.ht_before)) {
                same.take(8).forEach { (at, o) -> InfoLine(f.date(at), o.result + (o.unit.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")) }
            }
            if (rec.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
            RecordExtras(EntityTypes.RECORD, rec.id)
            Disclaimer()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun VaccineContent(rec: Record, d: HealthData, onBack: () -> Unit, onEdit: (String) -> Unit, vm: RecordDetailViewModel) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val v = d.vaccines.firstOrNull() ?: com.lifora.core.model.records.Vaccine(rec.title)
    val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(v.name.ifBlank { rec.title }, personName(rec, cat), onBack, { onEdit(rec.id) }, vm::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text("💉 " + v.name.ifBlank { rec.title }, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                InfoLine(stringResource(R.string.md_for), personName(rec, cat))
                if (v.dose > 0) InfoLine(stringResource(R.string.hv_dose), f.number(v.dose.toLong()))
                InfoLine(stringResource(R.string.health_vaccine_given), v.givenAt?.let { f.date(it) })
                InfoLine(stringResource(R.string.hv_place), v.place)
                v.nextDueAt?.let { InfoLine(stringResource(R.string.health_vaccine_next), f.date(it), if (it < today) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.primary) }
            }
            if (rec.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
            RecordExtras(EntityTypes.RECORD, rec.id)
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------ Documents and valuables

@Composable
fun RecordDetailScreen(onBack: () -> Unit, onEdit: (String, String) -> Unit, viewModel: RecordDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    // Documents have their own page, behind the Vault's lock.
    if (rec.kind == RecordKind.DOCUMENT) {
        DocumentDetail(rec, onBack, onEdit = { onEdit(rec.id, rec.kind.name) }, onDelete = viewModel::delete)
        return
    }
    if (rec.kind == RecordKind.GUIDE) {
        GuideEntryDetail(rec, onBack, onEdit = { onEdit(rec.id, rec.kind.name) }, onDelete = viewModel::delete)
        return
    }
    val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val ext = LiforaThemeExtras.colors
    var showNumber by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(rec.title, null, onBack, { onEdit(rec.id, rec.kind.name) }, viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (rec.kind) {
                RecordKind.DOCUMENT -> {
                    val d = runCatching { rec.typed<DocumentData>() }.getOrDefault(DocumentData())
                    GlassCard(Modifier.fillMaxWidth(), strong = true) {
                        Text("📄 " + rec.title, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        InfoLine(stringResource(R.string.doc_type), stringResource(docTypeLabel(d.docType.ifEmpty { "OTHER" })))
                        if (d.number.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { InfoLine(stringResource(R.string.dt_number), if (showNumber) d.number else "•••• " + d.number.takeLast(3)) }
                                TextButton(onClick = { showNumber = !showNumber }) { Text(stringResource(R.string.doc_show_number)) }
                            }
                        }
                        InfoLine(stringResource(R.string.doc_issued), d.issuedAt?.let { f.date(it) })
                        rec.dueAt?.let { InfoLine(stringResource(R.string.doc_expires), f.date(it), if (it < today) ext.expense else MaterialTheme.colorScheme.onSurface) }
                        rec.dueAt?.let { e ->
                            val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), e.localDate())
                            Text(if (days < 0) stringResource(R.string.dt_expired) else stringResource(R.string.dt_days_left, f.number(days)),
                                color = if (days < d.remindDays) ext.expense else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    RenewalChecklist(rec.id, d.docType)
                }
                RecordKind.ASSET -> {
                    val d = runCatching { rec.typed<AssetData>() }.getOrDefault(AssetData())
                    GlassCard(Modifier.fillMaxWidth(), strong = true) {
                        Text("💎 " + rec.title, style = MaterialTheme.typography.titleLarge)
                        rec.amountMinor?.let { Text(f.money(it), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) }
                        Spacer(Modifier.height(6.dp))
                        InfoLine(stringResource(R.string.asset_bought), d.purchasedAt?.let { f.date(it) })
                        InfoLine(stringResource(R.string.asset_paid), d.purchasePriceMinor?.let { f.money(it) })
                        InfoLine(stringResource(R.string.asset_shop), d.shop)
                        InfoLine(stringResource(R.string.asset_serial), d.serial)
                        rec.dueAt?.let { InfoLine(stringResource(R.string.asset_warranty), f.date(it), if (it < today) ext.expense else MaterialTheme.colorScheme.onSurface) }
                    }
                }
                else -> GlassCard(Modifier.fillMaxWidth(), strong = true) { Text(rec.title, style = MaterialTheme.typography.titleLarge) }
            }
            if (rec.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
            if (rec.tags.isNotEmpty()) Text(rec.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            RecordExtras(EntityTypes.RECORD, rec.id)
            Spacer(Modifier.height(24.dp))
        }
    }
}
