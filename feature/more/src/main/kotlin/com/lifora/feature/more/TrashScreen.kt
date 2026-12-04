package com.lifora.feature.more

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.model.TrashPolicy
import com.lifora.core.model.TrashedItem
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR

private sealed interface TrashConfirm {
    data class One(val item: TrashedItem) : TrashConfirm
    data object All : TrashConfirm
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(onBack: () -> Unit, viewModel: TrashViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<TrashConfirm?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(UiR.string.section_trash)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiR.string.action_back))
                    }
                },
                actions = {
                    if (!items.isNullOrEmpty()) {
                        TextButton(onClick = { confirm = TrashConfirm.All }) { Text(stringResource(R.string.trash_empty_action)) }
                    }
                },
            )
        },
    ) { padding ->
        val list = items
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding))
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.Delete,
                    title = stringResource(R.string.trash_empty_title),
                    message = stringResource(R.string.trash_empty_message),
                )
            }
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(
                        stringResource(R.string.trash_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(list, key = { it.entityType + it.id }) { item ->
                    TrashRow(
                        item = item,
                        onRestore = { viewModel.restore(item) },
                        onDelete = { confirm = TrashConfirm.One(item) },
                    )
                }
            }
        }
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = {
                Text(stringResource(if (c is TrashConfirm.All) R.string.trash_confirm_all_title else R.string.trash_confirm_one_title))
            },
            text = { Text(stringResource(R.string.trash_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    when (c) {
                        TrashConfirm.All -> viewModel.emptyTrash()
                        is TrashConfirm.One -> viewModel.deleteForever(c.item)
                    }
                    confirm = null
                }) { Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }
}

@Composable
private fun TrashRow(item: TrashedItem, onRestore: () -> Unit, onDelete: () -> Unit) {
    val formatter = LocalAppFormatter.current
    val daysLeft = TrashPolicy.daysLeft(item.deletedAt, System.currentTimeMillis())
    ListItem(
        overlineContent = { Text(entityLabel(item.entityType)) },
        headlineContent = { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.trash_deleted_on,
                    formatter.date(item.deletedAt),
                    formatter.number(daysLeft.toLong()),
                ),
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = onRestore) { Icon(Icons.Outlined.Restore, stringResource(UiR.string.action_restore)) }
                IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteForever, stringResource(R.string.trash_delete_forever), tint = MaterialTheme.colorScheme.error) }
            }
        },
    )
}

@Composable
private fun entityLabel(type: String): String = when (type) {
    "inbox_item" -> stringResource(UiR.string.section_inbox)
    else -> type
}
