package com.lifora.feature.inbox

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.capture.ClipboardHub
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.clip.Clip
import com.lifora.core.model.clip.ClipKind
import com.lifora.core.model.clip.ClipRules
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object ClipboardRoute

@HiltViewModel
class ClipboardViewModel @Inject constructor(
    val repo: ClipHistoryRepository,
    private val links: com.lifora.core.ai.LinkRepository,
    private val inbox: com.lifora.core.data.inbox.InboxRepository,
) : ViewModel() {
    val clips: StateFlow<List<Clip>?> = repo.clips.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun used(id: String) = viewModelScope.launch { repo.used(id) }
    fun pin(id: String, on: Boolean) = viewModelScope.launch { repo.pin(id, on) }
    fun pinAll(ids: Collection<String>, on: Boolean) = viewModelScope.launch { ids.forEach { repo.pin(it, on) } }
    suspend fun delete(ids: Collection<String>): List<Clip> = repo.delete(ids.toList())
    fun restore(clips: List<Clip>) = viewModelScope.launch { repo.restore(clips) }
    fun edit(id: String, text: String, label: String) = viewModelScope.launch { repo.edit(id, text, label) }
    /** Pinned clips in a new order (after dragging one [by] places). */
    fun moveBy(pinned: List<Clip>, id: String, by: Int) = viewModelScope.launch {
        val ids = pinned.map { it.id }.toMutableList()
        val i = ids.indexOf(id)
        if (i < 0 || by == 0) return@launch
        ids.add((i + by).coerceIn(0, ids.lastIndex), ids.removeAt(i))
        repo.reorderPinned(ids)
    }
    fun moveUp(pinned: List<Clip>, id: String) = viewModelScope.launch {
        val ids = pinned.map { it.id }.toMutableList()
        val i = ids.indexOf(id)
        if (i > 0) { ids.removeAt(i); ids.add(i - 1, id); repo.reorderPinned(ids) }
    }
    fun toLinks(url: String) = viewModelScope.launch { links.save(url) }
    fun toInbox(text: String) = viewModelScope.launch { inbox.capture(text) }
}

/**
 * The clipboard history (More → Clipboard): what was copied in Lifora and in other apps. Tap to copy again; swipe left
 * to delete (with Undo), right to pin; long-press to choose several. Each kind has its own quick buttons: a link goes
 * to Links, a phone number can be called, an amount becomes an expense or income, a text goes to the Inbox, a note or
 * a task; an OTP shows how long it is kept.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ClipboardScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onMoney: (type: String, amount: String) -> Unit = { _, _ -> },
    onNote: (String) -> Unit = {},
    onTask: (String) -> Unit = {},
    viewModel: ClipboardViewModel = hiltViewModel(),
) {
    val all by viewModel.clips.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var pinnedOnly by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var editing by remember { mutableStateOf<Clip?>(null) }
    val deletedMsg = stringResource(R.string.cb_deleted)
    val undo = stringResource(R.string.cb_undo)
    // Dragging a pinned clip: which one and how far (a row is about this tall).
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
    // OTPs count down while the screen is open.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }

    fun delete(ids: Collection<String>) = scope.launch {
        val gone = viewModel.delete(ids)
        selected = emptySet()
        if (snackbar.showSnackbar(deletedMsg.format(gone.size), actionLabel = undo, withDismissAction = true) == SnackbarResult.ActionPerformed) viewModel.restore(gone)
    }
    fun copy(c: Clip) {
        ClipboardHub.copy(context, "clip", c.text)
        viewModel.used(c.id)
    }

    val list = all.orEmpty()
        .filter { !pinnedOnly || it.pinned }
        .filter { kind == null || it.kind.name == kind || (kind == ClipKind.TEXT.name && it.kind in setOf(ClipKind.TEXT, ClipKind.ADDRESS, ClipKind.EMAIL)) }
        .filter { query.isBlank() || it.text.contains(query, ignoreCase = true) || it.label.contains(query, ignoreCase = true) }
    val pinned = list.filter { it.pinned }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val groups = list.filter { !it.pinned }.groupBy { c ->
        val d = Instant.ofEpochMilli(c.lastUsedAt).atZone(zone).toLocalDate()
        when {
            d == today -> R.string.cb_today
            d == today.minusDays(1) -> R.string.cb_yesterday
            d.isAfter(today.minusDays(7)) -> R.string.cb_week
            else -> R.string.cb_earlier
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selected.isEmpty()) {
                LiforaTopBar(stringResource(R.string.cb_screen), onBack = onBack, backDescription = stringResource(R.string.cb_back), actions = {
                    if (list.isNotEmpty()) ActionIcon(Icons.Outlined.DoneAll, stringResource(R.string.cb_select_all), { selected = list.map { it.id }.toSet() })
                    InfoTip(stringResource(R.string.cb_screen), stringResource(R.string.cb_info) + "\n\n" + stringResource(R.string.cb_info_paste))
                    ActionIcon(Icons.Outlined.Settings, stringResource(R.string.cb_settings), onOpenSettings)
                })
            } else {
                // Several chosen: delete, pin, copy them together, share.
                val chosen = list.filter { it.id in selected }
                LiforaTopBar(stringResource(R.string.cb_selected, selected.size), onBack = { selected = emptySet() }, backDescription = stringResource(R.string.cb_clear_selection), actions = {
                    ActionIcon(Icons.Outlined.PushPin, stringResource(R.string.cb_pin), { viewModel.pinAll(selected, chosen.any { !it.pinned }); selected = emptySet() })
                    ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.cb_copy_together), { ClipboardHub.copy(context, "clips", chosen.joinToString("\n") { it.text }); selected = emptySet() })
                    ActionIcon(Icons.Outlined.Share, stringResource(R.string.cb_share), { ClipboardHub.share(context, chosen.joinToString("\n") { it.text }); selected = emptySet() })
                    ActionIcon(Icons.Outlined.Delete, stringResource(R.string.cb_delete), { delete(selected) })
                })
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.cb_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kind == null && !pinnedOnly, { kind = null; pinnedOnly = false }, label = { Text(stringResource(R.string.cb_all)) })
                    FilterChip(pinnedOnly, { pinnedOnly = !pinnedOnly }, label = { Text("📌 " + stringResource(R.string.cb_pinned)) })
                    listOf(ClipKind.LINK, ClipKind.PHONE, ClipKind.OTP, ClipKind.AMOUNT, ClipKind.CODE, ClipKind.TEXT).forEach { k ->
                        FilterChip(kind == k.name, { kind = if (kind == k.name) null else k.name }, label = { Text(kindLabel(k)) })
                    }
                }
            }
            if (all != null && list.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(Icons.Outlined.ContentPaste, stringResource(R.string.cb_empty_title), stringResource(R.string.cb_empty_msg))
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pinned.isNotEmpty()) {
                        item(key = "h-pinned") { Header("📌 " + stringResource(R.string.cb_pinned)) }
                        items(pinned, key = { it.id }) { c ->
                            // Drag the ≡ handle to put pinned clips in your own order.
                            val dy = if (dragging == c.id) dragOffset else 0f
                            Box(Modifier.zIndex(if (dragging == c.id) 1f else 0f).graphicsLayer { translationY = dy }) {
                            ClipRow(
                                c, now, f, c.id in selected, selecting = selected.isNotEmpty(),
                                onTap = { if (selected.isNotEmpty()) selected = toggle(selected, c.id) else copy(c) },
                                onLong = { selected = toggle(selected, c.id) },
                                onDelete = { delete(listOf(c.id)) }, onPin = { viewModel.pin(c.id, false) },
                                onEdit = { editing = c }, onMoveUp = if (pinned.firstOrNull()?.id != c.id) ({ viewModel.moveUp(pinned, c.id) }) else null,
                                quick = { QuickButtons(c, viewModel, onMoney, onNote, onTask) },
                                handle = if (pinned.size > 1) ({
                                    Icon(
                                        Icons.Outlined.DragHandle, stringResource(R.string.cb_drag),
                                        Modifier.padding(8.dp).pointerInput(c.id) {
                                            detectVerticalDragGestures(
                                                onDragStart = { dragging = c.id; dragOffset = 0f },
                                                onDragEnd = { viewModel.moveBy(pinned, c.id, (dragOffset / rowPx).roundToInt()); dragging = null; dragOffset = 0f },
                                                onDragCancel = { dragging = null; dragOffset = 0f },
                                                onVerticalDrag = { _, d -> dragOffset += d },
                                            )
                                        },
                                    )
                                }) else null,
                            )
                            }
                        }
                    }
                    listOf(R.string.cb_today, R.string.cb_yesterday, R.string.cb_week, R.string.cb_earlier).forEach { g ->
                        val rows = groups[g].orEmpty()
                        if (rows.isNotEmpty()) {
                            item(key = "h-$g") { Header(stringResource(g)) }
                            items(rows, key = { it.id }) { c ->
                                ClipRow(
                                    c, now, f, c.id in selected, selecting = selected.isNotEmpty(),
                                    onTap = { if (selected.isNotEmpty()) selected = toggle(selected, c.id) else copy(c) },
                                    onLong = { selected = toggle(selected, c.id) },
                                    onDelete = { delete(listOf(c.id)) }, onPin = { viewModel.pin(c.id, true) },
                                    onEdit = { editing = c }, onMoveUp = null,
                                    quick = { QuickButtons(c, viewModel, onMoney, onNote, onTask) },
                                )
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
    editing?.let { c ->
        var text by remember(c.id) { mutableStateOf(c.text) }
        var label by remember(c.id) { mutableStateOf(c.label) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.cb_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.clip_text)) }, modifier = Modifier.fillMaxWidth(), maxLines = 8)
                    OutlinedTextField(label, { label = it.take(60) }, label = { Text(stringResource(R.string.cb_label)) }, placeholder = { Text(stringResource(R.string.cb_label_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.edit(c.id, text, label); editing = null }, enabled = text.isNotBlank()) { Text(stringResource(R.string.cb_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cb_cancel)) } },
        )
    }
}

private fun toggle(set: Set<String>, id: String) = if (id in set) set - id else set + id

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
}

@Composable
internal fun kindLabel(k: ClipKind): String = stringResource(
    when (k) {
        ClipKind.TEXT -> R.string.cb_k_text
        ClipKind.LINK -> R.string.cb_k_link
        ClipKind.PHONE -> R.string.cb_k_phone
        ClipKind.EMAIL -> R.string.cb_k_email
        ClipKind.OTP -> R.string.cb_k_otp
        ClipKind.AMOUNT -> R.string.cb_k_amount
        ClipKind.CODE -> R.string.cb_k_code
        ClipKind.ADDRESS -> R.string.cb_k_address
    },
)

private fun linkOf(text: String): String = text.trim().let { if (it.startsWith("http", ignoreCase = true)) it else "https://$it" }

private fun kindIcon(k: ClipKind): String = when (k) {
    ClipKind.LINK -> "🔗"; ClipKind.PHONE -> "📞"; ClipKind.EMAIL -> "✉️"; ClipKind.OTP -> "🔐"; ClipKind.AMOUNT -> "৳"
    ClipKind.CODE -> "</>"; ClipKind.ADDRESS -> "📍"; ClipKind.TEXT -> "📝"
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ClipRow(
    c: Clip, now: Long, f: com.lifora.core.ui.AppFormatter, chosen: Boolean, selecting: Boolean,
    onTap: () -> Unit, onLong: () -> Unit, onDelete: () -> Unit, onPin: () -> Unit, onEdit: () -> Unit, onMoveUp: (() -> Unit)?,
    quick: @Composable () -> Unit,
    handle: (@Composable () -> Unit)? = null,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            when (v) {
                SwipeToDismissBoxValue.EndToStart -> { onDelete(); true }
                // Right: pin or unpin; the row springs back.
                SwipeToDismissBoxValue.StartToEnd -> { onPin(); false }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
    )
    SwipeToDismissBox(
        state,
        enableDismissFromStartToEnd = !selecting, enableDismissFromEndToStart = !selecting,
        backgroundContent = {
            // Only while actually swiping — otherwise the pin/delete label would ghost through the translucent card.
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                val toLeft = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
                Row(
                    Modifier.fillMaxSize().background(
                        if (toLeft) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp),
                    ).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (toLeft) Arrangement.End else Arrangement.Start,
                ) {
                    Icon(if (toLeft) Icons.Outlined.Delete else Icons.Outlined.PushPin, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (toLeft) R.string.cb_delete else if (c.pinned) R.string.cb_unpin else R.string.cb_pin))
                }
            }
        },
    ) {
        GlassCard(
            Modifier.fillMaxWidth().combinedClickable(
                onClickLabel = stringResource(R.string.cb_tap_copy), role = Role.Button, onLongClickLabel = stringResource(R.string.cb_choose),
                onClick = onTap, onLongClick = onLong,
            ),
            strong = chosen,
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(kindIcon(c.kind), style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(32.dp))
                Column(Modifier.weight(1f)) {
                    if (c.label.isNotBlank()) Text(c.label, style = MaterialTheme.typography.titleSmall)
                    Text(c.text, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    // A copied video: what it is, not only its address.
                    if (c.kind == ClipKind.LINK) LinkPreviewCard(linkOf(c.text))
                    val left = c.expiresAt?.let { ((it - now) / 1_000).coerceAtLeast(0) }
                    Text(
                        listOfNotNull(
                            kindLabel(c.kind), f.date(c.lastUsedAt),
                            if (c.useCount > 1) "×" + f.number(c.useCount.toLong()) else null,
                            left?.let { s -> stringResource(R.string.cb_expires, f.number(s / 60) + ":" + (s % 60).toString().padStart(2, '0')) },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chosen) Icon(Icons.Outlined.Close, stringResource(R.string.cb_unchoose), Modifier.size(20.dp))
            }
            if (!selecting) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { quick() }
                    onMoveUp?.let { ActionIcon(Icons.Outlined.ArrowUpward, stringResource(R.string.cb_move_up), it) }
                    handle?.invoke()
                    ActionIcon(Icons.Outlined.Edit, stringResource(R.string.cb_edit), onEdit)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun QuickButtons(c: Clip, vm: ClipboardViewModel, onMoney: (String, String) -> Unit, onNote: (String) -> Unit, onTask: (String) -> Unit) {
    val context = LocalContext.current
    fun open(uri: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    val saved = stringResource(R.string.cb_done)
    fun said() = android.widget.Toast.makeText(context, saved, android.widget.Toast.LENGTH_SHORT).show()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (c.kind) {
            ClipKind.LINK -> {
                AssistChip({ vm.toLinks(linkOf(c.text)); said() }, { Text(stringResource(R.string.cb_to_links)) })
                AssistChip({ open(linkOf(c.text)) }, { Text(stringResource(R.string.cb_open)) })
            }
            ClipKind.PHONE -> {
                val n = c.text.filter { it.isDigit() || it == '+' }
                AssistChip({ open("tel:$n") }, { Text(stringResource(R.string.cb_call)) })
                AssistChip({ open("https://wa.me/" + n.removePrefix("+").let { if (it.startsWith("01")) "88$it" else it }) }, { Text("WhatsApp") })
                AssistChip({
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_INSERT).setType(android.provider.ContactsContract.Contacts.CONTENT_TYPE)
                                .putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, n).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }, { Text(stringResource(R.string.cb_contact)) })
            }
            ClipKind.AMOUNT -> {
                val amount = com.lifora.core.model.smart.SmartRules.amount(c.text)?.let { java.math.BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()
                AssistChip({ onMoney("EXPENSE", amount) }, { Text(stringResource(R.string.cb_expense)) })
                AssistChip({ onMoney("INCOME", amount) }, { Text(stringResource(R.string.cb_income)) })
            }
            ClipKind.OTP -> {
                ClipRules.otp(c.text)?.let { code -> AssistChip({ ClipboardHub.copy(context, "otp", code) }, { Text(stringResource(R.string.cb_copy_code, code)) }) }
            }
            ClipKind.EMAIL -> AssistChip({ open("mailto:" + c.text.trim()) }, { Text(stringResource(R.string.cb_mail)) })
            else -> Unit
        }
        if (c.kind in setOf(ClipKind.TEXT, ClipKind.ADDRESS, ClipKind.CODE, ClipKind.EMAIL, ClipKind.AMOUNT)) {
            AssistChip({ vm.toInbox(c.text); said() }, { Text(stringResource(R.string.cb_to_inbox)) })
        }
        if (c.kind in setOf(ClipKind.TEXT, ClipKind.ADDRESS, ClipKind.CODE)) {
            AssistChip({ onNote(c.text) }, { Text(stringResource(R.string.cb_note)) })
            AssistChip({ onTask(c.text) }, { Text(stringResource(R.string.cb_task)) })
        }
    }
}
