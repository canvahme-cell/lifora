package com.lifora.feature.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AgentRepository
import com.lifora.core.ai.AiException
import com.lifora.core.ai.AiSettings
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.Memory
import com.lifora.core.ai.Skill
import com.lifora.core.ai.SkillVersion
import com.lifora.core.ai.TalkStore
import com.lifora.core.ai.TalkThread
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.feature.inbox.AssistantChat
import com.lifora.feature.inbox.CaptureFlowViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

/** What stands around the chat: earlier talks, what is remembered, and the skills. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssistantViewModel @Inject constructor(repo: AssistantRepository, private val talks: TalkStore, private val agent: AgentRepository) : ViewModel() {
    private fun <T> Flow<T>.state(first: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.Eagerly, first)

    val settings: StateFlow<AiSettings> = repo.settings.state(AiSettings())

    val query = MutableStateFlow("")
    val recent: StateFlow<List<TalkThread>> = talks.threads.state(emptyList())
    val threads: StateFlow<List<TalkThread>> = query.flatMapLatest { talks.search(it) }.state(emptyList())
    val keepDays: StateFlow<Int> = talks.keepDays.state(90)
    fun setKeepDays(days: Int) = viewModelScope.launch { talks.setKeepDays(days) }
    fun pin(t: TalkThread) = viewModelScope.launch { talks.pin(t.id, !t.pinned) }
    fun deleteTalk(id: String) = viewModelScope.launch { talks.delete(id) }
    fun clearTalks() = viewModelScope.launch { talks.clear() }

    val memories: StateFlow<List<Memory>> = agent.memories.state(emptyList())
    val remembers: StateFlow<Boolean> = agent.remembers.state(true)
    /** The words had a password or key in them and were not kept. */
    val refused = MutableStateFlow(false)
    /** Just deleted, to bring back. */
    val gone = MutableStateFlow<Memory?>(null)
    fun setRemembers(on: Boolean) = viewModelScope.launch { agent.setRemembers(on) }

    /** Adds a memory, or changes the one with [id]. */
    fun keepMemory(id: String?, text: String, onKept: () -> Unit) = viewModelScope.launch {
        val ok = if (id == null) agent.remember(text) != null else agent.changeMemory(id, text)
        refused.value = !ok
        if (ok) onKept()
    }
    fun forget(m: Memory) = viewModelScope.launch { agent.forget(m.id); gone.value = m }
    fun bringBack() = viewModelScope.launch { gone.value?.let { agent.remember(it.text) }; gone.value = null }
    fun forgetAll() = viewModelScope.launch { agent.forgetAll(); gone.value = null }

    val skills: StateFlow<List<Skill>> = agent.skills.state(emptyList())
    fun versions(id: String): Flow<List<SkillVersion>> = agent.versions(id)
    fun saveSkill(id: String?, name: String, whenTo: String, how: String, onKept: () -> Unit) = viewModelScope.launch {
        val ok = agent.saveSkill(id, name, whenTo, how) != null
        refused.value = !ok
        if (ok) onKept()
    }
    fun setEnabled(s: Skill, on: Boolean) = viewModelScope.launch { agent.setEnabled(s.id, on) }
    fun archive(s: Skill) = viewModelScope.launch { agent.setArchived(s.id, !s.archived) }
    fun deleteSkill(id: String) = viewModelScope.launch { agent.deleteSkill(id) }

    init { viewModelScope.launch { agent.seed() } }
}

/** The AI section: the chat, what it remembers, and its skills. */
@Composable
fun AssistantScreen(
    threadId: String,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onOpenVault: () -> Unit,
    viewModel: AssistantViewModel = hiltViewModel(),
    chat: CaptureFlowViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var history by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!chat.staying) {
            chat.staying = true
            if (threadId.isNotEmpty()) chat.openTalk(threadId)
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.as_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            GlassIconButton(Icons.Outlined.Add, stringResource(R.string.as_new_chat), { chat.openTalk(null); tab = 0 })
            GlassIconButton(Icons.Outlined.History, stringResource(R.string.as_history), { history = true })
            GlassIconButton(Icons.Outlined.Settings, stringResource(R.string.as_settings), onSettings)
        }
        SegmentedTabs(listOf(stringResource(R.string.as_tab_chat), stringResource(R.string.as_tab_memory), stringResource(R.string.as_tab_skills)), tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        when (tab) {
            0 -> if (!settings.ready) {
                Column(Modifier.padding(16.dp)) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.as_setup_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.as_setup_msg), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        GradientButton(stringResource(R.string.as_open_settings), onSettings, icon = Icons.Outlined.Settings)
                    }
                }
            } else AssistantChat(chat, onOpenVault) {
                val recent by viewModel.recent.collectAsStateWithLifecycle()
                if (recent.isNotEmpty()) Text(stringResource(R.string.as_recent), style = MaterialTheme.typography.titleSmall)
                recent.take(3).forEach { t -> TalkRow(t) { chat.openTalk(t.id) } }
            }
            1 -> MemoryTab(viewModel)
            else -> SkillsTab(viewModel, canTry = settings.ready) { s -> chat.openTalk(null) { chat.runSkill(s) }; tab = 0 }
        }
    }
    if (history) HistorySheet(viewModel, onDismiss = { history = false }, onOpen = { chat.openTalk(it); tab = 0; history = false }, onGone = { id -> if (id == null || id == chat.talk.value.thread) chat.openTalk(null) })
}

@Composable
private fun TalkRow(t: TalkThread, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Column(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 48.dp).padding(vertical = 6.dp)) {
        Text(t.title.ifBlank { stringResource(R.string.as_untitled) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(LocalAppFormatter.current.dateTime(t.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Earlier talks: search, open, pin, delete, and how long they are kept. [onGone] is told which was deleted; null = all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistorySheet(vm: AssistantViewModel, onDismiss: () -> Unit, onOpen: (String) -> Unit, onGone: (String?) -> Unit) {
    val threads by vm.threads.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val days by vm.keepDays.collectAsStateWithLifecycle()
    var clearing by rememberSaveable { mutableStateOf(false) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.as_history)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(query, { vm.query.value = it }, stringResource(R.string.as_search_chats), leading = Icons.Outlined.Search)
                if (threads.isEmpty()) Text(stringResource(if (query.isBlank()) R.string.as_no_history else R.string.as_no_match), color = MaterialTheme.colorScheme.onSurfaceVariant)
                threads.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TalkRow(t, Modifier.weight(1f)) { onOpen(t.id) }
                        ActionIcon(if (t.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, stringResource(if (t.pinned) R.string.as_unpin else R.string.as_pin), { vm.pin(t) }, tint = if (t.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.as_delete), { vm.deleteTalk(t.id); onGone(t.id) })
                    }
                }
                Text(stringResource(R.string.as_keep), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TalkStore.KEEP_CHOICES.forEach { d ->
                        FilterChip(d == days, { vm.setKeepDays(d) }, { Text(if (d == 0) stringResource(R.string.as_keep_always) else stringResource(R.string.as_keep_days, LocalAppFormatter.current.number(d.toLong()))) })
                    }
                }
                Text(stringResource(R.string.as_keep_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (threads.isNotEmpty() && query.isBlank()) TextButton(onClick = { clearing = true }) { Text(stringResource(R.string.as_clear_chats), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_close)) } },
    )
    if (clearing) Sure(stringResource(R.string.as_clear_chats), stringResource(R.string.as_clear_chats_info), { clearing = false }) { vm.clearTalks(); onGone(null) }
}

/** Asked before something that cannot be taken back. */
@Composable
internal fun Sure(title: String, text: String, onDismiss: () -> Unit, onYes: () -> Unit) = FormSheet(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onYes(); onDismiss() }) { Text(stringResource(R.string.as_delete), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
)

@Composable
internal fun errorText(code: String): String = when (code) {
    AiException.Kind.NO_KEY.name -> stringResource(R.string.as_err_no_key)
    AiException.Kind.BAD_KEY.name -> stringResource(R.string.as_err_bad_key)
    AiException.Kind.BAD_MODEL.name -> stringResource(R.string.as_err_model)
    AiException.Kind.RATE_LIMIT.name -> stringResource(R.string.as_err_rate)
    AiException.Kind.SERVER.name -> stringResource(R.string.as_err_server)
    "REFUSED" -> stringResource(R.string.as_err_refused)
    "EMPTY" -> stringResource(R.string.as_err_empty)
    "SECRET" -> stringResource(R.string.as_err_secret)
    else -> stringResource(R.string.as_err_network)
}
