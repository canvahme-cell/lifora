package com.lifora.feature.prayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.reminders.PrayerConfig
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.prayer.Mosque
import com.lifora.core.model.prayer.Mosques
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
private fun AlertChips(value: String, set: (String) -> Unit) {
    ChipSelector(
        listOf(
            ChipOption("", stringResource(R.string.pr_rem_off)), ChipOption("SILENT", stringResource(R.string.pr_rem_silent)),
            ChipOption("SOUND", stringResource(R.string.pr_rem_sound)), ChipOption("ALARM", stringResource(R.string.pr_rem_alarm)),
        ),
        value, { set(it) },
    )
}

/**
 * The parts that make the prayer page more than a timetable: several mosques (switching by place), Jumu'ah, a
 * reminder to leave in time for the jamaat, Ramadan (Sehri and Iftar), the makruh times today, and the prayers
 * missed this month to make up (qaza).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrayerExtras(
    c: PrayerConfig,
    viewModel: PrayerViewModel,
    times: Map<Prayer, LocalDateTime>,
    tomorrow: Map<Prayer, LocalDateTime>,
    today: LocalDate,
    time: (LocalDateTime) -> String,
) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var adding by rememberSaveable { mutableStateOf(false) }
    var editMosque by rememberSaveable { mutableStateOf<String?>(null) }
    var settingJumuah by rememberSaveable { mutableStateOf<String?>(null) }

    // ---- Mosques: which one's jamaat times are used now.
    GlassCard(Modifier.fillMaxWidth()) {
        Text("🕌 " + stringResource(R.string.px_mosques), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.px_mosques_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            FilterChip(c.mosqueId == null, { viewModel.update { it.copy(mosqueId = null) } }, label = { Text(stringResource(R.string.px_main_mosque)) })
            c.mosques.forEach { m -> FilterChip(c.mosqueId == m.id, { viewModel.update { it.copy(mosqueId = m.id) } }, label = { Text(m.name + if (m.lat != null) " 📍" else "") }) }
        }
        c.activeMosque?.let { m ->
            Text(
                listOfNotNull(
                    m.walkMinutes.takeIf { it > 0 }?.let { stringResource(R.string.px_walk_n, f.number(it.toLong())) },
                    m.jumuah.takeIf { it.isNotBlank() }?.let { stringResource(R.string.px_jumuah_at, f.digits(it)) },
                ).joinToString(" · ").ifBlank { stringResource(R.string.px_tap_table) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            )
            Row {
                TextButton(onClick = { editMosque = m.id }) { Text(stringResource(R.string.px_edit_mosque)) }
                TextButton(onClick = { viewModel.deleteMosque(m.id) }) { Text(stringResource(R.string.px_remove_mosque), color = ext.expense) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { adding = true }) { Text("+ " + stringResource(R.string.px_add_here)) }
            Spacer(Modifier.weight(1f))
            if (c.mosques.any { it.lat != null }) {
                Text(stringResource(R.string.px_auto_mosque), style = MaterialTheme.typography.labelLarge)
                Switch(c.autoMosque, { on -> viewModel.update { it.copy(autoMosque = on) } })
            }
        }
    }

    // ---- Friday.
    GlassCard(Modifier.fillMaxWidth()) {
        val friday = today.dayOfWeek == DayOfWeek.FRIDAY
        Text("🕋 " + stringResource(R.string.px_friday), style = MaterialTheme.typography.titleMedium)
        val main = c.activeMosque
        val jumuah = main?.jumuah?.ifBlank { null } ?: if (main == null) c.jumuah.ifBlank { null } else null
        val khutbah = main?.khutbah?.ifBlank { null } ?: if (main == null) c.khutbah.ifBlank { null } else null
        Text(
            listOfNotNull(khutbah?.let { stringResource(R.string.px_khutbah_at, f.digits(it)) }, jumuah?.let { stringResource(R.string.px_jumuah_at, f.digits(it)) })
                .joinToString(" · ").ifBlank { stringResource(R.string.px_jumuah_none) } + if (friday) " · " + stringResource(R.string.px_today_friday) else "",
            style = MaterialTheme.typography.bodyMedium, color = if (friday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Row {
            TextButton(onClick = { settingJumuah = "khutbah" }) { Text(stringResource(R.string.px_set_khutbah)) }
            TextButton(onClick = { settingJumuah = "jumuah" }) { Text(stringResource(R.string.px_set_jumuah)) }
        }
    }

    // ---- Leave in time for the jamaat.
    GlassCard(Modifier.fillMaxWidth()) {
        Text("🚶 " + stringResource(R.string.px_leave), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.px_leave_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.px_walk), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        val walk = c.walk
        ChipSelector(listOf(0, 3, 5, 10, 15, 20, 30).map { ChipOption(it, if (it == 0) stringResource(R.string.pr_rem_off) else stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, walk, { v ->
            viewModel.update { cfg ->
                val m = cfg.activeMosque
                if (m != null) cfg.copy(mosques = cfg.mosques.map { o -> if (o.id == m.id) o.copy(walkMinutes = v) else o }, atLeave = cfg.atLeave.ifBlank { if (v > 0) "SOUND" else "" })
                else cfg.copy(walkMinutes = v, atLeave = cfg.atLeave.ifBlank { if (v > 0) "SOUND" else "" })
            }
        })
        if (walk > 0) {
            AlertChips(c.atLeave) { v -> viewModel.update { it.copy(atLeave = v, enabled = it.enabled || v.isNotEmpty()) } }
            val next = times.entries.firstOrNull { (p, t) -> p != Prayer.SUNRISE && com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, today))?.isAfter(LocalDateTime.now()) == true }
            next?.let { (p, t) ->
                com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, today))?.let { j ->
                    Text(stringResource(R.string.px_leave_next, p.label(), time(j.minusMinutes(walk + 5L))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    // ---- Ramadan.
    GlassCard(Modifier.fillMaxWidth()) {
        val on = c.isRamadan(today)
        Text("🌙 " + stringResource(R.string.px_ramadan), style = MaterialTheme.typography.titleMedium)
        ChipSelector(listOf(ChipOption("AUTO", stringResource(R.string.px_ramadan_auto)), ChipOption("ON", stringResource(R.string.px_ramadan_on)), ChipOption("OFF", stringResource(R.string.px_ramadan_off))), c.ramadan, { v -> viewModel.update { it.copy(ramadan = v) } })
        if (on) {
            Text(stringResource(R.string.pr_sehri_iftar, time(tomorrow.getValue(Prayer.FAJR)), time(times.getValue(Prayer.MAGHRIB))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(stringResource(R.string.px_sehri_rem), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        AlertChips(c.atSehri) { v -> viewModel.update { it.copy(atSehri = v) } }
        if (c.atSehri.isNotBlank()) ChipSelector(listOf(15, 30, 45, 60).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.sehriBefore, { v -> viewModel.update { it.copy(sehriBefore = v) } })
        Text(stringResource(R.string.px_iftar_rem), style = MaterialTheme.typography.labelLarge)
        AlertChips(c.atIftar) { v -> viewModel.update { it.copy(atIftar = v) } }
    }

    // ---- Makruh times today.
    GlassCard(Modifier.fillMaxWidth()) {
        Text("⛔ " + stringResource(R.string.px_makruh), style = MaterialTheme.typography.titleMedium)
        val now = LocalDateTime.now()
        Mosques.makruh(times).forEach { (a, b) ->
            val inside = !now.isBefore(a) && now.isBefore(b)
            Text(time(a) + " – " + time(b) + if (inside) "  · " + stringResource(R.string.px_makruh_now) else "",
                style = MaterialTheme.typography.bodyMedium, color = if (inside) ext.expense else MaterialTheme.colorScheme.onSurface)
        }
        Text(stringResource(R.string.px_makruh_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    // ---- This month and qaza.
    val ticks by viewModel.ticks.collectAsStateWithLifecycle()
    val done by viewModel.qazaDone.collectAsStateWithLifecycle()
    if (ticks.isNotEmpty()) {
        GlassCard(Modifier.fillMaxWidth()) {
            val monthDays = (1..today.dayOfMonth).map { today.withDayOfMonth(it) }
            val prayed = monthDays.sumOf { ticks[it].orEmpty().size }
            Text("📊 " + stringResource(R.string.px_month, f.number(prayed.toLong()), f.number((monthDays.size * 5).toLong())), style = MaterialTheme.typography.titleMedium)
            val left = Mosques.qazaLeft(ticks, done, today)
            val total = left.values.sum()
            Text(if (total == 0) stringResource(R.string.px_qaza_none) else stringResource(R.string.px_qaza_left, f.number(total.toLong())),
                style = MaterialTheme.typography.bodyMedium, color = if (total == 0) ext.income else MaterialTheme.colorScheme.onSurface)
            left.filterValues { it > 0 }.forEach { (p, n) ->
                val name = p.label()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(f.number(n.toLong()), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { viewModel.madeUp(p, name) }) { Text(stringResource(R.string.px_made_up)) }
                }
            }
            Text(stringResource(R.string.px_qaza_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        var walk by rememberSaveable { mutableStateOf(5) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.px_add_here)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.px_add_here_hint, c.place.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LiforaTextField(name, { name = it }, stringResource(R.string.px_mosque_name))
                    Text(stringResource(R.string.px_walk), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(listOf(0, 3, 5, 10, 15, 20).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, walk, { walk = it })
                }
            },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) { viewModel.addMosqueHere(name, walk); adding = false } }) { Text(stringResource(R.string.pr_slot_save)) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    editMosque?.let { id ->
        val m = c.mosques.firstOrNull { it.id == id } ?: return@let
        var name by rememberSaveable(id) { mutableStateOf(m.name) }
        AlertDialog(
            onDismissRequest = { editMosque = null },
            title = { Text(stringResource(R.string.px_edit_mosque)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.px_mosque_name))
                    Text(stringResource(R.string.px_tap_table), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { viewModel.saveMosque(m.copy(lat = c.place.lat, lng = c.place.lng)) }) { Text("📍 " + stringResource(R.string.px_here_now)) }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.saveMosque(m.copy(name = name.trim().ifBlank { m.name })); editMosque = null }) { Text(stringResource(R.string.pr_slot_save)) } },
            dismissButton = { TextButton(onClick = { editMosque = null }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    settingJumuah?.let { which ->
        val m = c.activeMosque
        val current = if (which == "jumuah") m?.jumuah ?: c.jumuah else m?.khutbah ?: c.khutbah
        val dhuhr = times[Prayer.DHUHR]?.toLocalTime() ?: java.time.LocalTime.of(13, 0)
        JumuahDialog(stringResource(if (which == "jumuah") R.string.px_set_jumuah else R.string.px_set_khutbah), current, dhuhr, onPick = { v ->
            viewModel.update { cfg ->
                val am = cfg.activeMosque
                when {
                    am != null && which == "jumuah" -> cfg.copy(mosques = cfg.mosques.map { o -> if (o.id == am.id) o.copy(jumuah = v) else o })
                    am != null -> cfg.copy(mosques = cfg.mosques.map { o -> if (o.id == am.id) o.copy(khutbah = v) else o })
                    which == "jumuah" -> cfg.copy(jumuah = v)
                    else -> cfg.copy(khutbah = v)
                }
            }
            settingJumuah = null
        }, onDismiss = { settingJumuah = null })
    }
}

/** A clock time for Jumu'ah or the khutbah ("" = none). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun JumuahDialog(title: String, current: String, around: java.time.LocalTime, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val start = com.lifora.core.model.prayer.PrayerEvents.clock(current) ?: around
    val state = androidx.compose.material3.rememberTimePickerState(start.hour, start.minute, false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { androidx.compose.material3.TimeInput(state) },
        confirmButton = { TextButton(onClick = { onPick("%02d:%02d".format(state.hour, state.minute)) }) { Text(stringResource(R.string.pr_slot_save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick("") }) { Text(stringResource(R.string.pr_rem_off)) }
                TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) }
            }
        },
    )
}

/** The exact address under the place's name, a way to name this spot, and the OpenStreetMap choice. */
@Composable
internal fun LocationExtras(c: PrayerConfig, viewModel: PrayerViewModel) {
    val context = LocalContext.current
    var naming by rememberSaveable { mutableStateOf(false) }
    var online by remember { mutableStateOf(com.lifora.core.data.reminders.PrayerLocation.onlineAllowed(context)) }
    if (c.address.isNotBlank() && c.address != c.place.name) {
        Text("📍 " + c.address, style = MaterialTheme.typography.bodyMedium)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { naming = true }) { Text("✏️ " + stringResource(R.string.px_name_spot)) }
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.px_osm), style = MaterialTheme.typography.labelLarge)
        InfoTip(stringResource(R.string.px_osm), stringResource(R.string.px_osm_info))
        Switch(online, { on -> online = on; viewModel.setOnlineNames(context, on) })
    }
    if (naming) {
        var name by rememberSaveable { mutableStateOf(c.place.name) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.px_name_spot)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.px_name_spot_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LiforaTextField(name, { name = it }, stringResource(R.string.px_spot_name))
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.nameThisSpot(name); naming = false }) { Text(stringResource(R.string.pr_slot_save)) } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
}

@Suppress("unused")
private fun Mosque.hasPlace() = lat != null && lng != null
