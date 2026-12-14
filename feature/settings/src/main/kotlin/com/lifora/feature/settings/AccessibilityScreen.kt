package com.lifora.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Row
import com.lifora.core.data.accessibility.AppTimeStore
import com.lifora.core.data.accessibility.A11yFeature
import com.lifora.core.data.accessibility.A11ySettings
import androidx.core.app.NotificationManagerCompat
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.ui.R as UiR

/** One switch on the Accessibility page. */
private class A11yRow(val feature: A11yFeature, val icon: ImageVector, val colors: List<Color>, val title: Int, val desc: Int)

private val ROWS = listOf(
    A11yRow(A11yFeature.CLIPS, Icons.Outlined.ContentPaste, G_GREEN, R.string.ax_clips, R.string.ax_clips_desc),
    A11yRow(A11yFeature.PASTE, Icons.Outlined.ContentPasteGo, G_BLUE, R.string.ax_paste, R.string.ax_paste_desc),
    A11yRow(A11yFeature.SHORTCUT, Icons.Outlined.TouchApp, G_VIOLET, R.string.ax_shortcut, R.string.ax_shortcut_desc),
    A11yRow(A11yFeature.FOCUS, Icons.Outlined.Block, G_PINK, R.string.ax_focus, R.string.ax_focus_desc),
    A11yRow(A11yFeature.PRAYER, Icons.Outlined.Mosque, G_TEAL, R.string.ax_prayer, R.string.ax_prayer_desc),
    A11yRow(A11yFeature.HABITS, Icons.Outlined.TaskAlt, G_AMBER, R.string.ax_habits, R.string.ax_habits_desc),
    A11yRow(A11yFeature.MONEY, Icons.Outlined.Payments, G_GREEN, R.string.ax_money, R.string.ax_money_desc),
    A11yRow(A11yFeature.AI, Icons.Outlined.AutoAwesome, G_VIOLET, R.string.ax_ai, R.string.ax_ai_desc),
    A11yRow(A11yFeature.VAULT, Icons.Outlined.Key, G_SLATE, R.string.ax_vault, R.string.ax_vault_desc),
)

/**
 * Settings → Accessibility: whether Lifora's helper is on in Android (with the way to turn it on, also when Android
 * calls it a "restricted setting"), what it does and does not read, and a switch for each feature (all off at first).
 */
@Composable
fun AccessibilityScreen(onBack: () -> Unit, viewModel: AccessibilityViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val serviceOn = remember(tick) { A11ySettings.serviceOn(context) }
    val switches by A11ySettings.flow(context).collectAsState()
    var disclosure by rememberSaveable { mutableStateOf(false) }
    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    if (disclosure) {
        AlertDialog(
            onDismissRequest = { disclosure = false },
            title = { Text(stringResource(R.string.ax_disclosure_title)) },
            text = { Text(stringResource(R.string.ax_disclosure)) },
            confirmButton = {
                TextButton(onClick = { disclosure = false; open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text(stringResource(R.string.ax_agree)) }
            },
            dismissButton = { TextButton(onClick = { disclosure = false }) { Text(stringResource(UiR.string.action_cancel)) } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ax_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(if (serviceOn) R.string.ax_on else R.string.ax_off),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (serviceOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(stringResource(R.string.ax_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (!serviceOn) {
                    GradientButton(stringResource(R.string.ax_turn_on), onClick = { disclosure = true }, modifier = Modifier.fillMaxWidth())
                } else {
                    TextButton(onClick = { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text(stringResource(R.string.ax_android_settings)) }
                }
            }

            if (!serviceOn && Build.VERSION.SDK_INT >= 33) {
                SectionHeader(stringResource(R.string.ax_restricted_title))
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ax_restricted), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                    }) { Text(stringResource(R.string.ax_app_info)) }
                }
            }

            SectionHeader(stringResource(R.string.ax_features))
            Group(1) {
                ROWS.forEach { r ->
                    SwitchRow(
                        r.icon, r.colors, stringResource(r.title), stringResource(r.desc),
                        checked = switches?.get(r.feature) == true,
                        onChange = { A11ySettings.set(context, r.feature, it) },
                    )
                }
            }
            if (switches?.get(A11yFeature.SHORTCUT) == true) {
                Text(
                    stringResource(R.string.ax_shortcut_tip), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp),
                )
            }

            if (switches?.get(A11yFeature.PRAYER) == true) PrayerApps()
            if (switches?.get(A11yFeature.HABITS) == true) HabitLinks(viewModel)

            MoneySms()

            SectionHeader(stringResource(R.string.ax_privacy_title))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.ax_privacy), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/**
 * "Read transaction SMS": an independent switch (it needs no Accessibility helper) that lets Lifora read bKash / Nagad /
 * bank transaction SMS into the Inbox. Turning it on asks for the SMS permission; nothing is read until both are on.
 */
@Composable
private fun MoneySms() {
    val context = LocalContext.current
    fun smsGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    fun notifGranted() = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    var smsOn by rememberSaveable { mutableStateOf(MoneyCapture.isEnabled(context)) }
    val smsPerm = remember(tick) { smsGranted() }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        MoneyCapture.setEnabled(context, ok)
        smsOn = ok
    }

    var notifOn by rememberSaveable { mutableStateOf(MoneyCapture.isNotifEnabled(context)) }
    val notifListener = remember(tick) { notifGranted() }

    var popupOn by rememberSaveable { mutableStateOf(MoneyCapture.isPopupEnabled(context)) }
    val canOverlay = remember(tick) { Settings.canDrawOverlays(context) }

    SectionHeader("💳 " + stringResource(R.string.ax_sms_title))
    Group(2) {
        SwitchRow(
            Icons.Outlined.Sms, G_GREEN, stringResource(R.string.ax_sms), stringResource(R.string.ax_sms_desc),
            checked = smsOn && smsPerm,
            onChange = { want ->
                if (want && !smsPerm) {
                    smsPermission.launch(Manifest.permission.RECEIVE_SMS)
                } else {
                    MoneyCapture.setEnabled(context, want)
                    smsOn = want
                }
            },
        )
        SwitchRow(
            Icons.Outlined.Notifications, G_BLUE, stringResource(R.string.ax_notif), stringResource(R.string.ax_notif_desc),
            checked = notifOn && notifListener,
            onChange = { want ->
                MoneyCapture.setNotifEnabled(context, want)
                notifOn = want
                if (want && !notifListener) open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
        )
        SwitchRow(
            Icons.Outlined.OpenInNew, G_VIOLET, stringResource(R.string.ax_popup), stringResource(R.string.ax_popup_desc),
            checked = popupOn && canOverlay,
            onChange = { want ->
                MoneyCapture.setPopupEnabled(context, want)
                popupOn = want
                if (want && !canOverlay) open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
            },
        )
    }
    if (smsOn && !smsPerm) {
        Text(
            stringResource(R.string.ax_sms_need_perm), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp),
        )
    }
    if (notifOn && !notifListener) {
        Text(
            stringResource(R.string.ax_notif_need), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp),
        )
    }
}

/** Prayer time: which apps, and whether they are closed or only reminded about. */
@Composable
private fun PrayerApps() {
    val context = LocalContext.current
    var apps by remember { mutableStateOf(A11ySettings.prayerApps(context)) }
    var close by remember { mutableStateOf(A11ySettings.prayerClose(context)) }
    var picking by remember { mutableStateOf(false) }
    val all = remember { launcherApps(context) }
    if (picking) {
        AppPickerDialog(stringResource(R.string.ax_prayer_apps), all, apps, single = false,
            onDone = { apps = it; A11ySettings.setPrayerApps(context, it); picking = false }, onDismiss = { picking = false })
    }
    SectionHeader("🕌 " + stringResource(R.string.ax_prayer))
    GlassCard(Modifier.fillMaxWidth()) {
        val names = all.filter { it.pkg in apps }.joinToString(", ") { it.label }
        Text(names.ifBlank { stringResource(R.string.ax_prayer_none) }, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { picking = true }) { Text(stringResource(R.string.ax_prayer_apps)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(close, { close = true; A11ySettings.setPrayerClose(context, true) }, label = { Text(stringResource(R.string.ax_prayer_close)) })
            FilterChip(!close, { close = false; A11ySettings.setPrayerClose(context, false) }, label = { Text(stringResource(R.string.ax_prayer_remind)) })
        }
        Text(stringResource(R.string.ax_prayer_when), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Habits done by app time: each habit can be linked to an app and minutes. */
@Composable
private fun HabitLinks(viewModel: AccessibilityViewModel) {
    val context = LocalContext.current
    val habits by viewModel.habits.collectAsStateWithLifecycle()
    var links by remember { mutableStateOf(AppTimeStore.links(context)) }
    val all = remember { launcherApps(context) }
    var editing by remember { mutableStateOf<com.lifora.core.model.records.Record?>(null) }
    editing?.let { h ->
        HabitLinkDialog(h, links[h.id], all, onSave = { l -> AppTimeStore.setLink(context, h.id, l); links = AppTimeStore.links(context); editing = null }, onDismiss = { editing = null })
    }
    SectionHeader("✅ " + stringResource(R.string.ax_habits))
    GlassCard(Modifier.fillMaxWidth()) {
        if (habits.isEmpty()) Text(stringResource(R.string.ax_habits_none), style = MaterialTheme.typography.bodyMedium)
        habits.forEach { h ->
            val l = links[h.id]
            val app = l?.let { x -> all.firstOrNull { it.pkg == x.pkg }?.label ?: x.pkg }
            TextButton(onClick = { editing = h }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(h.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (l != null) stringResource(R.string.ax_habit_linked, app.orEmpty(), l.minutes) else stringResource(R.string.ax_habit_not_linked),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
