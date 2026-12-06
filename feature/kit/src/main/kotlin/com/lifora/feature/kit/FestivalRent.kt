package com.lifora.feature.kit

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.common.MoneyInput
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.FestivalData
import com.lifora.core.model.records.FestivalLine
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.Rent
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TenantData
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

// ---------------- Festival budget ----------------

@Composable
internal fun FestivalListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val list = all.filter { it.status == KitTool.FESTIVAL.name }.sortedByDescending { it.dueAt ?: it.createdAt }
    var adding by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ToolScaffold(stringResource(R.string.kt_festival), onBack, stringResource(R.string.kt_fest_new), { adding = true }) {
        if (list.isEmpty()) item { EmptyTool("🌙", stringResource(R.string.kt_fest_empty), stringResource(R.string.kt_fest_empty_msg)) }
        items(list, key = { it.id }) { r ->
            val d = viewModel.data(r, FestivalData())
            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    r.dueAt?.let { Text(f.date(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                BudgetBar(d.budgetMinor, d.spent)
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var budget by remember { mutableStateOf("") }
        var date by remember { mutableStateOf<Long?>(null) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_fest_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.kt_fest_name))
                    LiforaTextField(budget, { budget = MoneyInput.sanitize(it) }, stringResource(R.string.kt_fest_budget), keyboardType = KeyboardType.Decimal)
                    DateRow(stringResource(R.string.kt_fest_date), date, { date = it }, clearable = true)
                }
            },
            confirmButton = {
                SaveButton(name.isNotBlank()) {
                    adding = false
                    scope.launch {
                        val d = FestivalData(money(budget), FestivalData.EID.map { FestivalLine(it) })
                        val id = viewModel.saveNow(KitViewModel.new(KitTool.FESTIVAL, name.trim()).copy(dueAt = date).withData(FestivalData.serializer(), d))
                        onOpen(id)
                    }
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
}

@Composable
internal fun BudgetBar(budget: Long, spent: Long) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val over = budget in 1 until spent
    if (budget > 0) LinearProgressIndicator(
        progress = { (spent.toFloat() / budget).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        color = if (over) ext.expense else MaterialTheme.colorScheme.primary,
    )
    Text(
        stringResource(R.string.kt_spent_of, f.money(spent), if (budget > 0) f.money(budget) else "—") +
            if (budget > 0) "  ·  " + stringResource(if (over) R.string.kt_over else R.string.kt_left, f.money(kotlin.math.abs(budget - spent))) else "",
        style = MaterialTheme.typography.bodySmall, color = if (over) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun FestivalScreen(id: String, onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val r = all.firstOrNull { it.id == id } ?: return
    val d = viewModel.data(r, FestivalData())
    val f = LocalAppFormatter.current
    var editing by remember { mutableStateOf<Int?>(null) } // index, or -1 for a new line
    var deleting by remember { mutableStateOf(false) }
    var budgetEdit by remember { mutableStateOf(false) }
    fun put(nd: FestivalData) = viewModel.save(r, FestivalData.serializer(), nd)
    ToolScaffold(r.title, onBack, stringResource(R.string.kt_fest_add_line), { editing = -1 }, actions = {
        ActionIcon(Icons.Outlined.Edit, stringResource(R.string.kt_fest_budget), { budgetEdit = true })
        ActionIcon(Icons.Outlined.Delete, stringResource(R.string.kt_delete), { deleting = true })
    }) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                r.dueAt?.let { at ->
                    val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), at.toDate())
                    if (days >= 0) Text(stringResource(R.string.kt_days_left, f.number(days)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                StatLine(stringResource(R.string.kt_fest_budget), f.money(d.budgetMinor))
                StatLine(stringResource(R.string.kt_planned), f.money(d.planned))
                BudgetBar(d.budgetMinor, d.spent)
                if (d.budgetMinor > 0 && d.planned > d.budgetMinor) Text(stringResource(R.string.kt_plan_over, f.money(d.planned - d.budgetMinor)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        itemsIndexed(d.lines, key = { i, l -> "$i${l.name}" }) { i, l ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(f.money(l.spentMinor) + " / " + (if (l.plannedMinor > 0) f.money(l.plannedMinor) else "—"), style = MaterialTheme.typography.labelLarge,
                        color = if (l.plannedMinor in 1 until l.spentMinor) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        item { Text(stringResource(R.string.kt_fest_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    editing?.let { idx ->
        val l = d.lines.getOrNull(idx) ?: FestivalLine("")
        var name by remember { mutableStateOf(l.name) }
        var plan by remember { mutableStateOf(moneyText(l.plannedMinor)) }
        var spent by remember { mutableStateOf(moneyText(l.spentMinor)) }
        var add by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(l.name.ifBlank { stringResource(R.string.kt_fest_add_line) }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.kt_item))
                    LiforaTextField(plan, { plan = MoneyInput.sanitize(it) }, stringResource(R.string.kt_planned), keyboardType = KeyboardType.Decimal)
                    LiforaTextField(spent, { spent = MoneyInput.sanitize(it) }, stringResource(R.string.kt_spent), keyboardType = KeyboardType.Decimal)
                    LiforaTextField(add, { add = MoneyInput.sanitize(it) }, stringResource(R.string.kt_add_spent), keyboardType = KeyboardType.Decimal)
                    if (idx >= 0) TextButton(onClick = { put(d.copy(lines = d.lines.filterIndexed { i, _ -> i != idx })); editing = null }) {
                        Text(stringResource(R.string.kt_remove_line), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                SaveButton(name.isNotBlank()) {
                    val nl = FestivalLine(name.trim(), money(plan), money(spent) + money(add))
                    put(d.copy(lines = if (idx < 0) d.lines + nl else d.lines.mapIndexed { i, o -> if (i == idx) nl else o }))
                    editing = null
                }
            },
            dismissButton = { CancelButton { editing = null } },
        )
    }
    if (budgetEdit) {
        var b by remember { mutableStateOf(moneyText(d.budgetMinor)) }
        var date by remember { mutableStateOf(r.dueAt) }
        AlertDialog(
            onDismissRequest = { budgetEdit = false },
            title = { Text(r.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(b, { b = MoneyInput.sanitize(it) }, stringResource(R.string.kt_fest_budget), keyboardType = KeyboardType.Decimal)
                    DateRow(stringResource(R.string.kt_fest_date), date, { date = it }, clearable = true)
                }
            },
            confirmButton = { SaveButton { viewModel.save(r.copy(dueAt = date).withData(FestivalData.serializer(), d.copy(budgetMinor = money(b)))); budgetEdit = false } },
            dismissButton = { CancelButton { budgetEdit = false } },
        )
    }
    if (deleting) ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), { viewModel.delete(r); onBack() }, { deleting = false })
}

@Composable
internal fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

// ---------------- Rent & tenants ----------------

@Composable
internal fun RentScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tenants = all.filter { it.status == KitTool.RENT.name }.sortedBy { it.title }
    val now = YearMonth.now()
    var editing by remember { mutableStateOf<Record?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Record?>(null) }
    val due = tenants.sumOf { t -> val d = viewModel.data(t, TenantData()); if (Rent.key(now) in d.paid) 0L else t.amountMinor ?: 0 }
    val collected = tenants.sumOf { t -> val d = viewModel.data(t, TenantData()); if (Rent.key(now) in d.paid) t.amountMinor ?: 0 else 0L }
    ToolScaffold(stringResource(R.string.kt_rent), onBack, stringResource(R.string.kt_rent_new), { adding = true }) {
        if (tenants.isEmpty()) item { EmptyTool("🏠", stringResource(R.string.kt_rent_empty), stringResource(R.string.kt_rent_empty_msg)) }
        else item { StatRow(stringResource(R.string.kt_rent_collected) to f.money(collected), stringResource(R.string.kt_rent_due) to f.money(due)) }
        items(tenants, key = { it.id }) { t ->
            val d = viewModel.data(t, TenantData())
            val since = YearMonth.from(t.createdAt.toDate())
            val unpaid = Rent.unpaid(d, since, now)
            GlassCard(Modifier.fillMaxWidth(), onClick = { editing = t }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium)
                        Text(listOf(d.unit, f.money(t.amountMinor ?: 0), stringResource(R.string.kt_rent_day, f.number(d.dueDay.toLong()))).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (d.phone.isNotBlank()) ActionIcon(Icons.Outlined.Call, stringResource(R.string.kt_call), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + d.phone))) }
                    })
                }
                if (unpaid.isNotEmpty()) Text(
                    stringResource(R.string.kt_rent_unpaid, unpaid.joinToString(", ") { f.pattern(it.atDay(1).millis(), "MMM yy") }, f.money((t.amountMinor ?: 0) * unpaid.size)),
                    style = MaterialTheme.typography.bodySmall, color = LiforaThemeExtras.colors.expense,
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..2).map { now.minusMonths(it.toLong()) }.reversed().filter { !it.isBefore(since) }.forEach { ym ->
                        val k = Rent.key(ym)
                        FilterChip(k in d.paid, {
                            val p = if (k in d.paid) d.paid - k else d.paid + k
                            viewModel.save(t, TenantData.serializer(), d.copy(paid = p))
                        }, label = { Text(f.pattern(ym.atDay(1).millis(), "MMM") + if (k in d.paid) " ✓" else "") })
                    }
                }
            }
        }
        item { Text(stringResource(R.string.kt_rent_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (adding || editing != null) {
        val t = editing
        val d0 = t?.let { viewModel.data(it, TenantData()) } ?: TenantData()
        var name by remember { mutableStateOf(t?.title.orEmpty()) }
        var unit by remember { mutableStateOf(d0.unit) }
        var phone by remember { mutableStateOf(d0.phone) }
        var rent by remember { mutableStateOf(moneyText(t?.amountMinor ?: 0)) }
        var day by remember { mutableStateOf(d0.dueDay.toString()) }
        var remind by remember { mutableStateOf(t == null || d0.taskId.isNotEmpty()) }
        val close = { adding = false; editing = null }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(if (t == null) stringResource(R.string.kt_rent_new) else t.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.kt_rent_name))
                    LiforaTextField(unit, { unit = it }, stringResource(R.string.kt_rent_unit))
                    LiforaTextField(phone, { phone = it }, stringResource(R.string.kt_phone), keyboardType = KeyboardType.Phone)
                    LiforaTextField(rent, { rent = MoneyInput.sanitize(it) }, stringResource(R.string.kt_rent_amount), keyboardType = KeyboardType.Decimal)
                    LiforaTextField(day, { day = it.filter(Char::isDigit).take(2) }, stringResource(R.string.kt_rent_due_day), keyboardType = KeyboardType.Number)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.kt_rent_remind), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.Switch(remind, { remind = it })
                    }
                    if (t != null) TextButton(onClick = { deleting = t; close() }) { Text(stringResource(R.string.kt_delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                SaveButton(name.isNotBlank()) {
                    val dd = (day.toIntOrNull() ?: 5).coerceIn(1, 28)
                    val base = (t ?: KitViewModel.new(KitTool.RENT)).copy(title = name.trim(), amountMinor = money(rent))
                    scope.launch {
                        var taskId = d0.taskId
                        if (remind) {
                            var first = LocalDate.now().withDayOfMonth(dd)
                            if (first.isBefore(LocalDate.now())) first = first.plusMonths(1)
                            taskId = viewModel.reminder(context.getString(R.string.kt_rent_task, name.trim()), first, Repeat.MONTHLY, d0.taskId)
                        } else if (taskId.isNotEmpty()) { viewModel.deleteTask(taskId); taskId = "" }
                        viewModel.saveNow(base.withData(TenantData.serializer(), d0.copy(unit = unit.trim(), phone = phone.trim(), dueDay = dd, taskId = taskId)))
                    }
                    close()
                }
            },
            dismissButton = { CancelButton(close) },
        )
    }
    deleting?.let { t ->
        ConfirmDialog(stringResource(R.string.kt_delete_q), t.title, stringResource(R.string.kt_delete), {
            viewModel.deleteTask(viewModel.data(t, TenantData()).taskId); viewModel.delete(t)
        }, { deleting = null })
    }
}
