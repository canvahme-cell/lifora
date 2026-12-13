package com.lifora.feature.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyType
import com.lifora.core.model.records.AlertStyle
import java.io.File

private val G_RED = listOf(Color(0xFFEF4444), Color(0xFFF97316))
private val G_IND = listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))

/** Copies an audio file the user picked (e.g. an azan recording) into Lifora, so it can always be played. */
private fun keepSound(context: Context, uri: Uri, kind: String): String? = runCatching {
    val dir = File(context.filesDir, "sounds").apply { mkdirs() }
    val out = File(dir, kind.lowercase())
    context.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { i.copyTo(it) } } ?: return null
    Uri.fromFile(out).toString()
}.getOrNull()

private fun soundName(context: Context, uri: String): String = when {
    uri.isBlank() -> context.getString(R.string.al_sound_default)
    uri.startsWith("file:") -> context.getString(R.string.al_sound_own)
    else -> runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }.getOrNull() ?: context.getString(R.string.al_sound_default)
}

/**
 * Alarms and sounds: how each kind rings by default (alarm / sound / silent), the sound for each, how long an alarm
 * rings, vibration, and a test. A reminder's own choice (in its editor) wins over the default.
 */
@Composable
internal fun AlarmSettingsSection(tick: Int, changed: () -> Unit) {
    val context = LocalContext.current
    var pickingFor by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val ringtone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val kind = pickingFor ?: return@rememberLauncherForActivityResult
        if (r.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (android.os.Build.VERSION.SDK_INT >= 33) r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            else @Suppress("DEPRECATION") r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            NotificationCenter.setSound(context, kind, uri?.toString().orEmpty()); changed()
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kind = pickingFor ?: return@rememberLauncherForActivityResult
        uri?.let { keepSound(context, it, kind) }?.let { NotificationCenter.setSound(context, kind, it); changed() }
    }
    @Suppress("UNUSED_EXPRESSION") tick

    @Composable
    fun styleLabel(s: AlertStyle) = stringResource(when (s) { AlertStyle.ALARM -> R.string.al_alarm; AlertStyle.POPUP -> R.string.al_popup; AlertStyle.SOUND -> R.string.al_sound; AlertStyle.SILENT -> R.string.al_silent })

    @Composable
    fun StyleRow(t: NotifyType, icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int) {
        val s = NotificationCenter.defaultAlert(context, t)
        ValueRow(icon, G_RED, stringResource(title), styleLabel(s)) {
            NotificationCenter.setDefaultAlert(context, t, AlertStyle.entries[(s.ordinal + 1) % AlertStyle.entries.size]); changed()
        }
    }

    @Composable
    fun SoundRow(kind: String, icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int) {
        ValueRow(icon, G_IND, stringResource(title), soundName(context, NotificationCenter.sound(context, kind))) { menuFor = kind }
    }

    Group(7) {
        StyleRow(NotifyType.TASKS, Icons.Outlined.CheckCircle, R.string.al_tasks)
        StyleRow(NotifyType.MEDICINE, Icons.Outlined.Medication, R.string.al_medicine)
        StyleRow(NotifyType.HABITS, Icons.Outlined.LocalFireDepartment, R.string.al_habits)
        StyleRow(NotifyType.PRAYER, Icons.Outlined.Mosque, R.string.al_prayer)
    }
    Group(8) {
        SoundRow("TASKS", Icons.Outlined.LibraryMusic, R.string.al_snd_tasks)
        SoundRow("MEDICINE", Icons.Outlined.LibraryMusic, R.string.al_snd_medicine)
        SoundRow("CALL", Icons.Outlined.Phone, R.string.al_snd_call)
        SoundRow("AZAN", Icons.Outlined.Mosque, R.string.al_snd_azan)
        SoundRow("JAMAAT", Icons.Outlined.Mosque, R.string.al_snd_jamaat)
        val m = NotificationCenter.ringMinutes(context)
        ValueRow(Icons.Outlined.Timer, G_IND, stringResource(R.string.al_ring_for), stringResource(R.string.nf_minutes, m)) {
            NotificationCenter.setRingMinutes(context, listOf(1, 3, 5, 10).let { l -> l[(l.indexOf(m) + 1) % l.size] }); changed()
        }
        // Not answered: it rests for this long, then rings again, until it is answered.
        val gap = NotificationCenter.repeatGapMinutes(context)
        ValueRow(Icons.Outlined.Timer, G_IND, stringResource(R.string.al_repeat_gap), stringResource(R.string.nf_minutes, gap)) {
            NotificationCenter.setRepeatGapMinutes(context, listOf(3, 5, 10).let { l -> l[(l.indexOf(gap) + 1) % l.size] }); changed()
        }
        SwitchRow(Icons.Outlined.Vibration, G_IND, stringResource(R.string.al_vibrate), null, NotificationCenter.vibrate(context), { NotificationCenter.setVibrate(context, it); changed() })
        ValueRow(Icons.Outlined.Alarm, G_RED, stringResource(R.string.al_test), stringResource(R.string.al_test_desc)) {
            com.lifora.core.data.reminders.ReminderScheduler.show(context, 7998, "⏰ " + context.getString(R.string.al_test), context.getString(R.string.al_test_desc), "task:test", alert = AlertStyle.ALARM.name)
        }
    }
    menuFor?.let { kind ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(stringResource(R.string.al_choose_sound)) },
            text = {
                Column {
                    TextButton(onClick = {
                        pickingFor = kind; menuFor = null
                        ringtone.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false).putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true),
                        )
                    }) { Text(stringResource(R.string.al_pick_phone)) }
                    TextButton(onClick = { pickingFor = kind; menuFor = null; runCatching { file.launch(arrayOf("audio/*")) } }) { Text(stringResource(R.string.al_pick_file)) }
                    TextButton(onClick = { NotificationCenter.setSound(context, kind, ""); menuFor = null; changed() }) { Text(stringResource(R.string.al_sound_default)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { menuFor = null }) { Text(stringResource(R.string.al_close)) } },
        )
    }
}
