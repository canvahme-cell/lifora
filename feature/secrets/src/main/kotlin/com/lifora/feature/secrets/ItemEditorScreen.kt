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
                )
            }
            GlassButton(stringResource(R.string.sec_add_field), { addField = true }, modifier = Modifier.fillMaxWidth())

            // Links: e.g. an app → its GitHub account, database and API keys.
            Text(stringResource(R.string.sec_links), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            item.links.mapNotNull { id -> all.firstOrNull { it.id == id } }.forEach { linked ->
                SecretRow(linked, all) { viewModel.toggleLink(linked.id) }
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
        GeneratorSheet(onUse = { pw -> viewModel.setField(fid, pw) }, onDismiss = { generatorFor = null })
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
                    viewModel.addField(label.trim(), type)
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
                FieldType.SECRET, FieldType.OTP -> SecretTextField(field.value, onValue, label, singleLine = false)
                FieldType.MULTILINE -> LiforaTextField(field.value, onValue, label, singleLine = false, minLines = 3)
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

