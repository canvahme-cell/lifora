package com.lifora.feature.inbox

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.SalesRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.HealthType
import com.lifora.core.model.records.HealthTypes
import com.lifora.core.model.records.ProjectStatus
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Something the user already has, to go on with instead of starting a new one. */
internal data class Have(
    val id: String,
    val title: String,
    /** What tells it from the others, in words of the user's own. */
    val detail: String = "",
    val amountMinor: Long? = null,
    val currency: String = "BDT",
    val at: Long? = null,
    /** How many entries it holds (a project). */
    val holds: Int? = null,
    val account: Account? = null,
    /** Text can be added to it right here. */
    val text: Boolean = false,
    /** A task that can be ticked off here. */
    val canFinish: Boolean = false,
)

/** What there already is of each thing the "+" can add. */
class ExistingThings @Inject constructor(
    private val records: RecordRepository,
    private val finance: FinanceRepository,
    private val ledger: LedgerRepository,
    private val planning: PlanningRepository,
    private val sales: SalesRepository,
    private val txns: TransactionRepository,
) {
    internal fun of(a: QuickAdd): Flow<List<Have>> = when (a) {
        QuickAdd.PROJECT -> combine(records.observeKind(RecordKind.PROJECT), records.observeKinds(listOf(RecordKind.TASK, RecordKind.NOTE, RecordKind.IDEA))) { p, inside ->
            val held = inside.groupingBy { it.projectId }.eachCount()
            // What is being worked on first; finished ones at the end.
            p.sortedWith(compareBy<Record> { it.status == ProjectStatus.DONE.name }.thenByDescending { it.updatedAt }).map { it.have().copy(holds = held[it.id] ?: 0) }
        }
        QuickAdd.TASK, QuickAdd.CALL -> records.observeKind(RecordKind.TASK).map { l ->
            l.filter { it.status != TaskStatus.DONE.name && data(it).phone.isNotBlank() == (a == QuickAdd.CALL) }.latest().map { it.have().copy(at = it.dueAt, canFinish = true) }
        }
        QuickAdd.NOTE -> of(RecordKind.NOTE)
        QuickAdd.IDEA -> of(RecordKind.IDEA)
        QuickAdd.JOURNAL -> records.observeKind(RecordKind.JOURNAL).map { l -> l.latest().map { it.have().copy(at = it.startAt ?: it.createdAt) } }
        QuickAdd.DOCUMENT -> of(RecordKind.DOCUMENT)
        QuickAdd.ASSET -> of(RecordKind.ASSET)
        QuickAdd.MEDICINE -> health { it == HealthType.MEDICINE }
        QuickAdd.HEALTH -> health { it != HealthType.MEDICINE }
        QuickAdd.PRICE -> records.observeKind(RecordKind.PRODUCT).map { l -> l.latest().map { it.have().copy(text = false) } }
        QuickAdd.LEND -> dues(DueDirection.RECEIVABLE)
        QuickAdd.BORROW -> dues(DueDirection.PAYABLE)
        QuickAdd.BILL -> planning.recurring.map { l -> l.sortedBy { it.nextDueAt }.map { Have(it.id, it.name, it.note, it.amountMinor, it.currency, it.nextDueAt) } }
        QuickAdd.INVOICE -> combine(sales.docs, finance.people) { l, people ->
            l.sortedByDescending { it.txn.occurredAt }.map { d -> Have(d.txn.id, people.firstOrNull { it.id == d.txn.personId }?.name ?: d.txn.description, d.lines.joinToString(", ") { it.name }, d.totalMinor, d.txn.currency, d.txn.occurredAt) }
        }
        QuickAdd.ACCOUNT -> finance.catalog.map { c -> c.accounts.filter { !it.account.archived }.map { Have(it.account.id, it.account.name.orEmpty(), amountMinor = it.balanceMinor, currency = it.account.currency, account = it.account) } }
        QuickAdd.EXPENSE -> spent(TxnType.EXPENSE)
        QuickAdd.INCOME -> spent(TxnType.INCOME)
        QuickAdd.TRANSFER -> spent(TxnType.TRANSFER)
        else -> flowOf(emptyList())
    }

    private fun of(kind: RecordKind) = records.observeKind(kind).map { l -> l.latest().map { it.have() } }
    private fun List<Record>.latest() = sortedByDescending { it.updatedAt }
    private fun data(r: Record) = runCatching { r.typed<TaskData>() }.getOrDefault(TaskData())
    private fun Record.have(): Have {
        val first = body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(90)
        return Have(id, title.ifBlank { first }, if (title.isBlank()) "" else first, text = true)
    }

    private fun health(which: (HealthType) -> Boolean) = records.observeKind(RecordKind.HEALTH).map { l ->
        l.latest().mapNotNull { r ->
            val d = runCatching { r.typed<HealthData>() }.getOrDefault(HealthData())
            if (!which(HealthTypes.of(d))) return@mapNotNull null
            r.have().let { h -> h.copy(title = h.title.ifBlank { d.medicines.joinToString(", ") { it.name }.ifBlank { d.doctor } }, at = r.startAt ?: r.createdAt) }
        }
    }

    private fun dues(side: DueDirection) = combine(ledger.dues, finance.people) { l, people ->
        l.filter { it.due.direction == side && !it.settled }.sortedByDescending { it.due.givenAt }.map { d ->
            Have(d.due.id, people.firstOrNull { it.id == d.due.personId }?.name.orEmpty(), d.due.reason, d.remainingMinor, d.due.currency, d.due.dueAt)
        }
    }

    /** Entries that stand alone: one that belongs to a loan or an invoice is changed there. */
    private fun spent(type: TxnType) = txns.observeRecent(200).map { l ->
        l.filter { it.type == type && it.dueId == null && it.docKind == null }.take(40).map { Have(it.id, it.description, amountMinor = it.amountMinor, currency = it.currency, at = it.occurredAt) }
    }

    /** Puts [text] under what is already written in record [id]; gives the way back. */
    internal suspend fun addText(id: String, text: String): (suspend () -> Unit)? {
        val r = records.live(id) ?: return null
        val now = listOf(r.body.trimEnd(), text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        records.save(r.copy(body = now))
        // Changed again since: that stays.
        return { records.live(id)?.takeIf { it.body == now }?.let { records.save(it.copy(body = r.body)) } }
    }

    /** Ticks a task off; the way back is null when a repeating one has already made its next copy. */
    internal suspend fun finish(id: String): (suspend () -> Unit)? {
        val r = records.live(id) ?: return null
        records.setTaskDone(id, true)
        return if (data(r).repeat == Repeat.NONE) { { records.live(id)?.let { records.save(it.copy(status = r.status, doneAt = r.doneAt)) } } } else null
    }
}

/** Of these there is usually one to go on with: the "+" asks first whether it is a new one. */
internal val QuickAdd.asksFirst: Boolean
    get() = this in setOf(
        QuickAdd.PROJECT, QuickAdd.TASK, QuickAdd.CALL, QuickAdd.NOTE, QuickAdd.IDEA, QuickAdd.JOURNAL, QuickAdd.DOCUMENT, QuickAdd.ASSET, QuickAdd.MEDICINE,
        QuickAdd.HEALTH, QuickAdd.PRICE, QuickAdd.LEND, QuickAdd.BORROW, QuickAdd.BILL, QuickAdd.INVOICE, QuickAdd.ACCOUNT,
    )

/** Money spent, earned or moved is nearly always new: its card opens at once, and an earlier one is a tap away from it. */
internal val QuickAdd.hasEarlier: Boolean get() = this == QuickAdd.EXPENSE || this == QuickAdd.INCOME || this == QuickAdd.TRANSFER

/** Has a page that shows it and a form that changes it, and these are two. */
private val QuickAdd.twoPages: Boolean get() = this != QuickAdd.INVOICE && this != QuickAdd.BILL

/** What was just done to an existing thing, with the way back. */
private class Told(val text: Int, val title: String, val undo: (suspend () -> Unit)?)

/** "A new one, or one you have?" for [a]: what can be done with an existing one is right under it. */
@Composable
internal fun ExistingPage(
    vm: CaptureFlowViewModel, a: QuickAdd, onBack: () -> Unit, onNew: () -> Unit,
    /** An empty card of this kind that belongs to the chosen thing. */
    onInside: (SmartKind, Have) -> Unit,
    /** Opens it in the app, to read or to change. */
    onOpen: (Have, edit: Boolean) -> Unit,
) {
    val list by remember(a) { vm.things.of(a) }.collectAsStateWithLifecycle(null)
    var query by remember(a) { mutableStateOf("") }
    var chosen by remember(a) { mutableStateOf<String?>(null) }
    var told by remember(a) { mutableStateOf<Told?>(null) }
    val fresh by rememberUpdatedState(onNew)
    val all = list
    // Nothing there yet: no question to ask.
    val nothing = all != null && all.isEmpty() && told == null
    LaunchedEffect(nothing) { if (nothing) fresh() }
    if (all == null || nothing) return
    val scope = rememberCoroutineScope()
    val name = stringResource(a.label)
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(18.dp)); Text(" " + stringResource(R.string.ex_back)) }
        NewOne(a, name, onNew)
        told?.let { t ->
            Row(
                Modifier.fillMaxWidth().background(LiforaThemeExtras.colors.income.copy(alpha = 0.14f), RoundedCornerShape(18.dp)).semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Check, null, tint = LiforaThemeExtras.colors.income, modifier = Modifier.size(20.dp))
                Text(stringResource(t.text, t.title), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 14.dp))
                if (t.undo != null) TextButton(onClick = { told = null; scope.launch { withContext(NonCancellable) { t.undo.invoke() } } }) { Text(stringResource(R.string.aw_undo)) }
            }
        }
        if (all.isNotEmpty()) Text(stringResource(R.string.ex_or_one), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (all.size > FEW) LiforaTextField(query, { query = it }, stringResource(R.string.ex_search))
        val q = query.trim()
        val hits = if (q.isEmpty()) all else all.filter { h -> listOf(h.title, h.detail, h.account?.label().orEmpty()).any { it.contains(q, ignoreCase = true) } }
        if (all.isNotEmpty() && hits.isEmpty()) Text(stringResource(R.string.qa_none), style = MaterialTheme.typography.bodyMedium)
        hits.take(MOST).forEach { h ->
            key(h.id) {
                HaveRow(
                    a, h, name, open = chosen == h.id, onTap = { if (a.twoPages) chosen = if (chosen == h.id) null else h.id else onOpen(h, a == QuickAdd.BILL) }, onInside = { onInside(it, h) }, onOpen = { onOpen(h, it) },
                    onText = { text -> scope.launch { withContext(NonCancellable) { vm.things.addText(h.id, text)?.let { told = Told(R.string.ex_text_added, h.title.ifBlank { name }, it) } }; chosen = null } },
                    onFinish = { scope.launch { withContext(NonCancellable) { told = Told(R.string.ex_finished, h.title.ifBlank { name }, vm.things.finish(h.id)) }; chosen = null } },
                )
            }
        }
        if (hits.size > MOST) Text(stringResource(R.string.ex_more, LocalAppFormatter.current.digits((hits.size - MOST).toString())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val FEW = 6
private const val MOST = 25

@Composable
private fun NewOne(a: QuickAdd, name: String, onNew: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(a.colors.map { it.copy(alpha = 0.22f) })).border(1.dp, a.colors.first().copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onNew).heightIn(min = 64.dp).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(Icons.Outlined.Add, a.colors, size = 40.dp, iconSize = 22.dp, shape = RoundedCornerShape(13.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(R.string.ex_new, name), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ex_new_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HaveRow(a: QuickAdd, h: Have, name: String, open: Boolean, onTap: () -> Unit, onInside: (SmartKind) -> Unit, onOpen: (Boolean) -> Unit, onText: (String) -> Unit, onFinish: () -> Unit) {
    val f = LocalAppFormatter.current
    val shape = RoundedCornerShape(18.dp)
    val color = a.colors.first()
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).then(if (open) Modifier.border(1.dp, color.copy(alpha = 0.6f), shape) else Modifier)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onTap).heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(a.icon, a.colors, size = 34.dp, iconSize = 17.dp, shape = RoundedCornerShape(11.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(h.account?.label() ?: h.title.ifBlank { name }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    h.holds?.takeIf { it > 0 }?.let { stringResource(R.string.ex_holds, f.digits(it.toString())) }, h.amountMinor?.let { f.money(it, h.currency) }, h.at?.let { f.date(it) }, h.detail.ifBlank { null },
                )
                if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (!a.twoPages) Icons.AutoMirrored.Outlined.OpenInNew else if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        AnimatedVisibility(open) {
            var writing by remember { mutableStateOf(false) }
            var text by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (a == QuickAdd.PROJECT) INSIDE.forEach { (kind, label) -> Do(stringResource(label), kindIcon(kind), kindColors(kind).first()) { onInside(kind) } }
                    if (h.canFinish) Do(stringResource(R.string.ex_finish), Icons.Outlined.Check, LiforaThemeExtras.colors.income, onFinish)
                    if (a == QuickAdd.LEND || a == QuickAdd.BORROW) {
                        if (h.title.isNotBlank()) Do(stringResource(if (a == QuickAdd.LEND) R.string.ex_lend_more else R.string.ex_borrow_more), Icons.Outlined.Add, color) { onInside(a.kind!!) }
                        Do(stringResource(if (a == QuickAdd.LEND) R.string.ex_got_back else R.string.ex_paid_back), Icons.Outlined.Check, LiforaThemeExtras.colors.income) { onOpen(false) }
                    }
                    if (h.text) Do(stringResource(R.string.ex_add_text), Icons.Outlined.PostAdd, color) { writing = !writing }
                    Do(stringResource(R.string.ex_change), Icons.Outlined.Edit, color) { onOpen(true) }
                    if (a != QuickAdd.LEND && a != QuickAdd.BORROW) Do(stringResource(R.string.ex_open), Icons.AutoMirrored.Outlined.OpenInNew, color) { onOpen(false) }
                }
                if (writing) {
                    LiforaTextField(text, { text = it }, stringResource(R.string.ex_add_what))
                    com.lifora.core.designsystem.component.GradientButton(stringResource(R.string.ex_add_save), { val t = text; text = ""; writing = false; onText(t) }, icon = Icons.Outlined.Check, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private val INSIDE = listOf(SmartKind.TASK to R.string.ex_in_task, SmartKind.NOTE to R.string.ex_in_note, SmartKind.IDEA to R.string.ex_in_idea)

@Composable
private fun Do(text: String, icon: ImageVector, color: Color, onClick: () -> Unit) = AssistChip(onClick = onClick, label = { Text(text) }, leadingIcon = { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)) })
