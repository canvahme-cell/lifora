package com.lifora.feature.life

import com.lifora.core.ui.time12
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Feedback
import com.lifora.core.common.FeedbackKind
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.model.records.Dua
import com.lifora.core.model.records.DuaGroups
import com.lifora.core.model.records.DuaLibrary
import com.lifora.core.model.records.HabitData
import com.lifora.core.model.records.HabitDay
import com.lifora.core.model.records.HabitMath
import com.lifora.core.model.records.HabitSchedule
import com.lifora.core.model.records.HabitType
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordJson
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.ClockDialog
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

data class HabitRow(
    val habit: Record,
    val data: HabitData,
    val days: Set<Long>,
    val streak: Int,
    val best: Int,
    val score: Float,
    val weeks: List<Int>,
)

@HiltViewModel
class HabitsViewModel @Inject constructor(private val records: RecordRepository, private val habits: HabitRepository) : ViewModel() {
    val today: Long = habits.today()
    val rows: StateFlow<List<HabitRow>> = combine(records.observeKind(RecordKind.HABIT), habits.checks()) { list, checks ->
        list.map { h ->
            val data = runCatching { h.typed<HabitData>() }.getOrDefault(HabitData())
            val days = checks[h.id].orEmpty()
            HabitRow(h, data, days, HabitMath.streak(days, today, data), HabitMath.best(days, data), HabitMath.score(days, today, data, since = java.time.Instant.ofEpochMilli(h.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()), HabitMath.perWeek(days, today))
        }.sortedWith(compareBy({ it.data.group.ifBlank { "￿" } }, { it.habit.title }))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun toggle(id: String, day: Long = today) = viewModelScope.launch {
        val was = habits.isDone(id, day)
        habits.toggle(id, day)
        records.onTimedChange?.invoke()
        if (!was) Feedback.show(FeedbackKind.DONE, UiR.string.fb_done, records.get(id)?.title.orEmpty())
    }

    /** Saves how far the counter or timer got today; reaching the target ticks the day. */
    fun setCount(id: String, day: Long, count: Int) = viewModelScope.launch {
        val r = records.get(id) ?: return@launch
        val d = runCatching { r.typed<HabitData>() }.getOrDefault(HabitData())
        val next = d.withDay(day, d.dayLog(day).copy(count = count.coerceAtLeast(0)))
        records.save(r.copy(data = RecordJson.encodeToString(HabitData.serializer(), next)), keepVersion = false)
        val goal = if (d.type == HabitType.TIMER) d.target * 60 else d.target
        val done = habits.isDone(id, day)
        if (count >= goal && !done) {
            habits.toggle(id, day)
            records.onTimedChange?.invoke()
            Feedback.show(FeedbackKind.DONE, UiR.string.fb_done, r.title)
        } else if (count < goal && done && d.dayLog(day).count >= goal) {
            // Counted back below the target (a day ticked by hand stays ticked).
            habits.toggle(id, day)
        }
    }

    fun setDay(id: String, day: Long, f: (HabitDay) -> HabitDay) = viewModelScope.launch {
        val r = records.get(id) ?: return@launch
        val d = runCatching { r.typed<HabitData>() }.getOrDefault(HabitData())
        val next = d.withDay(day, f(d.dayLog(day)))
        records.save(r.copy(data = RecordJson.encodeToString(HabitData.serializer(), next)), keepVersion = false)
        records.onTimedChange?.invoke()
    }

    fun save(existing: Record?, title: String, data: HabitData) = viewModelScope.launch {
        val base = existing ?: Record(id = "", kind = RecordKind.HABIT)
        // Keep the day log the editor didn't see change.
        val old = existing?.let { runCatching { it.typed<HabitData>() }.getOrNull() }
        val merged = data.copy(log = old?.log ?: data.log, remindTime = data.reminders.firstOrNull().orEmpty())
        records.save(base.copy(title = title, data = RecordJson.encodeToString(HabitData.serializer(), merged)))
        Feedback.show(if (existing == null) FeedbackKind.CREATED else FeedbackKind.SAVED, if (existing == null) UiR.string.fb_created else UiR.string.fb_saved, title)
    }

    /** Adds a ready-made habit (water, walking, Quran…). */
    fun fromTemplate(t: HabitTemplate, bn: Boolean) = viewModelScope.launch {
        val title = if (bn) t.bn else t.en
        val g = if (bn) t.groupBn else t.groupEn
        records.save(Record(id = "", kind = RecordKind.HABIT, title = title, data = RecordJson.encodeToString(HabitData.serializer(), t.data.copy(icon = t.icon, group = g, remindTime = t.data.reminders.firstOrNull().orEmpty(), unit = if (bn) t.data.unit else mapOf("গ্লাস" to "glasses", "পৃষ্ঠা" to "pages")[t.data.unit] ?: t.data.unit))))
        Feedback.show(FeedbackKind.CREATED, UiR.string.fb_created, title)
    }

    /** Makes a counting habit from a dua or zikr in the library. */
    fun fromDua(d: Dua, bn: Boolean) = viewModelScope.launch {
        val data = HabitData(
            type = if (d.total > 1) HabitType.COUNT else HabitType.CHECK, target = d.total.coerceAtLeast(1), duaId = d.id,
            group = groupName(d.group, bn), icon = "📿", reminders = d.times, remindTime = d.times.firstOrNull().orEmpty(), color = 0xFF0EA5E9,
        )
        val title = if (bn) d.titleBn else d.titleEn
        records.save(Record(id = "", kind = RecordKind.HABIT, title = title, data = RecordJson.encodeToString(HabitData.serializer(), data)))
        Feedback.show(FeedbackKind.CREATED, UiR.string.fb_created, title)
    }

    fun delete(id: String) = viewModelScope.launch {
        val title = records.get(id)?.title.orEmpty()
        records.moveToTrash(id)
        Feedback.show(FeedbackKind.DELETED, UiR.string.fb_trashed, title, actionRes = UiR.string.fb_undo, action = Feedback.later { records.restore(id) })
    }
}

/** A ready-made habit with sensible settings; one tap adds it. */
data class HabitTemplate(val icon: String, val bn: String, val en: String, val groupBn: String, val groupEn: String, val data: HabitData)

internal val HABIT_TEMPLATES = listOf(
    HabitTemplate("💧", "পানি পান (৮ গ্লাস)", "Drink water (8 glasses)", "স্বাস্থ্য", "Health", HabitData(type = HabitType.COUNT, target = 8, unit = "গ্লাস", reminders = listOf("10:00", "14:00", "18:00"), color = 0xFF0EA5E9)),
    HabitTemplate("🚶", "হাঁটা ৩০ মিনিট", "Walk 30 minutes", "স্বাস্থ্য", "Health", HabitData(type = HabitType.TIMER, target = 30, reminders = listOf("17:30"), color = 0xFF10B981)),
    HabitTemplate("📖", "কুরআন তিলাওয়াত ১০ মিনিট", "Read Quran 10 minutes", "ইবাদত", "Worship", HabitData(type = HabitType.TIMER, target = 10, reminders = listOf("06:00"), color = 0xFF0F766E)),
    HabitTemplate("🌙", "রাত ১১টার আগে ঘুম", "Sleep before 11 pm", "স্বাস্থ্য", "Health", HabitData(reminders = listOf("22:30"), color = 0xFF6366F1)),
    HabitTemplate("🏋️", "ব্যায়াম (সপ্তাহে ৩ দিন)", "Exercise (3 days a week)", "স্বাস্থ্য", "Health", HabitData(schedule = HabitSchedule.WEEKLY, perWeek = 3, reminders = listOf("07:00"), color = 0xFFF59E0B)),
    HabitTemplate("📚", "বই পড়া (১০ পৃষ্ঠা)", "Read 10 pages", "শেখা", "Learning", HabitData(type = HabitType.COUNT, target = 10, unit = "পৃষ্ঠা", reminders = listOf("21:00"), color = 0xFF8B5CF6)),
    HabitTemplate("💰", "আজ কিছু টাকা জমানো", "Save some money today", "টাকা", "Money", HabitData(reminders = listOf("20:00"), color = 0xFF16A34A)),
    HabitTemplate("🤲", "৩টি ভালো জিনিসের জন্য শুকরিয়া", "Gratitude: 3 good things", "মন", "Mind", HabitData(reminders = listOf("21:30"), color = 0xFFEC4899)),
    HabitTemplate("📵", "ঘুম থেকে উঠে ১ ঘণ্টা ফোন নয়", "No phone for the first hour", "মন", "Mind", HabitData(color = 0xFF64748B)),
    HabitTemplate("🚭", "ধূমপান নয়", "No smoking", "স্বাস্থ্য", "Health", HabitData(color = 0xFFEF4444)),
)

internal fun groupName(g: String, bn: Boolean): String = when (g) {
    DuaGroups.MORNING_EVENING -> if (bn) "সকাল-সন্ধ্যার জিকির" else "Morning & evening"
    DuaGroups.SALAH -> if (bn) "সালাতের পর" else "After salah"
    DuaGroups.SLEEP -> if (bn) "ঘুম" else "Sleep"
    DuaGroups.DAILY -> if (bn) "প্রতিদিনের জিকির" else "Daily zikr"
    DuaGroups.FOOD -> if (bn) "খাওয়া" else "Food"
    DuaGroups.HOME -> if (bn) "ঘর ও দৈনন্দিন" else "Home & daily life"
    DuaGroups.MOSQUE -> if (bn) "মসজিদ" else "Mosque"
    DuaGroups.TRAVEL -> if (bn) "সফর" else "Travel"
    else -> g
}

@Composable
private fun isBangla(): Boolean = LocalConfiguration.current.locales[0].language == "bn"

private fun vibrate(context: Context, ms: Long) {
    runCatching {
        @Suppress("DEPRECATION")
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(onBack: () -> Unit, viewModel: HabitsViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var showing by rememberSaveable { mutableStateOf<String?>(null) }
    var counting by rememberSaveable { mutableStateOf<String?>(null) }
    var library by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf("") }
    val f = LocalAppFormatter.current
    val groups = rows.map { it.data.group }.filter { it.isNotBlank() }.distinct()
    val shown = rows.filter { group.isEmpty() || it.data.group == group }
    val today = viewModel.today
    val due = rows.filter { it.data.dueOn(today) && !it.data.dayLog(today).skipped }
    val doneToday = due.count { today in it.days }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                LiforaTopBar(stringResource(R.string.habits_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
                    val reportCtx = LocalContext.current
                    val reportTitle = stringResource(R.string.hb_report_title)
                    if (rows.isNotEmpty()) ActionIcon(Icons.Outlined.Share, stringResource(R.string.hb_report), {
                        runCatching { reportCtx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, monthReport(rows, today, reportTitle, f)), null)) }
                    })
                    ActionIcon(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.hb_library), { library = true })
                }
            }
            if (due.isNotEmpty()) item {
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ring(doneToday.toFloat() / due.size, Color(0xFF10B981), Modifier.size(54.dp)) {
                            Text(f.number(doneToday.toLong()) + "/" + f.number(due.size.toLong()), style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.hb_today), style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (doneToday == due.size) stringResource(R.string.hb_all_done) else stringResource(R.string.hb_left, f.number((due.size - doneToday).toLong())),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (groups.isNotEmpty()) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(group.isEmpty(), { group = "" }, label = { Text(stringResource(R.string.hb_all)) })
                    groups.forEach { g -> FilterChip(group == g, { group = if (group == g) "" else g }, label = { Text(g) }) }
                }
            }
            if (rows.isEmpty()) item {
                EmptyState(Icons.Outlined.LocalFireDepartment, stringResource(R.string.habits_title), stringResource(R.string.habits_empty))
                TextButton(onClick = { library = true }, modifier = Modifier.fillMaxWidth()) { Text("📿 " + stringResource(R.string.hb_library)) }
            }
            // Ready-made habits not added yet: one tap each.
            val have = rows.map { it.habit.title }.toSet()
            item(key = "templates") {
                val bn = isBangla()
                val left = HABIT_TEMPLATES.filter { (if (bn) it.bn else it.en) !in have }
                if (left.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("✨ " + stringResource(R.string.hb_templates), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            left.forEach { t -> FilterChip(false, { viewModel.fromTemplate(t, bn) }, label = { Text(t.icon + " " + (if (bn) t.bn else t.en)) }) }
                        }
                    }
                }
            }
            var lastGroup: String? = null
            shown.forEach { r ->
                if (group.isEmpty() && r.data.group != lastGroup && groups.isNotEmpty()) {
                    val g = r.data.group
                    item(key = "g-$g") { SectionHeader(g.ifBlank { stringResource(R.string.hb_other) }) }
                }
                lastGroup = r.data.group
                item(key = r.habit.id) {
                    HabitCard(r, today, onOpen = { showing = r.habit.id }, onTap = {
                        when (r.data.type) {
                            HabitType.CHECK -> viewModel.toggle(r.habit.id)
                            else -> counting = r.habit.id
                        }
                    })
                }
            }
        }
        GradientButton(stringResource(R.string.habits_new), { editing = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    showing?.let { id ->
        rows.firstOrNull { it.habit.id == id }?.let { r ->
            HabitDetailSheet(r, today, viewModel, onEdit = { showing = null; editing = id }, onCount = { showing = null; counting = id }, onDismiss = { showing = null })
        } ?: run { showing = null }
    }
    editing?.let { id -> HabitEditor(rows.firstOrNull { it.habit.id == id }, groups, viewModel) { editing = null } }
    counting?.let { id ->
        rows.firstOrNull { it.habit.id == id }?.let { r -> HabitCounter(r, today, viewModel) { counting = null } } ?: run { counting = null }
    }
    if (library) DuaLibraryDialog(onMake = { d, bn -> viewModel.fromDua(d, bn) }, onDismiss = { library = false })
}

@Composable
private fun HabitCard(r: HabitRow, today: Long, onOpen: () -> Unit, onTap: () -> Unit) {
    val f = LocalAppFormatter.current
    val color = Color(r.data.color)
    val done = today in r.days
    val log = r.data.dayLog(today)
    val due = r.data.dueOn(today)
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (r.data.icon.isNotBlank()) {
                Text(r.data.icon, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(r.habit.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.habits_stats, f.number(r.streak.toLong()), f.number(r.best.toLong()), f.number((r.score * 100).toLong())),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val sub = listOfNotNull(
                    when (r.data.type) {
                        HabitType.COUNT -> f.number(log.count.toLong()) + "/" + f.number(r.data.target.toLong()) + " " + r.data.unit.ifBlank { stringResource(R.string.hb_times) }
                        HabitType.TIMER -> f.digits("%d:%02d".format(log.count / 60, log.count % 60)) + " / " + f.number(r.data.target.toLong()) + " " + stringResource(R.string.hb_min)
                        else -> null
                    },
                    stringResource(R.string.hb_skipped).takeIf { log.skipped },
                    stringResource(R.string.hb_rest_day).takeIf { !due },
                    r.data.times().takeIf { it.isNotEmpty() }?.joinToString(" · ") { "⏰ " + f.digits(it) },
                ).joinToString("  ·  ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = color)
            }
            val doneLabel = stringResource(R.string.habits_done_today)
            val goal = if (r.data.type == HabitType.TIMER) r.data.target * 60 else r.data.target
            val progress = if (done) 1f else if (r.data.type == HabitType.CHECK) 0f else (log.count.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)
            Box(
                Modifier.size(50.dp).clip(CircleShape).clickable(onClick = onTap)
                    .semantics { contentDescription = doneLabel; stateDescription = if (done) "✓" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Ring(progress, color, Modifier.fillMaxSize(), stroke = 5f) {
                    when {
                        done -> Box(Modifier.size(38.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, tint = Color.White) }
                        r.data.type == HabitType.COUNT -> Text("＋", style = MaterialTheme.typography.titleLarge, color = color)
                        r.data.type == HabitType.TIMER -> Text("▶", style = MaterialTheme.typography.titleMedium, color = color)
                        else -> Unit
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HeatMap(r.days, today, color, r.data, weeks = 18)
    }
}

/** A progress ring with something in the middle. */
@Composable
private fun Ring(progress: Float, color: Color, modifier: Modifier, stroke: Float = 7f, content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.dp.toPx()
            val d = size.minDimension - s
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            drawArc(color.copy(alpha = 0.15f), 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
            drawArc(Brush.sweepGradient(listOf(color, color.copy(alpha = 0.7f), color)), -90f, 360f * progress, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Days as a grid (columns are weeks, Saturday on top); days off the plan are faint, skipped days striped grey. */
@Composable
private fun HeatMap(days: Set<Long>, today: Long, color: Color, data: HabitData, weeks: Int, onToggle: ((Long) -> Unit)? = null) {
    val todayDate = LocalDate.ofEpochDay(today)
    val offset = (todayDate.dayOfWeek.value + 1) % 7 // Saturday = 0
    val start = today - offset - (weeks - 1) * 7
    val skip = data.skipped()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (0 until weeks).forEach { w ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (0 until 7).forEach { d ->
                    val day = start + w * 7 + d
                    val future = day > today
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(2.dp))
                            .background(
                                when {
                                    future -> Color.Transparent
                                    day in days -> color
                                    day in skip -> Color.Gray.copy(alpha = 0.35f)
                                    !data.dueOn(day) -> color.copy(alpha = 0.04f)
                                    else -> color.copy(alpha = 0.12f)
                                },
                            )
                            .then(if (!future && onToggle != null) Modifier.clickable { onToggle(day) } else Modifier),
                    )
                }
            }
        }
    }
}

@Composable
private fun HabitDetailSheet(r: HabitRow, today: Long, vm: HabitsViewModel, onEdit: () -> Unit, onCount: () -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    val color = Color(r.data.color)
    val log = r.data.dayLog(today)
    var note by remember(r.habit.id) { mutableStateOf(log.note) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text((r.data.icon.takeIf { it.isNotBlank() }?.plus(" ") ?: "") + r.habit.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("🔥", f.number(r.streak.toLong()), stringResource(R.string.hb_streak), Modifier.weight(1f))
                    Stat("🏆", f.number(r.best.toLong()), stringResource(R.string.hb_best), Modifier.weight(1f))
                    Stat("📈", f.number((r.score * 100).toLong()) + "%", stringResource(R.string.hb_score), Modifier.weight(1f))
                    Stat("✅", f.number(r.days.size.toLong()), stringResource(R.string.hb_total), Modifier.weight(1f))
                }
                Text(stringResource(R.string.hb_weeks), style = MaterialTheme.typography.labelLarge)
                val max = maxOf(r.data.weekTarget(), r.weeks.maxOrNull() ?: 1).coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    r.weeks.forEach { n ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(f.number(n.toLong()), style = MaterialTheme.typography.labelSmall)
                            Box(
                                Modifier.fillMaxWidth().height((50f * n / max).coerceAtLeast(3f).dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(if (n >= r.data.weekTarget()) color else color.copy(alpha = 0.45f)),
                            )
                        }
                    }
                }
                Text(stringResource(R.string.hb_year), style = MaterialTheme.typography.labelLarge)
                HeatMap(r.days, today, color, r.data, weeks = 53) { day -> vm.toggle(r.habit.id, day) }
                Text(stringResource(R.string.hb_tap_day), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LiforaTextField(note, { note = it }, stringResource(R.string.hb_note), singleLine = false)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { vm.setDay(r.habit.id, today) { it.copy(note = note.trim()) } }, enabled = note.trim() != log.note) { Text(stringResource(R.string.hb_save_note)) }
                    TextButton(onClick = { vm.setDay(r.habit.id, today) { it.copy(skipped = !it.skipped) } }) {
                        Text(stringResource(if (log.skipped) R.string.hb_unskip else R.string.hb_skip))
                    }
                    if (r.data.type != HabitType.CHECK) TextButton(onClick = onCount) { Text(stringResource(R.string.hb_count_now)) }
                }
                val notes = r.data.log.entries.filter { it.value.note.isNotBlank() }.sortedByDescending { it.key.toLongOrNull() ?: 0 }.take(10)
                if (notes.isNotEmpty()) {
                    Text(stringResource(R.string.hb_notes), style = MaterialTheme.typography.labelLarge)
                    notes.forEach { (k, v) ->
                        val d = k.toLongOrNull() ?: return@forEach
                        Text(f.date(LocalDate.ofEpochDay(d).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) + " — " + v.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
                r.data.duaId.takeIf { it.isNotBlank() }?.let { DuaLibrary.byId(it) }?.let { d -> DuaBody(d, isBangla()) }
                TextButton(onClick = { vm.delete(r.habit.id); onDismiss() }) { Text(stringResource(R.string.life_delete), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onEdit) { Text(stringResource(R.string.habits_edit)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}

@Composable
private fun Stat(icon: String, value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitEditor(row: HabitRow?, groups: List<String>, vm: HabitsViewModel, onDismiss: () -> Unit) {
    val key = row?.habit?.id ?: "new"
    val d = row?.data ?: HabitData()
    var title by rememberSaveable(key) { mutableStateOf(row?.habit?.title.orEmpty()) }
    var icon by rememberSaveable(key) { mutableStateOf(d.icon) }
    var type by rememberSaveable(key) { mutableStateOf(d.type) }
    var target by rememberSaveable(key) { mutableStateOf(d.target.takeIf { it > 1 || d.type != HabitType.CHECK }?.toString() ?: "") }
    var unit by rememberSaveable(key) { mutableStateOf(d.unit) }
    var schedule by rememberSaveable(key) { mutableStateOf(d.schedule) }
    val days = remember(key) { mutableStateListOf<Int>().apply { addAll(d.days) } }
    var perWeek by rememberSaveable(key) { mutableIntStateOf(d.perWeek.coerceIn(1, 7)) }
    val times = remember(key) { mutableStateListOf<String>().apply { addAll(d.times()) } }
    var group by rememberSaveable(key) { mutableStateOf(d.group) }
    var color by rememberSaveable(key) { mutableLongStateOf(d.color) }
    var vibrate by rememberSaveable(key) { mutableStateOf(d.vibrate) }
    var addTime by remember { mutableStateOf(false) }
    val f = LocalAppFormatter.current
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (row == null) R.string.habits_new else R.string.habits_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(icon, { icon = it.take(2) }, stringResource(R.string.hb_icon), modifier = Modifier.width(84.dp))
                    LiforaTextField(title, { title = it }, stringResource(R.string.habits_name), modifier = Modifier.weight(1f))
                }
                Text(stringResource(R.string.hb_type), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(HabitType.CHECK to R.string.hb_type_check, HabitType.COUNT to R.string.hb_type_count, HabitType.TIMER to R.string.hb_type_timer).forEach { (k, l) ->
                        FilterChip(type == k, { type = k }, label = { Text(stringResource(l)) })
                    }
                }
                if (type != HabitType.CHECK) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(target, { target = it.filter(Char::isDigit).take(5) }, stringResource(if (type == HabitType.TIMER) R.string.hb_minutes else R.string.hb_target), modifier = Modifier.weight(1f), keyboardType = KeyboardType.Number)
                    if (type == HabitType.COUNT) LiforaTextField(unit, { unit = it }, stringResource(R.string.hb_unit), modifier = Modifier.weight(1f))
                }
                Text(stringResource(R.string.hb_when), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(HabitSchedule.DAILY to R.string.hb_daily, HabitSchedule.DAYS to R.string.hb_days, HabitSchedule.WEEKLY to R.string.hb_weekly).forEach { (k, l) ->
                        FilterChip(schedule == k, { schedule = k }, label = { Text(stringResource(l)) })
                    }
                }
                if (schedule == HabitSchedule.DAYS) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(6, 7, 1, 2, 3, 4, 5).forEach { wd ->
                        val name = java.time.DayOfWeek.of(wd).getDisplayName(TextStyle.SHORT, LocalConfiguration.current.locales[0])
                        FilterChip(wd in days, { if (wd in days) days.remove(wd) else days.add(wd) }, label = { Text(name) })
                    }
                }
                if (schedule == HabitSchedule.WEEKLY) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.habits_per_week), modifier = Modifier.weight(1f))
                    TextButton(onClick = { perWeek = (perWeek - 1).coerceAtLeast(1) }) { Text("－") }
                    Text(f.number(perWeek.toLong()), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { perWeek = (perWeek + 1).coerceAtMost(7) }) { Text("＋") }
                }
                Text(stringResource(R.string.hb_reminders), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    times.sorted().forEach { t -> FilterChip(true, { times.remove(t) }, label = { Text("⏰ " + with(f) { time12(t) } + "  ✕") }) }
                    FilterChip(false, { addTime = true }, label = { Text("＋ " + stringResource(R.string.hb_add_time)) })
                }
                LiforaTextField(group, { group = it }, stringResource(R.string.hb_group))
                if (groups.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g -> FilterChip(group == g, { group = g }, label = { Text(g) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0xFF10B981, 0xFF6366F1, 0xFFF59E0B, 0xFFEC4899, 0xFF0EA5E9, 0xFFEF4444, 0xFF8B5CF6).forEach { c ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(Color(c))
                                .then(if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = c },
                        )
                    }
                }
                if (type != HabitType.CHECK) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hb_vibrate), modifier = Modifier.weight(1f))
                    Switch(vibrate, { vibrate = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val t = target.toIntOrNull()?.coerceAtLeast(1) ?: if (type == HabitType.TIMER) 10 else if (type == HabitType.COUNT) 33 else 1
                vm.save(
                    row?.habit, title.trim(),
                    d.copy(
                        type = type, target = if (type == HabitType.CHECK) 1 else t, unit = unit.trim(), schedule = schedule, days = days.sorted(), perWeek = if (schedule == HabitSchedule.WEEKLY) perWeek else 7,
                        reminders = times.sorted(), group = group.trim(), color = color, icon = icon.trim(), vibrate = vibrate,
                    ),
                )
                onDismiss()
            }, enabled = title.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
    if (addTime) ClockDialog(stringResource(R.string.hb_add_time), LocalTime.of(21, 0), onPick = { t ->
        val s = "%02d:%02d".format(t.hour, t.minute)
        if (s !in times) times.add(s)
        addTime = false
    }, onDismiss = { addTime = false })
}

/**
 * Full-screen counter: tap anywhere to count (a short buzz each time, a long one at each part's end and at the target);
 * a dua from the library shows its Arabic, how to say it and the meaning of the part being said. Timer habits run a
 * stopwatch instead. Progress is kept when closed.
 */
@Composable
private fun HabitCounter(r: HabitRow, today: Long, vm: HabitsViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val color = Color(r.data.color)
    val timer = r.data.type == HabitType.TIMER
    val goal = (if (timer) r.data.target * 60 else r.data.target).coerceAtLeast(1)
    val start = remember(r.habit.id) { r.data.dayLog(today).count }
    var count by remember(r.habit.id) { mutableIntStateOf(start) }
    var running by remember { mutableStateOf(false) }
    val dua = r.data.duaId.takeIf { it.isNotBlank() }?.let { DuaLibrary.byId(it) }
    val bn = isBangla()
    fun close() { if (count != start) vm.setCount(r.habit.id, today, count); onDismiss() }
    LaunchedEffect(running) {
        while (running) {
            delay(1000)
            count++
            if (count == goal) { if (r.data.vibrate) vibrate(context, 600); vm.setCount(r.habit.id, today, count) }
        }
    }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(color.copy(alpha = 0.95f), Color(0xFF0F172A))))
                .clickable(remember { MutableInteractionSource() }, null, enabled = !timer) {
                    count++
                    if (r.data.vibrate) {
                        val stepEnd = dua?.let { d -> var acc = 0; d.steps.any { s -> acc += s.count; acc == count } } ?: false
                        vibrate(context, if (count == goal) 600 else if (stepEnd) 250 else 25)
                    }
                    if (count == goal) vm.setCount(r.habit.id, today, count)
                },
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.habit.title, style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_back), { close() }, tint = Color.White)
                }
                Spacer(Modifier.height(16.dp))
                Ring((count.toFloat() / goal).coerceIn(0f, 1f), Color.White, Modifier.size(230.dp), stroke = 12f) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (timer) f.digits("%d:%02d".format(count / 60, count % 60)) else f.number(count.toLong()),
                            color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "/ " + (if (timer) f.number(r.data.target.toLong()) + " " + stringResource(R.string.hb_min) else f.number(goal.toLong())),
                            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium,
                        )
                        if (count >= goal) Text("✅ " + stringResource(R.string.hb_complete), color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Spacer(Modifier.height(16.dp))
                if (dua != null) {
                    val (step, inStep) = dua.stepAt(count)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.12f)).padding(14.dp).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (dua.steps.size > 1) Text(f.number(inStep.toLong()) + "/" + f.number(step.count.toLong()), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                        Text(step.arabic, color = Color.White, fontSize = 26.sp, lineHeight = 44.sp, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Rtl))
                        Spacer(Modifier.height(8.dp))
                        Text(step.say, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(if (bn) dua.meaningBn else dua.meaningEn, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                if (timer) {
                    GradientButton(stringResource(if (running) R.string.hb_pause else R.string.hb_start), { running = !running }, modifier = Modifier.fillMaxWidth())
                } else {
                    Text(stringResource(R.string.hb_tap_anywhere), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { count = (count - if (timer) 60 else 1).coerceAtLeast(0) }) { Text(if (timer) "−1 " + stringResource(R.string.hb_min) else "−1", color = Color.White) }
                    TextButton(onClick = { count = 0; running = false }) { Text(stringResource(R.string.hb_reset), color = Color.White) }
                    TextButton(onClick = { close() }) { Text(stringResource(R.string.hb_done_close), color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun DuaBody(d: Dua, bn: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        d.steps.forEach { s ->
            Text(s.arabic, fontSize = 22.sp, lineHeight = 38.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End, style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.say + if (s.count > 1) "  ×" + s.count else "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                val ctx = LocalContext.current
                TextButton(onClick = { ArabicVoice.speak(ctx, s.arabic) }) { Text("🔊") }
            }
        }
        Text(if (bn) d.meaningBn else d.meaningEn, style = MaterialTheme.typography.bodyMedium)
        val virtue = if (bn) d.virtueBn else d.virtueEn
        if (virtue.isNotBlank()) Text("✨ $virtue", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("📚 " + d.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
    }
}

/** The dua and zikr library: Arabic, how to say it, meaning, the source, and one tap to make it a daily habit with a counter. */
@Composable
private fun DuaLibraryDialog(onMake: (Dua, Boolean) -> Unit, onDismiss: () -> Unit) {
    val bn = isBangla()
    var group by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf(setOf<String>()) }
    var session by remember { mutableStateOf<List<Dua>?>(null) }
    session?.let { list -> AdhkarSession(list, bn) { session = null } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_back), onDismiss)
                Text("📿 " + stringResource(R.string.hb_library), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            }
            // Say the morning / evening adhkar one after another, with a counter for each.
            GradientButton("🌅 " + stringResource(R.string.hb_adhkar_start), { session = DuaLibrary.all.filter { it.group == DuaGroups.MORNING_EVENING } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(group.isEmpty(), { group = "" }, label = { Text(stringResource(R.string.hb_all)) })
                DuaGroups.all.forEach { g -> FilterChip(group == g, { group = g }, label = { Text(groupName(g, bn)) }) }
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(R.string.hb_library_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(DuaLibrary.all.filter { group.isEmpty() || it.group == group }, key = { it.id }) { d ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { open = if (open == d.id) null else d.id }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (bn) d.titleBn else d.titleEn, style = MaterialTheme.typography.titleMedium)
                                Text(groupName(d.group, bn) + " · " + d.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (d.total > 1) Text("×" + d.total, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (open == d.id) {
                            Spacer(Modifier.height(8.dp))
                            DuaBody(d, bn)
                            TextButton(onClick = { onMake(d, bn); made = made + d.id }, enabled = d.id !in made) {
                                Text(if (d.id in made) "✓ " + stringResource(R.string.hb_made) else "📿 " + stringResource(R.string.hb_make_habit))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** This month so far, one line per habit: days done of days planned, streak. */
internal fun monthReport(rows: List<HabitRow>, today: Long, title: String, f: com.lifora.core.ui.AppFormatter): String {
    val d = LocalDate.ofEpochDay(today)
    val first = d.withDayOfMonth(1).toEpochDay()
    val lines = rows.map { r ->
        val planned = (first..today).count { r.data.dueOn(it) && it !in r.data.skipped() }
        val done = r.days.count { it in first..today }
        val pct = if (planned > 0) done * 100 / planned else 0
        "${r.data.icon.ifBlank { "•" }} ${r.habit.title}: ${f.number(done.toLong())}/${f.number(planned.toLong())} (${f.number(pct.toLong())}%) · 🔥 ${f.number(r.streak.toLong())}"
    }
    return "📊 $title — ${d.month.getDisplayName(TextStyle.FULL, java.util.Locale.getDefault())} ${d.year}\n\n" + lines.joinToString("\n")
}

/** Speaks Arabic with the phone's text-to-speech (an Arabic voice must be installed; Google's is free). */
internal object ArabicVoice {
    private var tts: android.speech.tts.TextToSpeech? = null
    private var ready = false

    fun speak(context: Context, text: String) {
        val t = tts
        if (t != null && ready) { say(context, t, text); return }
        tts = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
            ready = status == android.speech.tts.TextToSpeech.SUCCESS
            tts?.let { if (ready) say(context, it, text) }
        }
    }

    private fun say(context: Context, t: android.speech.tts.TextToSpeech, text: String) {
        val r = t.setLanguage(java.util.Locale("ar"))
        if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || r == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
            Feedback.show(FeedbackKind.WARNING, R.string.hb_no_arabic_voice, actionRes = R.string.hb_voice_settings, action = {
                runCatching { context.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
            return
        }
        t.setSpeechRate(0.85f)
        t.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "dua")
    }
}

/**
 * The morning or evening adhkar, one after another: the Arabic, how to say it and the meaning of the part being said,
 * tap anywhere to count; at the end of each dua it moves on by itself. Shows how far along the whole set is.
 */
@Composable
private fun AdhkarSession(list: List<Dua>, bn: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    var index by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    val done = index >= list.size
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0F766E), Color(0xFF0F172A))))
                .clickable(remember { MutableInteractionSource() }, null, enabled = !done) {
                    val d = list[index]
                    count++
                    val stepEnd = run { var acc = 0; d.steps.any { s -> acc += s.count; acc == count } }
                    if (count >= d.total) {
                        vibrate(context, 400)
                        index++; count = 0
                    } else vibrate(context, if (stepEnd) 200 else 20)
                },
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("🌅 " + stringResource(R.string.hb_adhkar) + "  " + f.number(minOf(index + 1, list.size).toLong()) + "/" + f.number(list.size.toLong()),
                        color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_back), onDismiss, tint = Color.White)
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { (index.toFloat() / list.size).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = Color.White, trackColor = Color.White.copy(alpha = 0.2f),
                )
                if (done) {
                    Spacer(Modifier.weight(1f))
                    Text("✅", fontSize = 64.sp)
                    Text(stringResource(R.string.hb_adhkar_done), color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.weight(1f))
                    GradientButton(stringResource(R.string.hb_done_close), onDismiss, modifier = Modifier.fillMaxWidth())
                } else {
                    val d = list[index]
                    val (step, inStep) = d.stepAt(count)
                    Text(if (bn) d.titleBn else d.titleEn, color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Text(f.number(count.toLong()) + " / " + f.number(d.total.toLong()), color = Color(0xFFFDE68A), fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.12f)).padding(14.dp).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (d.steps.size > 1) Text(f.number(inStep.toLong()) + "/" + f.number(step.count.toLong()), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                        Text(step.arabic, color = Color.White, fontSize = 24.sp, lineHeight = 42.sp, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Rtl))
                        Spacer(Modifier.height(8.dp))
                        Text(step.say, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text(if (bn) d.meaningBn else d.meaningEn, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        Text("📚 " + d.source, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                    }
                    Text(stringResource(R.string.hb_tap_anywhere), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { ArabicVoice.speak(context, step.arabic) }) { Text("🔊", color = Color.White) }
                        TextButton(onClick = { if (count > 0) count-- }) { Text("−1", color = Color.White) }
                        TextButton(onClick = { index++; count = 0 }) { Text(stringResource(R.string.hb_next) + " ⏭", color = Color.White) }
                    }
                }
            }
        }
    }
}
