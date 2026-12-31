package com.lifora.feature.inbox

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.data.lock.PhoneLock
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.smart.BuyItem
import com.lifora.core.model.smart.LockAsk
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.model.smart.with
import com.lifora.core.model.smart.withName
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SecretFieldDraft
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.GlassSelect
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.TimeField
import com.lifora.core.ui.VoicePrefs
import com.lifora.core.ui.label
import com.lifora.core.ui.time12
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId


/** The user's own names a card can show and offer: projects (id → name) and what the Vault has. */
internal class CardLists(val projects: Map<String, String> = emptyMap(), val vault: com.lifora.core.model.secrets.VaultOutline? = null)

/**
 * What came of the talk: one card per thing. The user can correct any field by hand or by saying it, drop a card, and add
 * everything with one tap. A password or key was put back into its card here on the phone.
 */
@Composable
internal fun TalkCards(vm: CaptureFlowViewModel, onOpenVault: (() -> Unit)?, ask: @Composable () -> Unit = {}) {
    val list = vm.cards.collectAsStateWithLifecycle().value
    if (list == null) { ask(); return }
    val projects by vm.projects.collectAsStateWithLifecycle()
    val vault by vm.vault.collectAsStateWithLifecycle()
    val lists = remember(projects, vault) { CardLists(projects.associate { it.id to it.title }, vault) }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val businesses by vm.businesses.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val offer by vm.placeOffer.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (accounts.size > 1 && list.count { it.p.isMoney && it.p.kind != SmartKind.TRANSFER } > 1) SameAccountForAll(accounts, vm::sameAccount)
        offer?.takeIf { o -> list.any { it.p.isMoney && it.p.categoryId == o.categoryId } }?.let { o ->
            val account = accounts.firstOrNull { it.id == o.place.account }?.label()
            val category = categories[o.categoryId]?.label()
            if (account != null && category != null) PlaceOfferRow(category, account) { yes -> vm.answerOffer(o, yes) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.forEach { c ->
                key(c.id) {
                    UnderstoodCard(c.p, categories, accounts, businesses, place, onChange = { vm.changeCard(c.id, it) }, onRemove = { vm.removeCard(c.id) }, lists = lists)
                }
            }
        }
        ask()
        val lockReady = lockReady()
        val secrets = list.any { it.p.kind == SmartKind.SECRET }
        if (secrets) Text(stringResource(R.string.cap_vault_next), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val busy by vm.aiBusy.collectAsStateWithLifecycle()
        val ready = !busy && list.all { it.p.missing == null } && (lockReady || list.none { it.p.lock?.off == false })
        fun add() = vm.addCards(onVault = { onOpenVault?.invoke() })
        // "Save it", said aloud, is the same as pressing the button.
        val told by vm.saveAsked.collectAsStateWithLifecycle()
        LaunchedEffect(told, busy) { if (told && !busy) { vm.saveAsked.value = false; if (ready) add() } }
        GradientButton(
            if (list.size == 1) stringResource(if (secrets) R.string.cap_save_vault else R.string.cap_add_now) else stringResource(R.string.cap_add_all, list.size),
            onClick = { add() },
            icon = if (list.size == 1 && secrets) Icons.Outlined.Lock else Icons.Outlined.Check,
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** One thing the AI understood: a short summary, or every field open for correction. */
@Composable
internal fun UnderstoodCard(
    p: SmartProposal,
    categories: Map<String, Category>,
    accounts: List<Account>,
    businesses: List<BusinessUnit>,
    place: MoneyPlace?,
    onChange: (SmartProposal) -> Unit,
    onRemove: (() -> Unit)?,
    lists: CardLists = CardLists(),
    startOpen: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(startOpen || needsLook(p) && p.kind != SmartKind.SECRET) }
    GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { open = !open }) {
            GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.lock?.let { com.lifora.core.ui.lockText(it) } ?: p.title.ifBlank { kindLabel(p.kind) }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (p.kind == SmartKind.SECRET) listOfNotNull(kindLabel(p.kind), p.secret?.project?.ifBlank { null }).joinToString(" › ")
                    else (listOfNotNull(kindLabel(p.kind), p.person, p.projectId?.let { lists.projects[it] }) + detailsOf(p.copy(lock = null), p.categoryId?.let { categories[it] }?.label()).map { it.second } + listOfNotNull(if (p.keepReminding) stringResource(R.string.cap_f_keep) else null)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
                if (!open && p.items.isNotEmpty()) Text(p.items.joinToString(", ") { (it.name + " " + it.quantity).trim() }, style = MaterialTheme.typography.bodyMedium)
                if (!open && p.body.isNotBlank()) Text(p.body, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            ActionIcon(Icons.Outlined.Edit, stringResource(R.string.cap_card_edit), { open = !open })
            if (onRemove != null) ActionIcon(Icons.Outlined.Close, stringResource(R.string.cap_card_remove), onRemove)
        }
        if (p.isMoney && place != null && accounts.isNotEmpty()) MoneyPlaceBar(p, place, accounts, businesses, onChange, Modifier.padding(top = 10.dp))
        NewThings(p, onChange)
        if (p.kind == SmartKind.PHONE_LOCK) LockNotice(p.lock)
        if (p.kind == SmartKind.SECRET) p.secret?.let { VaultPlace(it, lists.vault) }
        if (p.kind == SmartKind.SECRET && !open) p.secret?.let { d -> SecretFacts(d) { onChange(p.copy(secret = it)) } }
        p.names.forEach { n -> key(n) { NameCheck(n) { right -> onChange(p.withName(n, right)) } } }
        if (needsLook(p)) {
            val fields = (listOfNotNull(p.missing) + p.unsure).distinct().filter { it !in ON_CARD }.mapNotNull { fieldName(it) }
            Text(
                if (fields.isEmpty()) stringResource(R.string.cap_check_all) else stringResource(R.string.cap_check, fields.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (open) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Fields(p, categories, place, lists, onChange) }
    }
}

/** These two are asked for by the card's own account buttons. */
private val ON_CARD = setOf("account", "toaccount", "toAccount", "business")
private fun needsLook(p: SmartProposal) = (listOfNotNull(p.missing) + p.unsure).any { it !in ON_CARD }

@Composable
private fun Fields(p: SmartProposal, categories: Map<String, Category>, place: MoneyPlace?, lists: CardLists, onChange: (SmartProposal) -> Unit) {
    /** The user put it right: nothing left to warn about for [field]. */
    fun sure(field: String, next: SmartProposal) = onChange(next.copy(unsure = next.unsure - field))
    /** What was only filled in follows the new kind or category. */
    fun placed(q: SmartProposal) = place?.again(q) ?: q
    run {
        GlassSelect(
            label = stringResource(R.string.cap_f_kind),
            items = SmartKind.entries.map { PickItem(it, kindLabel(it), icon = kindIcon(it), colors = kindColors(it)) },
            selected = p.kind,
            onSelect = {
                // What was already read of the time is kept when the kind changes to or from a phone lock.
                val lock = if (it != SmartKind.PHONE_LOCK) null else p.lock ?: LockAsk(minutes = 30.takeIf { _ -> p.time == null }, day = p.date, time = p.time)
                // To the Vault, what was read becomes facts of the login; away from it, only what is no secret comes along.
                val secret = if (it != SmartKind.SECRET) p.secret else p.secret ?: SecretDraft(
                    SecretTemplate.LOGIN, p.title, listOf(SecretFieldDraft(FieldType.USERNAME, "username", ""), SecretFieldDraft(FieldType.PASSWORD, "password", "")), note = p.body,
                )
                val body = if (p.kind == SmartKind.SECRET && it != SmartKind.SECRET) p.body.ifBlank { p.secret?.note.orEmpty() } else p.body
                sure("kind", placed(p.copy(kind = it, secret = secret, body = body, categoryId = null, lock = lock, date = p.date ?: p.lock?.day, time = p.time ?: p.lock?.time)))
            }, icon = kindIcon(p.kind),
        )
    }
    if (p.kind == SmartKind.PHONE_LOCK) {
        LockFields(p.lock ?: LockAsk()) { sure("time", p.copy(lock = it, unsure = p.unsure - "date")) }
        return
    }
    LiforaTextField(p.title, { sure("title", p.copy(title = it)) }, stringResource(R.string.cap_f_title))
    if (p.isMoney) {
        var typed by rememberSaveable { mutableStateOf(p.amountMinor?.let { BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()) }
        LiforaTextField(
            typed,
            { v ->
                typed = v
                val taka = com.lifora.core.model.smart.BanglaLatin.digitsToAscii(v).replace(",", "").trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO && it < BigDecimal("10000000000") }
                sure("amount", p.copy(amountMinor = taka?.movePointRight(2)?.toLong()))
            },
            stringResource(R.string.inbox_f_amount), keyboardType = KeyboardType.Decimal,
        )
    }
    if (p.kind == SmartKind.LEND || p.kind == SmartKind.BORROW) LiforaTextField(p.person.orEmpty(), { sure("person", p.copy(person = it)) }, stringResource(R.string.cap_f_person))
    if (p.kind == SmartKind.SHOPPING) {
        var lines by rememberSaveable { mutableStateOf(p.items.joinToString("\n") { it.name + if (it.quantity.isBlank()) "" else " : " + it.quantity }) }
        LiforaTextField(
            lines,
            { v ->
                lines = v
                sure("items", p.copy(items = v.lines().filter { it.isNotBlank() }.map { l ->
                    val name = l.substringBefore(" : ").trim()
                    BuyItem(name, l.substringAfter(" : ", "").trim(), p.items.firstOrNull { it.name == name }?.medicine ?: p.items.any { it.medicine })
                }))
            },
            stringResource(R.string.cap_f_items), singleLine = false, minLines = 2, supporting = stringResource(R.string.cap_f_items_hint),
        )
    }
    p.secret?.takeIf { p.kind == SmartKind.SECRET }?.let { d ->
        fun set(n: SecretDraft) = onChange(p.copy(unsure = emptyList(), secret = n))
        LiforaTextField(d.project, { set(d.copy(project = it)) }, stringResource(R.string.cap_v_project), supporting = stringResource(R.string.cap_v_project_hint))
        val there = lists.vault?.entries.orEmpty().filter { it.project && !it.title.equals(d.project.trim(), ignoreCase = true) }.take(8)
        if (there.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            there.forEach { e -> androidx.compose.material3.AssistChip(onClick = { set(d.copy(project = e.title, into = "")) }, label = { Text(e.title) }, leadingIcon = { Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp)) }) }
        }
        d.fields.forEachIndexed { i, f ->
            LiforaTextField(f.value, { v -> set(d.withField(i, v)) }, com.lifora.core.ui.secretFieldLabel(f.label))
        }
        LiforaTextField(d.note, { set(d.copy(note = it)) }, stringResource(R.string.cap_f_note), singleLine = false)
        return
    }
    if (p.kind == SmartKind.TASK || p.kind == SmartKind.NOTE || p.kind == SmartKind.IDEA) ProjectField(p, lists.projects, onChange)
    if (p.kind == SmartKind.TASK || p.kind == SmartKind.PROJECT || p.kind == SmartKind.SHOPPING || p.isMoney) {
        val zone = ZoneId.systemDefault()
        DateRow(
            stringResource(R.string.inbox_f_date), p.date?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            { m -> sure("date", p.copy(date = m?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() })) }, clearable = true,
        )
    }
    if (p.kind == SmartKind.TASK || p.kind == SmartKind.SHOPPING) {
        TimeField(stringResource(R.string.inbox_f_time), p.time?.toString().orEmpty(), { t -> sure("time", p.copy(time = runCatching { LocalTime.parse(t) }.getOrNull(), remind = true)) })
        Toggle(stringResource(R.string.cap_f_keep), p.keepReminding) { onChange(p.copy(keepReminding = it, remind = it || p.remind)) }
        Toggle(stringResource(R.string.cap_f_alarm), p.alarm) { onChange(p.copy(alarm = it, remind = it || p.remind)) }
    }
    if (p.kind == SmartKind.EXPENSE || p.kind == SmartKind.INCOME) {
        val kind = if (p.kind == SmartKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        GlassSelect(
            label = stringResource(R.string.inbox_pick_category),
            items = listOf(PickItem<String?>(null, stringResource(R.string.inbox_pick_none))) +
                categories.values.filter { it.kind == kind && !it.archived }.map { PickItem<String?>(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) },
            selected = p.categoryId, onSelect = { sure("category", placed(p.copy(categoryId = it))) }, icon = Icons.Outlined.Category,
        )
    }
    if (!p.isMoney && p.kind != SmartKind.SHOPPING) LiforaTextField(p.body, { onChange(p.copy(body = it)) }, stringResource(R.string.cap_f_note), singleLine = false, minLines = if (p.kind == SmartKind.TASK) 1 else 3)
}

private fun SecretDraft.withField(i: Int, value: String) = copy(fields = fields.mapIndexed { j, x -> if (j == i) x.copy(value = value) else x })

/** The project it belongs to: one that is there, or a new one with the name typed here. */
@Composable
private fun ProjectField(p: SmartProposal, projects: Map<String, String>, onChange: (SmartProposal) -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    val new = naming || p.newProject != null
    GlassSelect(
        label = stringResource(R.string.talk_project),
        items = listOf(PickItem("", stringResource(R.string.talk_project_none)), PickItem("+", stringResource(R.string.talk_project_new), icon = Icons.Outlined.Add)) + projects.map { (id, name) -> PickItem(id, name, icon = Icons.Outlined.Folder) },
        selected = if (new) "+" else p.projectId.orEmpty(),
        onSelect = { v ->
            naming = v == "+"
            onChange(p.copy(projectId = v.takeIf { it.isNotEmpty() && it != "+" }, newProject = p.newProject.takeIf { v == "+" }, unsure = p.unsure - "project"))
        },
        icon = Icons.Outlined.Folder,
    )
    if (new) LiforaTextField(p.newProject.orEmpty(), { v -> naming = true; onChange(p.copy(newProject = v.ifBlank { null })) }, stringResource(R.string.talk_project_name))
}

/** What will be opened together with this entry, each with a way to leave it out. */
@Composable
private fun NewThings(p: SmartProposal, onChange: (SmartProposal) -> Unit) {
    val things = listOfNotNull(
        p.newProject?.let { stringResource(R.string.talk_new_project, it) to p.copy(newProject = null) },
        p.newAccount?.let { stringResource(R.string.talk_new_account, it) to p.copy(newAccount = null, newAccountType = null) },
        p.newBusiness?.let { stringResource(R.string.talk_new_business, it) to p.copy(newBusiness = null) },
    )
    if (things.isNotEmpty()) Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        things.forEach { (label, without) ->
            androidx.compose.material3.InputChip(
                selected = true, onClick = { onChange(without) }, label = { Text(label) },
                leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) }, trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.cap_card_remove), Modifier.size(16.dp)) },
            )
        }
    }
}

/** Where in the Vault it will go, as far as the names tell. */
@Composable
private fun VaultPlace(d: SecretDraft, vault: com.lifora.core.model.secrets.VaultOutline?) {
    if (vault == null || vault.entries.isEmpty()) return
    val found = remember(d, vault) { vault.find(d) }
    val part = com.lifora.core.model.secrets.VaultPlacer.inProject(d)
    val text = when {
        found == null -> if (d.project.isBlank()) return else stringResource(R.string.talk_vault_new, d.project)
        found.part != null -> stringResource(R.string.talk_vault_in, found.entry + " › " + found.part)
        part -> stringResource(R.string.talk_vault_part, found.entry)
        else -> stringResource(R.string.talk_vault_in, found.entry)
    }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(if (found == null) Icons.Outlined.Add else Icons.Outlined.Search, null, tint = Violet, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Violet)
    }
}

/** What goes to the Vault: each fact on its line, and a place to paste a key that was not said. */
@Composable
private fun SecretFacts(d: SecretDraft, onChange: (SecretDraft) -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun line(label: String, value: String) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = soft, modifier = Modifier.weight(0.4f))
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
        }
        if (d.service.isNotBlank() && d.fields.none { it.label == "provider" }) line(com.lifora.core.ui.secretFieldLabel("provider"), d.service)
        d.fields.forEachIndexed { i, f ->
            val label = com.lifora.core.ui.secretFieldLabel(f.label)
            if (f.value.isNotBlank()) line(label, f.value)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = soft, modifier = Modifier.weight(0.4f))
                Row(Modifier.weight(0.6f)) { com.lifora.core.ui.PasteSecretButton { onChange(d.withField(i, it)) } }
            }
        }
        if (d.note.isNotBlank()) line(stringResource(R.string.cap_f_note), d.note)
    }
}

/** A name the AI did not know: right as heard, or typed by the user once and remembered from then on. */
@Composable
private fun NameCheck(heard: String, onRight: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf(heard) }
    Column(Modifier.padding(top = 8.dp)) {
        Text(stringResource(R.string.cap_name_check, heard), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (editing) LiforaTextField(typed, { typed = it }, stringResource(R.string.cap_name_right), supporting = stringResource(R.string.cap_name_learn))
        Row {
            TextButton(onClick = { onRight(if (editing) typed.trim() else heard) }, enabled = !editing || typed.isNotBlank()) { Text(stringResource(if (editing) R.string.cap_name_use else R.string.cap_name_ok)) }
            if (!editing) TextButton(onClick = { editing = true }) { Text(stringResource(R.string.cap_name_fix)) }
        }
    }
}

/** When the phone locks: after so many minutes, once at a time, or regularly. */
@Composable
private fun LockFields(a: LockAsk, onChange: (LockAsk) -> Unit) {
    if (a.off) return
    if (a.minutes != null) {
        var typed by rememberSaveable { mutableStateOf(a.minutes.toString()) }
        LiforaTextField(
            typed,
            { v ->
                typed = v.filter { it.isDigit() }.take(5)
                // An empty field is not "now": that would lock the phone at once.
                onChange(a.copy(minutes = com.lifora.core.model.smart.BanglaLatin.digitsToAscii(typed).toIntOrNull() ?: -1))
            },
            stringResource(R.string.cap_lock_minutes), keyboardType = KeyboardType.Number,
        )
        return
    }
    val zone = ZoneId.systemDefault()
    TimeField(stringResource(R.string.inbox_f_time), a.time?.toString().orEmpty(), { t -> onChange(a.copy(time = runCatching { LocalTime.parse(t) }.getOrNull())) })
    Toggle(stringResource(R.string.cap_lock_regular), a.regular) { onChange(a.copy(regular = it, day = null, days = emptySet())) }
    if (a.regular) com.lifora.core.ui.WeekDays(a.days, { onChange(a.copy(days = it)) })
    else DateRow(
        stringResource(R.string.inbox_f_date), a.day?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
        { m -> onChange(a.copy(day = m?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() })) }, clearable = true,
    )
}

/** Whether the phone can lock itself; looked at again on coming back from the settings. */
@Composable
private fun lockReady(): Boolean {
    val context = LocalContext.current
    var ready by androidx.compose.runtime.remember { mutableStateOf(PhoneLock.ready(context)) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { ready = PhoneLock.ready(context) }
    return ready
}

/** What stands in the way of a lock, or what it takes the place of. */
@Composable
private fun LockNotice(a: LockAsk?) {
    val context = LocalContext.current
    val f = com.lifora.core.ui.LocalAppFormatter.current
    if (a == null) return
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val plan = PhoneLock.load(context)
    val small = MaterialTheme.typography.bodySmall
    if (!a.off && !lockReady()) {
        Text(stringResource(R.string.cap_lock_helper), style = small, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
        TextButton(onClick = { openPhoneLock(context) }) { Text(stringResource(R.string.cap_lock_turn_on)) }
    } else if (a.off && plan.with(a, now, zone, "") == plan) {
        Text(stringResource(R.string.cap_lock_none), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    } else if (!a.off && !a.regular && a.minutes != 0) plan.timerAt?.takeIf { it > now }?.let {
        Text(stringResource(R.string.cap_lock_instead, f.time12(Instant.ofEpochMilli(it).atZone(zone).toLocalTime())), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Settings → Phone lock, also from the small window over other apps. */
internal fun openPhoneLock(c: android.content.Context) {
    val i = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
    c.startActivity(i.setAction("com.lifora.app.QUICK").setData(android.net.Uri.parse("lifora://quick/lock")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(on, set)
    }
}

@Composable
private fun fieldName(f: String): String? = when (f.lowercase()) {
    "amount" -> stringResource(R.string.inbox_f_amount)
    "date" -> stringResource(R.string.inbox_f_date)
    "time" -> stringResource(R.string.inbox_f_time)
    "person" -> stringResource(R.string.cap_f_person)
    "items" -> stringResource(R.string.cap_f_items)
    "title" -> stringResource(R.string.cap_f_title)
    "kind" -> stringResource(R.string.cap_f_kind)
    "account" -> stringResource(R.string.inbox_pick_account)
    "business" -> stringResource(R.string.inbox_pick_business)
    "category" -> stringResource(R.string.inbox_pick_category)
    else -> null
}
