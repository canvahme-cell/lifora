package com.lifora.feature.inbox


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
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
import com.lifora.core.ui.labelRes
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
    onEditRecord: (kind: String, title: String, body: String, dueAt: Long, inboxId: String) -> Unit = { _, _, _, _, _ -> },
    onMoneyTxn: (type: String, note: String, amount: String, accountType: String, incoming: Boolean, inboxId: String) -> Unit = { _, _, _, _, _, _ -> },
    onLoan: (direction: String, amount: String, person: String, reason: String, dueAt: Long, inboxId: String) -> Unit = { _, _, _, _, _, _ -> },
    onOpenLinks: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var editing by remember { mutableStateOf<InboxItem?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var showRules by remember { mutableStateOf(false) }
    val medicinesTitle = stringResource(R.string.place_medicines_title)
    val movedMsg = stringResource(R.string.inbox_moved_to_trash)
    val undo = stringResource(UiR.string.action_undo)
    val savedLabels = SmartKind.entries.associateWith { kindLabel(it) }
    val savedMsg = stringResource(R.string.inbox_saved_as)
    val alreadyMsg = stringResource(R.string.inbox_already)
    val savedManyMsg = stringResource(R.string.inbox_saved_many)
    val movedLinksMsg = stringResource(R.string.inbox_moved_links)
    val openLinksLabel = stringResource(R.string.cap_view_links)

    LaunchedEffect(Unit) {
        viewModel.events.collect { e ->
            when (e) {
                is InboxEvent.Saved -> scope.launch { snackbar.showSnackbar(savedMsg.format(savedLabels[e.kind]), duration = SnackbarDuration.Short) }
                InboxEvent.Already -> scope.launch { snackbar.showSnackbar(alreadyMsg, duration = SnackbarDuration.Short) }
                is InboxEvent.SavedMany -> scope.launch { snackbar.showSnackbar(savedManyMsg.format(e.count), duration = SnackbarDuration.Short) }
                is InboxEvent.MovedToLinks -> scope.launch {
                    val r = snackbar.showSnackbar(movedLinksMsg.format(e.count), actionLabel = openLinksLabel, duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) onOpenLinks()
                }
                InboxEvent.OpenVault -> { openId = null; onOpenVault() }
                is InboxEvent.OpenEditor -> {
                    openId = null
                    val p = e.card.proposal
                    val from = e.card.item.id
                    // The AI's title when it read the note; the words themselves only when nobody arranged them.
                    val words = if (p.fromAi) p.title else e.card.item.text.lines().joinToString(" ").take(180)
                    if (p.kind == SmartKind.PHONE_LOCK) {
                        openPhoneLock(appContext)
                    } else if (p.kind == SmartKind.LEND || p.kind == SmartKind.BORROW) {
                        val amount = p.amountMinor?.let { java.math.BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()
                        val due = p.date?.atTime(9, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
                        onLoan(if (p.kind == SmartKind.LEND) "RECEIVABLE" else "PAYABLE", amount, p.person.orEmpty(), words, due, from)
                    } else if (p.isMoney) {
                        val amount = p.amountMinor?.let { java.math.BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()
                        val type = when (p.kind) { SmartKind.INCOME -> "INCOME"; SmartKind.TRANSFER -> "TRANSFER"; else -> "EXPENSE" }
                        onMoneyTxn(type, words, amount, p.accountType.orEmpty(), p.incoming == true, from)
                    } else {
                        val due = p.date?.atTime(p.time ?: java.time.LocalTime.of(9, 0))?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L
                        onEditRecord(if (p.kind == SmartKind.SHOPPING) SmartKind.TASK.name else p.kind.name, p.title, p.body.ifBlank { p.items.joinToString("\n") { (it.name + " " + it.quantity).trim() } }, if (p.kind == SmartKind.TASK || p.kind == SmartKind.SHOPPING) due else 0L, from)
                    }
                }
            }
        }
    }

    val ready = state as? InboxUiState.Ready
    // The AI reads what nobody has decided on yet, while the Inbox is open.
    val waiting = ready?.cards?.count { it.proposal.undecided } ?: 0
    val screen = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(waiting > 0, ready?.cards?.size) { if (waiting > 0 && com.lifora.core.ui.VoicePrefs.aiAuto(screen)) viewModel.readNew() }
    val justCaptured by viewModel.justCaptured.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val sure = ready?.cards?.count { it.proposal.confident && it.proposal.kind != SmartKind.TRANSFER } ?: 0
            LiforaTopBar(
                title = stringResource(UiR.string.section_inbox),
                onBack = onBack,
                backDescription = stringResource(UiR.string.action_back),
                actions = {
                    com.lifora.core.designsystem.component.GlassIconButton(Icons.AutoMirrored.Outlined.Rule, stringResource(R.string.rules_title), { showRules = true })
                    if (sure >= 2) {
                        com.lifora.core.designsystem.component.GlassIconButton(Icons.Outlined.DoneAll, stringResource(R.string.inbox_add_all_sure), {
                            confirm = Confirm.AddAll(viewModel.sureCards())
                        })
                    }
                },
            )
            val suggestion by viewModel.ruleSuggestion.collectAsStateWithLifecycle()
            val auto by viewModel.autoFiled.collectAsStateWithLifecycle()
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoFiledBanner(auto, onUndo = viewModel::undoAuto, onClear = viewModel::clearAuto)
                val linkCount = ready?.cards?.count { com.lifora.core.model.records.LinkTools.onlyLink(it.item.text) != null } ?: 0
                if (linkCount > 0) {
                    com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.inbox_links_found, linkCount), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::allLinksToLinks) { Text(stringResource(R.string.inbox_links_move_all)) }
                        }
                    }
                }
                suggestion?.let { sg ->
                    RuleSuggestionCard(sg, onDismiss = { viewModel.dismissSuggestion(sg.phrase) }, onMake = { viewModel.makeRule(sg, it) })
                }
            }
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
                            val fresh = justCaptured?.let { (id, at) -> id == card.item.id && System.currentTimeMillis() - at < 20_000 } == true
                            CompactCard(
                                card = card,
                                fresh = fresh,
                                categoryName = card.proposal.categoryId?.let { s.categories[it] }?.label(),
                                onOpen = { openId = card.item.id },
                                onAccept = { if (card.proposal.undecided) viewModel.arrangeWithAi(card.item) else confirm = Confirm.Add(card) },
                                onEdit = { viewModel.edit(card) },
                                onAi = { viewModel.arrangeWithAi(card.item) },
                                modifier = Modifier.animateItem().reveal(index),
                                onToLinks = if (com.lifora.core.model.records.LinkTools.onlyLink(card.item.text) != null) ({ viewModel.toLinks(card) }) else null,
                            )
                        }
                    }
                }
            }
        }
        if (ready?.cards?.isNotEmpty() == true) {
            GradientButton(
                stringResource(R.string.capture_title),
                onClick = onCapture,
                icon = Icons.Filled.Add,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    // Full details of one item.
    ready?.cards?.firstOrNull { it.item.id == openId }?.let { card ->
        DetailSheet(
            card = card,
            categoryName = card.proposal.categoryId?.let { ready.categories[it] }?.label(),
            onDismiss = { openId = null },
            onAccept = { if (card.proposal.undecided) viewModel.arrangeWithAi(card.item) else confirm = Confirm.Add(card) },
            onEdit = { viewModel.edit(card) },
            onAi = { viewModel.arrangeWithAi(card.item) },
            onChoose = { viewModel.choose(card.item, it) },
            projects = viewModel.projects.collectAsStateWithLifecycle().value,
            onPlace = { d -> openId = null; viewModel.fileTo(card, d, medicinesTitle) },
            onToLinks = if (com.lifora.core.model.records.LinkTools.onlyLink(card.item.text) != null) ({ openId = null; viewModel.toLinks(card) }) else null,
            onEditText = { editing = card.item },
            onDelete = { confirm = Confirm.Delete(card) },
        )
    }

    if (showRules) {
        val rules by viewModel.rules.collectAsStateWithLifecycle()
        RulesSheet(rules, onDismiss = { showRules = false }, onSave = viewModel::saveRule, onDelete = viewModel::deleteRule)
    }

    confirm?.let { c ->
        ConfirmDialog(
            c, ready?.categories.orEmpty(),
            accounts = viewModel.accounts.collectAsStateWithLifecycle().value,
            businesses = viewModel.businesses.collectAsStateWithLifecycle().value,
            place = viewModel.place.collectAsStateWithLifecycle().value,
            onDismiss = { confirm = null },
            onConfirm = { editedCard ->
                confirm = null
                when (c) {
                    is Confirm.Add -> { openId = null; viewModel.accept(editedCard ?: c.card) }
                    is Confirm.AddAll -> viewModel.acceptAllConfident()
                    is Confirm.Delete -> {
                        openId = null
                        viewModel.moveToTrash(c.card.item.id)
                        scope.launch {
                            val r = snackbar.showSnackbar(movedMsg, undo, duration = SnackbarDuration.Short)
                            if (r == SnackbarResult.ActionPerformed) viewModel.undoTrash(c.card.item.id)
                        }
                    }
                }
            },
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

/** An action waiting for the user's yes. */
internal sealed interface Confirm {
    data class Add(val card: InboxCardState) : Confirm
    data class AddAll(val cards: List<InboxCardState>) : Confirm
    data class Delete(val card: InboxCardState) : Confirm
}

internal fun kindIcon(k: SmartKind) = when (k) {
    SmartKind.TASK -> Icons.Outlined.CheckCircle
    SmartKind.NOTE -> Icons.Outlined.EditNote
    SmartKind.IDEA -> Icons.Outlined.Lightbulb
    SmartKind.PROJECT -> Icons.Outlined.AccountTree
    SmartKind.EXPENSE -> Icons.Outlined.Payments
    SmartKind.INCOME -> Icons.Outlined.Savings
    SmartKind.TRANSFER -> Icons.Outlined.SwapHoriz
    SmartKind.LEND -> Icons.Outlined.Payments
    SmartKind.BORROW -> Icons.Outlined.Savings
    SmartKind.SECRET -> Icons.Outlined.Lock
    SmartKind.SHOPPING -> Icons.Outlined.ShoppingCart
    SmartKind.PHONE_LOCK -> Icons.Outlined.LockClock
}

internal fun kindColors(k: SmartKind): List<Color> = when (k) {
    SmartKind.TASK -> listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))
    SmartKind.NOTE -> listOf(Color(0xFFF59E0B), Color(0xFFEAB308))
    SmartKind.IDEA -> listOf(Color(0xFFA855F7), Color(0xFFEC4899))
    SmartKind.PROJECT -> listOf(Color(0xFF8B5CF6), Color(0xFF6366F1))
    SmartKind.EXPENSE -> listOf(Color(0xFFF43F5E), Color(0xFFF97316))
    SmartKind.INCOME -> listOf(Color(0xFF10B981), Color(0xFF06B6D4))
    SmartKind.TRANSFER -> listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))
    SmartKind.LEND -> listOf(Color(0xFF14B8A6), Color(0xFF22C55E))
    SmartKind.BORROW -> listOf(Color(0xFFE11D48), Color(0xFFA855F7))
    SmartKind.SECRET -> listOf(Color(0xFF7C3AED), Color(0xFFEC4899))
    SmartKind.SHOPPING -> listOf(Color(0xFFF97316), Color(0xFFEAB308))
    SmartKind.PHONE_LOCK -> listOf(Color(0xFF3B82F6), Color(0xFF6366F1))
}

@Composable
internal fun kindLabel(k: SmartKind): String = stringResource(
    when (k) {
        SmartKind.TASK -> R.string.inbox_to_task
        SmartKind.NOTE -> R.string.inbox_to_note
        SmartKind.IDEA -> R.string.inbox_to_idea
        SmartKind.PROJECT -> R.string.inbox_kind_project
        SmartKind.EXPENSE -> R.string.inbox_ai_expense
        SmartKind.INCOME -> R.string.inbox_ai_income
        SmartKind.TRANSFER -> R.string.inbox_kind_transfer
        SmartKind.LEND -> R.string.inbox_kind_lend
        SmartKind.BORROW -> R.string.inbox_kind_borrow
        SmartKind.SECRET -> R.string.inbox_kind_secret
        SmartKind.SHOPPING -> R.string.inbox_kind_shopping
        SmartKind.PHONE_LOCK -> R.string.inbox_kind_lock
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

@Composable
internal fun detailsOf(p: SmartProposal, categoryName: String?): List<Pair<String, String>> {
    val f = LocalAppFormatter.current
    return listOfNotNull(
        p.amountMinor?.let { stringResource(R.string.inbox_f_amount) to f.money(it) },
        p.date?.let { d -> stringResource(R.string.inbox_f_date) to f.date(d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) },
        p.time?.let { stringResource(R.string.inbox_f_time) to it.toString() },
        p.lock?.let { stringResource(R.string.inbox_kind_lock) to com.lifora.core.ui.lockText(it) },
        categoryName?.let { stringResource(R.string.inbox_f_category) to it },
        p.accountType?.let { stringResource(R.string.inbox_f_account) to it.lowercase().replaceFirstChar { c -> c.uppercase() } },
    )
}

/** One row of the Inbox list: a short hint and the suggested actions. Tap for the full details. */
@Composable
private fun CompactCard(
    card: InboxCardState,
    fresh: Boolean = false,
    categoryName: String?,
    onOpen: () -> Unit,
    onAccept: () -> Unit,
    onEdit: () -> Unit,
    onAi: () -> Unit,
    modifier: Modifier = Modifier,
    onToLinks: (() -> Unit)? = null,
) {
    val p = card.proposal
    val details = detailsOf(p, categoryName).joinToString(" · ") { it.second }
    // A just-captured item glows softly a few times so it is easy to find.
    val glow = if (fresh) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "fresh")
        t.animateFloat(0.15f, 0.8f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "glow").value
    } else 0f
    val border = if (fresh) Modifier.border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = glow), RoundedCornerShape(28.dp)) else Modifier
    GlassCard(modifier.fillMaxWidth().then(border), onClick = onOpen, contentPadding = PaddingValues(start = 14.dp, top = 12.dp, bottom = 6.dp, end = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                val head = if (p.fromAi) (listOf(p) + card.more).joinToString(" · ") { it.title } else card.item.text.lines().joinToString(" ")
                Text(head, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            p.undecided -> stringResource(if (card.aiBusy) R.string.inbox_ai_thinking else R.string.inbox_undecided)
                            card.more.isNotEmpty() -> stringResource(R.string.inbox_n_things, card.more.size + 1)
                            else -> listOf(kindLabel(p.kind), details).filter { it.isNotBlank() }.joinToString(" · ")
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!p.confident && !p.undecided && (p.fromAi || !card.corrected)) {
                        Spacer(Modifier.size(6.dp))
                        Text("· " + stringResource(R.string.inbox_not_sure), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                    }
                }
            }
        }
        if (card.aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(LocalAppFormatter.current.dateTime(card.item.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.weight(1f).padding(start = 48.dp))
            if (onToLinks != null) {
                ActionIcon(Icons.Outlined.Link, stringResource(R.string.inbox_to_links), onToLinks, tint = MaterialTheme.colorScheme.primary)
            } else {
                ActionIcon(Icons.Outlined.Check, stringResource(R.string.inbox_act_add), onAccept, tint = LiforaThemeExtras.colors.income)
            }
            ActionIcon(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), onEdit)
            ActionIcon(Icons.Outlined.AutoAwesome, stringResource(R.string.inbox_act_ai), onAi, enabled = !card.aiBusy, tint = Color(0xFF8B5CF6))
        }
    }
}

/** Everything about one item: the full text, what Lifora suggests and why, and all actions. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DetailSheet(
    card: InboxCardState,
    categoryName: String?,
    onDismiss: () -> Unit,
    onAccept: () -> Unit,
    onEdit: () -> Unit,
    onAi: () -> Unit,
    onChoose: (SmartKind) -> Unit,
    onEditText: () -> Unit,
    onDelete: () -> Unit,
    projects: List<com.lifora.core.model.records.Record> = emptyList(),
    onPlace: (com.lifora.core.model.smart.Destination) -> Unit = {},
    onToLinks: (() -> Unit)? = null,
) {
    val p = card.proposal
    var placing by remember { mutableStateOf<com.lifora.core.model.smart.Destination?>(null) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(LocalAppFormatter.current.dateTime(card.item.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                ActionIcon(Icons.Outlined.EditNote, stringResource(R.string.inbox_edit_text), onEditText)
                ActionIcon(Icons.Outlined.Delete, stringResource(R.string.inbox_move_to_trash), onDelete)
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(card.item.text, style = MaterialTheme.typography.bodyLarge)
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 42.dp, iconSize = 21.dp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.inbox_suggest_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (p.undecided) stringResource(R.string.inbox_undecided) else kindLabel(p.kind), style = MaterialTheme.typography.titleMedium)
                        if (p.fromAi) (listOf(p) + card.more).forEach { x -> Text((if (card.more.isEmpty()) "" else "• ") + x.line(), style = MaterialTheme.typography.bodyMedium) }
                    }
                    if (!p.confident && !p.undecided && (p.fromAi || !card.corrected)) {
                        Pill(stringResource(R.string.inbox_not_sure), container = MaterialTheme.colorScheme.surfaceVariant, content = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val rows = detailsOf(p, categoryName)
                if (rows.isNotEmpty()) Spacer(Modifier.height(8.dp))
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(k, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(v, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val why = reasonText(p)
                if (why.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.inbox_why, why), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (p.alternatives.isNotEmpty()) {
                Text(stringResource(R.string.inbox_or), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.alternatives.forEach { k ->
                        AssistChip(onClick = { onChoose(k) }, label = { Text(kindLabel(k)) }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(16.dp)) })
                    }
                }
            }
            if (onToLinks != null) {
                GradientButton(stringResource(R.string.inbox_to_links), onToLinks, icon = Icons.Outlined.Link, modifier = Modifier.fillMaxWidth())
            }
            // Anywhere else: a project, the medicine list, the price book… (asks before saving).
            PlaceChip(null, projects) { placing = it }
            placing?.let { d ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { placing = null },
                    title = { Text(stringResource(R.string.place_confirm_title)) },
                    text = { Text(placeLabel(d, projects)) },
                    confirmButton = { TextButton(onClick = { placing = null; onPlace(d) }) { Text(stringResource(R.string.cap_add_now)) } },
                    dismissButton = { TextButton(onClick = { placing = null }) { Text(stringResource(R.string.place_cancel)) } },
                )
            }
            if (card.aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            card.aiError?.let {
                Text(
                    stringResource(if (it == com.lifora.core.ai.AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.inbox_ai_failed),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionIcon(Icons.Outlined.AutoAwesome, stringResource(R.string.inbox_act_ai), onAi, enabled = !card.aiBusy, tint = Color(0xFF8B5CF6))
                ActionIcon(Icons.Outlined.Edit, stringResource(R.string.inbox_act_edit_full), onEdit)
                Spacer(Modifier.weight(1f))
                if (!p.undecided) GradientButton(stringResource(R.string.inbox_act_add), onAccept, icon = Icons.Outlined.Check)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun ConfirmDialog(
    c: Confirm,
    categories: Map<String, com.lifora.core.model.finance.Category>,
    accounts: List<com.lifora.core.model.finance.Account> = emptyList(),
    businesses: List<com.lifora.core.model.finance.BusinessUnit> = emptyList(),
    place: com.lifora.core.model.smart.MoneyPlace? = null,
    onDismiss: () -> Unit,
    onConfirm: (InboxCardState?) -> Unit,
) {
    val (title, confirmLabel) = when (c) {
        is Confirm.Add -> stringResource(R.string.inbox_confirm_add_title, kindLabel(c.card.proposal.kind)) to stringResource(R.string.inbox_act_add)
        is Confirm.AddAll -> stringResource(R.string.inbox_confirm_all_title, c.cards.size) to stringResource(R.string.inbox_confirm_all_go)
        is Confirm.Delete -> stringResource(R.string.inbox_confirm_delete_title) to stringResource(UiR.string.action_delete)
    }
    // Expense / income can pick the account, business and category right here.
    val addP = (c as? Confirm.Add)?.card?.proposal
    val pickable = addP != null && accounts.isNotEmpty() && (addP.kind == SmartKind.EXPENSE || addP.kind == SmartKind.INCOME)
    val catKind = if (addP?.kind == SmartKind.INCOME) com.lifora.core.model.finance.CategoryKind.INCOME else com.lifora.core.model.finance.CategoryKind.EXPENSE
    val filled = remember(c, place) { addP?.let { place?.fill(it) } }
    var accountId by remember(c, place) { mutableStateOf(filled?.accountId ?: addP?.accountId ?: accounts.firstOrNull { it.type.name == addP?.accountType }?.id ?: accounts.firstOrNull()?.id) }
    var businessId by remember(c, place) { mutableStateOf(filled?.businessUnitId ?: addP?.businessUnitId) }
    var categoryId by remember(c) { mutableStateOf(addP?.categoryId) }

    var things by remember(c) { mutableStateOf((c as? Confirm.Add)?.card?.takeIf { it.proposal.fromAi }?.let { listOf(it.proposal) + it.more }.orEmpty()) }

    com.lifora.core.ui.FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (c) {
                    is Confirm.Add -> if (things.isNotEmpty()) {
                        things.forEachIndexed { i, x ->
                            UnderstoodCard(
                                x, categories, accounts, businesses, place, onChange = { n -> things = things.mapIndexed { j, y -> if (j == i) n else y } },
                                onRemove = null,
                            )
                        }
                    } else {
                        val p = c.card.proposal
                        Text(p.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3)
                        detailsOf(p, categoryId?.let { categories[it] }?.label()).forEach { (k, v) ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(k, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                Text(v, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (pickable) {
                            val none = stringResource(R.string.inbox_pick_none)
                            com.lifora.core.ui.GlassSelect(
                                label = stringResource(R.string.inbox_pick_account),
                                items = accounts.map { com.lifora.core.ui.PickItem<String?>(it.id, it.name ?: it.systemKey ?: "—", subtitle = stringResource(it.type.labelRes()), icon = com.lifora.core.ui.FinanceIcons.of(it.type), colors = com.lifora.core.ui.FinanceIcons.gradient(com.lifora.core.ui.FinanceIcons.accountColor(it.type))) },
                                selected = accountId,
                                onSelect = { accountId = it },
                                icon = Icons.Outlined.AccountBalanceWallet,
                            )
                            com.lifora.core.ui.GlassSelect(
                                label = stringResource(R.string.inbox_pick_business),
                                items = listOf(com.lifora.core.ui.PickItem<String?>(null, none)) + businesses.map { com.lifora.core.ui.PickItem<String?>(it.id, it.name ?: it.systemKey ?: "—", icon = com.lifora.core.ui.FinanceIcons.of(it.icon), colors = com.lifora.core.ui.FinanceIcons.gradient(it.color)) },
                                selected = businessId,
                                onSelect = { businessId = it },
                                icon = Icons.Outlined.Business,
                            )
                            val cats = categories.values.filter { it.kind == catKind && !it.archived }.sortedBy { it.name ?: it.systemKey }
                            com.lifora.core.ui.GlassSelect(
                                label = stringResource(R.string.inbox_pick_category),
                                items = listOf(com.lifora.core.ui.PickItem<String?>(null, none)) + cats.map { com.lifora.core.ui.PickItem<String?>(it.id, it.name ?: it.systemKey ?: "—", icon = com.lifora.core.ui.FinanceIcons.of(it.icon), colors = com.lifora.core.ui.FinanceIcons.gradient(it.color)) },
                                selected = categoryId,
                                onSelect = { categoryId = it },
                                icon = Icons.Outlined.Category,
                            )
                        }
                        Text(stringResource(if (p.isMoney) R.string.inbox_confirm_money_note else R.string.inbox_confirm_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                    is Confirm.AddAll -> c.cards.take(6).forEach { card ->
                        Text("• " + kindLabel(card.proposal.kind) + ": " + (if (card.proposal.fromAi) card.proposal.title else card.item.text.lines().first()).take(50), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    is Confirm.Delete -> Text(stringResource(R.string.inbox_confirm_delete_msg), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val edited = if (c is Confirm.Add && things.isNotEmpty()) c.card.copy(proposal = things.first(), more = things.drop(1))
                else if (c is Confirm.Add && pickable) c.card.copy(proposal = c.card.proposal.copy(
                    accountId = accountId, businessUnitId = businessId, categoryId = categoryId,
                    // What this card showed is what is saved, "none" included.
                    accountFrom = if (accountId == filled?.accountId) filled?.accountFrom else com.lifora.core.model.smart.PlaceFrom.PICKED,
                    businessFrom = com.lifora.core.model.smart.PlaceFrom.PICKED,
                )) else null
                onConfirm(edited)
            }, enabled = things.all { it.missing == null }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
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
