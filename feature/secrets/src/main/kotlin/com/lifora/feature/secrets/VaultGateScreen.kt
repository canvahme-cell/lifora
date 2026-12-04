package com.lifora.feature.secrets

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.secrets.VaultState
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.secrets.ItemKind
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.feature.lock.canUseStrongBiometric
import com.lifora.feature.lock.findFragmentActivity
import com.lifora.feature.lock.showStrongBiometricPrompt
import com.lifora.core.ui.R as UiR

/** Entry point of the Secrets section: setup, unlock or the item list, depending on the vault state. */
@Composable
fun SecretsScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onNewItem: (template: String, customTemplateId: String) -> Unit,
    onSettings: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pending by viewModel.pendingRecovery.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding()) {
        when {
            pending != null -> RecoveryCodeView(pending!!, viewModel, onBack)
            state == VaultState.NOT_SET_UP -> SetupView(viewModel, onBack)
            state == VaultState.LOCKED -> UnlockView(viewModel, onBack)
            else -> VaultList(viewModel, onBack, onOpenItem, onNewItem, onSettings)
        }
    }
}

@Composable
private fun Header(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, message: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GradientIcon(icon, listOf(Color(0xFF7C3AED), Color(0xFFEC4899)), size = 84.dp, iconSize = 40.dp, shape = RoundedCornerShape(28.dp), modifier = Modifier.reveal(0))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SetupView(vm: VaultViewModel, onBack: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var pw by rememberSaveable { mutableStateOf("") }
    var pw2 by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val short = pw.length < 8
    val mismatch = pw != pw2
    LiforaTopBar(stringResource(R.string.sec_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header(Icons.Outlined.Key, stringResource(R.string.sec_setup_title), stringResource(R.string.sec_setup_intro))
        Spacer(Modifier.height(8.dp))
        SecretTextField(
            pw, { pw = it }, stringResource(R.string.sec_master_password),
            isError = tried && short, supporting = if (tried && short) stringResource(R.string.sec_err_short) else stringResource(R.string.sec_pw_tip),
        )
        StrengthPill(pw)
        SecretTextField(pw2, { pw2 = it }, stringResource(R.string.sec_confirm_password), isError = tried && mismatch, supporting = if (tried && mismatch) stringResource(R.string.sec_err_mismatch) else null)
        GradientButton(
            if (busy) stringResource(R.string.sec_checking) else stringResource(R.string.sec_create),
            onClick = {
                tried = true
                if (!short && !mismatch) vm.setUp(pw)
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.sec_autofill_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecoveryCodeView(code: String, vm: VaultViewModel, onBack: () -> Unit) {
    var saved by rememberSaveable { mutableStateOf(false) }
    var copied by rememberSaveable { mutableStateOf(false) }
    LiforaTopBar(stringResource(R.string.sec_title))
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Header(Icons.Outlined.Key, stringResource(R.string.sec_recovery_title), stringResource(R.string.sec_recovery_msg))
        GlassCard(Modifier.fillMaxWidth(), strong = true) {
            Text(
                code.split('-').chunked(2).joinToString("\n") { it.joinToString("  ") },
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GlassButton(stringResource(R.string.sec_copy), onClick = {
            vm.copy("Recovery code", code, null)
            copied = true
        }, modifier = Modifier.fillMaxWidth())
        if (copied) Text(stringResource(R.string.sec_copied), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(saved, role = androidx.compose.ui.semantics.Role.Checkbox) { saved = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(saved, null)
            Text(stringResource(R.string.sec_saved_it), style = MaterialTheme.typography.bodyLarge)
        }
        GradientButton(stringResource(R.string.sec_continue), onClick = vm::recoveryAcknowledged, enabled = saved, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun UnlockView(vm: VaultViewModel, onBack: () -> Unit) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val event by vm.event.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var pw by rememberSaveable { mutableStateOf("") }
    var recover by rememberSaveable { mutableStateOf(false) }
    var reset by rememberSaveable { mutableStateOf(false) }
    val bioTitle = stringResource(R.string.sec_bio_title)
    val bioSub = stringResource(R.string.sec_bio_subtitle)
    val usePw = stringResource(R.string.sec_master_password)
    val bioOn = remember { vm.biometricEnabled() && canUseStrongBiometric(context) }
    val launchBio: () -> Unit = {
        context.findFragmentActivity()?.let { showStrongBiometricPrompt(it, bioTitle, bioSub, usePw) { vm.unlockWithBiometric() } }
    }
    LaunchedEffect(Unit) { if (bioOn) launchBio() }
    LaunchedEffect(event) { if (event is GateEvent.Wrong) pw = "" }

    LiforaTopBar(stringResource(R.string.sec_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header(Icons.Outlined.Lock, stringResource(R.string.sec_unlock_title), stringResource(R.string.sec_unlock_msg))
        Spacer(Modifier.height(8.dp))
        val err = when (val e = event) {
            is GateEvent.Wrong -> stringResource(R.string.sec_wrong_pw, f.number(e.attemptsLeft.toLong()))
            is GateEvent.LockedOut -> stringResource(R.string.sec_locked_out, f.dateTime(e.until))
            GateEvent.RecoverFailed -> stringResource(R.string.sec_recover_failed)
            GateEvent.BiometricChanged -> stringResource(R.string.sec_bio_changed)
            else -> null
        }
        SecretTextField(pw, { pw = it; vm.clearEvent() }, stringResource(R.string.sec_master_password), isError = err != null, supporting = err)
        GradientButton(
            if (busy) stringResource(R.string.sec_checking) else stringResource(R.string.sec_unlock),
            onClick = { vm.unlock(pw) },
            enabled = pw.isNotEmpty() && !busy,
            icon = Icons.Outlined.Lock,
            modifier = Modifier.fillMaxWidth(),
        )
        if (bioOn) GlassButton(stringResource(R.string.sec_use_biometric), onClick = launchBio, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { recover = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.sec_forgot)) }
    }
    if (recover) {
        var code by rememberSaveable { mutableStateOf("") }
        var newPw by rememberSaveable { mutableStateOf("") }
        FormSheet(
            onDismissRequest = { recover = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_recover_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(code, { code = it }, stringResource(R.string.sec_recovery_code))
                    SecretTextField(newPw, { newPw = it }, stringResource(R.string.sec_new_password), supporting = if (newPw.isNotEmpty() && newPw.length < 8) stringResource(R.string.sec_err_short) else null)
                    TextButton(onClick = {
                        recover = false
                        reset = true
                    }) { Text(stringResource(R.string.sec_reset), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.recover(code, newPw)
                    recover = false
                }, enabled = code.isNotBlank() && newPw.length >= 8) { Text(stringResource(R.string.sec_unlock)) }
            },
            dismissButton = { TextButton(onClick = { recover = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
    if (reset) {
        var word by rememberSaveable { mutableStateOf("") }
        val target = stringResource(R.string.sec_reset_word)
        FormSheet(
            onDismissRequest = { reset = false },
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            title = { Text(stringResource(R.string.sec_reset_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sec_reset_msg))
                    LiforaTextField(word, { word = it }, target)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.reset()
                    reset = false
                }, enabled = word.trim() == target) { Text(stringResource(R.string.sec_reset), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { reset = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultList(
    vm: VaultViewModel,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onNewItem: (String, String) -> Unit,
    onSettings: () -> Unit,
) {
    val all by vm.items.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var choose by rememberSaveable { mutableStateOf(false) }
    val items = all.filter { it.kind == ItemKind.ITEM }
    val templates = all.filter { it.kind == ItemKind.TEMPLATE }
    val shown = items.filter { i ->
        (query.isBlank() || i.searchText().contains(query.trim().lowercase())) &&
            when (group) {
                null -> true
                "fav" -> i.favorite
                else -> SecretGroup.entries.firstOrNull { it.name == group }?.templates?.contains(i.templateEnum) == true
            }
    }.sortedWith(compareByDescending<SecretItem> { it.favorite }.thenBy { it.title.lowercase() })
    val chips = listOf(ChipOption<String?>(null, stringResource(R.string.sec_all)), ChipOption<String?>("fav", stringResource(R.string.sec_favorites), Icons.Filled.Star, 0xFFF59E0B)) +
        SecretGroup.entries.filter { g -> items.any { g.templates.contains(it.templateEnum) } }.map { ChipOption<String?>(it.name, stringResource(it.label)) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.sec_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
                GlassIconButton(Icons.Outlined.Settings, stringResource(R.string.sec_settings), onSettings)
                GlassIconButton(Icons.Outlined.Lock, stringResource(R.string.sec_lock), vm::lock)
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (items.isNotEmpty()) {
                    item(key = "search") { LiforaTextField(query, { query = it }, stringResource(R.string.sec_search), leading = Icons.Outlined.Search) }
                    item(key = "chips") { ChipSelector(chips, group, { group = it }) }
                } else {
                    item(key = "empty") {
                        EmptyState(Icons.Outlined.Key, stringResource(R.string.sec_empty_title), stringResource(R.string.sec_empty_msg), actionLabel = stringResource(R.string.sec_new_item), onAction = { choose = true })
                    }
                }
                itemsIndexed(shown, key = { _, i -> i.id }) { idx, item ->
                    SecretRow(item, all, Modifier.animateItem().reveal(idx)) { onOpenItem(item.id) }
                }
            }
        }
        GradientButton(stringResource(R.string.sec_new_item), { choose = true }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (choose) {
        ModalBottomSheet(
            onDismissRequest = { choose = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LiforaThemeExtras.colors.glassFillStrong,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        ) {
            LazyColumn(Modifier.padding(horizontal = 16.dp).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Text(stringResource(R.string.sec_choose_template), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp)) }
                if (templates.isNotEmpty()) {
                    item { Text(stringResource(R.string.sec_custom_templates), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    itemsIndexed(templates, key = { _, t -> t.id }) { _, t ->
                        TemplateRow(t.templateEnum, t.title) {
                            choose = false
                            onNewItem("", t.id)
                        }
                    }
                }
                itemsIndexed(SecretTemplate.entries.toList(), key = { _, t -> t.name }) { _, t ->
                    TemplateRow(t, t.label()) {
                        choose = false
                        onNewItem(t.name, "")
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateRow(t: SecretTemplate, title: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(t.icon(), t.colors(), size = 38.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun SecretRow(item: SecretItem, all: List<SecretItem>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = item.templateEnum
    val linkedCount = item.links.count { id -> all.any { it.id == id } }
    GlassCard(modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(t.icon(), t.colors(), size = 44.dp, iconSize = 22.dp, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (item.favorite) {
                        Spacer(Modifier.width(4.dp))
                        androidx.compose.material3.Icon(Icons.Filled.Star, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                    }
                }
                val sub = listOfNotNull(item.subtitle().ifBlank { null }, t.label().takeIf { item.subtitle().isBlank() }, if (linkedCount > 0) "🔗 $linkedCount" else null).joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

