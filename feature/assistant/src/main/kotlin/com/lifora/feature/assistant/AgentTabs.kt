package com.lifora.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.ai.Skill
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR

private val Look = listOf(Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF6366F1))

/** What Lifora remembers about the user: everything can be read, changed and deleted here. */
@Composable
internal fun MemoryTab(vm: AssistantViewModel) {
    val list by vm.memories.collectAsStateWithLifecycle()
    val on by vm.remembers.collectAsStateWithLifecycle()
    val gone by vm.gone.collectAsStateWithLifecycle()
    /** Id of the memory being changed; "" = a new one. */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GradientIcon(Icons.Outlined.Psychology, Look)
                    val label = stringResource(R.string.mem_on)
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.mem_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(on, { vm.setRemembers(it) }, Modifier.semantics { contentDescription = label })
                }
            }
        }
        item { GradientButton(stringResource(R.string.mem_add), { vm.refused.value = false; editing = "" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add) }
        if (gone != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mem_gone), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.bringBack() }) { Text(stringResource(R.string.mem_undo)) }
            }
        }
        if (list.isEmpty()) item { EmptyState(Icons.Outlined.Psychology, stringResource(R.string.mem_empty), stringResource(R.string.mem_empty_msg)) }
        items(list, key = { it.id }) { m ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { vm.refused.value = false; editing = m.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.text, style = MaterialTheme.typography.bodyLarge)
                        Text(LocalAppFormatter.current.date(m.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.mem_forget), { vm.forget(m) })
                }
            }
        }
        if (list.size > 1) item { TextButton(onClick = { clearing = true }) { Text(stringResource(R.string.mem_clear), color = MaterialTheme.colorScheme.error) } }
    }
    editing?.let { id ->
        var text by rememberSaveable(id) { mutableStateOf(list.firstOrNull { it.id == id }?.text.orEmpty()) }
        val refused by vm.refused.collectAsStateWithLifecycle()
        FormSheet(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(if (id.isEmpty()) R.string.mem_add else R.string.mem_edit)) },
            text = {
                LiforaTextField(text, { text = it }, stringResource(R.string.mem_field), singleLine = false, minLines = 2, isError = refused, supporting = if (refused) stringResource(R.string.as_secret_refused) else stringResource(R.string.mem_hint))
            },
            confirmButton = { TextButton(onClick = { vm.keepMemory(id.ifEmpty { null }, text) { editing = null } }, enabled = text.isNotBlank()) { Text(stringResource(UiR.string.action_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (clearing) Sure(stringResource(R.string.mem_clear), stringResource(R.string.mem_clear_info), { clearing = false }) { vm.forgetAll() }
}

/** The skills: on or off, changed, put away, tried. The AI never adds or changes one without being told yes. */
@Composable
internal fun SkillsTab(vm: AssistantViewModel, canTry: Boolean, onTry: (Skill) -> Unit) {
    val all by vm.skills.collectAsStateWithLifecycle()
    var archived by rememberSaveable { mutableStateOf(false) }
    /** Id of the skill on the screen; "" = a new one. */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val list = all.filter { it.archived == archived }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.sk_info), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { GradientButton(stringResource(R.string.skill_new), { vm.refused.value = false; editing = "" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!archived, { archived = false }, { Text(stringResource(R.string.sk_active)) })
                FilterChip(archived, { archived = true }, { Text(stringResource(R.string.sk_archive_list)) })
            }
        }
        if (list.isEmpty()) item { EmptyState(Icons.Outlined.AutoFixHigh, stringResource(R.string.sk_empty), stringResource(R.string.sk_empty_msg)) }
        items(list, key = { it.id }) { s ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { vm.refused.value = false; editing = s.id }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GradientIcon(Icons.Outlined.AutoFixHigh, if (s.active) Look else listOf(Color(0xFF94A3B8), Color(0xFF64748B)))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                        Text(s.whenTo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (s.uses > 0) Text(stringResource(R.string.sk_uses, LocalAppFormatter.current.number(s.uses.toLong())), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (!s.archived) Switch(s.enabled, { vm.setEnabled(s, it) }, Modifier.semantics { contentDescription = s.name })
                }
            }
        }
    }
    editing?.let { id ->
        val skill = all.firstOrNull { it.id == id }
        if (id.isEmpty() || skill != null) SkillSheet(vm, skill, canTry, { editing = null }, onTry)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillSheet(vm: AssistantViewModel, s: Skill?, canTry: Boolean, onDismiss: () -> Unit, onTry: (Skill) -> Unit) {
    var name by rememberSaveable(s?.id) { mutableStateOf(s?.name.orEmpty()) }
    var whenTo by rememberSaveable(s?.id) { mutableStateOf(s?.whenTo.orEmpty()) }
    var how by rememberSaveable(s?.id) { mutableStateOf(s?.how.orEmpty()) }
    var earlier by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val refused by vm.refused.collectAsStateWithLifecycle()
    val same = s != null && s.name == name && s.whenTo == whenTo && s.how == how
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (s == null) R.string.skill_new else R.string.skill_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.sk_name))
                LiforaTextField(whenTo, { whenTo = it }, stringResource(R.string.sk_when), singleLine = false, supporting = stringResource(R.string.sk_when_hint))
                LiforaTextField(how, { how = it }, stringResource(R.string.sk_how), singleLine = false, minLines = 5, supporting = stringResource(R.string.sk_how_hint))
                if (refused) Text(stringResource(R.string.as_secret_refused), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (s != null) {
                    if (canTry && same && s.active) GradientButton(stringResource(R.string.sk_try), { onDismiss(); onTry(s) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.PlayArrow)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(stringResource(if (s.archived) R.string.sk_unarchive else R.string.sk_archive), { vm.archive(s); onDismiss() })
                        GlassButton(stringResource(R.string.sk_versions), { earlier = !earlier }, selected = earlier)
                        GlassButton(stringResource(R.string.as_delete), { deleting = true })
                    }
                    if (earlier) {
                        val versions by remember(s.id) { vm.versions(s.id) }.collectAsStateWithLifecycle(initialValue = emptyList())
                        if (versions.isEmpty()) Text(stringResource(R.string.sk_no_versions), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        versions.forEach { v ->
                            // Puts the old words into the form; they count once "Save" is pressed.
                            GlassCard(Modifier.fillMaxWidth(), onClick = { name = v.name; whenTo = v.whenTo; how = v.how }) {
                                Text(LocalAppFormatter.current.dateTime(v.at), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(v.how, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.saveSkill(s?.id, name, whenTo, how, onDismiss) }, enabled = name.isNotBlank() && how.isNotBlank() && !same) { Text(stringResource(UiR.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
    if (deleting && s != null) Sure(stringResource(R.string.skill_delete), stringResource(R.string.sk_delete_info, s.name), { deleting = false }) { vm.deleteSkill(s.id); onDismiss() }
}
