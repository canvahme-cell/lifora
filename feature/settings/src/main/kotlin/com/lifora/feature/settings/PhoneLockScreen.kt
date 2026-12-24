package com.lifora.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.lifora.core.data.lock.PhoneLock
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.smart.LockTime
import com.lifora.core.model.smart.PhoneLockPlan
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SmartTimeDialog
import com.lifora.core.ui.time12
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import com.lifora.core.ui.R as UiR

private val MINUTES = listOf(10, 20, 30, 45, 60, 90)

/** The minutes dial: by five up to an hour, then by a quarter of an hour, up to twelve hours. */
internal fun lockStep(m: Int, up: Boolean): Int {
    val step = if ((if (up) m else m - 1) < 60) 5 else 15
    return (if (up) m + step else m - step).coerceIn(5, 12 * 60)
}

/** Settings → Phone lock: a timer that locks the phone when it runs out, and times at which it locks by itself. */
@Composable
fun PhoneLockScreen(onBack: () -> Unit, onOpenAccessibility: () -> Unit) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val plan = PhoneLock.flow(context).collectAsState().value ?: PhoneLockPlan()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val ready = remember(tick) { PhoneLock.ready(context) }
    val exact = remember(tick) { NotificationCenter.canExact(context) }
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.lk_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!PhoneLock.supported) {
                GlassCard(Modifier.fillMaxWidth()) { Text(stringResource(R.string.lk_old), style = MaterialTheme.typography.bodyMedium) }
                return@Column
            }
            if (!ready) GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text(stringResource(R.string.lk_need), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.lk_need_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GradientButton(stringResource(R.string.lk_turn_on), onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
            if (!exact) GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.lk_exact), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text(stringResource(R.string.lk_allow)) }
            }

            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val timer = plan.timerAt
                    if (timer != null) Running(plan, timer) else {
                        Text(stringResource(R.string.lk_after), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Round(Icons.Outlined.Remove, stringResource(R.string.lk_less)) { minutes = lockStep(minutes, false) }
                            Column(Modifier.size(width = 130.dp, height = 88.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text(f.number(minutes.toLong()), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(stringResource(R.string.lk_minutes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Round(Icons.Outlined.Add, stringResource(R.string.lk_more)) { minutes = lockStep(minutes, true) }
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))) {
                            MINUTES.forEach { m ->
                                val chosen = m == minutes
                                Box(
                                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = if (chosen) 1f else 0f)).clickable { minutes = m }.heightIn(min = 48.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text(f.number(m.toLong()), style = MaterialTheme.typography.titleMedium, color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary) }
                            }
                        }
                        GradientButton(stringResource(R.string.lk_start), icon = Icons.Outlined.LockClock, enabled = ready, modifier = Modifier.fillMaxWidth(), onClick = { PhoneLock.change(context) { it.start(System.currentTimeMillis(), minutes) } })
                    }
                }
            }

            SectionHeader(stringResource(R.string.lk_times))
            fun save(list: List<LockTime>) = PhoneLock.change(context) { it.withTimes(list, System.currentTimeMillis()) }
            plan.times.forEach { t ->
                TimeCard(t, onTime = { editing = t.id }, onChange = { n -> save(plan.times.map { if (it.id == t.id) n else it }) }, onRemove = { save(plan.times - t) })
            }
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(18.dp), enabled = ready) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Text(stringResource(R.string.lk_add), Modifier.padding(start = 8.dp))
            }
            Text(stringResource(R.string.lk_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ready) TextButton(onClick = { PhoneLock.lock(context) {} }) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp))
                Text(stringResource(R.string.lk_try), Modifier.padding(start = 8.dp))
            }
            if (picking) SmartTimeDialog(stringResource(R.string.lk_add), LocalTime.of(23, 0), onPick = { p ->
                save(plan.times + LockTime(java.util.UUID.randomUUID().toString(), "%02d:%02d".format(java.util.Locale.ROOT, p.hour, p.minute))); picking = false
            }, onDismiss = { picking = false })
            plan.times.firstOrNull { it.id == editing }?.let { t ->
                SmartTimeDialog(stringResource(R.string.lk_times), LocalTime.parse(t.at), onPick = { p ->
                    save(plan.times.map { if (it.id == t.id) it.copy(at = "%02d:%02d".format(java.util.Locale.ROOT, p.hour, p.minute)) else it }); editing = null
                }, onDismiss = { editing = null })
            }
        }
    }
}

/** The running timer: a ring that empties, what is left, and the two things one may want then. */
@Composable
private fun Running(plan: PhoneLockPlan, at: Long) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val left = (at - now).coerceAtLeast(0)
    val share = (left.toFloat() / (at - plan.timerFrom).coerceAtLeast(1)).coerceIn(0f, 1f)
    val colors = LiforaThemeExtras.colors.accentGradient
    val track = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    Box(Modifier.size(196.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val w = 14.dp.toPx()
            val s = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
            drawArc(Brush.linearGradient(colors), -90f, 360f * share, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.LockClock, null, tint = MaterialTheme.colorScheme.primary)
            val sec = (left + 999) / 1000
            Text(f.digits(if (sec >= 3600) "%d:%02d:%02d".format(java.util.Locale.ROOT, sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(java.util.Locale.ROOT, sec / 60, sec % 60)), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.lk_at, f.time12(java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime())), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val n = PhoneLockPlan.Next(at, true)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { PhoneLock.change(context) { it.done(n) } }, Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(18.dp)) { Text(stringResource(R.string.lk_cancel)) }
        GradientButton(stringResource(R.string.lk_ten), modifier = Modifier.weight(1f), onClick = { PhoneLock.change(context) { it.later(n, System.currentTimeMillis(), 10) } })
    }
}

@Composable
private fun Round(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }

/** One time of day: tap the time to change it, the days to choose them (none chosen = every day). */
@Composable
private fun TimeCard(t: LockTime, onTime: () -> Unit, onChange: (LockTime) -> Unit, onRemove: () -> Unit) {
    val f = LocalAppFormatter.current
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onTime)) {
                Text(f.time12(LocalTime.parse(t.at)), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (t.on) 1f else 0.45f))
                if (t.days.isEmpty()) Text(stringResource(R.string.lk_every_day), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ActionIcon(Icons.Outlined.DeleteOutline, stringResource(UiR.string.action_delete), onRemove)
            Switch(t.on, { onChange(t.copy(on = it)) })
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            // The week starts on Saturday, as in the rest of the app.
            (0L..6L).map { DayOfWeek.SATURDAY.plus(it) }.forEach { d ->
                val on = d.value in t.days
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = if (on) 1f else 0.08f))
                        .clickable { onChange(t.copy(days = (if (on) t.days - d.value else t.days + d.value).takeIf { it.size < 7 }.orEmpty())) }
                        .semantics { contentDescription = d.getDisplayName(TextStyle.FULL, f.locale) },
                    contentAlignment = Alignment.Center,
                ) {
                    // "বৃহস্পতি" is too long for its circle.
                    Text(if (f.isBangla) d.getDisplayName(TextStyle.SHORT, f.locale).removeSuffix("স্পতি") else d.getDisplayName(TextStyle.NARROW, f.locale), style = if (f.isBangla) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}
