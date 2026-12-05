package com.lifora.feature.inbox


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.InboxItem
import com.lifora.core.model.smart.ReasonCode
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR
import com.lifora.core.ui.label
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * The smart Inbox: every captured note arrives with a proposal (task, note, idea, expense, income) worked out on this phone.
 * ✓ files it, ✎ opens the full editor, ✨ asks the AI to arrange it again. Nothing is saved without the user.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InboxScreen(
    onBack: () -> Unit,
    onCapture: () -> Unit,
    onEditRecord: (kind: String, title: String, body: String, dueAt: Long) -> Unit = { _, _, _, _ -> },
    onMoneyTxn: (type: String, note: String, amount: String, accountType: String, incoming: Boolean) -> Unit = { _, _, _, _, _ -> },
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<InboxItem?>(null) }
    val movedMsg = stringResource(R.string.inbox_moved_to_trash)
    val undo = stringResource(UiR.string.action_undo)
    val savedLabels = SmartKind.entries.associateWith { kindLabel(it) }
    val savedMsg = stringResource(R.string.inbox_saved_as)

    LaunchedEffect(Unit) {
        viewModel.events.collect { e ->
            when (e) {
                is InboxEvent.Saved -> scope.launch { snackbar.showSnackbar(savedMsg.format(savedLabels[e.kind]), duration = SnackbarDuration.Short) }
                is InboxEvent.OpenEditor -> {
                    val p = e.card.proposal
                    if (p.isMoney) {
                        val amount = p.amountMinor?.let { java.math.BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()
                        val type = when (p.kind) { SmartKind.INCOME -> "INCOME"; SmartKind.TRANSFER -> "TRANSFER"; else -> "EXPENSE" }
                        onMoneyTxn(type, e.card.item.text.lines().joinToString(" ").take(180), amount, p.accountType.orEmpty(), p.incoming == true)
                    } else {
                        val due = p.date?.atTime(p.time ?: java.time.LocalTime.of(9, 0))?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
                        onEditRecord(p.kind.name, p.title, p.body, if (p.kind == SmartKind.TASK) due else 0L)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val ready = state as? InboxUiState.Ready
            val sure = ready?.cards?.count { it.proposal.confident && it.proposal.kind != SmartKind.TRANSFER } ?: 0
            LiforaTopBar(
                title = stringResource(UiR.string.section_inbox),
                onBack = onBack,
                backDescription = stringResource(UiR.string.action_back),
                actions = {
                    if (sure >= 2) com.lifora.core.designsystem.component.GlassIconButton(Icons.Outlined.DoneAll, stringResource(R.string.inbox_add_all_sure), viewModel::acceptAllConfident)
                },
            )
            when (val s = state) {
                InboxUiState.Loading -> Box(Modifier.fillMaxSize())
                is InboxUiState.Ready -> if (s.cards.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Outlined.Inbox,
                            title = stringResource(R.string.inbox_empty_title),
                            message = stringResource(R.string.inbox_empty_message),
                            actionLabel = stringResource(R.string.capture_title),
                            onAction = onCapture,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(s.cards, key = { _, c -> c.item.id }) { index, card ->
                            ProposalCard(
                                card = card,
                                categoryName = card.proposal.categoryId?.let { s.categories[it] }?.label(),
                                onAccept = { viewModel.accept(card) },
                                onEdit = { viewModel.edit(card) },
                                onAi = { viewModel.arrangeWithAi(card.item) },
                                onChoose = { viewModel.choose(card.item, it) },
                                onEditText = { editing = card.item },
                                onDelete = {
                                    viewModel.moveToTrash(card.item.id)
                                    scope.launch {
                                        val r = snackbar.showSnackbar(movedMsg, undo, duration = SnackbarDuration.Short)
                                        if (r == SnackbarResult.ActionPerformed) viewModel.undoTrash(card.item.id)
                                    }
                                },
                                modifier = Modifier.animateItem().reveal(index),
                            )
                        }
                    }
                }
            }
        }
        if ((state as? InboxUiState.Ready)?.cards?.isNotEmpty() == true) {
            GradientButton(
                stringResource(R.string.capture_title),
                onClick = onCapture,
                icon = Icons.Filled.Add,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    editing?.let { item ->
        EditDialog(
            initial = item.text,
            onDismiss = { editing = null },
            onSave = {
                viewModel.update(item.id, it)
                editing = null
            },
        )
    }
}

private fun kindIcon(k: SmartKind) = when (k) {
    SmartKind.TASK -> Icons.Outlined.CheckCircle
    SmartKind.NOTE -> Icons.Outlined.EditNote
    SmartKind.IDEA -> Icons.Outlined.Lightbulb
    SmartKind.EXPENSE -> Icons.Outlined.Payments
    SmartKind.INCOME -> Icons.Outlined.Savings
    SmartKind.TRANSFER -> Icons.Outlined.SwapHoriz
}

private fun kindColors(k: SmartKind): List<Color> = when (k) {
    SmartKind.TASK -> listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
    SmartKind.NOTE -> listOf(Color(0xFFF59E0B), Color(0xFFEAB308))
    SmartKind.IDEA -> listOf(Color(0xFFA855F7), Color(0xFFEC4899))
    SmartKind.EXPENSE -> listOf(Color(0xFFF43F5E), Color(0xFFF97316))
    SmartKind.INCOME -> listOf(Color(0xFF10B981), Color(0xFF06B6D4))
    SmartKind.TRANSFER -> listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))
}

@Composable
private fun kindLabel(k: SmartKind): String = stringResource(
    when (k) {
        SmartKind.TASK -> R.string.inbox_to_task
        SmartKind.NOTE -> R.string.inbox_to_note
        SmartKind.IDEA -> R.string.inbox_to_idea
        SmartKind.EXPENSE -> R.string.inbox_ai_expense
        SmartKind.INCOME -> R.string.inbox_ai_income
        SmartKind.TRANSFER -> R.string.inbox_kind_transfer
    },
)

@Composable
private fun reasonText(p: SmartProposal): String = p.reasons.distinctBy { it.code }.take(3).map { r ->
    when (r.code) {
        ReasonCode.AMOUNT -> stringResource(R.string.why_amount)
        ReasonCode.DATE -> stringResource(R.string.why_date)
        ReasonCode.TIME -> stringResource(R.string.why_time)
        ReasonCode.MONEY_SMS -> stringResource(R.string.why_sms, r.detail.lowercase().replaceFirstChar { it.uppercase() })
        ReasonCode.LEARNED -> stringResource(R.string.why_learned)
        ReasonCode.AI -> stringResource(R.string.why_ai)
        else -> "“${r.detail}”"
    }
}.joinToString(" · ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposalCard(
    card: InboxCardState,
    categoryName: String?,
    onAccept: () -> Unit,
    onEdit: () -> Unit,
    onAi: () -> Unit,
    onChoose: (SmartKind) -> Unit,
    onEditText: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val f = LocalAppFormatter.current
    val p = card.proposal
    var menu by remember { mutableStateOf(false) }
    GlassCard(modifier.fillMaxWidth(), onClick = onEdit, contentPadding = PaddingValues(start = 16.dp, top = 14.dp, bottom = 8.dp, end = 6.dp)) {
        Text(card.item.text, style = MaterialTheme.typography.bodyLarge, maxLines = 5, modifier = Modifier.padding(end = 10.dp))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 34.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(kindLabel(p.kind), style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(
                    p.amountMinor?.let { f.money(it) },
                    p.date?.let { d -> f.date(d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) },
                    p.time?.toString(),
                    categoryName,
                    p.accountType?.lowercase()?.replaceFirstChar { it.uppercase() },
                )
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
            }
            if (!p.confident && !card.corrected) {
                Pill(stringResource(R.string.inbox_not_sure), container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
            }
        }
        val why = reasonText(p)
        if (why.isNotBlank()) Text(why, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 4.dp, start = 44.dp))
        if (card.aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp, end = 10.dp))
        card.aiError?.let {
            Text(
                stringResource(if (it == com.lifora.core.ai.AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.inbox_ai_failed),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (p.alternatives.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.alternatives.forEach { k ->
                    AssistChip(onClick = { onChoose(k) }, label = { Text(kindLabel(k), style = MaterialTheme.typography.labelMedium) }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(16.dp)) })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.dateTime(card.item.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.weight(1f))
            ActionIcon(Icons.Outlined.Check, stringResource(R.string.inbox_act_add), onAccept, tint = LiforaThemeExtras.colors.income)
            ActionIcon(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), onEdit)
            ActionIcon(Icons.Outlined.AutoAwesome, stringResource(R.string.inbox_act_ai), onAi, enabled = !card.aiBusy, tint = Color(0xFF8B5CF6))
            Box {
                ActionIcon(Icons.Outlined.MoreVert, stringResource(R.string.inbox_item_actions), { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(18.dp)) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.inbox_edit_text)) }, leadingIcon = { Icon(Icons.Outlined.EditNote, null) }, onClick = { menu = false; onEditText() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.inbox_move_to_trash)) }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun EditDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inbox_edit_text)) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) { Text(stringResource(UiR.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
