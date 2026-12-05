package com.lifora.feature.inbox

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MoveToInbox
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MoreVert
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.InboxItem
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import com.lifora.core.ui.R as UiR

@Composable
fun InboxScreen(
    onBack: () -> Unit,
    onCapture: () -> Unit,
    onToExpense: (String) -> Unit = {},
    onToTxn: (type: String, note: String, amount: String) -> Unit = { _, note, _ -> onToExpense(note) },
    onMoneyTxn: (type: String, note: String, amount: String, accountType: String, incoming: Boolean) -> Unit = { t, n, a, _, _ -> onToTxn(t, n, a) },
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<InboxItem?>(null) }
    var converting by remember { mutableStateOf<InboxItem?>(null) }
    val movedMsg = stringResource(R.string.inbox_moved_to_trash)
    val undo = stringResource(UiR.string.action_undo)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(
                title = stringResource(UiR.string.section_inbox),
                onBack = onBack,
                backDescription = stringResource(UiR.string.action_back),
            )
            when (val s = state) {
                InboxUiState.Loading -> Box(Modifier.fillMaxSize())
                is InboxUiState.Ready -> if (s.items.isEmpty()) {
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
                        itemsIndexed(s.items, key = { _, it -> it.id }) { index, item ->
                            InboxCard(
                                item = item,
                                onEdit = { editing = item },
                                onConvert = { converting = item },
                                onSortAi = { viewModel.sortWithAi(item) },
                                onMoney = com.lifora.core.data.capture.MoneyCapture.read(item.text)?.let { (provider, type, amount) ->
                                    {
                                        onMoneyTxn(type, item.text.lines().drop(1).joinToString(" ").take(180), amount, provider, item.text.lineSequence().first().contains(" · IN · "))
                                        viewModel.moveToTrash(item.id)
                                    }
                                },
                                onDelete = {
                                    viewModel.moveToTrash(item.id)
                                    scope.launch {
                                        val r = snackbar.showSnackbar(movedMsg, undo, duration = SnackbarDuration.Short)
                                        if (r == SnackbarResult.ActionPerformed) viewModel.undoTrash(item.id)
                                    }
                                },
                                modifier = Modifier.animateItem().reveal(index),
                            )
                        }
                    }
                }
            }
        }
        val hasItems = (state as? InboxUiState.Ready)?.items?.isNotEmpty() == true
        if (hasItems) {
            GradientButton(
                stringResource(R.string.capture_title),
                onClick = onCapture,
                icon = Icons.Filled.Add,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(20.dp),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    val sorting by viewModel.sorting.collectAsStateWithLifecycle()
    sorting?.let { st ->
        com.lifora.core.ui.FormSheet(
            onDismissRequest = viewModel::closeSorting,
            title = { Text(stringResource(R.string.inbox_sort_ai)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(st.item.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4)
                    val p = st.proposal
                    when {
                        st.error != null -> Text(
                            stringResource(if (st.error == com.lifora.core.ai.AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.inbox_ai_failed),
                            color = MaterialTheme.colorScheme.error,
                        )
                        p == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(stringResource(R.string.inbox_ai_thinking))
                        }
                        else -> {
                            Text(stringResource(R.string.inbox_ai_suggests, kindLabel(p.kind)), style = MaterialTheme.typography.titleMedium)
                            Text(p.title, style = MaterialTheme.typography.bodyLarge)
                            if (p.body.isNotBlank()) Text(p.body, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                            listOfNotNull(p.amount?.let { "৳ " + java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }, p.date, p.category, p.person)
                                .takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            },
            confirmButton = {
                val p = st.proposal
                if (p != null) {
                    TextButton(onClick = {
                        if (p.kind == "EXPENSE" || p.kind == "INCOME") {
                            onToTxn(p.kind, listOf(p.title, p.body).filter { it.isNotBlank() }.joinToString(" · "), p.amount?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty())
                            viewModel.moveToTrash(st.item.id)
                            viewModel.closeSorting()
                        } else {
                            viewModel.acceptRecord(st.item, p)
                        }
                    }) { Text(stringResource(R.string.inbox_ai_accept)) }
                }
            },
            dismissButton = { TextButton(onClick = viewModel::closeSorting) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    converting?.let { item ->
        com.lifora.core.ui.PickerSheet(
            title = stringResource(R.string.inbox_convert),
            items = listOf(
                com.lifora.core.ui.PickItem("TASK", stringResource(R.string.inbox_to_task), icon = Icons.Outlined.CheckCircle),
                com.lifora.core.ui.PickItem("NOTE", stringResource(R.string.inbox_to_note), icon = Icons.Outlined.Edit),
                com.lifora.core.ui.PickItem("IDEA", stringResource(R.string.inbox_to_idea), icon = Icons.Outlined.Lightbulb),
                com.lifora.core.ui.PickItem("EXPENSE", stringResource(R.string.inbox_to_expense), icon = Icons.Outlined.Payments),
            ),
            selected = null,
            onPick = { target ->
                if (target == "EXPENSE") {
                    onToExpense(item.text)
                    viewModel.moveToTrash(item.id)
                } else {
                    viewModel.convert(item, com.lifora.core.model.records.RecordKind.valueOf(target))
                }
            },
            onDismiss = { converting = null },
            searchable = false,
        )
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

@Composable
private fun InboxCard(
    item: InboxItem,
    onEdit: () -> Unit,
    onConvert: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onSortAi: () -> Unit = {},
    onMoney: (() -> Unit)? = null,
) {
    val formatter = LocalAppFormatter.current
    var menu by remember { mutableStateOf(false) }
    GlassCard(modifier.fillMaxWidth(), onClick = onEdit, contentPadding = PaddingValues(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp)) {
        Row {
            Box(
                Modifier
                    .padding(top = 6.dp, end = 12.dp)
                    .size(10.dp)
                    .background(Brush.linearGradient(LiforaThemeExtras.colors.accentGradient), CircleShape),
            )
            Column(Modifier.weight(1f)) {
                Text(item.text, style = MaterialTheme.typography.bodyLarge)
                if (onMoney != null) {
                    TextButton(onClick = onMoney) { Text(stringResource(R.string.inbox_add_money)) }
                }
                Text(
                    formatter.dateTime(item.createdAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Box {
                ActionIcon(Icons.Outlined.MoreVert, stringResource(R.string.inbox_item_actions), { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(18.dp)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(UiR.string.action_edit)) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        onClick = {
                            menu = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.inbox_sort_ai)) },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                        onClick = {
                            menu = false
                            onSortAi()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.inbox_convert)) },
                        leadingIcon = { Icon(Icons.Outlined.MoveToInbox, null) },
                        onClick = {
                            menu = false
                            onConvert()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.inbox_move_to_trash)) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                    )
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
        title = { Text(stringResource(UiR.string.action_edit)) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(onClick = { onSave(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(UiR.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}


@Composable
private fun kindLabel(kind: String): String = stringResource(
    when (kind) {
        "TASK" -> R.string.inbox_to_task
        "IDEA" -> R.string.inbox_to_idea
        "EXPENSE" -> R.string.inbox_ai_expense
        "INCOME" -> R.string.inbox_ai_income
        else -> R.string.inbox_to_note
    },
)
