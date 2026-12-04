package com.lifora.feature.finance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes

@Composable
internal fun AccountsTab(state: FinanceHomeState, actions: FinanceActions) {
    val f = LocalAppFormatter.current
    val cat = state.catalog
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (cat.accountsMissingRate.isNotEmpty()) {
            item(key = "rate_warn") {
                GlassCard(Modifier.fillMaxWidth(), onClick = actions::rates) {
                    Text(stringResource(R.string.fin_missing_rate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        itemsIndexed(cat.accounts.sortedBy { it.account.archived }, key = { _, a -> a.account.id }) { i, a ->
            val acc = a.account
            GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { actions.openAccount(acc.id) }, contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradientIcon(FinanceIcons.of(acc.type), FinanceIcons.gradient(FinanceIcons.accountColor(acc.type)), size = 44.dp, iconSize = 22.dp, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(acc.label(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(
                            stringResource(acc.type.labelRes()),
                            acc.defaultBusinessUnitId?.let { cat.businessById[it]?.label() },
                            acc.currency.takeIf { it != cat.baseCurrency },
                        ).joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        f.money(a.balanceMinor, acc.currency),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (acc.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        item(key = "manage") {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp)) {
                ManageRow(Icons.Outlined.Storefront, listOf(Color(0xFF10B981), Color(0xFF06B6D4)), stringResource(R.string.fin_manage_business), actions::businessUnits)
                ManageRow(Icons.Outlined.Category, listOf(Color(0xFFF59E0B), Color(0xFFF97316)), stringResource(R.string.fin_manage_categories), actions::categories)
                ManageRow(Icons.Outlined.People, listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)), stringResource(R.string.fin_people), actions::people)
                ManageRow(Icons.Outlined.CurrencyExchange, listOf(Color(0xFF8B5CF6), Color(0xFFC084FC)), stringResource(R.string.fin_manage_rates), actions::rates)
            }
        }
    }
}

@Composable
private fun ManageRow(icon: ImageVector, colors: List<Color>, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(icon, colors, size = 38.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
