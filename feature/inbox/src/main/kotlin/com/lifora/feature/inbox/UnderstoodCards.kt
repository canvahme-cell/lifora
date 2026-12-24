package com.lifora.feature.inbox

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Business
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
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.smart.BuyItem
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.GlassSelect
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.TimeField
import com.lifora.core.ui.VoicePrefs
import com.lifora.core.ui.label
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

private val Violet = Color(0xFF8B5CF6)

/**
 * What the AI understood, under the text: it reads by itself once the user stops speaking or typing, then shows one card
 * per thing. The user can correct any field, drop a card, and add everything with one tap. Words that look like a login
 * are never sent by themselves; only the button does that.
 */
@Composable
internal fun AiPanel(vm: CaptureFlowViewModel, onOpenVault: (() -> Unit)?) {
    val ready by vm.aiReady.collectAsStateWithLifecycle()
    val text by vm.text.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val error by vm.aiError.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val secret by vm.looksSecret.collectAsStateWithLifecycle()
    if (!ready || text.isBlank() || LinkTools.onlyLink(text) != null) return
    val context = LocalContext.current
    LaunchedEffect(text) {
        if (!VoicePrefs.aiAuto(context) || text.trim().length < 3 || vm.hasReading()) return@LaunchedEffect
        delay(if (vm.fromVoice) 350 else 1_500)
        vm.readByItself()
    }
    val list = cards
    if (list == null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(min = 40.dp)) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.cap_ai_busy), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                androidx.compose.material3.AssistChip(
                    onClick = vm::arrangeWithAi,
                    label = { Text(stringResource(if (error != null) R.string.cap_ai_again else R.string.inbox_act_ai)) },
                    leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, tint = Violet, modifier = Modifier.size(18.dp)) },
                )
            }
        }
        if (secret && !busy) Text(stringResource(R.string.cap_ai_secret), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let {
            Text(
                stringResource(if (it == com.lifora.core.ai.AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.cap_ai_failed),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val businesses by vm.businesses.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = Violet, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.cap_ai_done), style = MaterialTheme.typography.labelLarge, color = Violet)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.forEach { c ->
                key(c.id) {
                    UnderstoodCard(c.p, categories, accounts, businesses, onChange = { vm.changeCard(c.id, it) }, onRemove = { vm.removeCard(c.id) })
                }
            }
        }
        val secrets = list.any { it.p.kind == SmartKind.SECRET }
        GradientButton(
            if (list.size == 1) stringResource(if (secrets) R.string.cap_save_vault else R.string.cap_add_now) else stringResource(R.string.cap_add_all, list.size),
            onClick = { vm.addCards(onVault = { onOpenVault?.invoke() }) },
            icon = if (list.size == 1 && secrets) Icons.Outlined.Lock else Icons.Outlined.Check,
            enabled = list.isNotEmpty() && list.all { it.p.missing == null },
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
    onChange: (SmartProposal) -> Unit,
    onRemove: (() -> Unit)?,
) {
    var open by rememberSaveable { mutableStateOf(p.missing != null || p.unsure.isNotEmpty() || p.kind == SmartKind.SECRET) }
    GlassCard(Modifier.fillMaxWidth().animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { open = !open }) {
            GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title.ifBlank { kindLabel(p.kind) }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val account = p.accountId?.let { id -> accounts.firstOrNull { it.id == id } }?.label()
                Text(
                    (listOfNotNull(kindLabel(p.kind), p.person) + detailsOf(p, p.categoryId?.let { categories[it] }?.label()).map { it.second } + listOfNotNull(account, if (p.keepReminding) stringResource(R.string.cap_f_keep) else null)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
                if (!open && p.items.isNotEmpty()) Text(p.items.joinToString(", ") { (it.name + " " + it.quantity).trim() }, style = MaterialTheme.typography.bodyMedium)
                if (!open && p.body.isNotBlank()) Text(p.body, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            ActionIcon(Icons.Outlined.Edit, stringResource(R.string.cap_card_edit), { open = !open })
            if (onRemove != null) ActionIcon(Icons.Outlined.Close, stringResource(R.string.cap_card_remove), onRemove)
        }
        if (p.missing != null || p.unsure.isNotEmpty()) {
            val fields = (listOfNotNull(p.missing) + p.unsure).distinct().mapNotNull { fieldName(it) }
            Text(
                if (fields.isEmpty()) stringResource(R.string.cap_check_all) else stringResource(R.string.cap_check, fields.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (open) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Fields(p, categories, accounts, businesses, onChange) }
    }
}

@Composable
private fun Fields(p: SmartProposal, categories: Map<String, Category>, accounts: List<Account>, businesses: List<BusinessUnit>, onChange: (SmartProposal) -> Unit) {
    /** The user put it right: nothing left to warn about for [field]. */
    fun sure(field: String, next: SmartProposal) = onChange(next.copy(unsure = next.unsure - field))
    if (p.kind != SmartKind.SECRET) {
        GlassSelect(
            label = stringResource(R.string.cap_f_kind),
            items = SmartKind.entries.filter { it != SmartKind.SECRET }.map { PickItem(it, kindLabel(it), icon = kindIcon(it), colors = kindColors(it)) },
            selected = p.kind, onSelect = { sure("kind", p.copy(kind = it, categoryId = null)) }, icon = kindIcon(p.kind),
        )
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
        Text(stringResource(R.string.cap_vault_check), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.fields.forEachIndexed { i, f ->
            LiforaTextField(f.value, { v -> onChange(p.copy(unsure = emptyList(), secret = d.copy(fields = d.fields.mapIndexed { j, x -> if (j == i) x.copy(value = v) else x }))) }, f.label)
        }
        return
    }
    if (p.kind == SmartKind.TASK || p.kind == SmartKind.SHOPPING || p.isMoney) {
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
    if (p.isMoney && p.kind != SmartKind.TRANSFER) {
        val none = stringResource(R.string.inbox_pick_none)
        GlassSelect(
            label = stringResource(R.string.inbox_pick_account),
            items = accounts.map { PickItem<String?>(it.id, it.label(), subtitle = it.type.name, icon = FinanceIcons.of(it.type), colors = FinanceIcons.gradient(FinanceIcons.accountColor(it.type))) },
            selected = p.accountId, onSelect = { sure("account", p.copy(accountId = it)) }, icon = Icons.Outlined.AccountBalanceWallet, placeholder = none,
        )
        GlassSelect(
            label = stringResource(R.string.inbox_pick_business),
            items = listOf(PickItem<String?>(null, none)) + businesses.map { PickItem<String?>(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) },
            selected = p.businessUnitId, onSelect = { sure("business", p.copy(businessUnitId = it)) }, icon = Icons.Outlined.Business,
        )
    }
    if (p.kind == SmartKind.EXPENSE || p.kind == SmartKind.INCOME) {
        val kind = if (p.kind == SmartKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        GlassSelect(
            label = stringResource(R.string.inbox_pick_category),
            items = listOf(PickItem<String?>(null, stringResource(R.string.inbox_pick_none))) +
                categories.values.filter { it.kind == kind && !it.archived }.map { PickItem<String?>(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) },
            selected = p.categoryId, onSelect = { sure("category", p.copy(categoryId = it)) }, icon = Icons.Outlined.Category,
        )
    }
    if (!p.isMoney && p.kind != SmartKind.SHOPPING) LiforaTextField(p.body, { onChange(p.copy(body = it)) }, stringResource(R.string.cap_f_note), singleLine = false, minLines = if (p.kind == SmartKind.TASK) 1 else 3)
    if (p.kind == SmartKind.TRANSFER) Text(stringResource(R.string.cap_transfer_later), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
