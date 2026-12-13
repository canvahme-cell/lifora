package com.lifora.feature.prayer

import com.lifora.core.designsystem.component.ActionIcon

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.lifora.core.data.reminders.PhoneMode
import com.lifora.core.data.reminders.PrayerConfig
import com.lifora.core.data.reminders.PrayerSettings
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.prayer.CalcMethod
import com.lifora.core.model.prayer.Madhab
import com.lifora.core.model.prayer.Place
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.PrayerTimes
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@Serializable data object PrayerRoute

fun NavGraphBuilder.prayerScreen(onBack: () -> Unit) {
    composable<PrayerRoute> { PrayerScreen(onBack) }
}

@HiltViewModel
class PrayerViewModel @Inject constructor(
    private val settings: PrayerSettings,
    private val reminders: ReminderScheduler,
    private val log: com.lifora.core.data.records.DailyLogRepository,
) : ViewModel() {
    /** Today's ticked prayers (name → record) and the run of complete days. */
    val today = log.prayersOn(LocalDate.now()).stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())
    val streak = log.prayerStreak.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, 0)
    fun toggle(p: Prayer, title: String) = viewModelScope.launch {
        val had = today.value[p.name]
        if (had != null) log.unlog(had.id) else {
            log.prayed(p.name, "🕌 $title")
            com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DONE, R.string.fb_prayed, title)
        }
    }
    val config = settings.config
    fun update(block: (PrayerConfig) -> PrayerConfig) {
        settings.update(block)
        viewModelScope.launch { runCatching { reminders.reschedule() } }
    }

    /** "" idle, "…" reading GPS, "!" could not get a location. */
    val locating = kotlinx.coroutines.flow.MutableStateFlow("")

    /** Reads the location now (button) or when it is old (opening the screen). */
    fun locate(force: Boolean) = viewModelScope.launch {
        if (force) locating.value = "…"
        val changed = runCatching { settings.refreshLocation(force) }.getOrDefault(false)
        if (force) locating.value = if (settings.config.value.locatedAt > System.currentTimeMillis() - 60_000) "" else "!"
        if (changed) runCatching { reminders.reschedule() }
    }
    fun times(date: LocalDate) = settings.times(date)
    /** The prayers ticked on [date], and how many on each day. */
    fun prayedOn(date: LocalDate) = log.prayersOn(date)
    val prayedPerDay = log.prayedPerDay.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The phone-mode windows of [date] (for the day's timeline). */
    fun modeWindows(date: LocalDate) = settings.modeWindows(date, date)

    /** Prayers ticked per day and make-up prayers logged: for the qaza count and the month's figures. */
    val ticks = log.prayerTicks.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())
    val tarawih = log.tarawih.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())
    fun toggleTarawih(day: LocalDate, title: String) = viewModelScope.launch { log.toggleTarawih(day, title) }
    val qazaDone = log.qazaDone.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())
    fun madeUp(p: Prayer, title: String) = viewModelScope.launch {
        log.qaza(p.name, "🕌 $title")
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DONE, R.string.fb_qaza, title)
    }

    /** Adds the place the phone is at now as a mosque (its times start as the main table's). */
    fun addMosqueHere(name: String, walk: Int) {
        val c = settings.config.value
        val m = com.lifora.core.model.prayer.Mosque(com.lifora.core.common.Ids.newId(System.currentTimeMillis()), name.trim(), c.place.lat, c.place.lng, walkMinutes = walk)
        update { it.copy(mosques = it.mosques + m, mosqueId = m.id) }
    }
    fun saveMosque(m: com.lifora.core.model.prayer.Mosque) = update { it.copy(mosques = it.mosques.map { o -> if (o.id == m.id) m else o }) }
    fun deleteMosque(id: String) = update { it.copy(mosques = it.mosques.filter { m -> m.id != id }, mosqueId = it.mosqueId.takeIf { m -> m != id }) }
    fun nameThisSpot(name: String) {
        settings.nameThisSpot(name)
        viewModelScope.launch { runCatching { reminders.reschedule() } }
    }
    fun setOnlineNames(context: android.content.Context, on: Boolean) = viewModelScope.launch {
        com.lifora.core.data.reminders.PrayerLocation.setOnlineAllowed(context, on)
        runCatching { settings.refreshName() }
    }
}

@Composable
internal fun Prayer.label(): String = stringResource(
    when (this) {
        Prayer.FAJR -> R.string.pr_fajr
        Prayer.SUNRISE -> R.string.pr_sunrise
        Prayer.DHUHR -> R.string.pr_dhuhr
        Prayer.ASR -> R.string.pr_asr
        Prayer.MAGHRIB -> R.string.pr_maghrib
        Prayer.ISHA -> R.string.pr_isha
    },
)

private val HIJRI_MONTHS_EN = listOf("Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani", "Jumada al-Ula", "Jumada al-Akhirah", "Rajab", "Shaban", "Ramadan", "Shawwal", "Dhul Qadah", "Dhul Hijjah")
private val HIJRI_MONTHS_BN = listOf("মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ")

@Composable
fun PrayerScreen(onBack: () -> Unit, viewModel: PrayerViewModel = hiltViewModel()) {
    val c by viewModel.config.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    var pickCity by rememberSaveable { mutableStateOf(false) }
    /** (prayer, true = azan / false = jamaat) being set. */
    var editing by remember { mutableStateOf<Pair<Prayer, Boolean>?>(null) }
    var locError by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val times = remember(c, today) { viewModel.times(today) }
    val tomorrow = remember(c, today) { viewModel.times(today.plusDays(1)) }
    val nowDt = LocalDateTime.now(zone)
    val next = times.entries.firstOrNull { it.key != Prayer.SUNRISE && it.value.isAfter(nowDt) } ?: tomorrow.entries.first { it.key == Prayer.FAJR }
    val (hd, hm, hy) = PrayerTimes.hijri(today, c.hijriOffset)
    val bangla = stringResource(R.string.pr_lang) == "bn"
    val hijri = "${f.number(hd.toLong())} ${(if (bangla) HIJRI_MONTHS_BN else HIJRI_MONTHS_EN)[hm - 1]} ${f.number(hy.toLong())}"
    val locating by viewModel.locating.collectAsStateWithLifecycle()
    val locPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) viewModel.locate(true) else locError = true
    }
    // Automatic location: refreshed when the screen opens if it is a few hours old.
    LaunchedEffect(Unit) { viewModel.locate(false) }
    val nm = context.getSystemService(NotificationManager::class.java)
    fun time(t: LocalDateTime) = f.pattern(t.atZone(zone).toInstant().toEpochMilli(), "h:mm a")

    val logged by viewModel.today.collectAsStateWithLifecycle()
    val streak by viewModel.streak.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        LiforaTopBar(stringResource(R.string.pr_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Tick the prayers you prayed today; a full day keeps the streak going.
            com.lifora.core.designsystem.component.GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pr_log_title, f.number(logged.size.toLong())), style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Prayer.entries.filter { it != Prayer.SUNRISE }.forEach { p ->
                        val name = p.label()
                        androidx.compose.material3.FilterChip(p.name in logged, { viewModel.toggle(p, name) }, label = { Text(name) })
                    }
                }
                if (streak > 0) Text(stringResource(R.string.pr_streak, f.number(streak.toLong())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF6366F1)))).padding(20.dp),
            ) {
                Column {
                    Text(hijri + " · " + c.place.name, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.pr_next, next.key.label()), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    val left = Duration.between(nowDt, next.value).toMinutes().coerceAtLeast(0)
                    Text(
                        time(next.value) + " · " + stringResource(R.string.pr_in, f.number(left / 60), f.number(left % 60)),
                        color = Color.White, style = MaterialTheme.typography.displaySmall,
                    )
                    if (hm == 9) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.pr_sehri_iftar, time(tomorrow.getValue(Prayer.FAJR)), time(times.getValue(Prayer.MAGHRIB))),
                            color = Color.White, style = MaterialTheme.typography.bodyMedium,
                        )
                        // Ramadan: how long to Iftar (in the day) or to the end of Sehri (at night).
                        val iftar = times.getValue(Prayer.MAGHRIB)
                        val sehriEnd = if (nowDt.isBefore(times.getValue(Prayer.FAJR))) times.getValue(Prayer.FAJR) else tomorrow.getValue(Prayer.FAJR)
                        val toIftar = nowDt.isAfter(times.getValue(Prayer.FAJR)) && nowDt.isBefore(iftar)
                        val mins = Duration.between(nowDt, if (toIftar) iftar else sehriEnd).toMinutes().coerceAtLeast(0)
                        Text(
                            "🌙 " + stringResource(if (toIftar) R.string.pr_to_iftar else R.string.pr_to_sehri, f.number(mins / 60), f.number(mins % 60)),
                            color = Color(0xFFFDE68A), style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
            // The day on a timeline: each prayer's start, azan, time to leave and jamaat, and the quiet-phone window.
            var railDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
            val day = LocalDate.ofEpochDay(railDay)
            val perDay by viewModel.prayedPerDay.collectAsStateWithLifecycle()
            val dayLogged by remember(day) { viewModel.prayedOn(day) }.collectAsStateWithLifecycle(emptyMap())
            GlassCard(Modifier.fillMaxWidth()) {
                // A dot under days with prayers ticked.
                com.lifora.core.ui.WeekStrip(day, perDay, { railDay = it.toEpochDay() })
                com.lifora.core.ui.TimelineRail(prayerRail(day, c, viewModel, dayLogged.keys, today, now, ::time), Modifier.padding(top = 8.dp), now = now)
            }
            // One compact table: when each prayer time starts, its azan and jamaat (tap a cell to set your mosque's times).
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    Text("", Modifier.weight(1.3f))
                    listOf(R.string.pr_col_start, R.string.pr_col_azan, R.string.pr_col_jamaat).forEach {
                        Text(stringResource(it), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(40.dp))
                }
                times.forEach { (p, t) ->
                    val isNext = p == next.key
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.label(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1.3f), color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(time(t), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        if (p != Prayer.SUNRISE) {
                            val az = com.lifora.core.model.prayer.PrayerEvents.at(t, c.azan[p].orEmpty())
                            val ja = com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, today))
                            Text(az?.let { time(it) } ?: "—", Modifier.weight(1f).clickable { editing = p to true }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            Text(ja?.let { time(it) } ?: "—", Modifier.weight(1f).clickable { editing = p to false }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            val on = p in c.notify
                            ActionIcon(if (on) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff, stringResource(R.string.pr_notify, p.label()), { viewModel.update { cfg -> cfg.copy(notify = if (on) cfg.notify - p else cfg.notify + p) } }, Modifier.width(40.dp), tint = if (on && c.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Spacer(Modifier.weight(2f)); Spacer(Modifier.width(40.dp))
                        }
                    }
                }
                Text(stringResource(R.string.pr_sehri_line, time(times.getValue(Prayer.FAJR)), time(times.getValue(Prayer.MAGHRIB))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (hm == 9) RamadanCard(viewModel, today, hd)
            // Which way to face.
            QiblaCard(c.place.lat, c.place.lng, c.place.name)
            TasbihCard()
            // Which mosque's times are used, Friday, leaving on time, Ramadan, makruh times and qaza.
            PrayerExtras(c, viewModel, times, tomorrow, today, ::time)
            // Three moments, each with its own way to ring.
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pr_rem_title), style = MaterialTheme.typography.titleMedium)
                @Composable
                fun MomentRow(label: Int, value: String, set: (String) -> Unit) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    ChipSelector(
                        listOf(
                            ChipOption("", stringResource(R.string.pr_rem_off)), ChipOption("SILENT", stringResource(R.string.pr_rem_silent)),
                            ChipOption("SOUND", stringResource(R.string.pr_rem_sound)), ChipOption("ALARM", stringResource(R.string.pr_rem_alarm)),
                        ),
                        value, { set(it) },
                    )
                }
                MomentRow(R.string.pr_rem_start, c.atStart) { v -> viewModel.update { it.copy(atStart = v, enabled = it.enabled || v.isNotEmpty()) } }
                MomentRow(R.string.pr_rem_azan, c.atAzan) { v -> viewModel.update { it.copy(atAzan = v, enabled = it.enabled || v.isNotEmpty()) } }
                MomentRow(R.string.pr_rem_jamaat, c.beforeJamaat) { v -> viewModel.update { it.copy(beforeJamaat = v, enabled = it.enabled || v.isNotEmpty()) } }
                if (c.beforeJamaat.isNotEmpty()) {
                    ChipSelector(listOf(5, 10, 15, 20).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.jamaatBefore, { v -> viewModel.update { it.copy(jamaatBefore = v) } })
                }
                Text(stringResource(R.string.pr_rem_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Nothing else rings during the jamaat.
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🤫 " + stringResource(R.string.pr_hold_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.pr_hold_desc, f.number(c.holdBefore.toLong()), f.number(c.holdAfter.toLong())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(c.holdForJamaat, { on -> viewModel.update { it.copy(holdForJamaat = on) } })
                }
                if (c.holdForJamaat) {
                    Text(stringResource(R.string.pr_hold_before), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    ChipSelector(listOf(0, 5, 10).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.holdBefore, { v -> viewModel.update { it.copy(holdBefore = v) } })
                    Text(stringResource(R.string.pr_hold_after), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(listOf(10, 15, 20, 30).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.holdAfter, { v -> viewModel.update { it.copy(holdAfter = v) } })
                }
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.pr_alerts), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.pr_alerts_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(c.enabled, { v -> viewModel.update { it.copy(enabled = v) } })
                }
            }
            PickerRow(stringResource(R.string.pr_location), (if (c.autoLocation) "📍 " else "") + c.place.name, Icons.Outlined.LocationOn, { pickCity = true })
            if (c.autoLocation && c.locatedAt > 0) Text(
                stringResource(R.string.pr_loc_auto, f.dateTime(c.locatedAt), f.number(c.accuracyM.toLong())) + "  (" + "%.4f, %.4f".format(c.place.lat, c.place.lng) + ")",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    locError = false
                    locPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, enabled = locating != "…") {
                    Icon(Icons.Outlined.MyLocation, null)
                    Spacer(Modifier.padding(4.dp))
                    Text(stringResource(if (locating == "…") R.string.pr_locating else R.string.pr_use_location))
                }
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.pr_auto), style = MaterialTheme.typography.labelLarge)
                Switch(c.autoLocation, { on -> if (on) locPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) else viewModel.update { it.copy(autoLocation = false) } })
            }
            if (locError || locating == "!") Text(stringResource(R.string.pr_loc_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            LocationExtras(c, viewModel)
            Text(stringResource(R.string.pr_method), style = MaterialTheme.typography.labelLarge)
            ChipSelector(
                listOf(
                    ChipOption(CalcMethod.KARACHI, stringResource(R.string.pr_m_karachi)), ChipOption(CalcMethod.MWL, "MWL"),
                    ChipOption(CalcMethod.ISNA, "ISNA"), ChipOption(CalcMethod.EGYPT, stringResource(R.string.pr_m_egypt)), ChipOption(CalcMethod.MAKKAH, stringResource(R.string.pr_m_makkah)),
                ),
                c.method, { m -> viewModel.update { it.copy(method = m) } },
            )
            Text(stringResource(R.string.pr_madhab), style = MaterialTheme.typography.labelLarge)
            ChipSelector(listOf(ChipOption(Madhab.HANAFI, stringResource(R.string.pr_hanafi)), ChipOption(Madhab.SHAFI, stringResource(R.string.pr_shafi))), c.madhab, { m -> viewModel.update { it.copy(madhab = m) } })
            Text(stringResource(R.string.pr_hijri_adjust), style = MaterialTheme.typography.labelLarge)
            ChipSelector((-2..2).map { ChipOption(it, (if (it > 0) "+" else "") + f.number(it.toLong())) }, c.hijriOffset, { v -> viewModel.update { it.copy(hijriOffset = v) } })
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pr_phone_mode), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pr_phone_mode_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                ChipSelector(
                    listOf(
                        ChipOption(PhoneMode.OFF, stringResource(R.string.pr_mode_off)), ChipOption(PhoneMode.VIBRATE, stringResource(R.string.pr_mode_vibrate)),
                        ChipOption(PhoneMode.SILENT, stringResource(R.string.pr_mode_silent)), ChipOption(PhoneMode.DND, stringResource(R.string.pr_mode_dnd)),
                    ),
                    c.mode, { m -> viewModel.update { it.copy(mode = m, enabled = it.enabled || m != PhoneMode.OFF) } },
                )
                if (c.mode != PhoneMode.OFF) {
                    // Quiet around the jamaat: from some minutes before it to some minutes after.
                    Text(stringResource(R.string.pr_mode_before), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(listOf(5, 10, 15, 20, 30).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.modeBefore, { v -> viewModel.update { it.copy(modeBefore = v) } })
                    Text(stringResource(R.string.pr_mode_after), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(listOf(10, 15, 20, 30, 45).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.modeAfter, { v -> viewModel.update { it.copy(modeAfter = v) } })
                    Text(stringResource(R.string.pr_mode_fallback), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(listOf(10, 15, 20, 30, 45).map { ChipOption(it, stringResource(R.string.pr_minutes, f.number(it.toLong()))) }, c.modeMinutes, { v -> viewModel.update { it.copy(modeMinutes = v) } })
                    if ((c.mode == PhoneMode.SILENT || c.mode == PhoneMode.DND) && nm?.isNotificationPolicyAccessGranted != true) {
                        Text(stringResource(R.string.pr_need_access), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
                            Text(stringResource(R.string.pr_grant))
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    editing?.let { (p, isAzan) ->
        val mosque = c.activeMosque
        val current = (if (isAzan) c.azan[p] else mosque?.jamaat?.get(p.name)?.takeIf { it.isNotBlank() } ?: c.jamaat[p]).orEmpty()
        // Where the fixed-time picker starts: the time this setting gives today, else the prayer's start.
        val start = times[p]
        val shown = start?.let { com.lifora.core.model.prayer.PrayerEvents.at(it, current) ?: it }?.toLocalTime()
        PrayerSlotDialog(
            title = stringResource(if (isAzan) R.string.pr_set_azan else R.string.pr_set_jamaat, p.label()),
            current = current,
            startAt = shown ?: java.time.LocalTime.of(13, 30),
            onPick = { v ->
                viewModel.update { cfg ->
                    when {
                        isAzan -> cfg.copy(azan = cfg.azan + (p to v))
                        mosque != null -> cfg.copy(mosques = cfg.mosques.map { m -> if (m.id == mosque.id) m.copy(jamaat = m.jamaat + (p.name to v)) else m })
                        else -> cfg.copy(jamaat = cfg.jamaat + (p to v))
                    }
                }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (pickCity) {
        PickerSheet(
            stringResource(R.string.pr_location),
            PrayerTimes.CITIES.map { PickItem(it.name, it.name) },
            c.place.name, { name -> PrayerTimes.CITIES.firstOrNull { it.name == name }?.let { p -> viewModel.update { it.copy(place = p, autoLocation = false) } } }, { pickCity = false },
        )
    }
}

/** Azan / jamaat time: minutes after the time starts, a fixed clock time (e.g. the mosque's Dhuhr jamaat at 1:30), or none. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PrayerSlotDialog(title: String, current: String, startAt: java.time.LocalTime, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    var fixed by remember { mutableStateOf(current.contains(':')) }
    // "+30" means 30 minutes after the start, not 30 o'clock: only a real "13:30" is read as a time.
    val clock = com.lifora.core.model.prayer.PrayerEvents.clock(current)
    val initial = clock ?: startAt
    // Our own hour / minute boxes: clearing the minutes keeps the cursor there (the platform input jumped to the hour).
    var picked by remember { mutableStateOf(java.time.LocalTime.of(initial.hour.coerceIn(0, 23), initial.minute.coerceIn(0, 59))) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipSelector(listOf(ChipOption(false, stringResource(R.string.pr_slot_after)), ChipOption(true, stringResource(R.string.pr_slot_fixed))), fixed, { fixed = it })
                if (fixed) {
                    // The smart clock opens from here (12-hour dial, ready times, or say the time).
                    com.lifora.core.ui.TimeField(title, "%02d:%02d".format(picked.hour, picked.minute), { v -> runCatching { java.time.LocalTime.parse(v) }.getOrNull()?.let { picked = it } })
                } else {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 5, 10, 15, 20, 30, 45, 60).forEach { m ->
                            androidx.compose.material3.FilterChip(
                                selected = current == "+$m", onClick = { onPick("+$m") },
                                label = { Text(stringResource(R.string.pr_minutes_after, f.number(m.toLong()))) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (fixed) TextButton(onClick = { onPick("%02d:%02d".format(picked.hour, picked.minute)) }) { Text(stringResource(R.string.pr_slot_save)) }
        },
        dismissButton = { TextButton(onClick = { onPick("") }) { Text(stringResource(R.string.pr_slot_none)) } },
    )
}

/** Ramadan: tick tarawih each night; the month so far as dots (one per day of Ramadan up to today). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RamadanCard(vm: PrayerViewModel, today: LocalDate, ramadanDay: Int) {
    val f = LocalAppFormatter.current
    val nights by vm.tarawih.collectAsStateWithLifecycle()
    val first = today.minusDays((ramadanDay - 1).toLong())
    val days = (0 until ramadanDay).map { first.plusDays(it.toLong()) }
    val done = days.count { it in nights }
    val title = stringResource(R.string.pr_tarawih)
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🌙 " + title, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.pr_tarawih_count, f.number(done.toLong()), f.number(days.size.toLong())), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.FilterChip(today in nights, { vm.toggleTarawih(today, "🌙 $title") }, label = { Text(stringResource(R.string.pr_tarawih_tonight)) })
        }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
            days.forEachIndexed { i, d ->
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                        .background(if (d in nights) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .clickable { vm.toggleTarawih(d, "🌙 $title") },
                    contentAlignment = Alignment.Center,
                ) { Text(f.number((i + 1).toLong()), style = MaterialTheme.typography.labelSmall, color = if (d in nights) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

/** A day's prayer moments for the timeline rail; today's prayers you ticked show as done. */
@Composable
private fun prayerRail(
    day: LocalDate, c: com.lifora.core.data.reminders.PrayerConfig, vm: PrayerViewModel, logged: Set<String>, today: LocalDate, now: Long,
    time: (LocalDateTime) -> String,
): List<com.lifora.core.ui.RailEntry> {
    val zone = ZoneId.systemDefault()
    fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    data class M(val at: LocalDateTime, val title: String, val emoji: String, val prayer: Prayer?, val main: Boolean, val sub: String = "")
    val list = ArrayList<M>()
    val azanWord = stringResource(R.string.pr_col_azan)
    val jamaatWord = stringResource(R.string.pr_col_jamaat)
    val leaveWord = stringResource(R.string.pr_rail_leave)
    val quietWord = stringResource(R.string.pr_phone_mode)
    remember(c, day) { vm.times(day) }.forEach { (p, t) ->
        val name = p.label()
        list += M(t, name, if (p == Prayer.SUNRISE) "🌅" else "🕌", p.takeIf { it != Prayer.SUNRISE }, p != Prayer.SUNRISE)
        if (p == Prayer.SUNRISE) return@forEach
        com.lifora.core.model.prayer.PrayerEvents.at(t, c.azan[p].orEmpty())?.let { list += M(it, "$name · $azanWord", "📢", null, false) }
        com.lifora.core.model.prayer.PrayerEvents.at(t, c.jamaatSlot(p, day))?.let { j ->
            if (c.walk > 0) list += M(j.minusMinutes(c.walk + 5L), "$name · $leaveWord", "🚶", null, false)
            list += M(j, "$name · $jamaatWord", "🤲", null, false, c.activeMosque?.name.orEmpty())
        }
    }
    if (c.enabled && c.mode != com.lifora.core.data.reminders.PhoneMode.OFF) remember(c, day) { vm.modeWindows(day) }.forEach { w ->
        list += M(w.start, quietWord, "🔕", null, false, time(w.start) + " – " + time(w.end))
    }
    val sorted = list.sortedBy { it.at }
    val isToday = day == today
    // Today: next / coming / prayed / missed; earlier days: prayed or missed from what was ticked; later days: coming.
    val statuses = when {
        isToday -> com.lifora.core.model.agenda.RailMath.statuses(sorted.map { m -> com.lifora.core.model.agenda.RailInput(ms(m.at), done = m.prayer?.name in logged, info = !m.main) }, now)
        day.isBefore(today) -> sorted.map { m ->
            when {
                !m.main -> com.lifora.core.model.agenda.RailStatus.INFO
                m.prayer?.name in logged -> com.lifora.core.model.agenda.RailStatus.DONE
                m.prayer == null -> com.lifora.core.model.agenda.RailStatus.INFO
                else -> com.lifora.core.model.agenda.RailStatus.MISSED
            }
        }
        else -> sorted.map { m -> if (!m.main) com.lifora.core.model.agenda.RailStatus.INFO else com.lifora.core.model.agenda.RailStatus.UPCOMING }
    }
    return sorted.mapIndexed { i, m ->
        com.lifora.core.ui.RailEntry("${m.title}${ms(m.at)}", ms(m.at), time(m.at), m.title, m.sub, statuses[i], m.emoji)
    }
}
