package com.lifora.feature.secrets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.secrets.VaultAutoLock
import com.lifora.core.data.secrets.VaultState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.feature.lock.canUseStrongBiometric
import com.lifora.feature.lock.findFragmentActivity
import com.lifora.feature.lock.showStrongBiometricPrompt
import com.lifora.core.ui.R as UiR

@Composable
fun VaultSettingsScreen(onBack: () -> Unit, viewModel: VaultSettingsViewModel = hiltViewModel()) {
    val autoLock by viewModel.autoLock.collectAsStateWithLifecycle()
    val bio by viewModel.biometric.collectAsStateWithLifecycle()
    val log by viewModel.log.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val vault by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val newCode by viewModel.newCode.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val strongBio = remember { canUseStrongBiometric(context) }
    var changePw by rememberSaveable { mutableStateOf(false) }
    var confirmCode by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vault) { if (vault != VaultState.UNLOCKED) onBack() }
    val bioTitle = stringResource(R.string.sec_bio_title)
    val bioSub = stringResource(R.string.sec_bio_subtitle)
    val cancel = stringResource(UiR.string.action_cancel)

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.sec_settings), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SectionHeader(stringResource(R.string.sec_autolock))
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                    listOf(
                        VaultAutoLock.ON_LEAVE to R.string.sec_autolock_leave,
                        VaultAutoLock.MINUTE_1 to R.string.sec_autolock_1,
                        VaultAutoLock.MINUTES_5 to R.string.sec_autolock_5,
                        VaultAutoLock.MINUTES_15 to R.string.sec_autolock_15,
                    ).forEach { (v, label) ->
                        Row(Modifier.fillMaxWidth().clickable { viewModel.setAutoLock(v) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(autoLock == v, { viewModel.setAutoLock(v) })
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            item {
                SectionHeader(stringResource(UiR.string.section_settings))
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.sec_biometric), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(if (strongBio) R.string.sec_biometric_desc else R.string.sec_biometric_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(bio, { on ->
                            if (on) {
                                context.findFragmentActivity()?.let { showStrongBiometricPrompt(it, bioTitle, bioSub, cancel) { viewModel.enableBiometricAfterPrompt() } }
                            } else {
                                viewModel.disableBiometric()
                            }
                        }, enabled = strongBio)
                    }
                }
                Row(Modifier.padding(top = 4.dp)) {
                    TextButton(onClick = { changePw = true }) { Text(stringResource(R.string.sec_change_pw)) }
                    TextButton(onClick = { confirmCode = true }) { Text(stringResource(R.string.sec_new_recovery)) }
                }
                message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                TextButton(onClick = viewModel::lock) { Text(stringResource(R.string.sec_lock_now)) }
            }
            item { SectionHeader(stringResource(R.string.sec_activity)) }
            if (log.isEmpty()) item { Text(stringResource(R.string.sec_no_activity), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(log.take(100), key = { it.at.toString() + it.action + it.itemId }) { e ->
                val title = e.itemId?.let { id -> items.firstOrNull { it.id == id }?.title ?: stringResource(R.string.sec_item_deleted) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(e.action.label(), style = MaterialTheme.typography.bodyMedium)
                        title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text(f.dateTime(e.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (changePw) {
        var cur by rememberSaveable { mutableStateOf("") }
        var new by rememberSaveable { mutableStateOf("") }
        FormSheet(
            onDismissRequest = { changePw = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_change_pw)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecretTextField(cur, { cur = it }, stringResource(R.string.sec_current_pw))
                    SecretTextField(new, { new = it }, stringResource(R.string.sec_new_password), supporting = if (new.isNotEmpty() && new.length < 8) stringResource(R.string.sec_err_short) else null)
                    StrengthPill(new)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.changePassword(cur, new)
                    changePw = false
                }, enabled = cur.isNotEmpty() && new.length >= 8) { Text(stringResource(UiR.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { changePw = false }) { Text(cancel) } },
        )
    }
    if (confirmCode) {
        FormSheet(
            onDismissRequest = { confirmCode = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_new_recovery)) },
            text = { Text(stringResource(R.string.sec_new_recovery_msg)) },
            confirmButton = { TextButton(onClick = { viewModel.makeRecoveryCode(); confirmCode = false }) { Text(stringResource(UiR.string.action_continue)) } },
            dismissButton = { TextButton(onClick = { confirmCode = false }) { Text(cancel) } },
        )
    }
    newCode?.let { code ->
        FormSheet(
            onDismissRequest = viewModel::codeShown,
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_recovery_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sec_recovery_msg))
                    Text(code, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
                    TextButton(onClick = { viewModel.copy("Recovery code", code) }) { Text(stringResource(R.string.sec_copy)) }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::codeShown) { Text(stringResource(R.string.sec_saved_it)) } },
        )
    }
}
