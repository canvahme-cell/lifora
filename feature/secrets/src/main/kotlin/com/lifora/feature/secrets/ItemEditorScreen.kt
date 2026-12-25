package com.lifora.feature.secrets

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.StarOutline
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.ItemKind
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.security.vault.PasswordGenerator
import com.lifora.core.security.vault.PasswordOptions
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR

@Composable
fun ItemEditorScreen(onBack: () -> Unit, onSaved: () -> Unit, viewModel: ItemEditorViewModel = hiltViewModel()) {
    val st by viewModel.state.collectAsStateWithLifecycle()
    val all by viewModel.allItems.collectAsStateWithLifecycle()
    var generatorFor by rememberSaveable { mutableStateOf<String?>(null) }
    var addField by rememberSaveable { mutableStateOf(false) }
    var linkPicker by rememberSaveable { mutableStateOf(false) }
    // Which section a new field goes to (null = the item's own fields), which file field is being filled.
    var addFieldTo by rememberSaveable { mutableStateOf<String?>(null) }
    var addSection by rememberSaveable { mutableStateOf(false) }
    var fileFor by rememberSaveable { mutableStateOf<Pair<String?, String>?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val target = fileFor
        if (uri != null && target != null) viewModel.attachFile(target.first, target.second, uri, context)
        fileFor = null
    }
    LaunchedEffect(st.done) { if (st.done) onSaved() }
    val item = st.item
    val t = item.templateEnum

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(
            title = if (item.id.isEmpty()) t.label() else item.title,
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        ) {
            GlassIconButton(
                if (item.favorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                stringResource(R.string.sec_favorite),
                { viewModel.update { it.copy(favorite = !it.favorite) } },
            )
        }
        if (!st.loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LiforaTextField(
                item.title, { v -> viewModel.update { it.copy(title = v) } }, stringResource(R.string.sec_title_label),
                isError = st.titleError, supporting = if (st.titleError) stringResource(R.string.sec_err_title) else null,
            )
            item.fields.forEachIndexed { index, field ->
                FieldEditor(
                    field,
                    onValue = { viewModel.setField(field.id, it) },
                    onLabel = { viewModel.renameField(field.id, it) },
                    onRemove = { viewModel.removeField(field.id) },
                    onUp = if (index > 0) ({ viewModel.moveField(field.id, -1) }) else null,
                    onDown = if (index < item.fields.lastIndex) ({ viewModel.moveField(field.id, 1) }) else null,
                    onGenerate = { generatorFor = field.id },
                    onPickFile = { fileFor = null to field.id; pickFile.launch(arrayOf("*/*")) },
                    onReadKeystore = { viewModel.readKeystore(null, field.id) },
                )
            }
            GlassButton(stringResource(R.string.sec_add_field), { addFieldTo = null; addField = true }, modifier = Modifier.fillMaxWidth())

            // Sections: this item's own parts (an app's upload key, Firebase…), each with its own fields.
            item.sections.forEachIndexed { si, section ->
                SectionEditor(
                    section, st.keystoreMsg,
                    onTitle = { v -> viewModel.updateSection(section.id) { it.copy(title = v) } },
                    onToggle = { viewModel.updateSection(section.id) { it.copy(collapsed = !it.collapsed) } },
                    onUp = if (si > 0) ({ viewModel.moveSection(section.id, -1) }) else null,
                    onDown = if (si < item.sections.lastIndex) ({ viewModel.moveSection(section.id, 1) }) else null,
                    onRemove = { viewModel.removeSection(section.id) },
                    onSplit = { viewModel.splitSection(section.id) },
                    onAddField = { addFieldTo = section.id; addField = true },
                    onEnv = { e -> viewModel.updateSection(section.id) { it.copy(env = if (it.env == e) "" else e) } },
                    onDuplicate = { viewModel.duplicateSection(section.id) },
                ) { index, field ->
                    FieldEditor(
                        field,
                        onValue = { viewModel.setSectionField(section.id, field.id, it) },
                        onLabel = { viewModel.renameSectionField(section.id, field.id, it) },
                        onRemove = { viewModel.removeSectionField(section.id, field.id) },
                        onUp = if (index > 0) ({ viewModel.moveSectionField(section.id, field.id, -1) }) else null,
                        onDown = if (index < section.fields.lastIndex) ({ viewModel.moveSectionField(section.id, field.id, 1) }) else null,
                        onGenerate = { generatorFor = section.id + "/" + field.id },
                        onPickFile = { fileFor = section.id to field.id; pickFile.launch(arrayOf("*/*")) },
                        onReadKeystore = { viewModel.readKeystore(section.id, field.id) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassButton(stringResource(R.string.sec_add_section), { addSection = true }, modifier = Modifier.weight(1f))
                com.lifora.core.designsystem.component.InfoTip(stringResource(R.string.sec_add_section), stringResource(R.string.sec_sections_info))
            }

            // Links: e.g. an app → its GitHub account, database and API keys.
            Text(stringResource(R.string.sec_links), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            item.links.mapNotNull { id -> all.firstOrNull { it.id == id } }.forEach { linked ->
                SecretRow(linked, all) { viewModel.toggleLink(linked.id) }
                // Only this project uses it: make it a section here (its own item goes to Trash on save).
                TextButton(onClick = { viewModel.pullIn(linked) }) { Text(stringResource(R.string.sec_pull_in)) }
            }
            GlassButton(stringResource(R.string.sec_link_add), { linkPicker = true }, modifier = Modifier.fillMaxWidth())

            LiforaTextField(item.tags.joinToString(", "), { v -> viewModel.update { it.copy(tags = v.split(',').map(String::trim).filter(String::isNotEmpty)) } }, stringResource(R.string.sec_tags))
            LiforaTextField(item.notes, { v -> viewModel.update { it.copy(notes = v) } }, stringResource(R.string.sec_notes), singleLine = false, minLines = 3)
            if (item.id.isEmpty()) {
                TextButton(onClick = viewModel::saveAsTemplate) { Text(stringResource(R.string.sec_save_as_template)) }
                if (st.templateSaved) Text(stringResource(R.string.sec_template_saved), style = MaterialTheme.typography.bodySmall, color = LiforaThemeExtras.colors.income)
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.sec_save), onClick = viewModel::save, modifier = Modifier.fillMaxWidth())
        }
    }

    generatorFor?.let { fid ->
        GeneratorSheet(onUse = { pw ->
            if (fid.contains('/')) viewModel.setSectionField(fid.substringBefore('/'), fid.substringAfter('/'), pw) else viewModel.setField(fid, pw)
        }, onDismiss = { generatorFor = null })
    }
    if (addSection) {
        FormSheet(
            onDismissRequest = { addSection = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_add_section)) },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    com.lifora.core.model.secrets.SectionTemplate.entries.forEach { s ->
                        val name = s.label()
                        TextButton(onClick = { viewModel.addSection(s, if (s == com.lifora.core.model.secrets.SectionTemplate.CUSTOM) "" else name); addSection = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addSection = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (addField) {
        var label by rememberSaveable { mutableStateOf("") }
        var type by rememberSaveable { mutableStateOf(FieldType.TEXT) }
        FormSheet(
            onDismissRequest = { addField = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_add_field)) },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(label, { label = it }, stringResource(R.string.sec_field_label))
                    Text(stringResource(R.string.sec_field_type), style = MaterialTheme.typography.labelLarge)
                    FieldType.entries.forEach { ft ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(type == ft, { type = ft })
                            Icon(ft.icon(), null, Modifier.padding(end = 8.dp))
                            Text(ft.label())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    addFieldTo?.let { sid -> viewModel.addSectionField(sid, label.trim(), type) } ?: viewModel.addField(label.trim(), type)
                    addField = false
                }, enabled = label.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { addField = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (linkPicker) LinkPickerSheet(all.filter { it.kind == ItemKind.ITEM && it.id != item.id }, item.links, viewModel::toggleLink) { linkPicker = false }
}

@Composable
private fun FieldEditor(
    field: SecretField,
    onValue: (String) -> Unit,
    onLabel: (String) -> Unit,
    onRemove: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onGenerate: () -> Unit,
    onPickFile: () -> Unit = {},
    onReadKeystore: () -> Unit = {},
) {
    val label = field.displayLabel()
    var renaming by rememberSaveable { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(field.type.icon(), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            onUp?.let { ActionIcon(Icons.Outlined.KeyboardArrowUp, stringResource(com.lifora.core.ui.R.string.action_move_up), it) }
            onDown?.let { ActionIcon(Icons.Outlined.KeyboardArrowDown, stringResource(com.lifora.core.ui.R.string.action_move_down), it) }
            ActionIcon(Icons.Outlined.Close, stringResource(R.string.sec_remove_field), onRemove)
        }
        Box(Modifier.padding(end = 8.dp)) {
            when (field.type) {
                FieldType.PASSWORD, FieldType.PIN -> SecretTextField(
                    field.value, onValue, label,
                    trailingExtra = if (field.type == FieldType.PASSWORD) ({
                        ActionIcon(Icons.Outlined.AutoAwesome, stringResource(R.string.sec_generate), onGenerate)
                    }) else null,
                )
                FieldType.SECRET, FieldType.OTP -> Column {
                    SecretTextField(field.value, onValue, label, singleLine = false)
                    if (field.value.isEmpty()) com.lifora.core.ui.PasteSecretButton(onPaste = onValue)
                }
                FieldType.MULTILINE -> LiforaTextField(field.value, onValue, label, singleLine = false, minLines = 3)
                FieldType.FILE -> {
                    // A file kept encrypted in the vault: its name and size, choose another, and read a keystore.
                    val ref = com.lifora.core.model.secrets.FileRef.decode(field.value)
                    Column {
                        if (ref != null) Text(ref.name + " · " + android.text.format.Formatter.formatShortFileSize(androidx.compose.ui.platform.LocalContext.current, ref.size), style = MaterialTheme.typography.bodyMedium)
                        Row {
                            TextButton(onClick = onPickFile) { Text(stringResource(if (ref == null) R.string.sec_choose_file else R.string.sec_change_file)) }
                            val keystore = field.labelKey == "keystore_file" || ref?.name?.lowercase()?.let { n -> n.endsWith(".p12") || n.endsWith(".jks") || n.endsWith(".keystore") || n.endsWith(".pfx") } == true
                            if (ref != null && keystore) TextButton(onClick = onReadKeystore) { Text(stringResource(R.string.sec_read_keystore)) }
                        }
                    }
                }
                FieldType.DATE -> {
                    val millis = field.value.toLongOrNull()
                    DateRow(label, millis, { v -> onValue(v?.toString().orEmpty()) }, clearable = true)
                }
                else -> LiforaTextField(
                    field.value, onValue, label,
                    keyboardType = when (field.type) {
                        FieldType.EMAIL -> KeyboardType.Email
                        FieldType.URL -> KeyboardType.Uri
                        FieldType.PHONE -> KeyboardType.Phone
                        FieldType.NUMBER -> KeyboardType.Number
                        else -> KeyboardType.Text
                    },
                )
            }
        }
        if (field.labelKey == null) {
            TextButton(onClick = { renaming = true }) { Text(stringResource(R.string.sec_field_label), style = MaterialTheme.typography.labelMedium) }
        }
    }
    if (renaming) {
        var text by rememberSaveable { mutableStateOf(field.label) }
        FormSheet(
            onDismissRequest = { renaming = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_field_label)) },
            text = { LiforaTextField(text, { text = it }, stringResource(R.string.sec_field_label)) },
            confirmButton = { TextButton(onClick = { onLabel(text.trim()); renaming = false }, enabled = text.isNotBlank()) { Text(stringResource(UiR.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GeneratorSheet(onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    var opts by androidx.compose.runtime.remember { mutableStateOf(PasswordOptions()) }
    var pw by rememberSaveable { mutableStateOf(PasswordGenerator.generate(PasswordOptions())) }
    fun regen(o: PasswordOptions) {
        opts = o
        pw = PasswordGenerator.generate(o)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.sec_generator), style = MaterialTheme.typography.headlineSmall)
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text(pw, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace))
                Spacer(Modifier.height(6.dp))
                StrengthPill(pw)
            }
            Text(stringResource(R.string.sec_length, f.number(opts.length.toLong())), style = MaterialTheme.typography.labelLarge)
            Slider(opts.length.toFloat(), { regen(opts.copy(length = it.toInt())) }, valueRange = 8f..64f)
            ChipSelector(
                listOf(
                    ChipOption("u", stringResource(R.string.sec_upper), color = if (opts.upper) 0xFF6366F1 else 0xFF94A3B8),
                    ChipOption("l", stringResource(R.string.sec_lower), color = if (opts.lower) 0xFF6366F1 else 0xFF94A3B8),
                    ChipOption("d", stringResource(R.string.sec_digits), color = if (opts.digits) 0xFF6366F1 else 0xFF94A3B8),
                    ChipOption("s", stringResource(R.string.sec_symbols), color = if (opts.symbols) 0xFF6366F1 else 0xFF94A3B8),
                ),
                selected = null,
                onSelect = { k ->
                    regen(
                        when (k) {
                            "u" -> opts.copy(upper = !opts.upper)
                            "l" -> opts.copy(lower = !opts.lower)
                            "d" -> opts.copy(digits = !opts.digits)
                            else -> opts.copy(symbols = !opts.symbols)
                        },
                    )
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sec_ambiguous), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(opts.avoidAmbiguous, { regen(opts.copy(avoidAmbiguous = it)) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(stringResource(R.string.sec_regenerate), { regen(opts) }, modifier = Modifier.weight(1f))
                GradientButton(stringResource(R.string.sec_use), { onUse(pw); onDismiss() }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkPickerSheet(items: List<com.lifora.core.model.secrets.SecretItem>, selected: List<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        LazyColumn(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().heightIn(max = 560.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            item { Text(stringResource(R.string.sec_link_add), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp)) }
            items(items.sortedBy { it.title.lowercase() }, key = { it.id }) { i ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Checkbox(i.id in selected, { onToggle(i.id) })
                    Spacer(Modifier.width(4.dp))
                    Icon(i.templateEnum.icon(), null, tint = i.templateEnum.colors().first())
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(i.title, style = MaterialTheme.typography.bodyLarge)
                        Text(i.templateEnum.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * One section of an item in the editor: its name, fold / unfold, move, make it its own item, remove; its fields
 * and "Add field". A keystore just read says what it found.
 */
@Composable
private fun SectionEditor(
    section: com.lifora.core.model.secrets.SecretSection,
    keystoreMsg: String?,
    onTitle: (String) -> Unit,
    onToggle: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onRemove: () -> Unit,
    onSplit: () -> Unit,
    onAddField: () -> Unit,
    onEnv: (String) -> Unit,
    onDuplicate: () -> Unit,
    field: @Composable (Int, SecretField) -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth(), strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(
                if (section.collapsed) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                stringResource(if (section.collapsed) R.string.sec_unfold else R.string.sec_fold), onToggle,
            )
            Box(Modifier.weight(1f)) { LiforaTextField(section.title, onTitle, section.templateEnum.label()) }
            onUp?.let { ActionIcon(Icons.Outlined.KeyboardArrowUp, stringResource(com.lifora.core.ui.R.string.action_move_up), it) }
            onDown?.let { ActionIcon(Icons.Outlined.KeyboardArrowDown, stringResource(com.lifora.core.ui.R.string.action_move_down), it) }
            ActionIcon(Icons.Outlined.Close, stringResource(R.string.sec_remove_section), onRemove)
        }
        if (!section.collapsed) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Which setup this part is for.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("dev", "staging", "prod").forEach { e ->
                        androidx.compose.material3.FilterChip(section.env == e, { onEnv(e) }, label = { Text(envLabel(e)) })
                    }
                }
                section.fields.forEachIndexed { i, f -> field(i, f) }
                keystoreMsg?.let { m -> if (section.templateEnum.isSigning || section.fields.any { it.type == FieldType.FILE }) KeystoreMessage(m) }
                Row {
                    TextButton(onClick = onAddField) { Text(stringResource(R.string.sec_add_field)) }
                    TextButton(onClick = onSplit) { Text(stringResource(R.string.sec_split_section)) }
                    TextButton(onClick = onDuplicate) { Text(stringResource(R.string.sec_duplicate)) }
                }
            }
        }
    }
}

@Composable
private fun KeystoreMessage(m: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    when {
        m.startsWith("ok:") -> Text(stringResource(R.string.sec_ks_ok, m.split(':').getOrNull(2).orEmpty()), style = MaterialTheme.typography.bodySmall, color = LiforaThemeExtras.colors.income)
        m.startsWith("jks:") -> Column {
            Text(stringResource(R.string.sec_ks_jks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { com.lifora.core.data.capture.ClipboardHub.copy(context, "keytool", m.removePrefix("jks:")) }) { Text(stringResource(R.string.sec_copy_command)) }
        }
        m == "wrong" -> Text(stringResource(R.string.sec_ks_wrong), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        m == "missing" -> Text(stringResource(R.string.sec_ks_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else -> Text(stringResource(R.string.sec_ks_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}
