package com.lifora.feature.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.google.android.gms.common.api.ApiException
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.security.BackupCrypto
import com.lifora.core.sync.google.DriveAccess
import com.lifora.core.sync.google.DriveBackupRepository
import com.lifora.core.sync.google.DriveBackupStatus
import com.lifora.core.sync.google.DriveException
import com.lifora.core.sync.google.DriveFile
import com.lifora.core.sync.google.GoogleAuth
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Message codes shown under the Google parts. */
internal object GMsg {
    const val NOT_SETUP = "G_NOT_SETUP"
    const val FAILED = "G_FAILED"
    const val NETWORK = "G_NETWORK"
    const val WRONG_PASSWORD = "G_WRONG_PASSWORD"
    const val RECONNECT = "G_RECONNECT"
    const val BACKED_UP = "G_BACKED_UP"
    const val NO_BACKUPS = "G_NO_BACKUPS"
}

internal fun googleErrorCode(e: Throwable): String = when {
    e is ApiException && e.statusCode == 10 -> GMsg.NOT_SETUP // DEVELOPER_ERROR: app not registered in Google Cloud
    e is DriveException && e.code == 403 && (e.message ?: "").contains("accessNotConfigured") -> GMsg.NOT_SETUP
    e is DriveException && e.unauthorized -> GMsg.RECONNECT
    e is BackupCrypto.WrongPasswordException -> GMsg.WRONG_PASSWORD
    e is java.io.IOException -> GMsg.NETWORK
    else -> GMsg.FAILED
}

@HiltViewModel
class DriveBackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: DriveBackupRepository,
) : ViewModel() {
    val status: StateFlow<DriveBackupStatus> = repo.status.stateIn(viewModelScope, SharingStarted.Eagerly, DriveBackupStatus())
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val consent = MutableStateFlow<android.app.PendingIntent?>(null)
    val backups = MutableStateFlow<List<DriveFile>?>(null)
    val restartNow = MutableStateFlow(false)
    private var afterConsent: (suspend (String) -> Unit)? = null

    private fun run(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        message.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                message.value = googleErrorCode(e)
            } finally {
                busy.value = false
            }
        }
    }

    /** Gets a Drive token (asking the user once), then runs [block] with it. */
    private fun withDrive(block: suspend (String) -> Unit) = run {
        when (val a = GoogleAuth.drive(context)) {
            is DriveAccess.Granted -> {
                repo.markConnected(a.email)
                block(a.token)
            }
            is DriveAccess.NeedsConsent -> {
                afterConsent = block
                consent.value = a.intent
            }
        }
    }

    fun onConsent(ok: Boolean, data: Intent?) {
        consent.value = null
        val next = afterConsent ?: return
        afterConsent = null
        if (!ok) return
        run {
            when (val a = GoogleAuth.driveFromIntent(context, data)) {
                is DriveAccess.Granted -> {
                    repo.markConnected(a.email)
                    next(a.token)
                }
                is DriveAccess.NeedsConsent -> message.value = GMsg.FAILED
            }
        }
    }

    fun connect() = withDrive { }
    fun setPassword(pw: String) = run { repo.setPassword(pw.toCharArray()) }
    fun backupNow() = withDrive { repo.backup(it); message.value = GMsg.BACKED_UP }
    fun setAuto(on: Boolean) = viewModelScope.launch { repo.setAuto(on) }
    fun disconnect() = viewModelScope.launch { repo.disconnect(); backups.value = null }
    fun loadBackups() = withDrive { t -> backups.value = repo.list(t).also { if (it.isEmpty()) message.value = GMsg.NO_BACKUPS } }
    fun closeBackups() { backups.value = null }
    fun restore(file: DriveFile, pw: String) = withDrive { t ->
        repo.restore(t, file, pw.toCharArray())
        restartNow.value = true
    }
}

@Composable
internal fun googleMessage(code: String): String = when (code) {
    GMsg.NOT_SETUP -> stringResource(R.string.g_err_not_setup)
    GMsg.NETWORK -> stringResource(R.string.acc_err_network)
    GMsg.WRONG_PASSWORD -> stringResource(R.string.g_err_password)
    GMsg.RECONNECT, DriveBackupRepository.ERR_RECONNECT -> stringResource(R.string.g_err_reconnect)
    GMsg.BACKED_UP -> stringResource(R.string.g_backed_up)
    GMsg.NO_BACKUPS -> stringResource(R.string.g_no_backups)
    else -> stringResource(R.string.g_err_failed)
}

private val G_DRIVE = listOf(Color(0xFF1FA463), Color(0xFF4285F4))

@Composable
fun DriveBackupSection(viewModel: DriveBackupViewModel = hiltViewModel()) {
    val s by viewModel.status.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val consent by viewModel.consent.collectAsStateWithLifecycle()
    val backups by viewModel.backups.collectAsStateWithLifecycle()
    val restart by viewModel.restartNow.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        viewModel.onConsent(r.resultCode == Activity.RESULT_OK, r.data)
    }
    LaunchedEffect(consent) { consent?.let { launcher.launch(IntentSenderRequest.Builder(it.intentSender).build()) } }
    LaunchedEffect(restart) {
        if (restart) {
            // The restored data is put in place as the app starts again.
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            context.findActivity()?.finishAffinity()
            Runtime.getRuntime().exit(0)
        }
    }
    var pw by rememberSaveable { mutableStateOf("") }
    var pw2 by rememberSaveable { mutableStateOf("") }
    var changing by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var restorePw by rememberSaveable { mutableStateOf("") }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradientIcon(Icons.Outlined.Backup, G_DRIVE)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.g_drive_title), style = MaterialTheme.typography.titleMedium)
                    if (s.connected && s.email.isNotBlank()) Text(s.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
            Text(stringResource(R.string.g_drive_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!s.connected) {
                GradientButton(stringResource(R.string.g_connect), viewModel::connect, enabled = !busy, modifier = Modifier.fillMaxWidth())
            } else {
                if (!s.hasPassword || changing) {
                    Text(stringResource(R.string.g_pw_why), style = MaterialTheme.typography.bodySmall)
                    LiforaTextField(pw, { pw = it }, stringResource(R.string.g_pw), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation())
                    LiforaTextField(pw2, { pw2 = it }, stringResource(R.string.g_pw_again), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation())
                    Text(stringResource(R.string.g_pw_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    GradientButton(
                        stringResource(R.string.g_pw_set),
                        { viewModel.setPassword(pw); pw = ""; pw2 = ""; changing = false },
                        enabled = pw.length >= 8 && pw == pw2 && !busy, modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        if (s.lastAt > 0) stringResource(R.string.g_last, f.dateTime(s.lastAt), f.number(s.lastSize / 1_048_576L)) else stringResource(R.string.g_never),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (s.lastError.isNotBlank()) Text(googleMessage(s.lastError), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    GradientButton(stringResource(R.string.g_backup_now), viewModel::backupNow, enabled = !busy, icon = Icons.Outlined.Backup, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.g_auto), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(s.auto, viewModel::setAuto)
                    }
                    TextButton(onClick = { changing = true }) { Text(stringResource(R.string.g_pw_change)) }
                }
                GlassButton(stringResource(R.string.g_restore), onClick = { if (!busy) viewModel.loadBackups() }, modifier = Modifier.fillMaxWidth())
                backups?.takeIf { it.isNotEmpty() }?.let { list ->
                    Text(stringResource(R.string.g_pick), style = MaterialTheme.typography.titleSmall)
                    list.forEach { b ->
                        GlassButton(
                            f.dateTime(b.modifiedAt) + " · " + f.number(maxOf(1, b.size / 1_048_576L)) + " MB",
                            onClick = { chosen = b.id; restorePw = "" },
                            selected = chosen == b.id, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    list.firstOrNull { it.id == chosen }?.let { b ->
                        Text(stringResource(R.string.g_restore_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        LiforaTextField(restorePw, { restorePw = it }, stringResource(R.string.g_pw), keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation())
                        GradientButton(stringResource(R.string.g_restore_go), { viewModel.restore(b, restorePw) }, enabled = restorePw.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { chosen = null; viewModel.closeBackups() }) { Text(stringResource(R.string.g_close)) }
                }
                TextButton(onClick = viewModel::disconnect) { Text(stringResource(R.string.g_disconnect)) }
            }
            message?.let { m ->
                Spacer(Modifier.height(2.dp))
                Text(googleMessage(m), style = MaterialTheme.typography.bodySmall, color = if (m == GMsg.BACKED_UP) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
        }
    }
}
