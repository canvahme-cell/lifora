package com.lifora.feature.more

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.TrashPolicy
import com.lifora.core.model.TrashedItem
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR

private sealed interface TrashConfirm {
    data class One(val item: TrashedItem) : TrashConfirm
    data object All : TrashConfirm
}

@Composable
fun TrashScreen(onBack: () -> Unit, viewModel: TrashViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<TrashConfirm?>(null) }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(
            title = stringResource(UiR.string.section_trash),
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        ) {
            if (!items.isNullOrEmpty()) {
                TextButton(onClick = { confirm = TrashConfirm.All }) {
                    Text(stringResource(R.string.trash_empty_action), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        val list = items
        when {
            list == null -> Box(Modifier.fillMaxSize())
            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Outlined.Delete,
                    title = stringResource(R.string.trash_empty_title),
                    message = stringResource(R.string.trash_empty_message),
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        stringResource(R.string.trash_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                itemsIndexed(list, key = { _, it -> it.entityType + it.id }) { index, item ->
                    TrashRow(
                        item = item,
                        onRestore = { viewModel.restore(item) },
                        onDelete = { confirm = TrashConfirm.One(item) },
                        modifier = Modifier.animateItem().reveal(index),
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
private fun TrashRow(item: TrashedItem, onRestore: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val formatter = LocalAppFormatter.current
    val daysLeft = TrashPolicy.daysLeft(item.deletedAt, System.currentTimeMillis())
    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entityLabel(item.entityType), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.trash_deleted_on, formatter.date(item.deletedAt), formatter.number(daysLeft.toLong())),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRestore) {
                Icon(Icons.Outlined.Restore, stringResource(UiR.string.action_restore), tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteForever, stringResource(R.string.trash_delete_forever), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun entityLabel(type: String): String = when (type) {
    "inbox_item" -> stringResource(UiR.string.section_inbox)
    else -> type
}
