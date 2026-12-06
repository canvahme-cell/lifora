package com.lifora.feature.life

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.MarkdownText
import com.lifora.core.ui.MarkdownToolbar
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.toggleChecklistLine
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import com.lifora.core.ui.R as UiR

/** Top bar for editors, with a Trash button once the record exists. */
@Composable
internal fun EditorTopBar(title: String, onBack: () -> Unit, canDelete: Boolean, onDelete: () -> Unit, actions: @Composable () -> Unit = {}) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    LiforaTopBar(title, onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
        actions()
        if (canDelete) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.life_delete), { confirm = true })
    }
    if (confirm) ConfirmDialog(stringResource(R.string.life_delete_q), stringResource(R.string.life_trash_msg), stringResource(R.string.life_delete), onDelete, { confirm = false })
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
}

/** Markdown body with Write / Preview tabs and a formatting toolbar. Checkboxes can be ticked in preview. */
@Composable
internal fun MarkdownEditor(body: String, onChange: (String) -> Unit, startInPreview: Boolean = false) {
    var tab by rememberSaveable { mutableStateOf(if (startInPreview && body.isNotBlank()) 1 else 0) }
    var tfv by androidx.compose.runtime.remember { mutableStateOf(TextFieldValue(body)) }
    if (tfv.text != body) tfv = TextFieldValue(body, tfv.selection)
    Column(Modifier.fillMaxWidth()) {
        SegmentedTabs(listOf(stringResource(R.string.note_write), stringResource(R.string.note_preview)), tab, { tab = it })
        if (tab == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MarkdownToolbar(tfv, { tfv = it; onChange(it.text) }, Modifier.weight(1f).padding(vertical = 8.dp))
                com.lifora.core.ui.VoiceMic { heard -> onChange(if (body.isBlank()) heard else body.trimEnd() + " " + heard) }
            }
            androidx.compose.material3.OutlinedTextField(
                tfv,
                { tfv = it; onChange(it.text) },
                placeholder = { Text(stringResource(R.string.note_body)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = LiforaThemeExtras.colors.glassFillStrong,
                    unfocusedContainerColor = LiforaThemeExtras.colors.glassFill,
                    unfocusedBorderColor = LiforaThemeExtras.colors.glassBorder,
                ),
            )
        } else {
            MarkdownText(body, Modifier.padding(vertical = 12.dp, horizontal = 4.dp), onToggleCheck = { i -> onChange(toggleChecklistLine(body, i)) })
        }
    }
}

/** Optional time of day for a due date. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeRow(millis: Long?, hasTime: Boolean, onChange: (Long?, Boolean) -> Unit) {
    val f = LocalAppFormatter.current
    var open by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    PickerRow(
        stringResource(R.string.task_time),
        if (hasTime && millis != null) f.pattern(millis, "h:mm a") else stringResource(R.string.task_no_time),
        Icons.Outlined.Schedule,
        onClick = { open = true },
    )
    if (open) {
        val start = millis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() } ?: LocalTime.of(9, 0)
        val state = rememberTimePickerState(start.hour, start.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val base = (millis ?: System.currentTimeMillis()).let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                    onChange(base.atTime(state.hour, state.minute).atZone(zone).toInstant().toEpochMilli(), true)
                    open = false
                }) { Text(stringResource(UiR.string.action_done)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        onChange(millis, false)
                        open = false
                    }) { Text(stringResource(R.string.task_no_time)) }
                    TextButton(onClick = { open = false }) { Text(stringResource(UiR.string.action_cancel)) }
                }
            },
        )
    }
}

@Composable
internal fun TitleField(value: String, onChange: (String) -> Unit, label: String, error: Boolean = false) {
    LiforaTextField(
        value, onChange, label,
        textStyle = MaterialTheme.typography.titleLarge,
        isError = error,
        supporting = if (error) stringResource(R.string.life_err_title) else null,
        trailing = { com.lifora.core.ui.VoiceMic { heard -> onChange(if (value.isBlank()) heard else "$value $heard") } },
    )
}
