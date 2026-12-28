package com.lifora.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.ui.OfflineModel
import com.lifora.core.ui.VoiceEngine
import com.lifora.core.ui.VoiceOffline
import com.lifora.core.ui.VoicePrefs

/**
 * Settings → Voice: the floating microphones (in Lifora and over other apps), how listening sounds and feels, saying
 * the result aloud, AI for unclear commands, offline listening and the corrections Lifora has learned.
 */
@Composable
internal fun VoiceSection(index: Int) {
    val context = LocalContext.current
    SectionHeader(stringResource(R.string.vs_title))
    Group(index) {
        val mic by VoicePrefs.floatingMic(context).collectAsState()
        SwitchRow(
            Icons.Outlined.Mic, G_PINK, stringResource(R.string.vs_fab), stringResource(R.string.vs_fab_desc), mic == true,
            { VoicePrefs.setFloatingMic(context, it) },
        )

        // The bubble over other apps needs "Display over other apps"; after allowing it there, it turns on here.
        var bubble by remember { mutableStateOf(VoicePrefs.bubble(context) && Settings.canDrawOverlays(context)) }
        var waitingForPermission by remember { mutableStateOf(false) }
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val obs = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME && waitingForPermission) {
                    waitingForPermission = false
                    if (Settings.canDrawOverlays(context)) { VoicePrefs.setBubble(context, true); bubble = true }
                }
            }
            owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs) }
        }
        SwitchRow(
            Icons.Outlined.BubbleChart, G_VIOLET, stringResource(R.string.vs_bubble), stringResource(R.string.vs_bubble_desc), bubble,
            { on ->
                if (on && !Settings.canDrawOverlays(context)) {
                    waitingForPermission = true
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                } else {
                    VoicePrefs.setBubble(context, on)
                    bubble = on
                }
            },
        )

        var quiet by remember { mutableStateOf(VoicePrefs.quietRepeats(context)) }
        SwitchRow(
            Icons.AutoMirrored.Outlined.VolumeOff, G_SLATE, stringResource(R.string.vs_quiet), stringResource(R.string.vs_quiet_desc), quiet,
            { quiet = it; VoicePrefs.setQuietRepeats(context, it) },
        )
        var buzz by remember { mutableStateOf(VoicePrefs.haptics(context)) }
        SwitchRow(
            Icons.Outlined.Vibration, G_AMBER, stringResource(R.string.vs_haptics), stringResource(R.string.vs_haptics_desc), buzz,
            { buzz = it; VoicePrefs.setHaptics(context, it) },
        )
        var readBack by remember { mutableStateOf(VoicePrefs.readBack(context)) }
        SwitchRow(
            Icons.Outlined.RecordVoiceOver, G_TEAL, stringResource(R.string.vs_read_back), stringResource(R.string.vs_read_back_desc), readBack,
            { readBack = it; VoicePrefs.setReadBack(context, it) },
        )
        var aiAuto by remember { mutableStateOf(VoicePrefs.aiAuto(context)) }
        SwitchRow(
            Icons.Outlined.AutoAwesome, G_VIOLET, stringResource(R.string.vs_ai), stringResource(R.string.vs_ai_desc), aiAuto,
            { aiAuto = it; VoicePrefs.setAiAuto(context, it) },
        )
        var itself by remember { mutableStateOf(VoicePrefs.saveItself(context)) }
        SwitchRow(
            Icons.Outlined.TaskAlt, G_GREEN, stringResource(R.string.vs_save_itself), stringResource(R.string.vs_save_itself_desc), itself,
            { itself = it; VoicePrefs.setSaveItself(context, it) },
        )
        var atOnce by remember { mutableStateOf(VoicePrefs.listenAtOnce(context)) }
        SwitchRow(
            Icons.Outlined.Mic, G_BLUE, stringResource(R.string.vs_listen_once), stringResource(R.string.vs_listen_once_desc), atOnce,
            { atOnce = it; VoicePrefs.setListenAtOnce(context, it) },
        )
        var pause by remember { mutableIntStateOf(VoicePrefs.pause(context)) }
        val digits = com.lifora.core.ui.LocalAppFormatter.current
        ValueRow(
            Icons.Outlined.Timer, G_AMBER, stringResource(R.string.vs_pause),
            if (pause == 0) stringResource(R.string.vs_pause_never) else stringResource(R.string.vs_pause_s, digits.digits((pause / 10.0).toString().removeSuffix(".0"))),
        ) {
            pause = VoicePrefs.PAUSES.let { it[(it.indexOf(pause) + 1) % it.size] }
            VoicePrefs.setPause(context, pause)
        }
        // Cloud transcription: every microphone records and the AI (the Voice list in AI settings) writes it down.
        val hears by com.lifora.core.ui.CloudSpeech.ready.collectAsState()
        var cloud by remember { mutableStateOf(VoicePrefs.cloudTranscribe(context)) }
        SwitchRow(
            Icons.Outlined.RecordVoiceOver, G_PINK, stringResource(R.string.vs_cloud), stringResource(if (hears == false) R.string.vs_cloud_none else R.string.vs_cloud_desc), cloud,
            { cloud = it; VoicePrefs.setCloudTranscribe(context, it) },
        )
        if (VoiceEngine.autoLanguageAvailable) {
            var auto by remember { mutableStateOf(VoicePrefs.autoLanguage(context)) }
            SwitchRow(
                Icons.Outlined.Translate, G_BLUE, stringResource(R.string.vs_auto_lang), stringResource(R.string.vs_auto_lang_desc), auto,
                { auto = it; VoicePrefs.setAutoLanguage(context, it) },
            )
        }

        // Offline listening: the phone's own Bangla model (Android 13+ can tell whether it is there and fetch it).
        var offline by remember { mutableStateOf(VoicePrefs.preferOffline(context)) }
        var model by remember { mutableStateOf(OfflineModel.UNKNOWN) }
        var asked by remember { mutableIntStateOf(0) }
        LaunchedEffect(asked) { model = VoiceOffline.check(context, "bn") }
        SwitchRow(
            Icons.Outlined.CloudDownload, G_GREEN, stringResource(R.string.vs_offline),
            when (model) {
                OfflineModel.INSTALLED -> stringResource(R.string.vs_offline_ready)
                OfflineModel.DOWNLOADING -> stringResource(R.string.vs_offline_downloading)
                OfflineModel.CAN_DOWNLOAD -> stringResource(R.string.vs_offline_can)
                OfflineModel.NOT_AVAILABLE -> stringResource(R.string.vs_offline_none)
                OfflineModel.UNKNOWN -> stringResource(R.string.vs_offline_desc)
            },
            offline,
            { on ->
                offline = on
                VoicePrefs.setPreferOffline(context, on)
                if (on && model == OfflineModel.CAN_DOWNLOAD && Build.VERSION.SDK_INT >= 33) {
                    VoiceOffline.download(context, "bn")
                    asked++
                }
            },
        )

        var learned by remember { mutableIntStateOf(VoicePrefs.learnedCount(context)) }
        var forgetting by remember { mutableStateOf(false) }
        ValueRow(
            Icons.Outlined.Spellcheck, G_BLUE, stringResource(R.string.vs_learned),
            if (learned == 0) stringResource(R.string.vs_learned_none) else stringResource(R.string.vs_learned_count, learned),
            onClick = if (learned > 0) ({ forgetting = true }) else null,
        )
        if (forgetting) {
            AlertDialog(
                onDismissRequest = { forgetting = false },
                title = { Text(stringResource(R.string.vs_learned_forget)) },
                text = { Text(stringResource(R.string.vs_learned_forget_desc)) },
                confirmButton = {
                    TextButton(onClick = { VoicePrefs.forgetLearned(context); learned = 0; forgetting = false }) { Text(stringResource(R.string.vs_learned_forget_yes)) }
                },
                dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
    }
}
