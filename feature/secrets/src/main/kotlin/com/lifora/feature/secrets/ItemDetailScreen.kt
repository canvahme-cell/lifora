package com.lifora.feature.secrets

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.secrets.VaultState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.security.vault.Totp
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lifora.core.ui.R as UiR

@Composable
fun ItemDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onOpenItem: (String) -> Unit, viewModel: ItemDetailViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val vault by viewModel.state.collectAsStateWithLifecycle()
    val gone by viewModel.gone.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copiedMsg = stringResource(R.string.sec_copied)
    var confirm by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vault, gone) { if (vault != VaultState.UNLOCKED || gone) onBack() }
    val item = items.firstOrNull { it.id == viewModel.id }
    val usedBy = items.filter { viewModel.id in it.links }
    val linked = item?.links?.mapNotNull { id -> items.firstOrNull { it.id == id } }.orEmpty()
    // "Save as" for a vault file (a keystore…): Android asks where; every export is in the history.
    var saving by remember { mutableStateOf<com.lifora.core.model.secrets.FileRef?>(null) }
    val savedMsg = stringResource(R.string.sec_file_saved)
    val saveTo = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val ref = saving
        if (uri != null && ref != null) viewModel.exportFile(ref, uri) { ok -> if (ok) scope.launch { snackbar.showSnackbar(savedMsg) } }
        saving = null
    }
    val onCopy: (String, String) -> Unit = { label, value ->
        viewModel.copy(label, value)
        scope.launch { snackbar.showSnackbar(copiedMsg) }
    }
    val onFile: (com.lifora.core.model.secrets.FileRef) -> Unit = { ref -> saving = ref; saveTo.launch(ref.name) }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(item?.title.orEmpty(), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
                if (item != null) {
                    GlassIconButton(if (item.favorite) Icons.Filled.Star else Icons.Outlined.StarOutline, stringResource(R.string.sec_favorite), { viewModel.toggleFavorite(item) })
                    GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.sec_edit), { onEdit(item.id) })
                    val copySuffix = stringResource(R.string.sec_copy_suffix)
                    GlassIconButton(Icons.Outlined.FileCopy, stringResource(R.string.sec_duplicate), { viewModel.duplicate(item, copySuffix) { onOpenItem(it) } })
                    GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.sec_delete), { confirm = true })
                }
            }
            if (item == null) return@Column
            val t = item.templateEnum
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = "head") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(0)) {
                        GradientIcon(t.icon(), t.colors(), size = 52.dp, iconSize = 26.dp, shape = RoundedCornerShape(17.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(t.label(), style = MaterialTheme.typography.titleMedium)
                            if (item.tags.isNotEmpty()) Text(item.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                // A project at a glance: its parts by setup, files kept, keys and dates running out.
                if (item.sections.isNotEmpty()) item(key = "summary") {
                    val now = System.currentTimeMillis()
                    val files = item.allFields().count { it.second.type == FieldType.FILE && it.second.value.isNotBlank() }
                    val soon = item.allFields().count { (_, fl) -> com.lifora.core.data.secrets.VaultExpiry.isExpiryField(fl) && (fl.value.toLongOrNull()?.let { it - now <= 60 * 86_400_000L } == true) }
                    val byEnv = item.sections.groupBy { it.env }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sec_summary), style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOfNotNull(
                                stringResource(R.string.sec_summary_parts, item.sections.size),
                                *listOf("prod", "staging", "dev").mapNotNull { e -> byEnv[e]?.let { envLabel(e) + " " + it.size } }.toTypedArray(),
                                if (files > 0) stringResource(R.string.sec_summary_files, files) else null,
                                if (soon > 0) "⏳ " + stringResource(R.string.sec_h_expiring, soon) else null,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.sections.forEach { s -> androidx.compose.material3.AssistChip({}, { Text(s.title.ifBlank { s.templateEnum.label() } + if (s.env.isNotBlank()) " · " + envLabel(s.env) else "") }) }
                        }
                    }
                }
                items(item.fields.filter { it.value.isNotEmpty() }, key = { it.id }) { field ->
                    FieldView(field, onCopy = onCopy, onReveal = viewModel::revealed, onFile = onFile)
                }
                // Sections: each with its own fields; a signing key also gets copy-ready snippets.
                item.sections.forEach { s ->
                    item(key = "sh" + s.id) { SectionTitle(s.title.ifBlank { s.templateEnum.label() } + if (s.env.isNotBlank()) " · " + envLabel(s.env) else "") }
                    items(s.fields.filter { it.value.isNotEmpty() }, key = { s.id + it.id }) { field ->
                        FieldView(field, onCopy = onCopy, onReveal = viewModel::revealed, onFile = onFile)
                    }
                    if (s.templateEnum.isSigning || s.fields.any { it.labelKey == "keystore_file" }) {
                        item(key = "snip" + s.id) { SigningSnippetsCard(s.fields, viewModel, onCopy) }
                    }
                }
                if (item.templateEnum == com.lifora.core.model.secrets.SecretTemplate.SIGNING_KEY) {
                    item(key = "snip-item") { SigningSnippetsCard(item.fields, viewModel, onCopy) }
                }
                if (item.notes.isNotBlank()) {
                    item(key = "notes") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.sec_notes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(item.notes, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (linked.isNotEmpty()) {
                    item(key = "lh") { SectionTitle(stringResource(R.string.sec_links)) }
                    items(linked, key = { "l" + it.id }) { SecretRow(it, items) { onOpenItem(it.id) } }
                }
                if (usedBy.isNotEmpty()) {
                    item(key = "uh") { SectionTitle(stringResource(R.string.sec_used_by)) }
                    items(usedBy, key = { "u" + it.id }) { SecretRow(it, items) { onOpenItem(it.id) } }
                }
                if (history.isNotEmpty()) {
                    item(key = "hh") { SectionTitle(stringResource(R.string.sec_history)) }
                    item(key = "hist") {
                        GlassCard(Modifier.fillMaxWidth()) {
                            history.take(12).forEach { e ->
                                Row(Modifier.padding(vertical = 2.dp)) {
                                    Text(e.action.label(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(f.dateTime(e.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    if (confirm) ConfirmDialog(stringResource(R.string.sec_delete_q), stringResource(R.string.sec_delete_msg), stringResource(R.string.sec_delete), viewModel::moveToTrash, { confirm = false })
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
}

@Composable
private fun FieldView(field: SecretField, onCopy: (String, String) -> Unit, onReveal: () -> Unit, onFile: (com.lifora.core.model.secrets.FileRef) -> Unit = {}) {
    val f = LocalAppFormatter.current
    var shown by rememberSaveable { mutableStateOf(false) }
    val label = field.displayLabel()
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (field.type) {
                    FieldType.OTP -> TotpView(field.value, onCopy = { code -> onCopy(label, code) })
                    FieldType.FILE -> {
                        val ref = com.lifora.core.model.secrets.FileRef.decode(field.value)
                        Text(
                            ref?.let { it.name + " · " + android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, it.size) } ?: "—",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (ref != null) androidx.compose.material3.TextButton(onClick = { onFile(ref) }) { Text(stringResource(R.string.sec_save_as)) }
                    }
                    FieldType.DATE -> Text(field.value.toLongOrNull()?.let { f.date(it) } ?: field.value, style = MaterialTheme.typography.bodyLarge)
                    else -> {
                        val hidden = field.type.hidden && !shown
                        Text(
                            if (hidden) "••••••••••" else field.value,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (field.type.hidden) FontFamily.Monospace else MaterialTheme.typography.bodyLarge.fontFamily),
                            maxLines = if (hidden) 1 else 12,
                        )
                    }
                }
            }
            if (field.type.hidden && field.type != FieldType.OTP) {
                ActionIcon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (shown) R.string.sec_hide else R.string.sec_show), {
                    if (!shown) onReveal()
                    shown = !shown
                })
            }
            if (field.type != FieldType.OTP && field.type != FieldType.FILE) {
                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.sec_copy), { onCopy(label, field.value) })
            }
        }
        // Earlier values (the last five), hidden until shown.
        if (field.history.isNotEmpty()) {
            var open by rememberSaveable { mutableStateOf(false) }
            androidx.compose.material3.TextButton(onClick = { if (!open) onReveal(); open = !open }) {
                Text(stringResource(R.string.sec_history_values, field.history.size), style = MaterialTheme.typography.labelMedium)
            }
            if (open) field.history.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.date(h.changedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(90.dp))
                    Text(h.value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), maxLines = 1, modifier = Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.sec_copy), { onCopy(label, h.value) })
                }
            }
        }
    }
}

/**
 * Copy-ready text for a signing key: keystore.properties, Gradle signingConfigs, the GitHub Actions secrets (with the
 * keystore as base64) and the SHA-1 / SHA-256 for Firebase and Google Sign-in.
 */
@Composable
private fun SigningSnippetsCard(fields: List<SecretField>, viewModel: ItemDetailViewModel, onCopy: (String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    fun v(key: String) = fields.firstOrNull { it.labelKey == key }?.value.orEmpty()
    val ref = fields.firstOrNull { it.type == FieldType.FILE }?.let { com.lifora.core.model.secrets.FileRef.decode(it.value) }
    val fileName = ref?.name ?: "upload.p12"
    val props = stringResource(R.string.sec_snip_props)
    val gradle = stringResource(R.string.sec_snip_gradle)
    val github = stringResource(R.string.sec_snip_github)
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.sec_snippets), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.AssistChip({ onCopy(props, com.lifora.core.data.secrets.SigningSnippets.keystoreProperties(fileName, v("keystore_password"), v("key_alias"), v("key_password"))) }, { Text(props) })
            androidx.compose.material3.AssistChip({ onCopy(gradle, com.lifora.core.data.secrets.SigningSnippets.gradle()) }, { Text(gradle) })
            if (ref != null) androidx.compose.material3.AssistChip({
                scope.launch {
                    viewModel.fileBase64(ref)?.let { b64 -> onCopy(github, com.lifora.core.data.secrets.SigningSnippets.githubSecrets(b64, v("keystore_password"), v("key_alias"), v("key_password"))) }
                }
            }, { Text(github) })
            if (v("sha1").isNotBlank()) androidx.compose.material3.AssistChip({ onCopy("SHA-1", v("sha1")) }, { Text("SHA-1") })
            if (v("sha256").isNotBlank()) androidx.compose.material3.AssistChip({ onCopy("SHA-256", v("sha256")) }, { Text("SHA-256") })
        }
    }
}

/** Live 2FA code with a ring showing the seconds left. */
@Composable
internal fun TotpView(setup: String, onCopy: (String) -> Unit) {
    val params = remember(setup) { Totp.parse(setup) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(params) {
        while (params != null) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    if (params == null) {
        Text("—", style = MaterialTheme.typography.bodyLarge)
        return
    }
    val code = Totp.code(params, now)
    val left = Totp.secondsLeft(params, now)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(code.chunked(3).joinToString(" "), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        CircularProgressIndicator(progress = { left / params.period.toFloat() }, modifier = Modifier.size(22.dp), strokeWidth = 3.dp)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.sec_code_expires, left.toString()), style = MaterialTheme.typography.labelMedium)
        ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.sec_copy), { onCopy(code) })
    }
}

