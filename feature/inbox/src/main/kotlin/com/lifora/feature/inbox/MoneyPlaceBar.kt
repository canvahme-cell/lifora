package com.lifora.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.model.smart.PlaceFrom
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes

@Composable
private fun accountItems(accounts: List<Account>): List<PickItem<String?>> =
    accounts.map { PickItem(it.id, it.label(), subtitle = stringResource(it.type.labelRes()), icon = FinanceIcons.of(it.type), colors = FinanceIcons.gradient(FinanceIcons.accountColor(it.type))) }

@Composable
private fun businessItems(businesses: List<BusinessUnit>): List<PickItem<String?>> =
    listOf(PickItem<String?>(null, stringResource(R.string.inbox_pick_none))) +
        businesses.map { PickItem<String?>(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) }

/**
 * Where the money of a card goes out of (or into) and which business it is booked under, each with the reason it is
 * there. A tap changes it. A transfer shows both of its accounts instead.
 */
@Composable
internal fun MoneyPlaceBar(p: SmartProposal, place: MoneyPlace, accounts: List<Account>, businesses: List<BusinessUnit>, onChange: (SmartProposal) -> Unit, modifier: Modifier = Modifier) {
    val list = accountItems(accounts)
    if (p.kind == SmartKind.TRANSFER) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlacePill(stringResource(R.string.pl_from), list, p.accountId, Icons.Outlined.AccountBalanceWallet, stringResource(R.string.pl_from), firm = true, asks = p.accountId == null, Modifier.weight(1f)) {
                onChange(p.copy(accountId = it, accountFrom = PlaceFrom.PICKED, toAccountId = p.toAccountId.takeIf { t -> t != it }, unsure = p.unsure - "account"))
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            PlacePill(stringResource(R.string.pl_to), list.filter { it.value != p.accountId }, p.toAccountId, Icons.Outlined.AccountBalanceWallet, stringResource(R.string.pl_to), firm = true, asks = p.toAccountId == null, Modifier.weight(1f)) {
                onChange(p.copy(toAccountId = it, unsure = p.unsure - "toAccount"))
            }
        }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlacePill(
                stringResource(R.string.inbox_pick_account), list, p.accountId, Icons.Outlined.AccountBalanceWallet,
                if (p.accountId == null) stringResource(R.string.pl_which) else reason(p.accountFrom), firm = firm(p.accountFrom), asks = p.accountId == null, Modifier.weight(1f),
            ) { it?.let { id -> onChange(place.pickAccount(p, id)) } }
            PlacePill(
                stringResource(R.string.inbox_pick_business), businessItems(businesses), p.businessUnitId, Icons.Outlined.Business,
                if (p.missing == "business" || (p.businessFrom == null && "business" in p.unsure)) stringResource(R.string.pl_which) else reason(p.businessFrom),
                firm = firm(p.businessFrom), asks = p.businessFrom == null && "business" in p.unsure, Modifier.weight(1f),
            ) { onChange(place.pickBusiness(p, it)) }
        }
        place.otherOwner(p)?.let {
            Text(stringResource(R.string.pl_other_owner, it.label()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun firm(f: PlaceFrom?) = f == PlaceFrom.SAID || f == PlaceFrom.PICKED || f == PlaceFrom.RULE

@Composable
private fun reason(f: PlaceFrom?): String = stringResource(
    when (f) {
        PlaceFrom.SAID -> R.string.pl_said
        PlaceFrom.PICKED -> R.string.pl_picked
        PlaceFrom.RULE -> R.string.pl_rule
        PlaceFrom.HABIT -> R.string.pl_habit
        PlaceFrom.MEANT -> R.string.pl_meant
        PlaceFrom.DEFAULT, null -> R.string.pl_default
    },
)

/** The choice with its reason under it: filled when it is certain, only outlined when it was filled in, red when it is needed. */
@Composable
private fun PlacePill(
    title: String,
    items: List<PickItem<String?>>,
    selected: String?,
    icon: ImageVector,
    reason: String,
    firm: Boolean,
    asks: Boolean,
    modifier: Modifier = Modifier,
    onPick: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val sel = items.firstOrNull { it.value == selected }?.takeIf { !asks }
    val shape = RoundedCornerShape(14.dp)
    val tint = if (asks) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier.clip(shape).background(tint.copy(alpha = if (firm && !asks) 0.12f else 0.03f)).border(1.dp, tint.copy(alpha = if (asks) 0.9f else 0.28f), shape)
            .clickable(onClickLabel = title) { open = true }.heightIn(min = 48.dp).padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(sel?.icon ?: icon, sel?.colors ?: listOf(tint, tint.copy(alpha = 0.6f)), size = 26.dp, iconSize = 14.dp, shape = RoundedCornerShape(9.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(sel?.title ?: title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(reason, style = MaterialTheme.typography.labelSmall, color = if (asks) tint else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ExpandMore, null, tint = tint, modifier = Modifier.size(18.dp))
    }
    if (open) PickerSheet(title, items, selected, onPick = onPick, onDismiss = { open = false })
}

/** Puts every money card of one message into the same account at once. */
@Composable
internal fun SameAccountForAll(accounts: List<Account>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.pl_all), style = MaterialTheme.typography.labelLarge)
    }
    if (open) PickerSheet(stringResource(R.string.pl_all), accountItems(accounts), null, onPick = { it?.let(onPick) }, onDismiss = { open = false })
}

/** "Always book Groceries under bKash?" after the user kept moving it there. */
@Composable
internal fun PlaceOfferRow(category: String, account: String, onAnswer: (Boolean) -> Unit) {
    val violet = Color(0xFF8B5CF6)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(violet.copy(alpha = 0.10f)).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = violet, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.pl_offer, category, account), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.pl_offer_no)) }
        TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.pl_offer_yes)) }
    }
}
