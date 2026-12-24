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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.ui.draw.clip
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
internal fun AccountsTab(
    state: FinanceHomeState,
    actions: FinanceActions,
    accountUse: Map<String, List<String?>> = emptyMap(),
    onExport: () -> Unit = {},
    onExportXlsx: () -> Unit = {},
    onExportWeb: () -> Unit = {},
) {
    val f = LocalAppFormatter.current
    val cat = state.catalog
    // Accounts are kept once (cash, bKash, Nagad, bank…) and shared by every business: grouped by kind, each
    // shows which businesses use it. Business units are a row of their own; tapping one opens its page.
    val active = cat.accounts.filter { !it.account.archived }
    val groups = com.lifora.core.model.finance.AccountType.entries.map { t -> t to active.filter { it.account.type == t } }.filter { it.second.isNotEmpty() }
    val archived = cat.accounts.filter { it.account.archived }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ⚖️ Match every balance at once; 🩺 check the books for what does not add up.
        item(key = "tools") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCard(Modifier.weight(1f), onClick = actions::reconcile, contentPadding = PaddingValues(12.dp)) {
                    Text("⚖️ " + stringResource(R.string.ft_match_title), style = MaterialTheme.typography.titleSmall)
                }
                GlassCard(Modifier.weight(1f), onClick = actions::audit, contentPadding = PaddingValues(12.dp)) {
                    Text("🩺 " + stringResource(R.string.ft_audit_title), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (cat.accountsMissingRate.isNotEmpty()) {
            item(key = "rate_warn") {
                GlassCard(Modifier.fillMaxWidth(), onClick = actions::rates) {
                    Text(stringResource(R.string.fin_missing_rate), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        val units = cat.businessUnits.filter { !it.archived }
        if (units.isNotEmpty()) {
            item(key = "units") {
                Text(stringResource(R.string.fin_business_units), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(units.size, key = { units[it].id }) { i ->
                        val b = units[i]
                        GlassCard(Modifier.width(150.dp), onClick = { actions.openBusiness(b.id) }, contentPadding = PaddingValues(12.dp)) {
                            GradientIcon(FinanceIcons.of(b.icon), FinanceIcons.gradient(b.color), size = 34.dp, iconSize = 18.dp)
                            Spacer(Modifier.height(6.dp))
                            Text(b.label(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val n = active.count { a -> b.id in accountUse[a.account.id].orEmpty() || a.account.defaultBusinessUnitId == b.id }
                            Text(stringResource(R.string.fin_unit_accounts, f.number(n.toLong())), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item(key = "total") {
            GlassCard(Modifier.fillMaxWidth(), strong = true, contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.fin_all_accounts), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.fin_accounts_shared_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(f.money(cat.totalCashBase), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        groups.forEachIndexed { gi, (type, list) ->
            item(key = "g" + type.name) {
                GlassCard(Modifier.fillMaxWidth().reveal(gi), contentPadding = PaddingValues(14.dp), strong = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(FinanceIcons.of(type), FinanceIcons.gradient(FinanceIcons.accountColor(type)), size = 36.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(type.labelRes()), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(f.money(list.sumOf { it.balanceBaseMinor ?: 0 }), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    list.forEach { a -> AccountLine(a, cat, accountUse[a.account.id].orEmpty()) { actions.openAccount(a.account.id) } }
                }
            }
        }
        if (archived.isNotEmpty()) {
            item(key = "archived") {
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    Text(stringResource(R.string.fin_archived).substringBefore(" ("), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    archived.forEach { a -> AccountLine(a, cat, accountUse[a.account.id].orEmpty()) { actions.openAccount(a.account.id) } }
                }
            }
        }
        item(key = "manage") {
            GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp)) {
                ManageRow(Icons.Outlined.AccountBalanceWallet, listOf(Color(0xFF8B5CF6), Color(0xFF6366F1)), stringResource(R.string.md_defaults_title), actions::moneyDefaults)
                ManageRow(Icons.Outlined.EventRepeat, listOf(Color(0xFFEC4899), Color(0xFFF472B6)), stringResource(R.string.fin_recurring), actions::recurring)
                ManageRow(Icons.Outlined.Savings, listOf(Color(0xFF22C55E), Color(0xFF84CC16)), stringResource(R.string.fin_budgets), actions::budgets)
                ManageRow(Icons.Outlined.EventRepeat, listOf(Color(0xFF6366F1), Color(0xFF06B6D4)), stringResource(R.string.cf_title), actions::cashflow)
                ManageRow(Icons.Outlined.EventRepeat, listOf(Color(0xFFEF4444), Color(0xFFF59E0B)), stringResource(R.string.bc_title), actions::billCalendar)
                ManageRow(Icons.Outlined.Category, listOf(Color(0xFF059669), Color(0xFF6366F1)), stringResource(R.string.mt_title), actions::moneyTools)
                ManageRow(Icons.Outlined.Category, listOf(Color(0xFF64748B), Color(0xFFF59E0B)), stringResource(R.string.rv_title), actions::receipts)
                ManageRow(Icons.Outlined.People, listOf(Color(0xFFEC4899), Color(0xFF8B5CF6)), stringResource(R.string.fam_title), actions::family)
                ManageRow(Icons.Outlined.Category, listOf(Color(0xFF475569), Color(0xFF7C3AED)), stringResource(R.string.lg_title), actions::legacy)
                ManageRow(Icons.Outlined.Storefront, listOf(Color(0xFF10B981), Color(0xFF06B6D4)), stringResource(R.string.fin_manage_business), actions::businessUnits)
                ManageRow(Icons.Outlined.Category, listOf(Color(0xFFF59E0B), Color(0xFFF97316)), stringResource(R.string.fin_manage_categories), actions::categories)
                ManageRow(Icons.Outlined.People, listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)), stringResource(R.string.fin_people), actions::people)
                ManageRow(Icons.Outlined.CurrencyExchange, listOf(Color(0xFF8B5CF6), Color(0xFFC084FC)), stringResource(R.string.fin_manage_rates), actions::rates)
                ManageRow(Icons.Outlined.FileDownload, listOf(Color(0xFF0EA5E9), Color(0xFF22C55E)), stringResource(R.string.si_title), actions::importStatement)
                ManageRow(Icons.Outlined.FileDownload, listOf(Color(0xFF64748B), Color(0xFF94A3B8)), stringResource(R.string.fin_export_csv), onExport)
                ManageRow(Icons.Outlined.FileDownload, listOf(Color(0xFF6366F1), Color(0xFFDB2777)), stringResource(R.string.fin_export_web), onExportWeb)
                ManageRow(Icons.Outlined.FileDownload, listOf(Color(0xFF059669), Color(0xFF10B981)), stringResource(R.string.fin_export_xlsx_all), onExportXlsx)
            }
        }
    }
}

@Composable
private fun AccountLine(a: com.lifora.core.data.finance.AccountWithBalance, cat: com.lifora.core.data.finance.FinanceCatalog, usedBy: List<String?>, onClick: () -> Unit) {
    val f = LocalAppFormatter.current
    val acc = a.account
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(FinanceIcons.of(acc.type), FinanceIcons.gradient(FinanceIcons.accountColor(acc.type)), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(acc.label(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Which businesses use this account (most used first); "common" when none is written on its entries.
            val names = (listOfNotNull(acc.defaultBusinessUnitId) + usedBy).distinct().take(3).map { id -> id?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_common_money) }
            val sub = listOfNotNull(
                names.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.fin_used_by, it.joinToString(", ")) } ?: stringResource(R.string.fin_common_money),
                acc.currency.takeIf { it != cat.baseCurrency },
            ).joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(f.money(a.balanceMinor, acc.currency), style = MaterialTheme.typography.titleSmall)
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
