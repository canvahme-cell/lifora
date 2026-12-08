package com.lifora.feature.settings

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessAlarm
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyType
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import java.time.LocalTime
import com.lifora.core.ui.R as UiR

/**
 * Settings → Notifications: one place for every reminder and alert. Shows what Android allows (with buttons to fix it),
 * one switch for all, quiet hours, a switch and time per kind, and a test.
 */
@Composable
fun NotificationSettingsScreen(onBack: () -> Unit, onChanged: () -> Unit = {}) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // Re-read when coming back from Android's settings screens.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val p = remember(tick) { NotificationCenter.prefs(context) }
    val canPost = remember(tick) { NotificationCenter.canPost(context) }
    val canExact = remember(tick) { NotificationCenter.canExact(context) }
    val canDnd = remember(tick) { NotificationCenter.canDnd(context) }
    val unrestricted = remember(tick) { NotificationCenter.unrestricted(context) }
    val canFull = remember(tick) { NotificationCenter.canFullScreen(context) }
    val canOverlay = remember(tick) { NotificationCenter.canOverlay(context) }
    var tested by remember { mutableStateOf<Boolean?>(null) }
    fun changed() { tick++; onChanged() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    // The smart clock (12-hour, ready times, say or write the time).
    var picking by remember { mutableStateOf<Pair<LocalTime, (LocalTime) -> Unit>?>(null) }
    fun pickTime(t: LocalTime, set: (LocalTime) -> Unit) { picking = t to set }
    picking?.let { (t, set) ->
        com.lifora.core.ui.SmartTimeDialog(
            androidx.compose.ui.res.stringResource(com.lifora.core.ui.R.string.st_choose), t,
            onPick = { v -> set(v); changed(); picking = null }, onDismiss = { picking = null },
        )
    }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.nf_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            // ---------------------------------------------------- What Android allows
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.nf_phone), Modifier.weight(1f))
                InfoTip(stringResource(R.string.nf_phone), stringResource(R.string.nf_phone_info))
            }
            Group(0) {
                Status(Icons.Outlined.Notifications, stringResource(R.string.nf_s_post), canPost, stringResource(R.string.nf_allow)) {
                    if (Build.VERSION.SDK_INT >= 33 && !NotificationCenter.canPost(context)) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }
                Status(Icons.Outlined.AccessAlarm, stringResource(R.string.nf_s_exact), canExact, stringResource(R.string.nf_allow)) {
                    if (Build.VERSION.SDK_INT >= 31) open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)))
                }
                Status(Icons.Outlined.BatteryChargingFull, stringResource(R.string.nf_s_battery), unrestricted, stringResource(R.string.nf_allow)) {
                    open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName)))
                }
                Status(Icons.Outlined.DoNotDisturbOn, stringResource(R.string.nf_s_dnd), canDnd, stringResource(R.string.nf_allow)) {
                    open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
                Status(Icons.Outlined.AccessAlarm, stringResource(R.string.nf_s_full), canFull, stringResource(R.string.nf_allow)) {
                    if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + context.packageName)))
                }
            }

            // ---------------------------------------------------- One switch, quiet hours, test
            SectionHeader(stringResource(R.string.nf_all))
            Group(1) {
                SwitchRow(Icons.Outlined.NotificationsActive, G_BLUE, stringResource(R.string.nf_master), stringResource(R.string.nf_master_desc), p.master, {
                    NotificationCenter.setMaster(context, it); changed()
                })
                SwitchRow(Icons.Outlined.Bedtime, G_VIOLET, stringResource(R.string.nf_quiet), stringResource(R.string.nf_quiet_desc, p.quietFrom.toString(), p.quietTo.toString()), p.quiet, {
                    NotificationCenter.setQuiet(context, it, p.quietFrom, p.quietTo, p.prayerMedicineInQuiet); changed()
                }, enabled = p.master)
                AnimatedVisibility(p.quiet && p.master) {
                    Column {
                        ValueRow(Icons.Outlined.Bedtime, G_SLATE, stringResource(R.string.nf_quiet_from), p.quietFrom.toString()) {
                            pickTime(p.quietFrom) { NotificationCenter.setQuiet(context, true, it, p.quietTo, p.prayerMedicineInQuiet) }
                        }
                        ValueRow(Icons.Outlined.WbSunny, G_SLATE, stringResource(R.string.nf_quiet_to), p.quietTo.toString()) {
                            pickTime(p.quietTo) { NotificationCenter.setQuiet(context, true, p.quietFrom, it, p.prayerMedicineInQuiet) }
                        }
                        SwitchRow(Icons.Outlined.Mosque, G_GREEN, stringResource(R.string.nf_quiet_pm), null, p.prayerMedicineInQuiet, {
                            NotificationCenter.setQuiet(context, true, p.quietFrom, p.quietTo, it); changed()
                        })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (tested) {
                            null -> stringResource(R.string.nf_test_hint)
                            true -> stringResource(R.string.nf_test_sent)
                            false -> stringResource(R.string.nf_test_blocked)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (tested == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { tested = NotificationCenter.test(context) }) { Text(stringResource(R.string.nf_test)) }
                }
            }

            // ---------------------------------------------------- Each kind
            @Composable
            fun Kind(t: NotifyType, icon: ImageVector, colors: List<Color>, title: Int, desc: Int) = SwitchRow(
                icon, colors, stringResource(title), stringResource(desc), p.enabled(t),
                { NotificationCenter.setEnabled(context, t, it); changed() }, enabled = p.master,
            )

            // ---------------------------------------------------- Alarms and sounds
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.al_title), Modifier.weight(1f))
                InfoTip(stringResource(R.string.al_title), stringResource(R.string.al_info))
            }
            AlarmSettingsSection(tick, ::changed)

            // ---------------------------------------------------- Important reminders
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.nf_insist), Modifier.weight(1f))
                InfoTip(stringResource(R.string.nf_insist), stringResource(R.string.nf_insist_info))
            }
            Group(6) {
                ValueRow(Icons.Outlined.AccessAlarm, G_PINK, stringResource(R.string.nf_insist_every), stringResource(R.string.nf_minutes, p.insistEvery)) {
                    val next = listOf(2, 5, 10, 15).let { l -> l[(l.indexOf(p.insistEvery) + 1) % l.size] }
                    NotificationCenter.setInsist(context, next, p.insistFor); changed()
                }
                ValueRow(Icons.Outlined.AccessAlarm, G_VIOLET, stringResource(R.string.nf_insist_for), stringResource(R.string.nf_minutes, p.insistFor)) {
                    val next = listOf(15, 30, 60, 120).let { l -> l[(l.indexOf(p.insistFor) + 1) % l.size] }
                    NotificationCenter.setInsist(context, p.insistEvery, next); changed()
                }
                SwitchRow(
                    Icons.Outlined.NotificationsActive, G_BLUE, stringResource(R.string.nf_popup),
                    stringResource(if (canOverlay) R.string.nf_popup_desc else R.string.nf_popup_needs), p.popupOverApps && canOverlay, { on ->
                        if (on && !canOverlay) {
                            open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
                        }
                        NotificationCenter.setPopupOverApps(context, on); changed()
                    },
                )
            }

            SectionHeader(stringResource(R.string.nf_g_reminders))
            Group(2) {
                Kind(NotifyType.TASKS, Icons.Outlined.CheckCircle, G_BLUE, R.string.nf_tasks, R.string.nf_tasks_desc)
                Kind(NotifyType.MEDICINE, Icons.Outlined.Medication, G_PINK, R.string.nf_medicine, R.string.nf_medicine_desc)
                Kind(NotifyType.HABITS, Icons.Outlined.LocalFireDepartment, G_GREEN, R.string.nf_habits, R.string.nf_habits_desc)
                Kind(NotifyType.PRAYER, Icons.Outlined.Mosque, G_TEAL, R.string.nf_prayer, R.string.nf_prayer_desc)
                Kind(NotifyType.ISLAMIC, Icons.Outlined.Mosque, G_GREEN, R.string.nf_islamic, R.string.nf_islamic_desc)
            }
            SectionHeader(stringResource(R.string.nf_g_money))
            Group(3) {
                Kind(NotifyType.DUES_BILLS, Icons.Outlined.AccountBalanceWallet, G_AMBER, R.string.nf_dues, R.string.nf_dues_desc)
                Kind(NotifyType.BUDGETS, Icons.Outlined.PieChart, G_PINK, R.string.nf_budgets, R.string.nf_budgets_desc)
                Kind(NotifyType.INSIGHTS, Icons.Outlined.Insights, G_VIOLET, R.string.nf_insights, R.string.nf_insights_desc)
                Kind(NotifyType.AI_BUDGET, Icons.Outlined.AutoAwesome, G_VIOLET, R.string.nf_ai, R.string.nf_ai_desc)
            }
            SectionHeader(stringResource(R.string.nf_g_daily))
            Group(4) {
                Kind(NotifyType.BRIEFING, Icons.Outlined.WbSunny, G_AMBER, R.string.nf_briefing, R.string.nf_briefing_desc)
                var night by remember { mutableStateOf(com.lifora.core.data.reminders.BriefingWorker.nightOn(context)) }
                var nightAt by remember { mutableStateOf(com.lifora.core.data.reminders.BriefingWorker.nightAt(context)) }
                SwitchRow(Icons.Outlined.Bedtime, G_VIOLET, stringResource(R.string.nf_night), stringResource(R.string.nf_night_desc, nightAt.toString()), night, { v ->
                    night = v; com.lifora.core.data.reminders.BriefingWorker.setNight(context, v, nightAt)
                })
                if (night) ValueRow(Icons.Outlined.AccessAlarm, G_SLATE, stringResource(R.string.nf_night_at), nightAt.toString()) {
                    pickTime(nightAt) { nightAt = it; com.lifora.core.data.reminders.BriefingWorker.setNight(context, true, it) }
                }
                var todayCard by remember { mutableStateOf(com.lifora.core.data.notify.TodayCard.enabled(context)) }
                SwitchRow(Icons.Outlined.NotificationsActive, G_GREEN, stringResource(R.string.nf_today_card), stringResource(R.string.nf_today_card_desc), todayCard, { v ->
                    todayCard = v; com.lifora.core.data.notify.TodayCard.setEnabled(context, v)
                    if (v) com.lifora.core.data.reminders.ReminderScheduler.requestReschedule(context)
                })
                ValueRow(Icons.Outlined.AccessAlarm, G_SLATE, stringResource(R.string.nf_briefing_at), p.briefingAt.toString()) {
                    pickTime(p.briefingAt) { NotificationCenter.setBriefingAt(context, it); com.lifora.core.data.reminders.BriefingWorker.schedule(context, replace = true) }
                }
                Kind(NotifyType.WEEKLY, Icons.Outlined.DateRange, G_VIOLET, R.string.nf_weekly, R.string.nf_weekly_desc)
                Kind(NotifyType.INBOX_TRIAGE, Icons.Outlined.Inbox, G_BLUE, R.string.nf_triage, R.string.nf_triage_desc)
                ValueRow(Icons.Outlined.AccessAlarm, G_SLATE, stringResource(R.string.nf_triage_at), p.triageAt.toString()) {
                    pickTime(p.triageAt) { NotificationCenter.setTriageAt(context, it); com.lifora.core.data.smart.InboxTriageWorker.schedule(context, replace = true) }
                }
            }
            SectionHeader(stringResource(R.string.nf_g_other))
            Group(5) {
                Kind(NotifyType.DOCUMENTS, Icons.Outlined.Description, G_SLATE, R.string.nf_docs, R.string.nf_docs_desc)
                Kind(NotifyType.BACKUP, Icons.Outlined.Backup, G_TEAL, R.string.nf_backup, R.string.nf_backup_desc)
                Kind(NotifyType.EMERGENCY, Icons.Outlined.Description, G_PINK, R.string.nf_emergency, R.string.nf_emergency_desc)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) {
                Text(stringResource(R.string.nf_system))
            }
        }
    }
}

/** One permission line: green tick when allowed, otherwise the reason and a button to fix it. */
@Composable
private fun Status(icon: ImageVector, title: String, ok: Boolean, fix: String, onFix: () -> Unit) {
    val ext = LiforaThemeExtras.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (ok) {
            Icon(Icons.Outlined.CheckCircle, stringResource(R.string.nf_ok), tint = ext.income, modifier = Modifier.size(22.dp))
        } else {
            Icon(Icons.Outlined.ErrorOutline, null, tint = ext.expense, modifier = Modifier.size(18.dp))
            TextButton(onClick = onFix) { Text(fix) }
        }
    }
}
