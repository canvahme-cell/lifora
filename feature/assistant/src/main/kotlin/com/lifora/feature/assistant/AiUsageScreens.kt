package com.lifora.feature.assistant

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AiConnection
import com.lifora.core.ai.AiException
import com.lifora.core.ai.AiSettings
import com.lifora.core.ai.AiShare
import com.lifora.core.ai.AiStep
import com.lifora.core.ai.AiTask
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.RouteStep
import com.lifora.core.ai.TestResult
import com.lifora.core.ai.UsageTurn
import com.lifora.core.database.entity.AiUsageEntity
import com.lifora.core.database.entity.AiUsageTotals
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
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
import com.lifora.core.ui.R as UiR

private val EMPTY_TOTALS = AiUsageTotals("", 0, 0, 0, 0, 0, 0)

private fun monthStart(): Long = LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun dayStart(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
private fun taskLabel(task: String): String = when (task) {
    AiTask.INBOX.name -> stringResource(R.string.ai_task_inbox)
    AiTask.VISION.name -> stringResource(R.string.ai_task_vision)
    AiTask.ASSISTANT.name -> stringResource(R.string.ai_task_assistant)
    AiTask.TRANSCRIBE.name -> stringResource(R.string.ai_task_voice)
    else -> stringResource(R.string.ai_test)
}

/** One figure in a stats grid. */
@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 6.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatsGrid(t: AiUsageTotals) {
    val f = LocalAppFormatter.current
    Column {
        Row(Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.ai_s_requests), f.number(t.requests.toLong()), Modifier.weight(1f))
            Stat(stringResource(R.string.ai_s_success), if (t.requests == 0) "—" else "${t.okCount * 100 / t.requests}%", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Stat(stringResource(R.string.ai_s_tokens_in), f.number(t.tokensIn), Modifier.weight(1f))
            Stat(stringResource(R.string.ai_s_tokens_out), f.number(t.tokensOut), Modifier.weight(1f))
        }
        if (t.usdMicro > 0 || t.tokensKept > 0) Row(Modifier.fillMaxWidth()) {
            if (t.tokensKept > 0) Stat(stringResource(R.string.ai_s_kept), f.number(t.tokensKept), Modifier.weight(1f))
            if (t.usdMicro > 0) Stat(stringResource(R.string.ai_s_cost), "$" + String.format(java.util.Locale.US, "%.4f", t.usdMicro / 1_000_000.0), Modifier.weight(1f))
        }
    }
}

/** What went out and what came back, in words. */
@Composable
private fun sentAndGot(sent: Long, got: Long): String = LocalAppFormatter.current.let { stringResource(R.string.ai_sent_got, it.number(sent), it.number(got)) }

/** Sent from the cache, sent at the full price, and the reply: the colours of the bar and of its key. */
@Composable
private fun partColours(): List<Color> = listOf(LiforaThemeExtras.colors.income, MaterialTheme.colorScheme.primary, Color(0xFFEC4899))

/** One bar with the parts of [t] next to each other, as wide as they are big. */
@Composable
private fun PartsBar(t: UsageTurn, modifier: Modifier = Modifier) {
    val parts = listOf(t.tokensKept, (t.tokensIn - t.tokensKept).coerceAtLeast(0), t.tokensOut)
    if (parts.sum() <= 0) return
    Row(modifier.fillMaxWidth().height(6.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.zip(partColours()).forEach { (n, c) -> if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(c)) }
    }
}

/** What the colours of the bars mean. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartsKey() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(R.string.ai_part_kept, R.string.ai_part_sent, R.string.ai_part_got).zip(partColours()).forEach { (label, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(c, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** One message of the user with all it took; opened, each step by itself. */
@Composable
private fun TurnRow(t: UsageTurn, showConnection: Boolean) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var open by rememberSaveable(t.id) { mutableStateOf(false) }
    val label = stringResource(if (open) R.string.ai_steps_hide else R.string.ai_steps_show)
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClickLabel = label) { open = !open }.animateContentSize().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(if (t.ok) ext.income else ext.expense, CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(taskLabel(t.job), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    listOfNotNull(f.dateTime(t.at), if (t.calls.size > 1) stringResource(R.string.ai_n_steps, f.number(t.calls.size.toLong())) else null, t.calls.last().connectionName.takeIf { showConnection }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (t.ok || t.tokensIn > 0) Column(horizontalAlignment = Alignment.End) {
                Text(f.number(t.tokensIn + t.tokensOut), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ai_tokens_short), style = MaterialTheme.typography.labelSmall, color = quiet)
            } else Text(errorText(t.calls.last().error), style = MaterialTheme.typography.labelSmall, color = ext.expense, maxLines = 2, modifier = Modifier.width(110.dp))
        }
        if (t.tokensIn + t.tokensOut > 0) {
            Spacer(Modifier.height(8.dp))
            PartsBar(t)
            Spacer(Modifier.height(4.dp))
            Text(
                sentAndGot(t.tokensIn, t.tokensOut) + if (t.usdMicro > 0) " · $" + String.format(java.util.Locale.US, "%.4f", t.usdMicro / 1_000_000.0) else "",
                style = MaterialTheme.typography.labelSmall, color = quiet,
            )
        }
        if (open) Column(Modifier.padding(start = 22.dp, top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { t.calls.forEach { StepLine(it) } }
    }
}

/** One request: what it was for, what it took, and which model did it. */
@Composable
private fun StepLine(u: AiUsageEntity) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val step = when (u.step) {
        AiStep.SORT.name -> R.string.ai_step_sort
        AiStep.UNDERSTAND.name -> R.string.ai_step_understand
        AiStep.RULES.name -> R.string.ai_step_rules
        AiStep.ANSWER.name -> R.string.ai_step_answer
        AiStep.CHECK.name -> R.string.ai_step_check
        else -> null
    }
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(step?.let { stringResource(it) } ?: u.model, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (u.ok) Text(sentAndGot(u.tokensIn, u.tokensOut), style = MaterialTheme.typography.labelMedium)
            else Text(errorText(u.error), style = MaterialTheme.typography.labelMedium, color = ext.expense)
        }
        Text(
            listOfNotNull(u.model.takeIf { step != null }, stringResource(R.string.ai_ms, f.number(u.durationMs)), if (u.attempt > 1) stringResource(R.string.ai_fallback_n, u.attempt) else null).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (u.tokensKept > 0) Text(stringResource(R.string.ai_kept_n, f.number(u.tokensKept)), style = MaterialTheme.typography.labelSmall, color = ext.income, maxLines = 1)
        SentShares(u)
    }
}

/** What was sent, by what it is, the biggest first. */
@Composable
private fun SentShares(u: AiUsageEntity) {
    val f = LocalAppFormatter.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val shares = AiShare.read(u.shares).sortedByDescending { it.second }
    val most = shares.firstOrNull()?.second ?: return
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(R.string.ai_shares), style = MaterialTheme.typography.labelSmall, color = quiet)
        shares.forEach { (share, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        when (share) {
                            AiShare.RULES -> R.string.ai_share_rules
                            AiShare.LISTS -> R.string.ai_share_lists
                            AiShare.MEMORY -> R.string.ai_share_memory
                            AiShare.NOW -> R.string.ai_share_now
                            AiShare.SAID -> R.string.ai_share_said
                            AiShare.FOUND -> R.string.ai_share_found
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(130.dp),
                )
                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Box(Modifier.fillMaxWidth((n.toFloat() / most).coerceIn(0.02f, 1f)).height(4.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape))
                }
                Text(f.number(n), style = MaterialTheme.typography.labelSmall, color = quiet)
            }
        }
    }
}

// ------------------------------------------------------------------ One connection

@HiltViewModel
class AiConnectionViewModel @Inject constructor(savedState: SavedStateHandle, private val repo: AssistantRepository) : ViewModel() {
    val id: String = savedState.get<String>("id").orEmpty()
    val settings: StateFlow<AiSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    private fun totalsSince(since: Long) = repo.totalsByConnection(since).map { l -> l.firstOrNull { it.key == id } ?: EMPTY_TOTALS }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EMPTY_TOTALS)
    val allTime: StateFlow<AiUsageTotals> = totalsSince(0)
    val month: StateFlow<AiUsageTotals> = totalsSince(monthStart())
    val tasks: StateFlow<List<AiUsageTotals>> = repo.tasksFor(id).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val models: StateFlow<List<AiUsageTotals>> = repo.modelsFor(id).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recent: StateFlow<List<UsageTurn>> = repo.usageFor(id, 50).map { UsageTurn.of(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val tests = MutableStateFlow<Map<String, TestState>>(emptyMap())

    fun test(model: String) {
        if (tests.value[model] == TestState.Running) return
        tests.value = tests.value + (model to TestState.Running)
        viewModelScope.launch {
            val r = runCatching { repo.test(id, model) }.getOrElse { TestResult(false, 0, 0, 0, AiException.Kind.NETWORK.name) }
            tests.value = tests.value + (model to TestState.Done(r))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiConnectionScreen(onBack: () -> Unit, viewModel: AiConnectionViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val all by viewModel.allTime.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val tests by viewModel.tests.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val c: AiConnection? = s.setup.connection(viewModel.id)
    val usedIn = AiTask.entries.filter { t -> s.setup.route(t).any { it.connectionId == viewModel.id } }
    val hasKey = viewModel.id in s.keySet

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(c?.name ?: "", onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        if (c == null) return@Column
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(Icons.Outlined.AutoAwesome, listOf(androidx.compose.ui.graphics.Color(0xFF6366F1), androidx.compose.ui.graphics.Color(0xFFEC4899)), size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.provider.label(), style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(runCatching { android.net.Uri.parse(c.baseUrl).host }.getOrNull() ?: stringResource(R.string.ai_official), stringResource(R.string.ai_n_models, c.models.size)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val active = hasKey && usedIn.isNotEmpty()
                        Pill(
                            stringResource(if (!hasKey) R.string.ai_status_no_key else if (active) R.string.ai_status_active else R.string.ai_status_idle),
                            container = if (active) ext.incomeContainer else MaterialTheme.colorScheme.surfaceVariant,
                            content = if (active) ext.income else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (usedIn.isEmpty()) stringResource(R.string.ai_used_for_none) else stringResource(R.string.ai_used_for, usedIn.map { taskLabel(it.name) }.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (all.lastAt > 0) Text(stringResource(R.string.ai_last_used, f.dateTime(all.lastAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (c.monthlyCapUsd > 0) {
                        Text(
                            stringResource(R.string.ai_cap_line, String.format(java.util.Locale.US, "%.3f", month.usdMicro / 1_000_000.0), String.format(java.util.Locale.US, "%.2f", c.monthlyCapUsd)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.ai_this_month)) }
            item { GlassCard(Modifier.fillMaxWidth()) { StatsGrid(month) } }
            item { SectionHeader(stringResource(R.string.ai_all_time)) }
            item { GlassCard(Modifier.fillMaxWidth()) { StatsGrid(all) } }
            if (tasks.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.ai_by_task)) }
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        tasks.forEach { t ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(taskLabel(t.key), modifier = Modifier.weight(1f))
                                Text(stringResource(R.string.ai_req_tokens, f.number(t.requests.toLong()), f.number(t.tokensIn + t.tokensOut)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.ai_models)) }
            item {
                GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
                    val used = models.associateBy { it.key }
                    val names = (models.map { it.key } + s.setup.routes.values.flatten().filter { it.connectionId == c.id }.map { it.model }).distinct()
                    if (names.isEmpty()) Text(stringResource(R.string.ai_no_steps), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    names.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                used[m]?.let { t ->
                                    Text(stringResource(R.string.ai_req_tokens, f.number(t.requests.toLong()), f.number(t.tokensIn + t.tokensOut)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (tests[m] == TestState.Running) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                            } else {
                                ActionIcon(Icons.Outlined.NetworkCheck, stringResource(R.string.ai_test), { viewModel.test(m) }, enabled = hasKey)
                            }
                        }
                        TestLine(tests[m])
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.ai_recent)) }
            if (recent.isEmpty()) item { Text(stringResource(R.string.ai_no_history), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                item { PartsKey() }
                item { GlassCard(Modifier.fillMaxWidth()) { recent.forEach { TurnRow(it, showConnection = false) } } }
            }
        }
    }
}

// ------------------------------------------------------------------ All history

@HiltViewModel
class AiHistoryViewModel @Inject constructor(repo: AssistantRepository) : ViewModel() {
    val recent: StateFlow<List<UsageTurn>> = repo.recentUsage(500).map { UsageTurn.of(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val today: StateFlow<AiUsageTotals> = repo.total(dayStart()).stateIn(viewModelScope, SharingStarted.Eagerly, EMPTY_TOTALS)
    val month: StateFlow<AiUsageTotals> = repo.total(monthStart()).stateIn(viewModelScope, SharingStarted.Eagerly, EMPTY_TOTALS)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiHistoryScreen(onBack: () -> Unit, viewModel: AiHistoryViewModel = hiltViewModel()) {
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val month by viewModel.month.collectAsStateWithLifecycle()
    var task by rememberSaveable { mutableStateOf<String?>(null) }
    var connection by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyErrors by rememberSaveable { mutableStateOf(false) }
    val f = LocalAppFormatter.current
    val shown = recent.filter { t -> (task == null || t.job == task) && t.calls.any { (connection == null || it.connectionId == connection) && (!onlyErrors || !it.ok) } }
    val byDay = shown.groupBy { Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate() }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ai_history), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCard(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ai_today), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(f.number(today.requests.toLong()), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.ai_n_tokens, f.number(today.tokensIn + today.tokensOut)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(sentAndGot(today.tokensIn, today.tokensOut), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GlassCard(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ai_this_month), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(f.number(month.requests.toLong()), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            stringResource(R.string.ai_n_tokens, f.number(month.tokensIn + month.tokensOut)) +
                                if (month.usdMicro > 0) " · $" + String.format(java.util.Locale.US, "%.3f", month.usdMicro / 1_000_000.0) else "",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(sentAndGot(month.tokensIn, month.tokensOut), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = task == null && !onlyErrors && connection == null, onClick = { task = null; onlyErrors = false; connection = null }, label = { Text(stringResource(R.string.ai_all)) })
                    listOf(AiTask.INBOX.name, AiTask.VISION.name, AiTask.ASSISTANT.name, "TEST").forEach { t ->
                        FilterChip(selected = task == t, onClick = { task = if (task == t) null else t }, label = { Text(taskLabel(t)) })
                    }
                    recent.flatMap { t -> t.calls.map { it.connectionId to it.connectionName } }.distinctBy { it.first }.forEach { (id, name) ->
                        FilterChip(selected = connection == id, onClick = { connection = if (connection == id) null else id }, label = { Text(name) })
                    }
                    FilterChip(selected = onlyErrors, onClick = { onlyErrors = !onlyErrors }, label = { Text(stringResource(R.string.ai_errors)) })
                }
            }
            if (shown.isNotEmpty()) item { PartsKey() }
            if (shown.isEmpty()) {
                item { EmptyState(Icons.Outlined.History, stringResource(R.string.ai_no_history), stringResource(R.string.ai_history_local)) }
            }
            byDay.forEach { (day, rows) ->
                item(key = day.toString()) {
                    Text(f.date(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                }
                item(key = "$day-rows") { GlassCard(Modifier.fillMaxWidth()) { rows.forEach { TurnRow(it, showConnection = true) } } }
            }
            if (shown.isNotEmpty()) item { Text(stringResource(R.string.ai_history_local), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
