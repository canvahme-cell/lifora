package com.lifora.feature.kit

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.common.MoneyInput
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.records.AppointmentData
import com.lifora.core.model.records.HadithRead
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.MeterData
import com.lifora.core.model.records.MeterReading
import com.lifora.core.model.records.QuranData
import com.lifora.core.model.records.Record
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

// ---------------- Quran & hadith ----------------

@Composable
internal fun QuranScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val r = all.firstOrNull { it.status == KitTool.QURAN.name }
    val d = r?.let { viewModel.data(it, QuranData()) } ?: QuranData()
    val today = LocalDate.now()
    val todayPages = d.pages[today.toString()] ?: 0
    var hadith by rememberSaveable { mutableStateOf(false) }
    var setPage by rememberSaveable { mutableStateOf(false) }
    fun put(nd: QuranData) = scope.launch { viewModel.saveNow((r ?: KitViewModel.new(KitTool.QURAN, "Quran")).withData(QuranData.serializer(), nd)) }
    ToolScaffold(stringResource(R.string.kt_quran), onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("📖 " + stringResource(R.string.kt_q_today, f.number(todayPages.toLong()), f.number(d.goal.toLong())), style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(progress = { (todayPages.toFloat() / d.goal.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 5, 10, 20).forEach { n -> FilledTonalButton(onClick = { put(d.read(n, today)) }) { Text("+" + f.number(n.toLong())) } }
                }
                Text(stringResource(R.string.kt_q_pages_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            StatRow(
                stringResource(R.string.kt_q_page) to "${f.number(d.page.toLong())} / ${f.number(QuranData.TOTAL.toLong())}",
                stringResource(R.string.kt_q_para) to f.number(d.para.toLong()),
                stringResource(R.string.kt_q_khatam) to f.number(d.khatams.toLong()),
            )
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                LinearProgressIndicator(progress = { (d.page - 1f) / QuranData.TOTAL }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.kt_q_progress, f.number(((d.page - 1) * 100L) / QuranData.TOTAL), f.number(d.streak(today).toLong())), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                Row {
                    TextButton(onClick = { setPage = true }) { Text(stringResource(R.string.kt_q_set_page)) }
                    TextButton(onClick = { put(d.copy(goal = if (d.goal >= 20) 1 else d.goal + 1)) }) { Text(stringResource(R.string.kt_q_goal, f.number(d.goal.toLong()))) }
                }
                // Last 7 days.
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { day ->
                        val n = d.pages[day.toString()] ?: 0
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.width(18.dp).height((n * 6).coerceAtMost(80).coerceAtLeast(2).dp).clip(RoundedCornerShape(6.dp))
                                .background(if (n >= d.goal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary))
                            Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📚 " + stringResource(R.string.kt_hadith), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { hadith = true }) { Text(stringResource(R.string.kt_hadith_add)) }
            }
        }
        val byBook = d.hadith.groupBy { it.book }.mapValues { (_, v) -> v.sumOf { it.count } }
        if (byBook.isEmpty()) item { Text(stringResource(R.string.kt_hadith_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(byBook.entries.toList(), key = { it.key }) { (book, n) ->
            GlassCard(Modifier.fillMaxWidth()) { StatLine(book, stringResource(R.string.kt_hadith_count, f.number(n.toLong()))) }
        }
    }
    if (hadith) {
        val books = listOf("সহিহ বুখারি", "সহিহ মুসলিম", "রিয়াদুস সালেহীন", "সুনানে আবু দাউদ", "জামে তিরমিযি")
        var book by remember { mutableStateOf(d.hadith.lastOrNull()?.book ?: books.first()) }
        var n by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { hadith = false },
            title = { Text(stringResource(R.string.kt_hadith_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        books.forEach { b -> androidx.compose.material3.FilterChip(book == b, { book = b }, label = { Text(b) }) }
                    }
                    LiforaTextField(book, { book = it }, stringResource(R.string.kt_hadith_book))
                    LiforaTextField(n, { n = it.filter(Char::isDigit).take(4) }, stringResource(R.string.kt_hadith_n), keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = { SaveButton(book.isNotBlank() && (n.toIntOrNull() ?: 0) > 0) { put(d.copy(hadith = d.hadith + HadithRead(book.trim(), n.toInt(), today.toString()))); hadith = false } },
            dismissButton = { CancelButton { hadith = false } },
        )
    }
    if (setPage) {
        var p by remember { mutableStateOf(d.page.toString()) }
        AlertDialog(
            onDismissRequest = { setPage = false },
            title = { Text(stringResource(R.string.kt_q_set_page)) },
            text = { LiforaTextField(p, { p = it.filter(Char::isDigit).take(3) }, stringResource(R.string.kt_q_page), keyboardType = KeyboardType.Number) },
            confirmButton = { SaveButton((p.toIntOrNull() ?: 0) in 1..QuranData.TOTAL) { put(d.copy(page = p.toInt())); setPage = false } },
            dismissButton = { CancelButton { setPage = false } },
        )
    }
}

// ---------------- Doctor appointments ----------------

@Composable
internal fun DoctorScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now = System.currentTimeMillis()
    val list = all.filter { it.status == KitTool.DOCTOR.name }.sortedWith(compareBy<Record> { (it.startAt ?: 0) < now }.thenBy { if ((it.startAt ?: 0) >= now) it.startAt else -(it.startAt ?: 0) })
    var editing by remember { mutableStateOf<Record?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Record?>(null) }
    ToolScaffold(stringResource(R.string.kt_doctor), onBack, stringResource(R.string.kt_doc_new), { adding = true }) {
        if (list.isEmpty()) item { EmptyTool("🩺", stringResource(R.string.kt_doc_empty), stringResource(R.string.kt_doc_empty_msg)) }
        items(list, key = { it.id }) { r ->
            val d = viewModel.data(r, AppointmentData())
            val past = (r.startAt ?: 0) < now
            GlassCard(Modifier.fillMaxWidth(), onClick = { editing = r }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🩺 " + r.title, style = MaterialTheme.typography.titleMedium, textDecoration = if (past) TextDecoration.LineThrough else null)
                        Text(listOfNotNull(r.startAt?.let { f.dateTime(it) }, d.forWhom.ifBlank { null }?.let { "👤 $it" }, d.serial.ifBlank { null }?.let { "#$it" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
                        val more = listOfNotNull(d.place.ifBlank { null }, d.feeMinor.takeIf { it > 0 }?.let { f.money(it) }).joinToString(" · ")
                        if (more.isNotBlank()) Text(more, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (d.phone.isNotBlank()) ActionIcon(Icons.Outlined.Call, stringResource(R.string.kt_call), { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + d.phone))) } })
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { deleting = r })
                }
            }
        }
        item { Text(stringResource(R.string.kt_doc_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (adding || editing != null) {
        val r = editing
        val d0 = r?.let { viewModel.data(it, AppointmentData()) } ?: AppointmentData()
        var doctor by remember { mutableStateOf(r?.title.orEmpty()) }
        var whom by remember { mutableStateOf(d0.forWhom) }
        var place by remember { mutableStateOf(d0.place) }
        var serial by remember { mutableStateOf(d0.serial) }
        var fee by remember { mutableStateOf(moneyText(d0.feeMinor)) }
        var phone by remember { mutableStateOf(d0.phone) }
        var date by remember { mutableStateOf(r?.startAt?.toDate()?.millis() ?: LocalDate.now().plusDays(1).millis()) }
        var time by remember { mutableStateOf(r?.startAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toString().take(5) } ?: "18:00") }
        val close = { adding = false; editing = null }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.kt_doc_new)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(doctor, { doctor = it }, stringResource(R.string.kt_doc_doctor))
                    LiforaTextField(whom, { whom = it }, stringResource(R.string.kt_doc_for))
                    LiforaTextField(place, { place = it }, stringResource(R.string.kt_doc_place))
                    DateRow(stringResource(R.string.kt_date), date, { v -> v?.let { date = it } })
                    LiforaTextField(time, { time = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, stringResource(R.string.kt_study_time), keyboardType = KeyboardType.Number)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiforaTextField(serial, { serial = it }, stringResource(R.string.kt_doc_serial), Modifier.weight(1f))
                        LiforaTextField(fee, { fee = MoneyInput.sanitize(it) }, stringResource(R.string.kt_doc_fee), Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    }
                    LiforaTextField(phone, { phone = it }, stringResource(R.string.kt_phone), keyboardType = KeyboardType.Phone)
                }
            },
            confirmButton = {
                val t = runCatching { LocalTime.parse(time.padStart(5, '0')) }.getOrNull()
                SaveButton(doctor.isNotBlank() && t != null) {
                    val at = date.toDate().atTime(t!!).atZone(zone).toInstant().toEpochMilli()
                    scope.launch {
                        // Reminders: the evening before at 20:00, and one hour before.
                        d0.taskIds.forEach { viewModel.deleteTask(it) }
                        val ids = listOfNotNull(
                            viewModel.reminderAt(ctx.getString(R.string.kt_doc_task_tomorrow, doctor.trim(), time), date.toDate().minusDays(1).atTime(20, 0)),
                            viewModel.reminderAt(ctx.getString(R.string.kt_doc_task_hour, doctor.trim(), time), date.toDate().atTime(t).minusHours(1)),
                        )
                        viewModel.saveNow((r ?: KitViewModel.new(KitTool.DOCTOR)).copy(title = doctor.trim(), startAt = at)
                            .withData(AppointmentData.serializer(), d0.copy(forWhom = whom.trim(), place = place.trim(), serial = serial.trim(), feeMinor = money(fee), phone = phone.trim(), taskIds = ids)))
                    }
                    close()
                }
            },
            dismissButton = { CancelButton(close) },
        )
    }
    deleting?.let { r ->
        ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), {
            viewModel.data(r, AppointmentData()).taskIds.forEach { viewModel.deleteTask(it) }; viewModel.delete(r)
        }, { deleting = null })
    }
}

// ---------------- Electricity meters ----------------

@Composable
internal fun MeterListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val list = all.filter { it.status == KitTool.METER.name }
    var adding by rememberSaveable { mutableStateOf(false) }
    ToolScaffold(stringResource(R.string.kt_meter), onBack, stringResource(R.string.kt_meter_new), { adding = true }) {
        if (list.isEmpty()) item { EmptyTool("⚡", stringResource(R.string.kt_meter_empty), stringResource(R.string.kt_meter_empty_msg)) }
        items(list, key = { it.id }) { r ->
            val d = viewModel.data(r, MeterData())
            val month = d.monthly(zone).firstOrNull()
            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                Text("⚡ " + r.title, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(
                    stringResource(if (d.prepaid) R.string.kt_meter_prepaid else R.string.kt_meter_postpaid),
                    d.perDay()?.let { stringResource(R.string.kt_meter_per_day, "%.1f".format(it)) },
                    month?.let { stringResource(R.string.kt_meter_month, "%.0f".format(it.second), f.money((it.second * d.ratePerUnit * 100).toLong())) },
                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var prepaid by remember { mutableStateOf(true) }
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_meter_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.kt_meter_name))
                    ChipSelector(listOf(ChipOption(true, stringResource(R.string.kt_meter_prepaid)), ChipOption(false, stringResource(R.string.kt_meter_postpaid))), prepaid, { prepaid = it })
                    LiforaTextField(number, { number = it }, stringResource(R.string.kt_meter_number))
                }
            },
            confirmButton = {
                SaveButton(name.isNotBlank()) {
                    adding = false
                    scope.launch { onOpen(viewModel.saveNow(KitViewModel.new(KitTool.METER, name.trim()).withData(MeterData.serializer(), MeterData(prepaid, number.trim())))) }
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
}

@Composable
internal fun MeterScreen(id: String, onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val r = all.firstOrNull { it.id == id } ?: return
    val d = viewModel.data(r, MeterData())
    val f = LocalAppFormatter.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var rate by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    ToolScaffold("⚡ " + r.title, onBack, stringResource(R.string.kt_meter_add), { adding = true }, actions = {
        ActionIcon(Icons.Outlined.Edit, stringResource(R.string.kt_meter_rate), { rate = true })
        ActionIcon(Icons.Outlined.Delete, stringResource(R.string.kt_delete), { deleting = true })
    }) {
        item {
            StatRow(
                stringResource(R.string.kt_meter_daily) to (d.perDay()?.let { "%.1f kWh".format(it) } ?: "—"),
                stringResource(R.string.kt_meter_est_month) to (d.perDay()?.let { f.money((it * 30 * d.ratePerUnit * 100).toLong()) } ?: "—"),
                (if (d.prepaid) stringResource(R.string.kt_meter_recharged) else stringResource(R.string.kt_meter_rate_short)) to (if (d.prepaid) f.money(d.recharged) else "৳" + d.ratePerUnit),
            )
        }
        val months = d.monthly(zone)
        if (months.isNotEmpty()) item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.kt_meter_by_month), style = MaterialTheme.typography.titleSmall)
                val max = months.maxOf { it.second }
                months.take(12).forEach { (ym, kwh) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text(f.pattern(ym.atDay(1).millis(), "MMM yy"), Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth((kwh / max).toFloat().coerceIn(0.02f, 1f)).height(14.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primary))
                        }
                        Text(" %.0f kWh · ".format(kwh) + f.money((kwh * d.ratePerUnit * 100).toLong()), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (d.readings.isEmpty()) item { EmptyTool("📟", stringResource(R.string.kt_meter_no_readings), stringResource(R.string.kt_meter_no_readings_msg)) }
        itemsIndexed(d.readings.sortedByDescending { it.at }, key = { i, m -> "r$i:" + m.at }) { _, m ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(listOfNotNull(m.kwh.takeIf { it > 0 }?.let { "📟 %.1f kWh".format(it) }, m.rechargeMinor.takeIf { it > 0 }?.let { "💳 " + f.money(it) }).joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                        Text(f.date(m.at) + if (m.note.isNotBlank()) " · " + m.note else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { viewModel.save(r, MeterData.serializer(), d.copy(readings = d.readings - m)) })
                }
            }
        }
        item { Text(stringResource(R.string.kt_meter_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (adding) {
        var kwh by remember { mutableStateOf("") }
        var recharge by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var date by remember { mutableStateOf<Long?>(System.currentTimeMillis()) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_meter_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(kwh, { kwh = MoneyInput.sanitize(it, 1) }, stringResource(R.string.kt_meter_reading), keyboardType = KeyboardType.Decimal)
                    if (d.prepaid) LiforaTextField(recharge, { recharge = MoneyInput.sanitize(it) }, stringResource(R.string.kt_meter_recharge), keyboardType = KeyboardType.Decimal)
                    LiforaTextField(note, { note = it }, stringResource(R.string.kt_note))
                    DateRow(stringResource(R.string.kt_date), date, { date = it })
                }
            },
            confirmButton = {
                SaveButton(kwh.isNotBlank() || recharge.isNotBlank()) {
                    viewModel.save(r, MeterData.serializer(), d.copy(readings = d.readings + MeterReading(date ?: System.currentTimeMillis(), kwh.toDoubleOrNull() ?: 0.0, money(recharge), note.trim())))
                    adding = false
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
    if (rate) {
        var v by remember { mutableStateOf(d.ratePerUnit.toString()) }
        AlertDialog(
            onDismissRequest = { rate = false },
            title = { Text(stringResource(R.string.kt_meter_rate)) },
            text = {
                Column {
                    LiforaTextField(v, { v = MoneyInput.sanitize(it) }, stringResource(R.string.kt_meter_rate), keyboardType = KeyboardType.Decimal)
                    Text(stringResource(R.string.kt_meter_rate_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { SaveButton((v.toDoubleOrNull() ?: 0.0) > 0) { viewModel.save(r, MeterData.serializer(), d.copy(ratePerUnit = v.toDouble())); rate = false } },
            dismissButton = { CancelButton { rate = false } },
        )
    }
    if (deleting) ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), { viewModel.delete(r); onBack() }, { deleting = false })
}

// ---------------- Shopping spend (planned) ----------------

/** A place kept for "shopping done → one expense"; it will be built from the user's own app design. */
@Composable
internal fun ShopSpendScreen(onBack: () -> Unit) {
    ToolScaffold(stringResource(R.string.kt_shopspend), onBack) {
        item { EmptyTool("🛒", stringResource(R.string.kt_shopspend_soon), stringResource(R.string.kt_shopspend_plan)) }
    }
}
