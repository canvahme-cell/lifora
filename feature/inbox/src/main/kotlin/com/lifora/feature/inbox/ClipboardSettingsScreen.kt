package com.lifora.feature.inbox

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object ClipboardSettingsRoute

/** Settings → Clipboard: on/off, how copies are taken, how long they are kept, the notification and the tile. */
@Composable
fun ClipboardSettingsScreen(onBack: () -> Unit, onOpenAccessibility: () -> Unit = {}, viewModel: ClipboardViewModel = hiltViewModel()) {
    val s by viewModel.repo.settings.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clearing by remember { mutableStateOf(false) }
    fun set(block: (com.lifora.core.data.capture.ClipSettings) -> com.lifora.core.data.capture.ClipSettings) = viewModel.repo.update(block)

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.cs_title), onBack = onBack, backDescription = stringResource(R.string.cb_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                SwitchLine(stringResource(R.string.cs_history), stringResource(R.string.cs_history_desc), s.enabled) { v -> set { it.copy(enabled = v) } }
            }
            if (s.enabled) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cs_capture), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.cs_capture_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ChipSelector(
                        listOf(ChipOption("AUTO", stringResource(R.string.cs_auto)), ChipOption("ASK", stringResource(R.string.cs_ask)), ChipOption("OFF", stringResource(R.string.cs_off))),
                        s.capture, { v -> set { it.copy(capture = v) } },
                    )
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cs_keep), style = MaterialTheme.typography.titleSmall)
                    ChipSelector(
                        listOf(1, 7, 30, 90, 0).map { d -> ChipOption(d, if (d == 0) stringResource(R.string.cs_never) else stringResource(R.string.cs_days, f.number(d.toLong()))) },
                        s.keepDays, { v -> set { it.copy(keepDays = v) } },
                    )
                    Text(stringResource(R.string.cs_pinned_stay), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.cs_max), style = MaterialTheme.typography.titleSmall)
                    ChipSelector(listOf(200, 500, 1000).map { ChipOption(it, f.number(it.toLong())) }, s.max, { v -> set { it.copy(max = v) } })
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.cs_otp), style = MaterialTheme.typography.titleSmall)
                    ChipSelector(listOf(5, 10, 30).map { ChipOption(it, stringResource(R.string.cs_minutes, f.number(it.toLong()))) }, s.otpMinutes, { v -> set { it.copy(otpMinutes = v) } })
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    SwitchLine(stringResource(R.string.cs_passwords), stringResource(R.string.cs_passwords_desc), s.skipPasswords) { v -> set { it.copy(skipPasswords = v) } }
                }
                // Every copy saved by itself and a 📋 button by any field: Lifora's Accessibility helper (its own page).
                GlassCard(Modifier.fillMaxWidth(), onClick = onOpenAccessibility) {
                    Text("♿ " + stringResource(R.string.cs_a11y_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.cs_a11y_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Paste anywhere: the clipboard keyboard puts a saved clip straight into any app's field.
                GlassCard(Modifier.fillMaxWidth()) {
                    val imm = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    var on by remember { mutableStateOf(false) }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        while (true) {
                            on = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
                            kotlinx.coroutines.delay(1_500)
                        }
                    }
                    Text("⌨️ " + stringResource(R.string.cs_kb_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.cs_kb_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(if (on) R.string.cs_kb_on else R.string.cs_kb_off), style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Row {
                        if (!on) TextButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                            Text(stringResource(R.string.cs_kb_enable))
                        }
                        if (on) TextButton(onClick = { imm?.showInputMethodPicker() }) { Text(stringResource(R.string.cs_kb_choose)) }
                    }
                    SwitchLine(stringResource(R.string.cs_kb_return), stringResource(R.string.cs_kb_return_desc), s.keyboardReturns) { v -> set { it.copy(keyboardReturns = v) } }
                    Text(stringResource(R.string.cs_kb_select), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GlassCard(Modifier.fillMaxWidth()) {
                    SwitchLine(stringResource(R.string.cs_notification), stringResource(R.string.cs_notification_desc), s.notification) { v -> set { it.copy(notification = v) } }
                    Text(stringResource(R.string.cs_tile_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (Build.VERSION.SDK_INT >= 33) {
                        TextButton(onClick = { requestTile(context) }) { Text(stringResource(R.string.cs_add_tile)) }
                    }
                }
                OutlinedButton(onClick = { clearing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cs_clear)) }
            }
        }
    }
    if (clearing) {
        ConfirmDialog(
            stringResource(R.string.cs_clear), stringResource(R.string.cs_clear_msg), stringResource(R.string.cb_delete),
            onConfirm = { clearing = false; scope.launch { viewModel.repo.deleteUnpinned() } }, onDismiss = { clearing = false },
        )
    }
}

@Composable
private fun SwitchLine(title: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, onChange)
    }
}

/** Android 13+: asks to put the "Save copied" tile in Quick Settings. */
private fun requestTile(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < 33) return
    runCatching {
        val sbm = context.getSystemService(android.app.StatusBarManager::class.java)
        sbm.requestAddTileService(
            android.content.ComponentName(context.packageName, "com.lifora.app.ClipTileService"),
            context.getString(R.string.cs_tile_name), android.graphics.drawable.Icon.createWithResource(context, android.R.drawable.ic_menu_edit),
            context.mainExecutor,
        ) {}
    }
}
