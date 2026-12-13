package com.lifora.feature.life

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.records.DailyLogRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Social and video apps that pull you away; picked for the block list by default. */
internal val DISTRACTING = listOf(
    "com.facebook.katana" to "Facebook", "com.facebook.orca" to "Messenger", "com.instagram.android" to "Instagram",
    "com.google.android.youtube" to "YouTube", "com.zhiliaoapp.musically" to "TikTok", "com.whatsapp" to "WhatsApp",
    "com.twitter.android" to "X", "com.snapchat.android" to "Snapchat", "org.telegram.messenger" to "Telegram",
    "com.imo.android.imoim" to "imo", "com.reddit.frontpage" to "Reddit", "com.linkedin.android" to "LinkedIn",
    "com.netflix.mediaclient" to "Netflix", "com.pinterest" to "Pinterest", "com.discord" to "Discord",
)

/** A running or paused session, kept in preferences so it lives through the app closing. */
data class FocusState(
    val until: Long = 0,
    val pausedLeft: Long = 0,
    val total: Long = 0,
    val phase: String = "FOCUS",
    val round: Int = 1,
    val rounds: Int = 1,
    val workMin: Int = 25,
    val breakMin: Int = 5,
    val what: String = "",
    val taskId: String = "",
) {
    val active: Boolean get() = until > 0 || pausedLeft > 0
    val paused: Boolean get() = pausedLeft > 0
}

data class FocusSession(val at: Long, val minutes: Int, val what: String)

@HiltViewModel
class FocusViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val log: DailyLogRepository,
    private val reminders: ReminderScheduler,
    private val records: RecordRepository,
) : ViewModel() {
    val tasks: StateFlow<List<Record>> = records.observeKind(RecordKind.TASK).map { l -> l.filter { it.doneAt == null && it.status != "DONE" }.take(14) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions: StateFlow<List<FocusSession>> = log.focusSessions.map { l ->
        l.map { r ->
            val m = Regex("(\\d+)").find(r.title)?.value?.toIntOrNull() ?: 0
            FocusSession(r.startAt ?: r.createdAt, m, r.title.substringAfter(" · ", ""))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val prefs = context.getSharedPreferences("focus", Context.MODE_PRIVATE)
    val state = MutableStateFlow(load())

    val blocked = MutableStateFlow(prefs.getStringSet("blocked", null) ?: DISTRACTING.take(10).map { it.first }.toSet())
    val pin = MutableStateFlow(prefs.getBoolean("pin", false))
    val dnd = MutableStateFlow(prefs.getBoolean("dnd", false))
    val blockOn = MutableStateFlow(prefs.getBoolean("block_on", false))
    fun setBlockOn(on: Boolean) { blockOn.value = on; prefs.edit().putBoolean("block_on", on).apply() }

    /** Usage access: lets Lifora see which app is in front (only while focusing). */
    fun usageOk(): Boolean = runCatching {
        val ops = context.getSystemService(android.app.AppOpsManager::class.java)
        val mode = if (android.os.Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        mode == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Lifora's Accessibility helper is on with instant focus blocking: blocked apps are covered without the guard. */
    fun a11yBlocks(): Boolean = com.lifora.core.data.accessibility.A11ySettings.serviceOn(context) &&
        com.lifora.core.data.accessibility.A11ySettings.on(context, com.lifora.core.data.accessibility.A11yFeature.FOCUS)

    /** Display over other apps: lets the focus screen cover a blocked app. */
    fun overlayOk(): Boolean = android.provider.Settings.canDrawOverlays(context)

    /** Starts the guard that keeps blocked apps closed (it stops by itself when the session ends). */
    private fun guard() {
        if (!blockOn.value || blocked.value.isEmpty() || !usageOk() || !overlayOk()) return
        runCatching {
            androidx.core.content.ContextCompat.startForegroundService(context, android.content.Intent().setClassName(context.packageName, "com.lifora.app.focus.FocusGuardService"))
        }
    }

    private fun load() = FocusState(
        prefs.getLong("until", NotificationCenter.focusUntil(context)), prefs.getLong("paused", 0), prefs.getLong("total", 0),
        prefs.getString("phase", "FOCUS") ?: "FOCUS", prefs.getInt("round", 1), prefs.getInt("rounds", 1), prefs.getInt("minutes", 25),
        prefs.getInt("break", 5), prefs.getString("what", "").orEmpty(), prefs.getString("task", "").orEmpty(),
    )

    private fun put(s: FocusState) {
        prefs.edit().putLong("until", s.until).putLong("paused", s.pausedLeft).putLong("total", s.total).putString("phase", s.phase)
            .putInt("round", s.round).putInt("rounds", s.rounds).putInt("minutes", s.workMin).putInt("break", s.breakMin)
            .putString("what", s.what).putString("task", s.taskId).apply()
        state.value = s
        // Lifora's own notifications stay quiet while focusing (not in a break).
        NotificationCenter.setFocusUntil(context, if (s.phase == "FOCUS") s.until else 0)
    }

    fun toggleBlocked(pkg: String) { blocked.value = blocked.value.let { if (pkg in it) it - pkg else it + pkg }; prefs.edit().putStringSet("blocked", blocked.value).apply() }
    fun setPin(on: Boolean) { pin.value = on; prefs.edit().putBoolean("pin", on).apply() }
    fun setDnd(on: Boolean) { dnd.value = on; prefs.edit().putBoolean("dnd", on).apply() }

    fun start(workMin: Int, rounds: Int, breakMin: Int, what: String, taskId: String, doneTitle: String) {
        val total = workMin * 60_000L
        val end = System.currentTimeMillis() + total
        put(FocusState(end, 0, total, "FOCUS", 1, rounds, workMin, breakMin, what, taskId))
        reminders.notifyAt("focus:end", doneTitle, what, end)
        if (dnd.value) quiet(true)
        guard()
    }

    fun pause() {
        val s = state.value
        if (s.until <= 0) return
        reminders.cancelNotifyAt("focus:end")
        put(s.copy(pausedLeft = (s.until - System.currentTimeMillis()).coerceAtLeast(1000), until = 0))
    }

    fun resume(doneTitle: String) {
        val s = state.value
        if (s.pausedLeft <= 0) return
        val end = System.currentTimeMillis() + s.pausedLeft
        put(s.copy(until = end, pausedLeft = 0))
        reminders.notifyAt("focus:end", doneTitle, s.what, end)
        guard()
    }

    /** The current phase ran out: keep the focus time, then a break or the next round, or the end (returns true). */
    fun phaseOver(doneTitle: String, breakTitle: String): Boolean {
        val s = state.value
        if (s.phase == "FOCUS") {
            viewModelScope.launch { log.focused(s.workMin, s.what) }
            if (s.round >= s.rounds) { finish(); return true }
            val total = s.breakMin * 60_000L
            val end = System.currentTimeMillis() + total
            put(s.copy(phase = "BREAK", until = end, total = total))
            reminders.notifyAt("focus:end", breakTitle, s.what, end)
        } else {
            val total = s.workMin * 60_000L
            val end = System.currentTimeMillis() + total
            put(s.copy(phase = "FOCUS", round = s.round + 1, until = end, total = total))
            reminders.notifyAt("focus:end", doneTitle, s.what, end)
        }
        return false
    }

    /** Minutes focused in this session so far (finished rounds plus the running one). */
    fun focusedSoFar(): Int {
        val s = state.value
        val left = if (s.paused) s.pausedLeft else (s.until - System.currentTimeMillis()).coerceAtLeast(0)
        return (s.round - 1) * s.workMin + if (s.phase == "FOCUS") ((s.total - left) / 60_000L).toInt() else s.workMin
    }

    /** Stops early: the minutes already focused are kept if there were at least five. */
    fun stop() {
        val s = state.value
        if (s.phase == "FOCUS") {
            val left = if (s.paused) s.pausedLeft else (s.until - System.currentTimeMillis()).coerceAtLeast(0)
            val done = ((s.total - left) / 60_000L).toInt()
            if (done >= 5) viewModelScope.launch { log.focused(done, s.what) }
        }
        finish()
    }

    private fun finish() {
        reminders.cancelNotifyAt("focus:end")
        put(FocusState())
        quiet(false)
    }

    fun markTaskDone(id: String) = viewModelScope.launch {
        records.setTaskDone(id, true)
        Feedback.show(FeedbackKind.DONE, com.lifora.core.ui.R.string.fb_done, records.get(id)?.title.orEmpty())
    }

    /** Do Not Disturb (priority only) while focusing, put back as it was afterwards. Needs the user's permission once. */
    private fun quiet(on: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        runCatching {
            if (on) {
                prefs.edit().putInt("prev_filter", nm.currentInterruptionFilter).putBoolean("dnd_set", true).apply()
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            } else if (prefs.getBoolean("dnd_set", false)) {
                nm.setInterruptionFilter(prefs.getInt("prev_filter", NotificationManager.INTERRUPTION_FILTER_ALL))
                prefs.edit().putBoolean("dnd_set", false).apply()
            }
        }
    }

    fun dndAllowed(): Boolean = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * Focus: pick a task (or write what), a length (25 / 50 / 90 / your own) or Pomodoro rounds with breaks, then start.
 * The timer fills the screen; pause, or stop (asked first). Optionally the screen is pinned to Lifora and Do Not Disturb
 * is turned on. Afterwards: a summary, and the history with a chart of the last 7 days.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(onBack: () -> Unit, viewModel: FocusViewModel = hiltViewModel()) {
    val st by viewModel.state.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val blocked by viewModel.blocked.collectAsStateWithLifecycle()
    val pin by viewModel.pin.collectAsStateWithLifecycle()
    val dnd by viewModel.dnd.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var preset by rememberSaveable { mutableIntStateOf(25) }
    var custom by rememberSaveable { mutableStateOf("") }
    var pomodoro by rememberSaveable { mutableStateOf(false) }
    var rounds by rememberSaveable { mutableIntStateOf(4) }
    var what by rememberSaveable { mutableStateOf("") }
    var taskId by rememberSaveable { mutableStateOf("") }
    var showBlock by rememberSaveable { mutableStateOf(false) }
    var summary by remember { mutableStateOf<Pair<FocusState, Int>?>(null) }
    val doneTitle = stringResource(R.string.fc_done_title)
    val breakTitle = stringResource(R.string.fc_break_over)

    if (st.active) {
        FocusRunning(st, viewModel, pin, onEnd = { s, m -> summary = s to m }, doneTitle = doneTitle, breakTitle = breakTitle)
    }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.fc_title), onBack = onBack, backDescription = stringResource(R.string.idea_back), actions = {
            InfoTip(stringResource(R.string.fc_title), stringResource(R.string.fc_info))
        })
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fc_on_what), style = MaterialTheme.typography.labelLarge)
                    LiforaTextField(what, { what = it; taskId = "" }, stringResource(R.string.fc_what_hint))
                    if (tasks.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tasks.forEach { t ->
                                FilterChip(taskId == t.id, { if (taskId == t.id) { taskId = ""; what = "" } else { taskId = t.id; what = t.title } }, label = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                        }
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fc_length), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(25, 50, 90).forEach { m -> FilterChip(preset == m && custom.isBlank(), { preset = m; custom = "" }, label = { Text(stringResource(R.string.fc_min, m)) }) }
                    }
                    LiforaTextField(custom, { custom = it.filter(Char::isDigit).take(3) }, stringResource(R.string.fc_custom), keyboardType = KeyboardType.Number)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("🍅 " + stringResource(R.string.fc_pomodoro), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.fc_pomodoro_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(pomodoro, { pomodoro = it })
                    }
                    if (pomodoro) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fc_rounds), modifier = Modifier.weight(1f))
                        TextButton(onClick = { rounds = (rounds - 1).coerceAtLeast(2) }) { Text("－") }
                        Text(f.number(rounds.toLong()), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { rounds = (rounds + 1).coerceAtMost(8) }) { Text("＋") }
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fc_guard), style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("📌 " + stringResource(R.string.fc_pin), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.fc_pin_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(pin, { viewModel.setPin(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("🌙 " + stringResource(R.string.fc_dnd), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.fc_dnd_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(dnd, { on ->
                            viewModel.setDnd(on)
                            if (on && !viewModel.dndAllowed()) runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        })
                    }
                    val blockOn by viewModel.blockOn.collectAsStateWithLifecycle()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("🚫 " + stringResource(R.string.fc_block), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.fc_block_n, f.number(blocked.size.toLong())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { showBlock = true }) { Text(stringResource(R.string.fc_choose)) }
                        Switch(blockOn, { viewModel.setBlockOn(it) })
                    }
                    if (blockOn) {
                        // Two switches in Android settings, once: without them nothing can be blocked.
                        var tick by remember { mutableIntStateOf(0) }
                        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
                        androidx.compose.runtime.DisposableEffect(lifecycle) {
                            val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
                            lifecycle.lifecycle.addObserver(o)
                            onDispose { lifecycle.lifecycle.removeObserver(o) }
                        }
                        val usage = remember(tick) { viewModel.usageOk() }
                        val overlay = remember(tick) { viewModel.overlayOk() }
                        // Lifora's Accessibility helper blocks at once and needs neither of the two switches.
                        val viaA11y = remember(tick) { viewModel.a11yBlocks() }
                        if (!viaA11y) {
                            PermissionRow(stringResource(R.string.fc_perm_usage), usage) {
                                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                            PermissionRow(stringResource(R.string.fc_perm_overlay), overlay) {
                                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        }
                        val ready = viaA11y || (usage && overlay)
                        Text(stringResource(if (viaA11y) R.string.fc_block_a11y else if (ready) R.string.fc_block_ready else R.string.fc_block_need), style = MaterialTheme.typography.bodySmall,
                            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                val minutes = custom.toIntOrNull()?.coerceIn(1, 600) ?: preset
                GradientButton(stringResource(R.string.fc_start) + " · " + stringResource(R.string.fc_min, if (pomodoro) 25 else minutes), {
                    if (pomodoro) viewModel.start(25, rounds, 5, what.trim(), taskId, doneTitle) else viewModel.start(minutes, 1, 5, what.trim(), taskId, doneTitle)
                }, modifier = Modifier.fillMaxWidth())
            }
            item { FocusHistory(sessions) }
        }
    }
    if (showBlock) BlockListDialog(blocked, viewModel::toggleBlocked) { showBlock = false }
    summary?.let { (s, mins) ->
        AlertDialog(
            onDismissRequest = { summary = null },
            title = { Text("🎉 " + stringResource(R.string.fc_summary)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.fc_summary_text, f.number(mins.toLong()), f.number(s.round.toLong())))
                    if (s.what.isNotBlank()) Text("🎯 " + s.what, style = MaterialTheme.typography.titleSmall)
                }
            },
            confirmButton = {
                if (s.taskId.isNotBlank()) TextButton(onClick = { viewModel.markTaskDone(s.taskId); summary = null }) { Text("✓ " + stringResource(R.string.fc_task_done)) }
                else TextButton(onClick = { summary = null }) { Text(stringResource(R.string.fc_ok)) }
            },
            dismissButton = { if (s.taskId.isNotBlank()) TextButton(onClick = { summary = null }) { Text(stringResource(R.string.fc_ok)) } },
        )
    }
}

@Composable
private fun FocusRunning(st: FocusState, vm: FocusViewModel, pin: Boolean, onEnd: (FocusState, Int) -> Unit, doneTitle: String, breakTitle: String) {
    val f = LocalAppFormatter.current
    val activity = LocalContext.current.activity()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(st.until) {
        while (st.until > 0) {
            now = System.currentTimeMillis()
            if (now >= st.until) {
                val ended = st
                if (vm.phaseOver(doneTitle, breakTitle)) onEnd(ended, ended.workMin * ended.rounds)
                break
            }
            delay(500)
        }
    }
    // Pin the screen to Lifora while focusing (Android asks the first time); unpinned when it ends.
    LaunchedEffect(pin, st.active) { if (pin && st.active) runCatching { activity?.startLockTask() } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (pin) runCatching { activity?.stopLockTask() } } }
    val left = if (st.paused) st.pausedLeft else (st.until - now).coerceAtLeast(0)
    val progress = if (st.total > 0) 1f - left.toFloat() / st.total else 0f
    val isBreak = st.phase == "BREAK"
    val colors = if (isBreak) listOf(Color(0xFF10B981), Color(0xFF0EA5E9)) else listOf(Color(0xFF6366F1), Color(0xFFEC4899))
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0F172A), colors[0].copy(alpha = 0.55f), Color(0xFF0F172A))))) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    (if (isBreak) "☕ " + stringResource(R.string.fc_break) else "🎯 " + stringResource(R.string.fc_focusing)) +
                        if (st.rounds > 1) "  ·  " + stringResource(R.string.fc_round, f.number(st.round.toLong()), f.number(st.rounds.toLong())) else "",
                    color = Color.White, style = MaterialTheme.typography.titleMedium,
                )
                if (st.what.isNotBlank()) Text(st.what, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = 14.dp.toPx()
                        val d = size.minDimension - s
                        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
                        drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
                        drawArc(Brush.sweepGradient(colors + colors.first()), -90f, 360f * progress.coerceIn(0f, 1f), false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(f.digits("%02d:%02d".format(left / 60_000, left / 1000 % 60)), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold)
                        if (st.paused) Text(stringResource(R.string.fc_paused), color = Color.White.copy(alpha = 0.8f))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!isBreak) Text(stringResource(R.string.fc_silent), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GradientButton(stringResource(if (st.paused) R.string.fc_resume else R.string.fc_pause), { if (st.paused) vm.resume(doneTitle) else vm.pause() }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { asking = true }) { Text(stringResource(R.string.fc_stop), color = Color.White) }
                }
            }
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.fc_stop_q)) },
        text = { Text(stringResource(R.string.fc_stop_msg)) },
        confirmButton = { TextButton(onClick = { asking = false; val s = st; onEnd(s, vm.focusedSoFar()); vm.stop() }) { Text(stringResource(R.string.fc_stop)) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.fc_keep)) } },
    )
}

@Composable
private fun FocusHistory(sessions: List<FocusSession>) {
    val f = LocalAppFormatter.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val perDay = week.map { d -> sessions.filter { day(it.at) == d }.sumOf { it.minutes } }
    val todayMin = perDay.last()
    val weekMin = perDay.sum()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.fc_history))
        GlassCard(Modifier.fillMaxWidth()) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(f.number(todayMin.toLong()) + " " + stringResource(R.string.fc_minutes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.fc_today), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    Text(f.number((weekMin / 60).toLong()) + "h " + f.number((weekMin % 60).toLong()) + "m", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.fc_week), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            val max = (perDay.maxOrNull() ?: 0).coerceAtLeast(30)
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                week.forEachIndexed { i, d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (perDay[i] > 0) Text(f.number(perDay[i].toLong()), style = MaterialTheme.typography.labelSmall)
                        Box(
                            Modifier.fillMaxWidth().height((70f * perDay[i] / max).coerceAtLeast(3f).dp).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(Brush.verticalGradient(listOf(Color(0xFFEC4899), Color(0xFF6366F1)))),
                        )
                        Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (sessions.isEmpty()) Text(stringResource(R.string.fc_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        sessions.take(15).forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.dateTime(s.at), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(150.dp))
                Text(s.what.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.fc_min, s.minutes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** A setting Android must allow once, with a button to its page. */
@Composable
private fun PermissionRow(label: String, ok: Boolean, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
        Text((if (ok) "✅ " else "⚪ ") + label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (!ok) TextButton(onClick = onOpen) { Text(stringResource(R.string.fc_allow)) }
    }
}

/** Which apps to keep closed while focusing (they are covered by the focus screen until it ends). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockListDialog(blocked: Set<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🚫 " + stringResource(R.string.fc_block)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DISTRACTING.forEach { (pkg, name) -> FilterChip(pkg in blocked, { onToggle(pkg) }, label = { Text(name) }) }
                }
                Text(stringResource(R.string.fc_block_soon), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.fc_ok)) } },
    )
}
