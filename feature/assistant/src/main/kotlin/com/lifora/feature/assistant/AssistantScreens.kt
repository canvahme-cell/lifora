package com.lifora.feature.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AiException
import com.lifora.core.ai.AiProvider
import com.lifora.core.ai.AiSettings
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.ChatMessage
import com.lifora.core.ai.ChatThread
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.core.ui.MarkdownText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssistantViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: AssistantRepository,
    private val records: RecordRepository,
    private val search: SearchRepository,
) : ViewModel() {
    private val thread = MutableStateFlow(savedState.get<String>("threadId")?.takeIf { it.isNotEmpty() })
    val threadId: StateFlow<String?> = thread.asStateFlow()
    val settings: StateFlow<AiSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    val threads: StateFlow<List<ChatThread>> = repo.threads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val messages: StateFlow<List<ChatMessage>> = thread.flatMapLatest { id -> id?.let { repo.messages(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved.asStateFlow()

    fun ask(text: String) {
        if (text.isBlank() || _busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                thread.value = repo.ask(thread.value, text.trim())
            } finally {
                _busy.value = false
            }
        }
    }

    fun open(id: String?) { thread.value = id }
    fun delete(id: String) = viewModelScope.launch {
        repo.deleteThread(id)
        if (thread.value == id) thread.value = null
    }

    /** Keeps an answer as a note (citation markers removed). */
    fun saveAsNote(m: ChatMessage, question: String) = viewModelScope.launch {
        val body = AssistantRepository.CITATION.replace(m.text, "")
        records.save(Record(id = "", kind = RecordKind.NOTE, title = question.take(80), body = body, tags = listOf("assistant")))
        _saved.value = true
    }

    fun savedShown() { _saved.value = false }

    suspend fun describe(type: String, id: String) = search.describe(type, id)
}

@Composable
fun AssistantScreen(onBack: () -> Unit, onSettings: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val threads by viewModel.threads.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    LaunchedEffect(messages.size, busy) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size + (if (busy) 1 else 0)) }
    LaunchedEffect(saved) { if (saved) { kotlinx.coroutines.delay(1500); viewModel.savedShown() } }

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.as_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
            GlassIconButton(Icons.Outlined.Add, stringResource(R.string.as_new_chat), { viewModel.open(null) })
            GlassIconButton(Icons.Outlined.History, stringResource(R.string.as_history), { history = true })
            GlassIconButton(Icons.Outlined.Settings, stringResource(R.string.as_settings), onSettings)
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!settings.ready) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.as_setup_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.as_setup_msg), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        GradientButton(stringResource(R.string.as_open_settings), onSettings, icon = Icons.Outlined.Settings)
                    }
                }
            } else if (messages.isEmpty()) {
                item { EmptyState(Icons.Outlined.AutoAwesome, stringResource(R.string.as_empty_title), stringResource(R.string.as_empty_msg)) }
                item { Suggestions { viewModel.ask(it) } }
            }
            items(messages, key = { it.id }) { m ->
                val question = messages.getOrNull(messages.indexOf(m) - 1)?.takeIf { it.role == "user" }?.text.orEmpty()
                Bubble(m, viewModel, onSave = { viewModel.saveAsNote(m, question) })
            }
            if (busy) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(stringResource(R.string.as_thinking), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (saved) item { Text(stringResource(R.string.as_saved_note), color = MaterialTheme.colorScheme.primary) }
        }
        val voice = com.lifora.core.ui.rememberVoiceInput { heard -> input = if (input.isBlank()) heard else "$input $heard" }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { voice() }) { Icon(Icons.Outlined.Mic, stringResource(R.string.as_voice)) }
            LiforaTextField(input, { input = it }, stringResource(R.string.as_ask_hint), Modifier.weight(1f), singleLine = false)
            IconButton(onClick = { viewModel.ask(input); input = "" }, enabled = settings.ready && input.isNotBlank() && !busy) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.as_send), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (history) {
        FormSheet(
            onDismissRequest = { history = false },
            title = { Text(stringResource(R.string.as_history)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (threads.isEmpty()) Text(stringResource(R.string.as_no_history), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    threads.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { viewModel.open(t.id); history = false }, modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                    Text(LocalAppFormatter.current.dateTime(t.updatedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { viewModel.delete(t.id) }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.as_delete)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { history = false }) { Text(stringResource(UiR.string.action_close)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(onAsk: (String) -> Unit) {
    val items = listOf(R.string.as_s1, R.string.as_s2, R.string.as_s3, R.string.as_s4).map { stringResource(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { s -> AssistChip(onClick = { onAsk(s) }, label = { Text(s) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bubble(m: ChatMessage, vm: AssistantViewModel, onSave: () -> Unit) {
    val user = m.role == "user"
    val c = LiforaThemeExtras.colors
    val context = LocalContext.current
    val opener = LocalEntityOpener.current
    val f = LocalAppFormatter.current
    Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(20.dp))
                .background(if (user) Brush.linearGradient(c.accentGradient) else Brush.linearGradient(listOf(c.glassFillStrong, c.glassFillStrong)))
                .padding(14.dp),
        ) {
            if (user) {
                Text(m.text, color = Color.White)
                return@Column
            }
            if (m.error) {
                Text(errorText(m.text), color = MaterialTheme.colorScheme.error)
                return@Column
            }
            val refs = AssistantRepository.CITATION.findAll(m.text).map { it.groupValues[1] to it.groupValues[2] }.distinct().toList()
            var shown = m.text
            refs.forEachIndexed { i, (t, id) -> shown = shown.replace("[[$t:$id]]", " [${i + 1}]") }
            MarkdownText(shown)
            if (refs.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    refs.forEachIndexed { i, (t, id) ->
                        val title by produceState<String?>(null, t, id) { value = vm.describe(t, id)?.title }
                        FilterChip(selected = false, onClick = { opener(EntityRef(t, id, "")) }, label = { Text("${i + 1}. ${title ?: "…"}", maxLines = 1) })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOf(m.model, stringResource(R.string.as_tokens, f.number(m.tokensIn + m.tokensOut))).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("", AssistantRepository.CITATION.replace(m.text, "")))
                }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.as_copy), Modifier.size(18.dp)) }
                IconButton(onClick = onSave) { Icon(Icons.Outlined.EditNote, stringResource(R.string.as_save_note), Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun errorText(code: String): String = when (code.removePrefix(AssistantRepository.ERROR_PREFIX)) {
    AiException.Kind.NO_KEY.name -> stringResource(R.string.as_err_no_key)
    AiException.Kind.BAD_KEY.name -> stringResource(R.string.as_err_bad_key)
    AiException.Kind.BAD_MODEL.name -> stringResource(R.string.as_err_model)
    AiException.Kind.RATE_LIMIT.name -> stringResource(R.string.as_err_rate)
    AiException.Kind.SERVER.name -> stringResource(R.string.as_err_server)
    "REFUSED" -> stringResource(R.string.as_err_refused)
    "EMPTY" -> stringResource(R.string.as_err_empty)
    else -> stringResource(R.string.as_err_network)
}

// ------------------------------------------------------------------ Settings

@HiltViewModel
class AiSettingsViewModel @Inject constructor(private val repo: AssistantRepository) : ViewModel() {
    val settings: StateFlow<AiSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    fun setProvider(p: AiProvider) = viewModelScope.launch { repo.setProvider(p) }
    fun setModel(p: AiProvider, m: String) = viewModelScope.launch { repo.setModel(p, m) }
    fun setKey(p: AiProvider, k: String?) = viewModelScope.launch { repo.setKey(p, k) }
}

@Composable
private fun AiProvider.label(): String = when (this) {
    AiProvider.CLAUDE -> "Claude"
    AiProvider.OPENAI -> "OpenAI"
    AiProvider.GEMINI -> "Gemini"
    AiProvider.OPENROUTER -> "OpenRouter"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(onBack: () -> Unit, viewModel: AiSettingsViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val p = s.provider
    var key by rememberSaveable(p) { mutableStateOf("") }
    var model by rememberSaveable(p, s.models[p]) { mutableStateOf(s.model(p)) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.as_settings), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.as_provider), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { e ->
                    FilterChip(selected = e == p, onClick = { viewModel.setProvider(e) }, label = { Text(e.label() + if (e in s.keySet) " ✓" else "") })
                }
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.as_key_title, p.label()), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (p in s.keySet) R.string.as_key_saved else R.string.as_key_missing),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LiforaTextField(key, { key = it }, stringResource(R.string.as_key_field), visualTransformation = PasswordVisualTransformation())
                Row {
                    TextButton(onClick = { viewModel.setKey(p, key); key = "" }, enabled = key.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
                    if (p in s.keySet) TextButton(onClick = { viewModel.setKey(p, null) }) { Text(stringResource(R.string.as_key_remove), color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                        Text(stringResource(R.string.as_key_get))
                    }
                }
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.as_model), style = MaterialTheme.typography.titleMedium)
                if (p.suggestedModels.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        p.suggestedModels.forEach { m ->
                            FilterChip(selected = s.model(p) == m, onClick = { viewModel.setModel(p, m); model = m }, label = { Text(m) })
                        }
                    }
                    Text(stringResource(R.string.as_model_claude_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LiforaTextField(model, { model = it }, stringResource(R.string.as_model_field), supporting = stringResource(R.string.as_model_hint))
                TextButton(onClick = { viewModel.setModel(p, model) }, enabled = model.isNotBlank() && model != s.model(p)) { Text(stringResource(UiR.string.action_save)) }
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.as_usage), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.as_usage_line, f.number(s.monthIn), f.number(s.monthOut)), style = MaterialTheme.typography.bodyMedium)
                if (s.monthUsd > 0) Text(stringResource(R.string.as_usage_cost, String.format(java.util.Locale.US, "%.3f", s.monthUsd)), style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.as_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}
