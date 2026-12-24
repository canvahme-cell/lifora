package com.lifora.feature.inbox

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.model.records.Record
import com.lifora.core.model.smart.Destination
import com.lifora.core.model.smart.SmartKind

/** "Idea → LifOra", "Expense", "Medicine list"… */
@Composable
internal fun placeLabel(d: Destination, projects: List<Record>): String = when (d.type) {
    Destination.Type.INBOX -> stringResource(R.string.place_inbox)
    Destination.Type.KIND -> kindLabel(d.kind!!)
    Destination.Type.PROJECT -> kindLabel(d.kind ?: SmartKind.IDEA) + " → " + (projects.firstOrNull { it.id == d.projectId }?.title ?: "?")
    Destination.Type.MEDICINE -> stringResource(R.string.place_medicine)
    Destination.Type.PRODUCT -> stringResource(R.string.place_product)
    Destination.Type.GUIDE -> stringResource(R.string.place_guide)
    Destination.Type.VAULT -> stringResource(R.string.inbox_kind_secret)
}

/**
 * "Where to: Idea → LifOra ▾". Tap to choose: the Inbox, a kind, a project (then as idea, task or note), the medicine
 * list or the price book. Lifora remembers the choice and suggests it next time.
 */
@Composable
internal fun PlaceChip(current: Destination?, projects: List<Record>, onPick: (Destination) -> Unit) {
    var open by remember { mutableStateOf(false) }
    AssistChip(
        onClick = { open = true },
        label = { Text(stringResource(R.string.place_where, current?.let { placeLabel(it, projects) } ?: stringResource(R.string.place_inbox))) },
        trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, stringResource(R.string.place_change), Modifier.size(18.dp)) },
    )
    if (open) PlaceDialog(projects, onDismiss = { open = false }, onPick = { open = false; onPick(it) })
}

@Composable
internal fun PlaceDialog(projects: List<Record>, onDismiss: () -> Unit, onPick: (Destination) -> Unit) {
    var project by remember { mutableStateOf<Record?>(null) }
    var choosingProject by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (project != null) R.string.place_as else R.string.place_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val p = project
                when {
                    p != null -> listOf(SmartKind.IDEA, SmartKind.TASK, SmartKind.NOTE).forEach { k ->
                        TextButton(onClick = { onPick(Destination.project(p.id, k)) }) { Text(kindLabel(k) + " → " + p.title) }
                    }
                    choosingProject -> {
                        if (projects.isEmpty()) Text(stringResource(R.string.place_no_projects))
                        projects.forEach { pr -> TextButton(onClick = { project = pr }) { Icon(Icons.Outlined.Folder, null); Text("  " + pr.title) } }
                    }
                    else -> {
                        TextButton(onClick = { onPick(Destination.INBOX) }) { Icon(Icons.Outlined.Inbox, null); Text("  " + stringResource(R.string.place_inbox)) }
                        listOf(SmartKind.TASK, SmartKind.NOTE, SmartKind.IDEA, SmartKind.EXPENSE, SmartKind.INCOME, SmartKind.LEND, SmartKind.BORROW).forEach { k ->
                            TextButton(onClick = { onPick(Destination.of(k)) }) { Icon(kindIcon(k), null); Text("  " + kindLabel(k)) }
                        }
                        TextButton(onClick = { choosingProject = true }) { Icon(Icons.Outlined.Folder, null); Text("  " + stringResource(R.string.place_project)) }
                        TextButton(onClick = { onPick(Destination.MEDICINE) }) { Icon(Icons.Outlined.Medication, null); Text("  " + stringResource(R.string.place_medicine)) }
                        TextButton(onClick = { onPick(Destination.PRODUCT) }) { Icon(Icons.Outlined.ShoppingBag, null); Text("  " + stringResource(R.string.place_product)) }
                        TextButton(onClick = { onPick(Destination.GUIDE) }) { Icon(Icons.Outlined.HealthAndSafety, null); Text("  " + stringResource(R.string.place_guide)) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.place_cancel)) } },
    )
}
