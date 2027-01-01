package com.lifora.app.money

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.app.R
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.smart.AcceptResult
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.smart.CaughtMoney
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.PlaceFrom
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The two ends of the money's way; the open one shows its choices under it. */
private enum class End { LEFT, RIGHT }

/** Everything the card needs to know, read once. */
private class Known(val catalog: FinanceCatalog, val place: MoneyPlace, val money: CaughtMoney)

/** How many choices are shown before "More". */
private const val NEAR = 7

/**
 * One captured payment: its amount, the way the money went (from → to) and the button that adds it. A tap on either end
 * shows its choices in place. An end that is not certain is open from the start.
 */
@Composable
internal fun MoneyPopupCard(
    inboxId: String,
    entry: MoneyCaptureEntry,
    more: Int,
    onOpenInbox: () -> Unit,
    onDone: () -> Unit,
    onLater: (title: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    var known by remember { mutableStateOf<Known?>(null) }
    var item by remember { mutableStateOf<InboxItem?>(null) }
    var record by remember { mutableStateOf<MoneyCaptureRecord?>(null) }
    var p by remember { mutableStateOf<SmartProposal?>(null) }
    var touched by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<End?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var already by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    /** The end that still has to be chosen, if any. */
    fun empty(x: SmartProposal) = when {
        x.kind == SmartKind.TRANSFER -> if (x.accountId == null) End.LEFT else if (x.toAccountId == null) End.RIGHT else null
        x.accountId != null -> null
        else -> if (x.kind == SmartKind.INCOME) End.RIGHT else End.LEFT
    }

    LaunchedEffect(inboxId) {
        val k = withContext(Dispatchers.IO) {
            entry.finance().ensureSeeded()
            val cat = entry.finance().catalog.first()
            val place = entry.smart().moneyPlace()
            Known(cat, place, CaughtMoney(cat.accounts.map { it.account }, place, entry.transactions().allActive()))
        }
        known = k
        // Followed while it is open: a second message about the same money adds to it, or shows that it was a transfer.
        entry.inbox().items.collect { list ->
            if (busy || saved) return@collect
            val it0 = list.firstOrNull { it.id == inboxId } ?: run { done(); return@collect }
            val base = withContext(Dispatchers.IO) { entry.smart().analyzeItem(it0) }
            val r = entry.moneyReconciler().lookup(inboxId)
            // It turned out to be a transfer: that also counts after something was chosen.
            if (r?.transferTo != null && record?.transferTo == null) touched = false
            item = it0
            record = r
            if (!touched && !busy) {
                val x = if (r == null) k.place.fill(base) else k.money.asKind(base, r, k.money.kindOf(r))
                p = x
                open = empty(x)
            }
        }
    }

    val k = known ?: return
    val x = p ?: return
    fun set(n: SmartProposal, next: End? = empty(n)) { p = n; touched = true; failed = false; open = next }

    fun add() {
        val it0 = item ?: return
        if (busy || !k.money.ready(x)) return
        busy = true
        failed = false
        // "Other" is shown, so "Other" is saved, not the category used last.
        val other = if (x.kind == SmartKind.INCOME) "other_income" else "other_expense"
        val full = if (x.kind == SmartKind.TRANSFER || x.categoryId != null) x else x.copy(categoryId = k.catalog.categories.firstOrNull { it.systemKey == other }?.id)
        scope.launch {
            // Whole or not at all: closed in the middle, the money would be saved and its Inbox line still wait.
            val r = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { runCatching { entry.smart().accept(it0, full, corrected = touched) }.getOrNull() }
            if (r == AcceptResult.SAVED || r == AcceptResult.ALREADY) { already = r == AcceptResult.ALREADY; saved = true; delay(1_200); done() } else { failed = true; busy = false }
        }
    }

    val colors = LiforaThemeExtras.colors
    val tint by animateColorAsState(
        when (x.kind) { SmartKind.INCOME -> colors.income; SmartKind.TRANSFER -> MaterialTheme.colorScheme.primary; else -> colors.expense }, label = "tint",
    )
    val amount = LocalAppFormatter.current.money(x.amountMinor ?: 0)
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(shown, enter = fadeIn() + slideInVertically { it / 3 }) {
            Surface(
                Modifier.padding(12.dp).widthIn(max = 460.dp).fillMaxWidth(),
                shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp, shadowElevation = 18.dp,
            ) {
                AnimatedContent(saved, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "saved") { ok ->
                    if (ok) SavedNote(amount, already) else Column(
                        Modifier.background(Brush.verticalGradient(0f to tint.copy(alpha = 0.16f), 0.45f to Color.Transparent))
                            .verticalScroll(rememberScrollState()).padding(18.dp).animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        KindSwitch(x.kind) { kind -> if (kind != x.kind) set(record?.let { k.money.asKind(x, it, kind) } ?: k.place.fill(x.copy(kind = kind, categoryId = null, toAccountId = null))) }
                        Headline(amount, x, record, tint, more)
                        if ("possible duplicate" in item?.text.orEmpty()) Notice(stringResource(R.string.money_popup_dup))
                        if (x.kind == SmartKind.EXPENSE && record?.provider == AccountType.OTHER) {
                            Notice(stringResource(R.string.money_popup_sim))
                            // Gone from the Inbox (it can be brought back from the trash); the card then closes by itself.
                            TextButton(onClick = { scope.launch(Dispatchers.IO) { entry.inbox().moveToTrash(inboxId) } }, enabled = !busy) { Text(stringResource(R.string.money_popup_sim_no)) }
                        }
                        Way(k, x, tint, open, onOpen = { open = if (open == it) null else it }) { set(x.copy(accountId = x.toAccountId, toAccountId = x.accountId, accountFrom = PlaceFrom.PICKED)) }
                        open?.let { end -> Choices(k, x, end) { set(it) } }
                        if (x.kind != SmartKind.TRANSFER && k.catalog.businessUnits.count { !it.archived } > 1) BusinessChoice(k, x) { set(k.place.pickBusiness(x, it).keep(x)) }
                        if (k.money.twoCurrencies(x)) Notice(stringResource(R.string.money_popup_currency))
                        if (failed) Notice(stringResource(R.string.money_popup_failed))
                        GradientButton(
                            stringResource(
                                when {
                                    empty(x) != null -> R.string.money_popup_pick
                                    x.kind == SmartKind.INCOME -> R.string.money_popup_add_income
                                    x.kind == SmartKind.TRANSFER -> R.string.money_popup_add_move
                                    else -> R.string.money_popup_add_expense
                                },
                            ),
                            ::add, Modifier.fillMaxWidth(), enabled = !busy && k.money.ready(x), icon = Icons.Outlined.Check,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = onOpenInbox) { Text(stringResource(R.string.money_popup_inbox)) }
                            TextButton(onClick = { onLater("💳 " + amount + " · " + (record?.let(CaughtMoney::title) ?: x.title)) }) { Text(stringResource(R.string.money_popup_later)) }
                        }
                    }
                }
            }
        }
    }
}

/** An account still to be chosen stays so when something else is picked. */
private fun SmartProposal.keep(old: SmartProposal) = if (old.accountId == null) copy(accountId = null, accountFrom = null) else this

@Composable
private fun KindSwitch(kind: SmartKind, onPick: (SmartKind) -> Unit) {
    val c = LiforaThemeExtras.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(4.dp)) {
        listOf(
            Triple(SmartKind.EXPENSE, R.string.money_act_expense, c.expense),
            Triple(SmartKind.INCOME, R.string.money_act_income, c.income),
            Triple(SmartKind.TRANSFER, R.string.money_popup_move, MaterialTheme.colorScheme.primary),
        ).forEach { (k, name, color) ->
            val on = k == kind
            val back by animateColorAsState(if (on) color.copy(alpha = 0.18f) else Color.Transparent, label = "kind")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(back).springClick(role = Role.Tab) { onPick(k) }.semantics { selected = on }.heightIn(min = 44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(name), style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else null, color = if (on) color else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Headline(amount: String, p: SmartProposal, r: MoneyCaptureRecord?, tint: Color, more: Int) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val sign = when (p.kind) { SmartKind.INCOME -> "+ "; SmartKind.TRANSFER -> ""; else -> "− " }
        Text(sign + amount, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = tint, textAlign = TextAlign.Center)
        val facts = listOfNotNull(
            r?.takeIf { it.provider != AccountType.OTHER }?.let { stringResource(it.provider.labelRes()) }, (r?.let(CaughtMoney::title) ?: p.title).takeIf { it.isNotBlank() },
            r?.feeMinor?.takeIf { it > 0 }?.let { stringResource(R.string.money_popup_fee, LocalAppFormatter.current.money(it)) },
        )
        Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (more > 0) Text(stringResource(R.string.money_popup_next, more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** What stands at an end of the way. */
private class Stop(val caption: String, val name: String?, val icon: ImageVector, val colors: List<Color>?, val needed: Boolean)

@Composable
private fun accountStop(k: Known, id: String?, caption: String): Stop {
    val a = k.catalog.accountById[id]
    return Stop(caption, a?.label(), a?.let { FinanceIcons.of(it.type) } ?: Icons.Outlined.AccountBalanceWallet, a?.let { FinanceIcons.gradient(FinanceIcons.accountColor(it.type)) }, needed = true)
}

@Composable
private fun categoryStop(k: Known, p: SmartProposal): Stop {
    val c = k.catalog.categoryById[p.categoryId]
    val caption = stringResource(if (p.kind == SmartKind.INCOME) R.string.money_popup_source else R.string.money_popup_for)
    return Stop(caption, c?.label() ?: stringResource(R.string.money_popup_other), c?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Category, c?.let { FinanceIcons.gradient(it.color) }, needed = false)
}

/** From → to, with the money moving along. */
@Composable
private fun Way(k: Known, p: SmartProposal, tint: Color, open: End?, onOpen: (End) -> Unit, onSwap: () -> Unit) {
    val from = stringResource(R.string.money_popup_from)
    val to = stringResource(R.string.money_popup_to)
    val left = if (p.kind == SmartKind.INCOME) categoryStop(k, p) else accountStop(k, p.accountId, from)
    val right = when (p.kind) { SmartKind.INCOME -> accountStop(k, p.accountId, to); SmartKind.TRANSFER -> accountStop(k, p.toAccountId, to); else -> categoryStop(k, p) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StopTile(left, tint, open == End.LEFT, Modifier.weight(1f)) { onOpen(End.LEFT) }
        Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Moving(tint)
            if (p.kind == SmartKind.TRANSFER) {
                val swap = stringResource(R.string.money_popup_swap)
                Box(Modifier.size(48.dp).clip(CircleShape).springClick(onClick = onSwap).semantics { contentDescription = swap }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.SwapHoriz, null, tint = tint, modifier = Modifier.size(22.dp))
                }
            }
        }
        StopTile(right, tint, open == End.RIGHT, Modifier.weight(1f)) { onOpen(End.RIGHT) }
    }
}

@Composable
private fun StopTile(s: Stop, tint: Color, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val asks = s.needed && s.name == null
    val line = if (asks) MaterialTheme.colorScheme.error else tint
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(line.copy(alpha = if (open) 0.14f else 0.05f)).border(if (open || asks) 2.dp else 1.dp, line.copy(alpha = if (open || asks) 0.8f else 0.25f), shape)
            .springClick(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(s.caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        GradientIcon(s.icon, s.colors ?: listOf(line, line.copy(alpha = 0.6f)), size = 42.dp, iconSize = 21.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                s.name ?: stringResource(R.string.money_popup_which), style = MaterialTheme.typography.labelLarge, color = if (asks) line else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Outlined.ExpandMore, null, tint = line, modifier = Modifier.size(16.dp))
        }
    }
}

/** Dots that run from left to right; they stand still when the user wants less motion. */
@Composable
private fun Moving(tint: Color) {
    val still = LiforaThemeExtras.reduceMotion
    val at = if (still) 0.5f else rememberInfiniteTransition(label = "way").animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart), label = "way").value
    Canvas(Modifier.fillMaxWidth().height(14.dp).padding(horizontal = 6.dp)) {
        val n = 4
        repeat(n) { i ->
            val f = (i + at) / n
            // Faint where they set out and arrive, so none jumps.
            drawCircle(tint.copy(alpha = (1f - kotlin.math.abs(f - 0.5f) * 2f).coerceIn(0.12f, 1f)), radius = 3.dp.toPx(), center = Offset(size.width * f, size.height / 2))
        }
    }
}

@Composable
private fun Choices(k: Known, p: SmartProposal, end: End, onChange: (SmartProposal) -> Unit) {
    val category = p.kind == (if (end == End.LEFT) SmartKind.INCOME else SmartKind.EXPENSE)
    if (category) {
        val kind = if (p.kind == SmartKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val usual = remember(p.kind) { k.money.usualCategories(p.kind) }
        val list = k.catalog.categories.filter { it.kind == kind && !it.archived }.sortedBy { c -> usual.indexOf(c.id).let { if (it < 0) Int.MAX_VALUE else it } }
        Chips(stringResource(if (kind == CategoryKind.INCOME) R.string.money_popup_source else R.string.money_popup_for), list.map { PickItem(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) }, p.categoryId) {
            onChange(k.place.again(p.copy(categoryId = it)).keep(p))
        }
        return
    }
    val second = p.kind == SmartKind.TRANSFER && end == End.RIGHT
    val list = k.catalog.accounts.map { it.account }.filter { !it.archived && (!second || it.id != p.accountId) }
    if (list.isEmpty()) return Notice(stringResource(R.string.money_popup_no_accounts))
    val items = list.map { PickItem(it.id, it.label(), subtitle = stringResource(it.type.labelRes()), icon = FinanceIcons.of(it.type), colors = FinanceIcons.gradient(FinanceIcons.accountColor(it.type))) }
    Chips(stringResource(if (end == End.LEFT) R.string.money_popup_from else R.string.money_popup_to), items, if (second) p.toAccountId else p.accountId) { id ->
        onChange(
            when {
                second -> p.copy(toAccountId = id)
                p.kind == SmartKind.TRANSFER -> p.copy(accountId = id, accountFrom = PlaceFrom.PICKED, toAccountId = p.toAccountId.takeIf { it != id })
                else -> k.place.pickAccount(p, id)
            },
        )
    }
}

/** The likeliest choices to tap, and all of them, with search, behind "More". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: String, items: List<PickItem<String>>, selected: String?, onPick: (String) -> Unit) {
    var all by remember { mutableStateOf(false) }
    val near = items.take(NEAR).let { n -> if (selected == null || n.any { it.value == selected }) n else listOfNotNull(items.firstOrNull { it.value == selected }) + n.dropLast(1) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        near.forEach { i -> Chip(i.title, i.icon, i.colors?.firstOrNull() ?: MaterialTheme.colorScheme.primary, i.value == selected) { onPick(i.value) } }
        if (items.size > near.size) Chip(stringResource(R.string.money_popup_more), Icons.Outlined.ExpandMore, MaterialTheme.colorScheme.onSurfaceVariant, false) { all = true }
    }
    if (all) PickerSheet(title, items, selected, onPick = onPick, onDismiss = { all = false })
}

@Composable
private fun Chip(name: String, icon: ImageVector?, color: Color, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.clip(shape).background(color.copy(alpha = if (on) 0.20f else 0.07f)).border(if (on) 2.dp else 1.dp, color.copy(alpha = if (on) 0.9f else 0.25f), shape)
            .springClick(onClick = onClick).semantics { selected = on }.heightIn(min = 48.dp).widthIn(max = 220.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(if (on) Icons.Outlined.Check else icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BusinessChoice(k: Known, p: SmartProposal, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val list = k.catalog.businessUnits.filter { !it.archived }
    val now = list.firstOrNull { it.id == p.businessUnitId }
    val title = stringResource(R.string.money_popup_business)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)).springClick { open = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(now?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Business, null, tint = now?.let { Color(it.color) } ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(now?.label() ?: stringResource(R.string.money_popup_which), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
        Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
    }
    if (open) PickerSheet(title, list.map { PickItem(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) }, p.businessUnitId, onPick = onPick, onDismiss = { open = false })
}

@Composable
private fun Notice(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f)).padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun SavedNote(amount: String, already: Boolean) {
    val c = LiforaThemeExtras.colors.income
    Column(Modifier.fillMaxWidth().padding(28.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GradientIcon(Icons.Outlined.Check, listOf(c, c.copy(alpha = 0.7f)), size = 60.dp, iconSize = 32.dp, shape = CircleShape)
        Text(amount, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(if (already) R.string.money_popup_already else R.string.money_popup_saved), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
