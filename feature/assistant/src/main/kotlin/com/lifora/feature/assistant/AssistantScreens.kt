package com.lifora.feature.assistant

import com.lifora.core.designsystem.component.ActionIcon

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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Category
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
import androidx.compose.runtime.remember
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
    private val tools: com.lifora.core.ai.AssistantTools,
    finance: com.lifora.core.data.finance.FinanceRepository,
) : ViewModel() {
    /** Entries the assistant offers to add; each waits for Add or Cancel. */
    val proposals: StateFlow<List<com.lifora.core.ai.WriteProposal>> = tools.proposals
    /** Accounts, businesses and categories, so a money card can let the user pick where it lands. */
    val catalog: StateFlow<com.lifora.core.data.finance.FinanceCatalog> =
        finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, com.lifora.core.data.finance.FinanceCatalog())
    /** After Add: true saved, false kept in the Inbox to finish there. */
    val added = MutableStateFlow<Boolean?>(null)

    fun confirm(id: String, accountId: String? = null, businessUnitId: String? = null, categoryId: String? = null) =
        viewModelScope.launch { added.value = tools.confirm(id, accountId, businessUnitId, categoryId) }
    fun cancel(id: String) = tools.cancel(id)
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
    val proposals by viewModel.proposals.collectAsStateWithLifecycle()
    val added by viewModel.added.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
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
            items(proposals, key = { "p" + it.id }) { w ->
                ProposalCard(
                    w, catalog,
                    onConfirm = { acc, biz, catId -> viewModel.confirm(w.id, acc, biz, catId) },
                    onCancel = { viewModel.cancel(w.id) },
                )
            }
            added?.let { ok ->
                item { Text(stringResource(if (ok) R.string.as_added else R.string.as_kept_inbox), color = MaterialTheme.colorScheme.primary) }
            }
            if (saved) item { Text(stringResource(R.string.as_saved_note), color = MaterialTheme.colorScheme.primary) }
        }
        val voice = com.lifora.core.ui.rememberVoiceInput { heard -> input = if (input.isBlank()) heard else "$input $heard" }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(Icons.Outlined.Mic, stringResource(R.string.as_voice), { voice() })
            LiforaTextField(input, { input = it }, stringResource(R.string.as_ask_hint), Modifier.weight(1f), singleLine = false)
            ActionIcon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.as_send), { viewModel.ask(input); input = "" }, enabled = settings.ready && input.isNotBlank() && !busy, tint = MaterialTheme.colorScheme.primary)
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
                            ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.as_delete), { viewModel.delete(t.id) })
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
                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.as_copy), {
                    com.lifora.core.data.capture.ClipboardHub.copy(context, "", AssistantRepository.CITATION.replace(m.text, ""))
                }, iconModifier = Modifier.size(18.dp))
                ActionIcon(Icons.Outlined.EditNote, stringResource(R.string.as_save_note), onSave, iconModifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun errorText(code: String): String = when (code.removePrefix(AssistantRepository.ERROR_PREFIX)) {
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

// Settings: see AiSettingsScreen.kt

/** "Add expense · ৳850 · বাজার" with Add / Cancel: the assistant's offer, saved only after the user agrees. */
@Composable
private fun ProposalCard(
    w: com.lifora.core.ai.WriteProposal,
    catalog: com.lifora.core.data.finance.FinanceCatalog,
    onConfirm: (accountId: String?, businessUnitId: String?, categoryId: String?) -> Unit,
    onCancel: () -> Unit,
) {
    val f = com.lifora.core.ui.LocalAppFormatter.current
    val isMoney = w.kind.isMoney
    val isTxn = w.kind == com.lifora.core.model.smart.SmartKind.EXPENSE || w.kind == com.lifora.core.model.smart.SmartKind.INCOME
    val accounts = remember(catalog) { catalog.accounts.map { it.account }.filter { !it.archived } }
    val businesses = remember(catalog) { catalog.businessUnits.filter { !it.archived } }
    val categories = remember(catalog, w.kind) {
        val kind = if (w.kind == com.lifora.core.model.smart.SmartKind.INCOME) com.lifora.core.model.finance.CategoryKind.INCOME else com.lifora.core.model.finance.CategoryKind.EXPENSE
        catalog.categories.filter { it.kind == kind && !it.archived }
    }
    // Seed from the AI's guess; a lone account is chosen for the user, otherwise they must pick one (no silent default).
    var account by remember(w.id, accounts) {
        mutableStateOf(w.proposal.accountId?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.singleOrNull()?.id)
    }
    var business by remember(w.id, account) {
        mutableStateOf(w.proposal.businessUnitId ?: accounts.firstOrNull { it.id == account }?.defaultBusinessUnitId)
    }
    var category by remember(w.id) { mutableStateOf(w.proposal.categoryId) }

    com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.as_offer, stringResource(kindName(w.kind))), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(w.proposal.lock?.let { com.lifora.core.ui.lockText(it) } ?: w.text, style = MaterialTheme.typography.bodyLarge)
        val details = listOfNotNull(
            w.proposal.amountMinor?.let { f.money(it) },
            w.proposal.person,
            w.proposal.date?.toString(),
            w.proposal.time?.toString(),
        )
        if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (isMoney && accounts.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            val none = stringResource(R.string.as_pick_none)
            com.lifora.core.ui.GlassSelect(
                label = stringResource(R.string.as_pick_account),
                items = accounts.map {
                    com.lifora.core.ui.PickItem(
                        it.id, it.name ?: it.type.name, subtitle = it.type.name,
                        icon = com.lifora.core.ui.FinanceIcons.of(it.type),
                        colors = com.lifora.core.ui.FinanceIcons.gradient(com.lifora.core.ui.FinanceIcons.accountColor(it.type)),
                    )
                },
                selected = account,
                onSelect = { account = it },
                icon = Icons.Outlined.AccountBalanceWallet,
                placeholder = stringResource(R.string.as_pick_account),
            )
            if (businesses.isNotEmpty()) {
                com.lifora.core.ui.GlassSelect(
                    label = stringResource(R.string.as_pick_business),
                    items = listOf(com.lifora.core.ui.PickItem("", none)) + businesses.map {
                        com.lifora.core.ui.PickItem(it.id, it.name ?: it.systemKey ?: none, icon = com.lifora.core.ui.FinanceIcons.of(it.icon), colors = com.lifora.core.ui.FinanceIcons.gradient(it.color))
                    },
                    selected = business ?: "",
                    onSelect = { business = it.ifEmpty { null } },
                    icon = Icons.Outlined.Business,
                )
            }
            if (isTxn && categories.isNotEmpty()) {
                com.lifora.core.ui.GlassSelect(
                    label = stringResource(R.string.as_pick_category),
                    items = listOf(com.lifora.core.ui.PickItem("", none)) + categories.map {
                        com.lifora.core.ui.PickItem(it.id, it.name ?: it.systemKey ?: none, icon = com.lifora.core.ui.FinanceIcons.of(it.icon), colors = com.lifora.core.ui.FinanceIcons.gradient(it.color))
                    },
                    selected = category ?: "",
                    onSelect = { category = it.ifEmpty { null } },
                    icon = Icons.Outlined.Category,
                )
            }
        }
        val needAccount = isMoney && accounts.isNotEmpty() && account == null
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            androidx.compose.material3.TextButton(onClick = onCancel) { Text(stringResource(R.string.as_cancel)) }
            androidx.compose.material3.TextButton(onClick = { onConfirm(account, business, category) }, enabled = !needAccount) { Text(stringResource(R.string.as_add)) }
        }
    }
}

private fun kindName(k: com.lifora.core.model.smart.SmartKind): Int = when (k) {
    com.lifora.core.model.smart.SmartKind.TASK -> R.string.as_k_task
    com.lifora.core.model.smart.SmartKind.NOTE -> R.string.as_k_note
    com.lifora.core.model.smart.SmartKind.IDEA -> R.string.as_k_idea
    com.lifora.core.model.smart.SmartKind.EXPENSE -> R.string.as_k_expense
    com.lifora.core.model.smart.SmartKind.INCOME -> R.string.as_k_income
    com.lifora.core.model.smart.SmartKind.TRANSFER -> R.string.as_k_transfer
    com.lifora.core.model.smart.SmartKind.LEND -> R.string.as_k_lend
    com.lifora.core.model.smart.SmartKind.BORROW -> R.string.as_k_borrow
    com.lifora.core.model.smart.SmartKind.SECRET -> R.string.as_k_note
    com.lifora.core.model.smart.SmartKind.SHOPPING -> R.string.as_k_shopping
    com.lifora.core.model.smart.SmartKind.PHONE_LOCK -> R.string.as_k_lock
}
