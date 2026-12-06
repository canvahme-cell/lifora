package com.lifora.feature.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.common.MoneyInput
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.records.ClassSlot
import com.lifora.core.model.records.Exam
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.StudyData
import com.lifora.core.model.records.VehicleData
import com.lifora.core.model.records.VehicleEntry
import com.lifora.core.model.records.VehicleEntryKind
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle

// ---------------- Car / bike log ----------------

@Composable
internal fun VehicleListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val list = all.filter { it.status == KitTool.VEHICLE.name }
    var adding by rememberSaveable { mutableStateOf(false) }
    ToolScaffold(stringResource(R.string.kt_vehicle), onBack, stringResource(R.string.kt_veh_new), { adding = true }) {
        if (list.isEmpty()) item { EmptyTool("🏍️", stringResource(R.string.kt_veh_empty), stringResource(R.string.kt_veh_empty_msg)) }
        items(list, key = { it.id }) { r ->
            val d = viewModel.data(r, VehicleData())
            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                Text((if (d.bike) "🏍️ " else "🚗 ") + r.title, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(
                    d.mileage()?.let { stringResource(R.string.kt_veh_kmpl, "%.1f".format(it)) },
                    d.lastOdometer.takeIf { it > 0 }?.let { stringResource(R.string.kt_veh_odo, f.number(it)) },
                    stringResource(R.string.kt_veh_month, f.money(d.spentSince(LocalDate.now().withDayOfMonth(1).millis()))),
                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var bike by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_veh_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipSelector(listOf(ChipOption(true, "🏍️ " + stringResource(R.string.kt_veh_bike)), ChipOption(false, "🚗 " + stringResource(R.string.kt_veh_car))), bike, { bike = it })
                    LiforaTextField(name, { name = it }, stringResource(R.string.kt_veh_name))
                }
            },
            confirmButton = {
                SaveButton(name.isNotBlank()) {
                    adding = false
                    scope.launch { onOpen(viewModel.saveNow(KitViewModel.new(KitTool.VEHICLE, name.trim()).withData(VehicleData.serializer(), VehicleData(bike = bike)))) }
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
}

@Composable
internal fun VehicleScreen(id: String, onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val r = all.firstOrNull { it.id == id } ?: return
    val d = viewModel.data(r, VehicleData())
    val f = LocalAppFormatter.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var service by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    ToolScaffold(r.title, onBack, stringResource(R.string.kt_veh_add), { adding = true }, actions = {
        ActionIcon(Icons.Outlined.Edit, stringResource(R.string.kt_veh_next_service), { service = true })
        ActionIcon(Icons.Outlined.Delete, stringResource(R.string.kt_delete), { deleting = true })
    }) {
        item {
            val yearStart = LocalDate.now().withDayOfYear(1).millis()
            StatRow(
                stringResource(R.string.kt_veh_mileage) to (d.mileage()?.let { "%.1f km/L".format(it) } ?: "—"),
                stringResource(R.string.kt_veh_this_month) to f.money(d.spentSince(LocalDate.now().withDayOfMonth(1).millis())),
                stringResource(R.string.kt_veh_this_year) to f.money(d.spentSince(yearStart)),
            )
        }
        if (d.nextServiceKm > 0 || d.nextServiceAt != null) item {
            val kmLeft = if (d.nextServiceKm > 0) d.nextServiceKm - d.lastOdometer else null
            val soon = (kmLeft != null && kmLeft <= 200) || (d.nextServiceAt != null && d.nextServiceAt!! <= LocalDate.now().plusDays(7).millis())
            GlassCard(Modifier.fillMaxWidth()) {
                Text("🔧 " + stringResource(R.string.kt_veh_next_service), style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(
                    kmLeft?.let { stringResource(R.string.kt_veh_km_left, f.number(it)) },
                    d.nextServiceAt?.let { f.date(it) },
                ).joinToString(" · "), color = if (soon) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (d.entries.isEmpty()) item { EmptyTool("⛽", stringResource(R.string.kt_veh_no_entries), stringResource(R.string.kt_veh_no_entries_msg)) }
        itemsIndexed(d.entries.sortedByDescending { it.at }, key = { i, e -> "e$i:" + e.at }) { _, e ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when (e.kind) { VehicleEntryKind.FUEL -> "⛽"; VehicleEntryKind.SERVICE -> "🔧"; else -> "🧾" }, style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(f.money(e.costMinor) + if (e.liters > 0) " · " + "%.2f L".format(e.liters) else "", style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(f.date(e.at), e.odometer.takeIf { it > 0 }?.let { f.number(it) + " km" }, e.note.ifBlank { null }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { viewModel.save(r, VehicleData.serializer(), d.copy(entries = d.entries - e)) })
                }
            }
        }
    }
    if (adding) {
        var kind by remember { mutableStateOf(VehicleEntryKind.FUEL) }
        var cost by remember { mutableStateOf("") }
        var liters by remember { mutableStateOf("") }
        var odo by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var date by remember { mutableStateOf<Long?>(System.currentTimeMillis()) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_veh_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipSelector(listOf(
                        ChipOption(VehicleEntryKind.FUEL, "⛽ " + stringResource(R.string.kt_veh_fuel)),
                        ChipOption(VehicleEntryKind.SERVICE, "🔧 " + stringResource(R.string.kt_veh_service)),
                        ChipOption(VehicleEntryKind.OTHER, "🧾 " + stringResource(R.string.kt_veh_other)),
                    ), kind, { kind = it })
                    LiforaTextField(cost, { cost = MoneyInput.sanitize(it) }, stringResource(R.string.kt_cost), keyboardType = KeyboardType.Decimal)
                    if (kind == VehicleEntryKind.FUEL) LiforaTextField(liters, { liters = MoneyInput.sanitize(it, 2) }, stringResource(R.string.kt_veh_liters), keyboardType = KeyboardType.Decimal)
                    LiforaTextField(odo, { odo = it.filter(Char::isDigit) }, stringResource(R.string.kt_veh_odometer), keyboardType = KeyboardType.Number,
                        supporting = if (kind == VehicleEntryKind.FUEL) stringResource(R.string.kt_veh_full_tank) else null)
                    LiforaTextField(note, { note = it }, stringResource(R.string.kt_note))
                    DateRow(stringResource(R.string.kt_date), date, { date = it })
                }
            },
            confirmButton = {
                SaveButton(cost.isNotBlank() || odo.isNotBlank()) {
                    val e = VehicleEntry(date ?: System.currentTimeMillis(), kind, odo.toLongOrNull() ?: 0, liters.toDoubleOrNull() ?: 0.0, money(cost), note.trim())
                    viewModel.save(r, VehicleData.serializer(), d.copy(entries = d.entries + e))
                    adding = false
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
    if (service) {
        var km by remember { mutableStateOf(if (d.nextServiceKm > 0) d.nextServiceKm.toString() else "") }
        var at by remember { mutableStateOf(d.nextServiceAt) }
        val scope = rememberCoroutineScope()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { service = false },
            title = { Text(stringResource(R.string.kt_veh_next_service)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(km, { km = it.filter(Char::isDigit) }, stringResource(R.string.kt_veh_service_km), keyboardType = KeyboardType.Number)
                    DateRow(stringResource(R.string.kt_veh_service_date), at, { at = it }, clearable = true)
                    Text(stringResource(R.string.kt_veh_service_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                SaveButton {
                    viewModel.save(r, VehicleData.serializer(), d.copy(nextServiceKm = km.toLongOrNull() ?: 0, nextServiceAt = at))
                    at?.let { day -> scope.launch { viewModel.reminder(ctx.getString(R.string.kt_veh_service_task, r.title), day.toDate()) } }
                    service = false
                }
            },
            dismissButton = { CancelButton { service = false } },
        )
    }
    if (deleting) ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), { viewModel.delete(r); onBack() }, { deleting = false })
}

// ---------------- Student mode ----------------

@Composable
internal fun StudyScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val r = all.firstOrNull { it.status == KitTool.STUDY.name }
    val d = r?.let { viewModel.data(it, StudyData()) } ?: StudyData()
    var day by rememberSaveable { mutableStateOf(LocalDate.now().dayOfWeek.value) }
    var addClass by rememberSaveable { mutableStateOf(false) }
    var addExam by rememberSaveable { mutableStateOf(false) }
    fun put(nd: StudyData) = scope.launch { viewModel.saveNow((r ?: KitViewModel.new(KitTool.STUDY, "Study")).withData(StudyData.serializer(), nd)) }
    val locale = java.util.Locale.getDefault()
    // Weeks in Bangladesh start on Saturday.
    val week = listOf(6, 7, 1, 2, 3, 4, 5)
    ToolScaffold(stringResource(R.string.kt_study), onBack, stringResource(R.string.kt_study_add_class), { addClass = true }) {
        d.nextClass(LocalDateTime.now())?.let { (c, at) ->
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.kt_study_next), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(c.subject, style = MaterialTheme.typography.titleLarge)
                    Text(listOf(at.dayOfWeek.getDisplayName(TextStyle.FULL, locale), f.pattern(at.atZone(zone).toInstant().toEpochMilli(), "h:mm a"), c.room).filter { it.isNotBlank() }.joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            ChipSelector(week.map { ChipOption(it, DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale)) }, day, { day = it })
        }
        val today = d.routine.filter { it.day == day }.sortedBy { it.time }
        if (today.isEmpty()) item { Text(stringResource(R.string.kt_study_free), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
        itemsIndexed(today, key = { i, c -> "c$i:" + c.time + c.subject }) { _, c ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.time, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(c.subject, style = MaterialTheme.typography.titleMedium)
                        if (c.room.isNotBlank()) Text(c.room, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { put(d.copy(routine = d.routine - c)) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("📝 " + stringResource(R.string.kt_study_exams), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { addExam = true }) { Text(stringResource(R.string.kt_study_add_exam)) }
            }
        }
        val exams = d.exams.sortedBy { it.at }
        itemsIndexed(exams, key = { i, e -> "x$i:" + e.subject }) { _, e ->
            val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), e.at.toDate())
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.subject, style = MaterialTheme.typography.titleMedium)
                        Text(f.date(e.at) + if (e.note.isNotBlank()) " · " + e.note else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        if (days < 0) stringResource(R.string.kt_done_short) else stringResource(R.string.kt_days_left, f.number(days)),
                        style = MaterialTheme.typography.labelLarge, color = if (days in 0..3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { put(d.copy(exams = d.exams - e)) })
                }
            }
        }
    }
    if (addClass) {
        var subject by remember { mutableStateOf("") }
        var time by remember { mutableStateOf("09:00") }
        var room by remember { mutableStateOf("") }
        var days by remember { mutableStateOf(setOf(day)) }
        AlertDialog(
            onDismissRequest = { addClass = false },
            title = { Text(stringResource(R.string.kt_study_add_class)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(subject, { subject = it }, stringResource(R.string.kt_study_subject))
                    LiforaTextField(time, { time = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, stringResource(R.string.kt_study_time), keyboardType = KeyboardType.Number)
                    LiforaTextField(room, { room = it }, stringResource(R.string.kt_study_room))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { w ->
                            androidx.compose.material3.FilterChip(w in days, { days = if (w in days) days - w else days + w }, label = { Text(DayOfWeek.of(w).getDisplayName(TextStyle.SHORT, locale)) })
                        }
                    }
                }
            },
            confirmButton = {
                SaveButton(subject.isNotBlank() && runCatching { java.time.LocalTime.parse(time.padStart(5, '0')) }.isSuccess && days.isNotEmpty()) {
                    put(d.copy(routine = d.routine + days.map { ClassSlot(it, time.padStart(5, '0'), subject.trim(), room.trim()) }))
                    addClass = false
                }
            },
            dismissButton = { CancelButton { addClass = false } },
        )
    }
    if (addExam) {
        var subject by remember { mutableStateOf("") }
        var at by remember { mutableStateOf<Long?>(null) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addExam = false },
            title = { Text(stringResource(R.string.kt_study_add_exam)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(subject, { subject = it }, stringResource(R.string.kt_study_subject))
                    DateRow(stringResource(R.string.kt_date), at, { at = it })
                    LiforaTextField(note, { note = it }, stringResource(R.string.kt_note))
                    Text(stringResource(R.string.kt_study_exam_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                SaveButton(subject.isNotBlank() && at != null) {
                    val e = Exam(subject.trim(), at!!, note.trim())
                    put(d.copy(exams = d.exams + e))
                    scope.launch { viewModel.reminder(ctx.getString(R.string.kt_study_exam_task, e.subject), e.at.toDate().minusDays(1)) }
                    addExam = false
                }
            },
            dismissButton = { CancelButton { addExam = false } },
        )
    }
}
