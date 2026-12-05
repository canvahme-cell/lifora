package com.lifora.feature.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AiConnection
import com.lifora.core.ai.AiException
import com.lifora.core.ai.AiProvider
import com.lifora.core.ai.AiSettings
import com.lifora.core.ai.AiTask
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.RouteStep
import com.lifora.core.common.Ids
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@HiltViewModel
class AiSettingsViewModel @Inject constructor(private val repo: AssistantRepository) : ViewModel() {
    val settings: StateFlow<AiSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AiSettings())
    val busy = MutableStateFlow(false)
    /** A message code or "MODELS:n" / "TEST_OK". */
    val message = MutableStateFlow<String?>(null)

    init { viewModelScope.launch { repo.prepare() } }

    private fun run(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        message.value = null
        viewModelScope.launch {
            try { block() } catch (e: AiException) { message.value = e.kind.name } catch (e: Exception) { message.value = AiException.Kind.NETWORK.name } finally { busy.value = false }
        }
    }

    fun save(c: AiConnection, key: String?) = run { message.value = "MODELS:" + repo.saveConnection(c, key) }
    fun delete(id: String) = run { repo.deleteConnection(id) }
    fun test(step: RouteStep) = run { message.value = if (repo.test(step.connectionId, step.model)) "TEST_OK" else AiException.Kind.SERVER.name }
    fun setRoute(task: AiTask, steps: List<RouteStep>) = viewModelScope.launch { repo.setRoute(task, steps) }
    fun clearMessage() { message.value = null }
}

@Composable
internal fun AiProvider.label(): String = when (this) {
    AiProvider.CLAUDE -> "Claude"
    AiProvider.OPENAI -> stringResource(R.string.ai_type_openai)
    AiProvider.GEMINI -> "Gemini"
    AiProvider.OPENROUTER -> "OpenRouter"
}

private fun AiProvider.colors() = when (this) {
    AiProvider.CLAUDE -> listOf(Color(0xFFD97706), Color(0xFFF59E0B))
    AiProvider.OPENAI -> listOf(Color(0xFF10B981), Color(0xFF0EA5E9))
    AiProvider.GEMINI -> listOf(Color(0xFF6366F1), Color(0xFF06B6D4))
    AiProvider.OPENROUTER -> listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))
}

@Composable
private fun AiTask.label(): String = stringResource(
    when (this) {
        AiTask.INBOX -> R.string.ai_task_inbox
        AiTask.VISION -> R.string.ai_task_vision
        AiTask.ASSISTANT -> R.string.ai_task_assistant
    },
)

@Composable
private fun messageText(m: String): String = when {
    m.startsWith("MODELS:") -> m.removePrefix("MODELS:").toInt().let { n -> if (n >= 0) stringResource(R.string.ai_models_found, n) else stringResource(R.string.ai_models_unread) }
    m == "TEST_OK" -> stringResource(R.string.ai_test_ok)
    else -> errorText(m)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(onBack: () -> Unit, viewModel: AiSettingsViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var editing by remember2<AiConnection?>(null)
    var adding by rememberSaveable { mutableStateOf(false) }
    var addStepFor by rememberSaveable { mutableStateOf<AiTask?>(null) }
    val setup = s.setup

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.as_settings), onBack = onBack, backDescription = stringResource(UiR.string.action_back), actions = {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            com.lifora.core.designsystem.component.GlassIconButton(Icons.Outlined.Add, stringResource(R.string.ai_add_connection), { adding = true })
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            message?.let { m ->
                Text(messageText(m), style = MaterialTheme.typography.bodyMedium, color = if (m == "TEST_OK" || m.startsWith("MODELS:") && !m.endsWith("-1")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            SectionHeader(stringResource(R.string.ai_connections))
            if (setup.connections.isEmpty()) {
                Text(stringResource(R.string.as_setup_msg), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            setup.connections.forEach { c ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(Icons.Outlined.AutoAwesome, c.provider.colors(), size = 38.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleMedium)
                            val host = runCatching { Uri.parse(c.baseUrl).host }.getOrNull()
                            Text(
                                listOfNotNull(c.provider.label(), host, stringResource(R.string.ai_n_models, c.models.size), if (c.id in s.keySet) null else stringResource(R.string.ai_no_key))
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val usd = s.connectionUsd[c.id] ?: 0.0
                            if (usd > 0 || c.monthlyCapUsd > 0) {
                                Text(
                                    stringResource(R.string.ai_month_usd, String.format(java.util.Locale.US, "%.3f", usd)) +
                                        if (c.monthlyCapUsd > 0) " / " + String.format(java.util.Locale.US, "%.2f", c.monthlyCapUsd) else "",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                        ActionIcon(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), { editing = c })
                        ActionIcon(Icons.Outlined.DeleteOutline, stringResource(UiR.string.action_delete), { viewModel.delete(c.id) })
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.ai_routes), Modifier.weight(1f))
                InfoTip(stringResource(R.string.ai_routes), stringResource(R.string.ai_routes_info))
            }
            AiTask.entries.forEach { task ->
                val steps = setup.route(task)
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(task.label(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        ActionIcon(Icons.Outlined.Add, stringResource(R.string.ai_add_step), { addStepFor = task }, enabled = setup.connections.isNotEmpty())
                    }
                    if (steps.isEmpty()) Text(stringResource(R.string.ai_no_steps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    steps.forEachIndexed { i, st ->
                        val c = setup.connection(st.connectionId)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${f.number((i + 1).toLong())}.", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(st.model, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(c?.name ?: "?", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ActionIcon(Icons.Outlined.NetworkCheck, stringResource(R.string.ai_test), { viewModel.test(st) })
                            if (i > 0) ActionIcon(Icons.Outlined.KeyboardArrowUp, stringResource(UiR.string.action_move_up), {
                                viewModel.setRoute(task, steps.toMutableList().apply { add(i - 1, removeAt(i)) })
                            })
                            ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_remove), { viewModel.setRoute(task, steps.filterIndexed { j, _ -> j != i }) })
                        }
                    }
                }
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

    if (adding || editing != null) {
        ConnectionSheet(
            initial = editing,
            hasKey = editing?.id in s.keySet,
            onSave = { c, key -> viewModel.save(c, key); adding = false; editing = null },
            onDismiss = { adding = false; editing = null },
        )
    }

    addStepFor?.let { task ->
        var conn by rememberSaveable { mutableStateOf<String?>(setup.connections.singleOrNull()?.id) }
        val c = conn?.let { setup.connection(it) }
        if (c == null) {
            PickerSheet(
                title = stringResource(R.string.ai_pick_connection),
                items = setup.connections.map { PickItem(it.id, it.name, it.provider.label(), Icons.Outlined.AutoAwesome, it.provider.colors()) },
                selected = null, onPick = { conn = it }, onDismiss = { if (conn == null) addStepFor = null }, searchable = false,
            )
        } else {
            var typed by rememberSaveable { mutableStateOf("") }
            if (c.models.isEmpty()) {
                FormSheet(
                    onDismissRequest = { addStepFor = null },
                    title = { Text(stringResource(R.string.ai_model_name)) },
                    text = { LiforaTextField(typed, { typed = it }, stringResource(R.string.as_model_field), supporting = stringResource(R.string.as_model_hint)) },
                    confirmButton = {
                        TextButton(onClick = { viewModel.setRoute(task, setup.route(task) + RouteStep(c.id, typed.trim())); addStepFor = null }, enabled = typed.isNotBlank()) {
                            Text(stringResource(UiR.string.action_save))
                        }
                    },
                )
            } else {
                PickerSheet(
                    title = stringResource(R.string.ai_pick_model, c.name),
                    items = c.models.sortedBy { if (it.endsWith(":free")) 0 else 1 }.map { PickItem(it, it, if (it.endsWith(":free")) stringResource(R.string.ai_free) else null) },
                    selected = null,
                    onPick = { m -> viewModel.setRoute(task, setup.route(task) + RouteStep(c.id, m)) },
                    onDismiss = { addStepFor = null },
                )
            }
        }
    }
}

@Composable
private fun <T> remember2(initial: T) = androidx.compose.runtime.remember { mutableStateOf(initial) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionSheet(initial: AiConnection?, hasKey: Boolean, onSave: (AiConnection, String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var provider by rememberSaveable { mutableStateOf(initial?.provider ?: AiProvider.CLAUDE) }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var base by rememberSaveable { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var key by rememberSaveable { mutableStateOf("") }
    var cap by rememberSaveable { mutableStateOf(initial?.monthlyCapUsd?.takeIf { it > 0 }?.toString().orEmpty()) }
    val defaultName = provider.label()
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.ai_add_connection else R.string.ai_edit_connection)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initial == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProvider.entries.forEach { p -> FilterChip(selected = p == provider, onClick = { provider = p }, label = { Text(p.label()) }) }
                    }
                }
                LiforaTextField(name, { name = it }, stringResource(R.string.ai_conn_name), supporting = stringResource(R.string.ai_conn_name_hint, defaultName))
                if (provider != AiProvider.GEMINI) {
                    LiforaTextField(base, { base = it.trim() }, stringResource(R.string.ai_base_url), keyboardType = KeyboardType.Uri, supporting = stringResource(R.string.ai_base_url_hint))
                }
                LiforaTextField(
                    key, { key = it }, stringResource(if (hasKey) R.string.ai_key_replace else R.string.as_key_field),
                    visualTransformation = PasswordVisualTransformation(), supporting = stringResource(R.string.as_key_saved),
                )
                LiforaTextField(cap, { cap = it.filter { ch -> ch.isDigit() || ch == '.' } }, stringResource(R.string.ai_cap), keyboardType = KeyboardType.Decimal, supporting = stringResource(R.string.ai_cap_hint))
                if (base.isNotBlank()) Text(stringResource(R.string.ai_third_party_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                    Text(stringResource(R.string.as_key_get))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val c = (initial ?: AiConnection(Ids.newId(System.currentTimeMillis()), "", provider)).copy(
                        name = name.trim().ifEmpty { defaultName }, provider = provider, baseUrl = if (provider == AiProvider.GEMINI) "" else base,
                        monthlyCapUsd = cap.toDoubleOrNull() ?: 0.0,
                    )
                    onSave(c, key.takeIf { it.isNotBlank() })
                },
                enabled = initial != null || key.isNotBlank(),
            ) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
