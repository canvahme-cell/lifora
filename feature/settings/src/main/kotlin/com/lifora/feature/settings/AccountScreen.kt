package com.lifora.feature.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.sync.SyncException
import com.lifora.core.sync.SyncRepository
import com.lifora.core.sync.SyncStatus
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@HiltViewModel
class AccountViewModel @Inject constructor(private val repo: SyncRepository) : ViewModel() {
    val status: StateFlow<SyncStatus> = repo.status.stateIn(viewModelScope, SharingStarted.Eagerly, SyncStatus())
    val running: StateFlow<Boolean> = repo.isRunning
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _pending = MutableStateFlow(0)
    val pending: StateFlow<Int> = _pending.asStateFlow()

    init { refreshPending() }

    fun refreshPending() = viewModelScope.launch { _pending.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.pendingNow() } }

    private fun run(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: SyncException) {
                _message.value = e.kind.name
            } catch (e: Exception) {
                _message.value = SyncException.Kind.SERVER.name
            } finally {
                _busy.value = false
                refreshPending()
            }
        }
    }

    fun signIn(email: String, pw: String) = run { repo.signIn(email, pw) }

    /** Google account picker → Supabase. */
    fun signInWithGoogle(activity: android.app.Activity) {
        if (_busy.value) return
        _busy.value = true
        _message.value = null
        viewModelScope.launch {
            try {
                val (token, nonce) = com.lifora.core.sync.google.GoogleAuth.idToken(activity)
                repo.signInWithGoogle(token, nonce)
            } catch (e: com.lifora.core.sync.google.GoogleCancelled) {
                // closed the picker
            } catch (e: SyncException) {
                _message.value = e.kind.name
            } catch (e: androidx.credentials.exceptions.NoCredentialException) {
                _message.value = "G_NO_ACCOUNT"
            } catch (e: Exception) {
                _message.value = googleErrorCode(e)
            } finally {
                _busy.value = false
                refreshPending()
            }
        }
    }
    fun signUp(email: String, pw: String) = run { repo.signUp(email, pw) }
    fun reset(email: String) = run { repo.resetPassword(email); _message.value = "RESET_SENT" }
    fun syncNow() = run { repo.sync() }
    fun signOut() = run { repo.signOut() }

    fun export(context: Context) = run {
        val text = repo.exportAll()
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "lifora-export-" + java.time.LocalDate.now() + ".json")
        file.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                null,
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun messageText(code: String): String = when (code) {
    SyncException.Kind.BAD_LOGIN.name -> stringResource(R.string.acc_err_login)
    SyncException.Kind.EMAIL_NOT_CONFIRMED.name -> stringResource(R.string.acc_err_confirm)
    SyncException.Kind.USER_EXISTS.name -> stringResource(R.string.acc_err_exists)
    SyncException.Kind.WEAK_PASSWORD.name -> stringResource(R.string.acc_err_weak)
    SyncException.Kind.RATE_LIMIT.name -> stringResource(R.string.acc_err_rate)
    SyncException.Kind.NETWORK.name -> stringResource(R.string.acc_err_network)
    SyncException.Kind.CONFIRM_SENT.name -> stringResource(R.string.acc_confirm_sent)
    SyncException.Kind.SIGNED_OUT.name -> stringResource(R.string.acc_err_signed_out)
    "RESET_SENT" -> stringResource(R.string.acc_reset_sent)
    "G_NO_ACCOUNT" -> stringResource(R.string.g_err_no_account)
    else -> if (code.startsWith("G_")) googleMessage(code) else stringResource(R.string.acc_err_server)
}

@Composable
fun AccountScreen(onBack: () -> Unit, viewModel: AccountViewModel = hiltViewModel()) {
    val s by viewModel.status.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.acc_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!s.signedIn) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(Icons.Outlined.CloudSync, G_BLUE)
                        Spacer(Modifier.size(12.dp))
                        Text(stringResource(R.string.acc_why_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.acc_why), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (com.lifora.core.sync.google.GoogleAuth.signInConfigured) {
                    GradientButton(
                        stringResource(R.string.g_continue), { context.findActivity()?.let(viewModel::signInWithGoogle) },
                        enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.g_or_email), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
                LiforaTextField(email, { email = it }, stringResource(R.string.acc_email), keyboardType = KeyboardType.Email)
                LiforaTextField(
                    password, { password = it }, stringResource(R.string.acc_password), keyboardType = KeyboardType.Password,
                    visualTransformation = PasswordVisualTransformation(), supporting = stringResource(R.string.acc_password_hint),
                )
                message?.let { Text(messageText(it), color = if (it == "RESET_SENT" || it == SyncException.Kind.CONFIRM_SENT.name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
                val ok = email.contains('@') && password.length >= 6 && !busy
                GradientButton(stringResource(R.string.acc_sign_in), { viewModel.signIn(email, password) }, enabled = ok, icon = Icons.Outlined.Login, modifier = Modifier.fillMaxWidth())
                GlassButton(stringResource(R.string.acc_sign_up), onClick = { if (ok) viewModel.signUp(email, password) }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { viewModel.reset(email) }, enabled = email.contains('@') && !busy) { Text(stringResource(R.string.acc_forgot)) }
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(Icons.Outlined.CloudDone, G_TEAL)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.email, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (s.lastSyncAt > 0) stringResource(R.string.acc_last_sync, f.dateTime(s.lastSyncAt)) else stringResource(R.string.acc_never),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (pending > 0) Text(stringResource(R.string.acc_pending, f.number(pending.toLong())), style = MaterialTheme.typography.bodySmall)
                        }
                        if (running || busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                    if (s.lastError.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(messageText(s.lastError), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (s.vaultConflict) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.acc_vault_conflict), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                GradientButton(stringResource(R.string.acc_sync_now), viewModel::syncNow, enabled = !busy && !running, icon = Icons.Outlined.CloudSync, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.acc_how), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GlassButton(stringResource(R.string.acc_sign_out), onClick = { if (!busy) viewModel.signOut() }, modifier = Modifier.fillMaxWidth())
            }
            SectionHeader(stringResource(R.string.g_backup_header))
            DriveBackupSection()
            SectionHeader(stringResource(R.string.acc_data))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.acc_export_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { viewModel.export(context) }, enabled = !busy) { Text(stringResource(R.string.acc_export)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
