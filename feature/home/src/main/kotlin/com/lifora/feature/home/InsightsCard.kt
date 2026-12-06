package com.lifora.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.model.finance.Insight
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label

/** Up to three money insights on Home, each with its action and a close button. */
@Composable
internal fun InsightsCard(
    insights: List<Insight>,
    catalog: FinanceCatalog,
    actions: HomeActions,
    onDismiss: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (insights.isEmpty()) return
    val f = LocalAppFormatter.current
    fun money(m: Long) = f.money(m, catalog.baseCurrency)
    GlassCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoGraph, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.ins_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            InfoTip(stringResource(R.string.ins_title), stringResource(R.string.ins_info))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
            insights.take(3).forEach { i ->
                val (icon, colors) = when (i) {
                    is Insight.Unusual -> Icons.AutoMirrored.Outlined.TrendingUp to listOf(Color(0xFFF43F5E), Color(0xFFF97316))
                    is Insight.BudgetPace -> Icons.Outlined.Speed to listOf(Color(0xFFF59E0B), Color(0xFFEF4444))
                    is Insight.RecurringFound -> Icons.Outlined.EventRepeat to listOf(Color(0xFF6366F1), Color(0xFF06B6D4))
                    is Insight.MonthStory -> Icons.Outlined.AutoGraph to listOf(Color(0xFF10B981), Color(0xFF06B6D4))
                    is Insight.CashShort -> Icons.Outlined.Speed to listOf(Color(0xFFEF4444), Color(0xFFB91C1C))
                    is Insight.GoalBehind -> Icons.Outlined.EventRepeat to listOf(Color(0xFF22C55E), Color(0xFF84CC16))
                }
                val text = when (i) {
                    is Insight.Unusual -> stringResource(R.string.ins_unusual, catName(catalog, i.categoryId), i.percentMore, money(i.usual))
                    is Insight.BudgetPace -> stringResource(R.string.ins_pace, catName(catalog, i.categoryId), money(i.spent), money(i.limit), i.crossDay)
                    is Insight.RecurringFound -> stringResource(R.string.ins_recurring, i.name, money(i.amountMinor), i.months)
                    is Insight.CashShort -> stringResource(R.string.ins_cash_short, f.date(i.date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), java.time.format.FormatStyle.MEDIUM), money(i.lowest))
                    is Insight.GoalBehind -> stringResource(R.string.ins_goal_behind, i.name, money(i.perWeek))
                    is Insight.MonthStory -> {
                        val change = i.change
                        val trend = when {
                            change == null -> ""
                            change > 0 -> stringResource(R.string.ins_more, change)
                            change < 0 -> stringResource(R.string.ins_less, -change)
                            else -> stringResource(R.string.ins_same)
                        }
                        stringResource(R.string.ins_story, money(i.total), trend, catName(catalog, i.topCategoryId), money(i.topAmount))
                    }
                }
                Row(verticalAlignment = Alignment.Top) {
                    GradientIcon(icon, colors, size = 34.dp, iconSize = 18.dp, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                        when (i) {
                            is Insight.RecurringFound -> TextButton(onClick = {
                                val amount = java.math.BigDecimal.valueOf(i.amountMinor).movePointLeft(2).stripTrailingZeros().toPlainString()
                                actions.makeBill(i.name, amount, i.categoryId.orEmpty(), i.accountId, i.dayOfMonth)
                                onDismiss(i.key)
                            }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(stringResource(R.string.ins_make_bill)) }
                            is Insight.BudgetPace -> TextButton(onClick = actions.openBudgets, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text(stringResource(R.string.ins_see_budgets))
                            }
                            is Insight.MonthStory -> TextButton(onClick = actions.openReport, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text(stringResource(R.string.rpt_open))
                            }
                            is Insight.CashShort -> TextButton(onClick = actions.openCashflow, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text(stringResource(R.string.ins_see_forecast))
                            }
                            is Insight.GoalBehind -> TextButton(onClick = actions.openGoals, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text(stringResource(R.string.ins_see_goals))
                            }
                            else -> Unit
                        }
                    }
                    com.lifora.core.designsystem.component.ActionIcon(
                        Icons.Outlined.Close, stringResource(R.string.ins_hide), { onDismiss(i.key) }, Modifier.size(32.dp), iconModifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun catName(catalog: FinanceCatalog, id: String?): String = id?.let { catalog.categoryById[it] }?.label() ?: stringResource(R.string.ins_all)
