package com.lifora.feature.inbox

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.data.smart.AutoFiled
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.smart.RuleSuggestion
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartRule

/** "You filed “রিকশা” as Expense 5 times. Always do this?" — Not now / Make a rule. */
@Composable
internal fun RuleSuggestionCard(s: RuleSuggestion, onDismiss: () -> Unit, onMake: (autoAdd: Boolean) -> Unit, modifier: Modifier = Modifier) {
    var auto by remember { mutableStateOf(false) }
    GlassCard(modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradientIcon(Icons.Outlined.AutoMode, LiforaThemeExtras.colors.accentGradient, size = 34.dp, iconSize = 18.dp, shape = RoundedCornerShape(10.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.rule_suggest_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.rule_suggest_text, s.phrase, kindLabel(s.kind)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(stringResource(R.string.rule_auto_add), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(auto, { auto = it })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.rule_not_now)) }
                TextButton(onClick = { onMake(auto) }) { Text(stringResource(R.string.rule_make)) }
            }
        }
    }
}

/** "Added by your rules: 2" with each item and Undo. */
@Composable
internal fun AutoFiledBanner(items: List<AutoFiled>, onUndo: (AutoFiled) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(items.isNotEmpty(), modifier) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoMode, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.rule_auto_added, items.size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClear) { Text(stringResource(R.string.rule_ok)) }
                }
                items.take(4).forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${kindLabel(a.kind)} · ${a.text.lines().first()}",
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUndo(a) }) { Text(stringResource(com.lifora.core.ui.R.string.action_undo)) }
                    }
                }
            }
        }
    }
}

/** The user's rules: phrase → kind, with "add without asking" and delete (asks first). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun RulesSheet(rules: List<SmartRule>, onDismiss: () -> Unit, onSave: (SmartRule) -> Unit, onDelete: (String) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SmartRule?>(null) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.Rule, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.rules_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                InfoTip(stringResource(R.string.rules_title), stringResource(R.string.rules_info))
            }
            Spacer(Modifier.height(8.dp))
            if (rules.isEmpty()) {
                Text(stringResource(R.string.rules_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            }
            rules.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    GradientIcon(kindIcon(r.kind), kindColors(r.kind), size = 32.dp, iconSize = 16.dp, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("“${r.phrase}” → ${kindLabel(r.kind)}", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(if (r.autoAdd) R.string.rule_auto_on else R.string.rule_auto_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(r.autoAdd, { onSave(r.copy(autoAdd = it)) })
                    com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Delete, stringResource(R.string.rule_delete), { deleting = r })
                }
            }
            TextButton(onClick = { adding = true }, modifier = Modifier.padding(vertical = 8.dp)) { Text(stringResource(R.string.rule_add)) }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (adding) {
        var phrase by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf(SmartKind.EXPENSE) }
        var auto by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.rule_add)) },
            text = {
                Column {
                    OutlinedTextField(phrase, { phrase = it.take(40) }, label = { Text(stringResource(R.string.rule_phrase)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmartKind.entries.filter { it != SmartKind.TRANSFER && it != SmartKind.SHOPPING && it != SmartKind.PHONE_LOCK && it != SmartKind.PROJECT }.forEach { k ->
                            FilterChip(kind == k, { kind = k }, label = { Text(kindLabel(k)) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.rule_auto_add), modifier = Modifier.weight(1f))
                        Switch(auto, { auto = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = phrase.trim().length >= 2, onClick = {
                    onSave(SmartRule(java.util.UUID.randomUUID().toString(), phrase.trim(), kind, null, null, auto))
                    adding = false
                }) { Text(stringResource(R.string.rule_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.rule_cancel)) } },
        )
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.rule_delete_q)) },
            text = { Text("“${r.phrase}” → ${kindLabel(r.kind)}") },
            confirmButton = { TextButton(onClick = { onDelete(r.id); deleting = null }) { Text(stringResource(R.string.rule_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.rule_cancel)) } },
        )
    }
}
