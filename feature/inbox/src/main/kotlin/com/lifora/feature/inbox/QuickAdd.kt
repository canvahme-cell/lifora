package com.lifora.feature.inbox

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.ui.LiforaTextField

/**
 * Everything that can be added in Lifora, for the assistant's "+". One with a [kind] opens an empty card right there; any
 * other opens its own form in the app.
 */
enum class QuickAdd(internal val group: Group, internal val label: Int, private val ownIcon: ImageVector?, private val from: Long, private val to: Long, val kind: SmartKind? = null) {
    EXPENSE(Group.MONEY, R.string.inbox_ai_expense, null, 0, 0, SmartKind.EXPENSE),
    INCOME(Group.MONEY, R.string.inbox_ai_income, null, 0, 0, SmartKind.INCOME),
    TRANSFER(Group.MONEY, R.string.inbox_kind_transfer, null, 0, 0, SmartKind.TRANSFER),
    LEND(Group.MONEY, R.string.inbox_kind_lend, null, 0, 0, SmartKind.LEND),
    BORROW(Group.MONEY, R.string.inbox_kind_borrow, null, 0, 0, SmartKind.BORROW),
    RECEIPT(Group.MONEY, R.string.qa_receipt, Icons.Outlined.PhotoCamera, 0xFF0EA5E9, 0xFF06B6D4),
    BILL(Group.MONEY, R.string.qa_bill, Icons.Outlined.EventRepeat, 0xFFF97316, 0xFFEAB308),
    INVOICE(Group.MONEY, R.string.qa_invoice, Icons.AutoMirrored.Outlined.ReceiptLong, 0xFF6366F1, 0xFF0EA5E9),
    ACCOUNT(Group.MONEY, R.string.qa_account, Icons.Outlined.AccountBalanceWallet, 0xFF10B981, 0xFF14B8A6),

    TASK(Group.PLAN, R.string.inbox_to_task, null, 0, 0, SmartKind.TASK),
    CALL(Group.PLAN, R.string.qa_call, Icons.Outlined.Call, 0xFF22C55E, 0xFF14B8A6),
    PROJECT(Group.PLAN, R.string.qa_project, Icons.Outlined.AccountTree, 0xFF8B5CF6, 0xFF6366F1),
    GOAL(Group.PLAN, R.string.qa_goal, Icons.Outlined.Flag, 0xFFF43F5E, 0xFFEC4899),
    HABIT(Group.PLAN, R.string.qa_habit, Icons.Outlined.Loop, 0xFF14B8A6, 0xFF22C55E),
    CALENDAR(Group.PLAN, R.string.qa_calendar, Icons.Outlined.CalendarMonth, 0xFF3B82F6, 0xFF6366F1),

    NOTE(Group.WRITE, R.string.inbox_to_note, null, 0, 0, SmartKind.NOTE),
    IDEA(Group.WRITE, R.string.inbox_to_idea, null, 0, 0, SmartKind.IDEA),
    JOURNAL(Group.WRITE, R.string.qa_journal, Icons.AutoMirrored.Outlined.MenuBook, 0xFFEAB308, 0xFFF97316),
    DOCUMENT(Group.WRITE, R.string.qa_document, Icons.Outlined.Description, 0xFF0EA5E9, 0xFF3B82F6),
    LINK(Group.WRITE, R.string.qa_link, Icons.Outlined.Link, 0xFF06B6D4, 0xFF3B82F6),
    LOGIN(Group.WRITE, R.string.inbox_kind_secret, Icons.Outlined.Lock, 0xFF7C3AED, 0xFFEC4899),

    SHOPPING(Group.HOME, R.string.inbox_kind_shopping, null, 0, 0, SmartKind.SHOPPING),
    MEDICINE(Group.HOME, R.string.qa_medicine, Icons.Outlined.Medication, 0xFFEC4899, 0xFFF43F5E),
    HEALTH(Group.HOME, R.string.qa_health, Icons.Outlined.MonitorHeart, 0xFFF43F5E, 0xFFF97316),
    PRICE(Group.HOME, R.string.qa_price, Icons.Outlined.Sell, 0xFF22C55E, 0xFFEAB308),
    ASSET(Group.HOME, R.string.qa_asset, Icons.Outlined.Inventory2, 0xFF64748B, 0xFF0EA5E9),
    TOOLS(Group.HOME, R.string.qa_tools, Icons.Outlined.Handyman, 0xFF64748B, 0xFF8B5CF6);

    enum class Group(internal val label: Int) { MONEY(R.string.qa_g_money), PLAN(R.string.qa_g_plan), WRITE(R.string.qa_g_write), HOME(R.string.qa_g_home) }

    internal val icon: ImageVector get() = ownIcon ?: kindIcon(kind!!)
    internal val colors: List<Color> get() = kind?.takeIf { ownIcon == null }?.let { kindColors(it) } ?: listOf(Color(from), Color(to))

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("quick_add", Context.MODE_PRIVATE)
        internal fun used(c: Context, a: QuickAdd) = prefs(c).run { edit().putInt(a.name, getInt(a.name, 0) + 1).apply() }

        /** The ones this user adds most, best first; empty until there is a habit. */
        internal fun favourites(c: Context): List<QuickAdd> = prefs(c).let { p -> entries.map { it to p.getInt(it.name, 0) }.filter { it.second >= 2 }.sortedByDescending { it.second }.take(4).map { it.first } }
    }
}

/** The opened "+": what this user adds most, then everything in groups, with a search. */
@Composable
internal fun AddMenu(onPick: (QuickAdd) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val often = remember { QuickAdd.favourites(context) }
    val names = QuickAdd.entries.associateWith { stringResource(it.label) }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LiforaTextField(query, { query = it }, stringResource(R.string.qa_search))
        val q = query.trim()
        if (q.isNotEmpty()) {
            // Found in either language.
            val hits = QuickAdd.entries.filter { names.getValue(it).contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true) }
            if (hits.isEmpty()) Text(stringResource(R.string.qa_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Tiles(hits, names, onPick)
        } else {
            if (often.isNotEmpty()) { Head(R.string.qa_g_often); Tiles(often, names, onPick) }
            QuickAdd.Group.entries.forEach { g -> Head(g.label); Tiles(QuickAdd.entries.filter { it.group == g }, names, onPick) }
        }
    }
}

@Composable
private fun Head(text: Int) = Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Tiles(list: List<QuickAdd>, names: Map<QuickAdd, String>, onPick: (QuickAdd) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { a ->
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        Modifier.weight(1f).heightIn(min = 84.dp).clip(shape).background(a.colors.first().copy(alpha = 0.10f)).clickable(role = Role.Button) { onPick(a) }.padding(horizontal = 4.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GradientIcon(a.icon, a.colors, size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(12.dp))
                        Text(names.getValue(a), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
