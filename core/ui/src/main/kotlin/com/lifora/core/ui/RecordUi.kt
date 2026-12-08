package com.lifora.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Something in the app that can be opened: a record, transaction, person, due or Inbox item. */
data class EntityRef(val type: String, val id: String, val kind: String = "")

/** Provided by the app: opens any item on its own screen (used by search, links and backlinks). */
val LocalEntityOpener = staticCompositionLocalOf<(EntityRef) -> Unit> { {} }

data class KindStyle(val label: Int, val icon: ImageVector, val colors: List<Color>)

/** Label, icon and colours for a record kind or another entity type. */
fun kindStyle(type: String, kind: String): KindStyle = when {
    type == "txn" -> KindStyle(R.string.kind_txn, Icons.AutoMirrored.Outlined.ReceiptLong, Section.FINANCE.gradient)
    type == "due" -> KindStyle(R.string.section_ledger, Icons.Outlined.Handshake, Section.LEDGER.gradient)
    type == "person" -> KindStyle(R.string.kind_person, Icons.Outlined.Person, Section.PEOPLE.gradient)
    type == "inbox_item" -> KindStyle(R.string.section_inbox, Icons.Outlined.Inbox, Section.INBOX.gradient)
    else -> when (kind) {
        "TASK" -> KindStyle(R.string.kind_task, Icons.Outlined.CheckCircle, Section.TASKS.gradient)
        "PROJECT" -> KindStyle(R.string.kind_project, Icons.Outlined.Folder, Section.PROJECTS.gradient)
        "IDEA" -> KindStyle(R.string.kind_idea, Icons.Outlined.Lightbulb, listOf(Color(0xFFF59E0B), Color(0xFFFDE047)))
        "NOTE" -> KindStyle(R.string.kind_note, Icons.AutoMirrored.Outlined.MenuBook, Section.NOTES.gradient)
        "JOURNAL" -> KindStyle(R.string.kind_journal, Icons.Outlined.EditCalendar, listOf(Color(0xFFEC4899), Color(0xFFF59E0B)))
        "ACTIVITY" -> KindStyle(R.string.kind_activity, Icons.Outlined.Timeline, listOf(Color(0xFF14B8A6), Color(0xFF6366F1)))
        "HEALTH" -> KindStyle(R.string.kind_health, Icons.Outlined.MonitorHeart, Section.HEALTH.gradient)
        "DOCUMENT" -> KindStyle(R.string.kind_document, Icons.Outlined.Description, Section.VAULT.gradient)
        "PRICE" -> KindStyle(R.string.kind_price, Icons.Outlined.Sell, Section.PRICE_BOOK.gradient)
        "PRODUCT" -> KindStyle(R.string.kind_product, Icons.Outlined.Sell, Section.PRICE_BOOK.gradient)
        "PLACE" -> KindStyle(R.string.kind_place, Icons.Outlined.Store, Section.PRICE_BOOK.gradient)
        "SHOPPING" -> KindStyle(R.string.kind_shopping, Icons.Outlined.ShoppingCart, Section.PRICE_BOOK.gradient)
        "HABIT" -> KindStyle(R.string.section_habits, Section.HABITS.icon, Section.HABITS.gradient)
        "GOAL" -> KindStyle(R.string.section_goals, Section.GOALS.icon, Section.GOALS.gradient)
        "LINK" -> KindStyle(R.string.section_links, Section.LINKS.icon, Section.LINKS.gradient)
        "KIT" -> KindStyle(R.string.section_tools, Section.TOOLS.icon, Section.TOOLS.gradient)
        "GUIDE" -> KindStyle(R.string.kind_guide, Icons.Outlined.MonitorHeart, Section.HEALTH.gradient)
        else -> KindStyle(R.string.kind_collection_item, Icons.Outlined.ViewModule, Section.COLLECTIONS.gradient)
    }
}

/** Editable tag chips. Tags are saved lower-case without '#'. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagEditor(tags: List<String>, onChange: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    fun commit() {
        val t = text.trim().trimStart('#').lowercase()
        if (t.isNotEmpty() && t !in tags) onChange(tags + t)
        text = ""
    }
    androidx.compose.foundation.layout.Column(modifier) {
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { t ->
                    InputChip(
                        selected = true,
                        onClick = { onChange(tags - t) },
                        label = { Text("#$t") },
                        trailingIcon = { Icon(Icons.Outlined.Close, null) },
                        shape = CircleShape,
                    )
                }
            }
        }
        LiforaTextField(
            text,
            { v -> if (v.endsWith(" ") || v.endsWith(",")) { text = v.dropLast(1); commit() } else text = v },
            stringResource(R.string.form_add_tag),
            trailing = { androidx.compose.material3.TextButton(onClick = ::commit) { Text(stringResource(R.string.form_add)) } },
        )
    }
}

@Composable
fun TagLine(tags: List<String>) {
    if (tags.isEmpty()) return
    Row {
        Text(tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(4.dp))
    }
}
