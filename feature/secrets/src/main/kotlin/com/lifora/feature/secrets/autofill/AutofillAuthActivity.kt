package com.lifora.feature.secrets.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.secrets.UnlockResult
import com.lifora.core.data.secrets.VaultAction
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.secrets.AutofillMatch
import com.lifora.core.model.secrets.ItemKind
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.ui.LiforaTextField
import com.lifora.feature.lock.canUseStrongBiometric
import com.lifora.feature.lock.showStrongBiometricPrompt
import com.lifora.feature.secrets.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Opened by the autofill popup: unlocks the vault (fingerprint or master password), then lets the user pick the login
 * to fill, or saves what was just typed. Screenshots are blocked on this screen.
 */
@AndroidEntryPoint
class AutofillAuthActivity : AppCompatActivity() {
    @Inject lateinit var repo: SecretsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val saveMode = intent.getBooleanExtra(EXTRA_SAVE, false)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val domain = intent.getStringExtra(EXTRA_DOMAIN)
        val userIds = ids(EXTRA_USER_IDS)
        val passIds = ids(EXTRA_PASS_IDS)
        setContent {
            LiforaTheme {
                val scope = rememberCoroutineScope()
                var unlocked by remember { mutableStateOf(repo.isUnlocked()) }
                var password by remember { mutableStateOf("") }
                var error by remember { mutableStateOf<String?>(null) }
                var query by remember { mutableStateOf("") }
                var items by remember { mutableStateOf<List<SecretItem>>(emptyList()) }
                var matches by remember { mutableStateOf<List<SecretItem>>(emptyList()) }
                val bioTitle = stringResource(R.string.af_brand)
                val bioSub = stringResource(R.string.af_bio_sub)
                val usePw = stringResource(R.string.af_use_password)
                val wrongText = stringResource(R.string.af_wrong)

                LaunchedEffect(unlocked) {
                    if (!unlocked) {
                        if (repo.biometricEnabled() && canUseStrongBiometric(this@AutofillAuthActivity)) {
                            showStrongBiometricPrompt(this@AutofillAuthActivity, bioTitle, bioSub, usePw) {
                                scope.launch { if (repo.unlockWithBiometric()) unlocked = true }
                            }
                        }
                        return@LaunchedEffect
                    }
                    if (saveMode) {
                        PendingSave.form?.let { runCatching { LiforaAutofillService.saveLogin(this@AutofillAuthActivity, repo, it) } }
                        PendingSave.form = null
                        setResult(Activity.RESULT_OK)
                        finish()
                        return@LaunchedEffect
                    }
                    items = repo.items.first().filter { it.kind == ItemKind.ITEM && (AutofillMatch.password(it) != null || AutofillMatch.username(it) != null) }
                    matches = AutofillMatch.rank(items, pkg, domain)
                }

                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GradientIcon(Icons.Outlined.Key, listOf(androidx.compose.ui.graphics.Color(0xFF6366F1), androidx.compose.ui.graphics.Color(0xFFEC4899)))
                    Text(stringResource(R.string.af_brand), style = MaterialTheme.typography.headlineSmall)
                    Text(listOfNotNull(domain, pkg).firstOrNull().orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!unlocked) {
                        LiforaTextField(
                            password, { password = it; error = null }, stringResource(R.string.af_master_password),
                            keyboardType = KeyboardType.Password, visualTransformation = PasswordVisualTransformation(),
                            isError = error != null, supporting = error,
                        )
                        GradientButton(stringResource(R.string.af_unlock), onClick = {
                            scope.launch {
                                when (repo.unlock(password.toCharArray())) {
                                    UnlockResult.Success -> unlocked = true
                                    else -> error = wrongText
                                }
                                password = ""
                            }
                        }, enabled = password.isNotEmpty(), icon = Icons.Outlined.Lock, modifier = Modifier.fillMaxWidth())
                        if (repo.biometricEnabled() && canUseStrongBiometric(this@AutofillAuthActivity)) {
                            GlassButton(stringResource(R.string.af_use_bio), onClick = {
                                showStrongBiometricPrompt(this@AutofillAuthActivity, bioTitle, bioSub, usePw) {
                                    scope.launch { if (repo.unlockWithBiometric()) unlocked = true }
                                }
                            }, modifier = Modifier.fillMaxWidth())
                        }
                    } else if (!saveMode) {
                        LiforaTextField(query, { query = it }, stringResource(R.string.af_search_vault), leading = Icons.Outlined.Search)
                        val shown = if (query.isBlank()) matches + items.filter { it !in matches }
                        else items.filter { it.searchText().contains(query.lowercase()) }
                        LazyColumn(contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (matches.isNotEmpty() && query.isBlank()) {
                                item { Text(stringResource(R.string.af_suggested), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                            }
                            items(shown, key = { it.id }) { item ->
                                GlassCard(Modifier.fillMaxWidth(), onClick = { pick(item, userIds, passIds) }) {
                                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                                    Text(AutofillMatch.username(item).orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun pick(item: SecretItem, userIds: List<AutofillId>, passIds: List<AutofillId>) {
        val ds = LiforaAutofillService.dataset(this, userIds, passIds, item) ?: return
        logFilled(item.id)
        setResult(Activity.RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, ds))
        finish()
    }

    private fun logFilled(id: String) = repo.logAsync(VaultAction.AUTOFILLED, id)

    @Suppress("DEPRECATION")
    private fun ids(key: String): List<AutofillId> {
        val arr = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayExtra(key, AutofillId::class.java) else intent.getParcelableArrayExtra(key)
        return arr?.mapNotNull { it as? AutofillId }.orEmpty()
    }

    companion object {
        const val EXTRA_PACKAGE = "pkg"
        const val EXTRA_DOMAIN = "domain"
        const val EXTRA_USER_IDS = "user_ids"
        const val EXTRA_PASS_IDS = "pass_ids"
        const val EXTRA_SAVE = "save"
    }
}
