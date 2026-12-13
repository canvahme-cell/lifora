@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.lifora.feature.finance

import androidx.compose.foundation.combinedClickable

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.MoneyText
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes

/** +1 money in, -1 money out, 0 a move between your own accounts or businesses. */
internal fun TxnType.sign(): Int = when (this) {
    TxnType.INCOME, TxnType.LOAN_TAKEN, TxnType.REPAYMENT_RECEIVED, TxnType.ADJUST_IN -> 1
    TxnType.EXPENSE, TxnType.LOAN_GIVEN, TxnType.REPAYMENT_PAID, TxnType.ADJUST_OUT -> -1
    TxnType.TRANSFER, TxnType.BUSINESS_TRANSFER -> 0
}

@Composable
internal fun txnTitle(t: Transaction, cat: FinanceCatalog): String = when (t.type) {
    TxnType.INCOME, TxnType.EXPENSE ->
        t.categoryId?.let { cat.categoryById[it] }?.label() ?: stringResource(t.type.labelRes())
    TxnType.TRANSFER -> listOfNotNull(cat.accountById[t.accountId]?.label(), t.toAccountId?.let { cat.accountById[it]?.label() }).joinToString(" → ")
    TxnType.BUSINESS_TRANSFER -> listOfNotNull(
        t.businessUnitId?.let { cat.businessById[it]?.label() },
        t.toBusinessUnitId?.let { cat.businessById[it]?.label() },
    ).joinToString(" → ")
    else -> stringResource(t.type.labelRes()) + (t.personId?.let { cat.personById[it]?.name }?.let { " · $it" } ?: "")
}

@Composable
internal fun TxnRow(t: Transaction, cat: FinanceCatalog, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, selected: Boolean = false) {
    val category = t.categoryId?.let { cat.categoryById[it] }
    val (icon, colors) = when {
        t.type.isTransfer -> (if (t.type == TxnType.TRANSFER) Icons.Outlined.SwapHoriz else Icons.Outlined.CompareArrows) to
            listOf(Color(0xFF64748B), Color(0xFF94A3B8))
        t.type.isLedger -> Icons.Outlined.Handshake to listOf(Color(0xFFF59E0B), Color(0xFFF97316))
        category != null -> FinanceIcons.of(category.icon) to FinanceIcons.gradient(category.color)
        else -> FinanceIcons.of(null) to FinanceIcons.gradient(if (t.type == TxnType.INCOME) 0xFF10B981 else 0xFF6366F1)
    }
    val dueLabel = stringResource(R.string.fin_due_move_label)
    val subtitle = buildList {
        if (t.type.isLedger) add("🤝 $dueLabel")
        if (!t.type.isTransfer || t.type == TxnType.BUSINESS_TRANSFER) cat.accountById[t.accountId]?.let { add(it.label()) }
        if (t.type != TxnType.BUSINESS_TRANSFER) t.businessUnitId?.let { cat.businessById[it] }?.let { add(it.label()) }
        if (!t.type.isLedger) t.personId?.let { cat.personById[it]?.name }?.let { add(it) }
        if (t.description.isNotBlank()) add(t.description)
    }.joinToString(" · ")
    // Long-press (when offered) chooses several entries, e.g. to delete them together.
    val clickMod = if (onLongClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier
    GlassCard(modifier.fillMaxWidth().then(clickMod), onClick = if (onLongClick != null) null else onClick, strong = selected, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(icon, colors, size = 42.dp, iconSize = 21.dp, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(txnTitle(t, cat), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            MoneyText(t.amountMinor, t.currency, sign = t.type.sign())
        }
    }
}
