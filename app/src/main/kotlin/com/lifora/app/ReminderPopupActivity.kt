package com.lifora.app

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lifora.core.data.reminders.ReminderReceiver
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Ringing
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The alarm or reminder the card shows. */
private data class CardAlarm(val id: Int, val key: String, val title: String, val text: String)

/**
 * The reminder card in the middle of the screen (also on the lock screen): Done / Taken / Prayed, later in 5, 10, 20,
 * 30 minutes or an hour or after a time you type, Stop, or open Lifora. On the lock screen the card stays put until it
 * is answered: Back and touching outside do nothing, so a tap can no longer hide it and force an unlock first. When the
 * phone is unlocked, Back and touching outside still only put the card away (the alarm goes on until it is answered
 * here, in its notification or in Lifora's banner). When several alarms ring at once, the card says so and shows the
 * next one after each answer.
 */
class ReminderPopupActivity : ComponentActivity() {
    private val shown = mutableStateOf(CardAlarm(0, "", "", ""))
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    /** True while the device is locked: the card then refuses to be put away by Back or a stray touch. */
    private fun locked(): Boolean = keyguard?.isKeyguardLocked == true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        // The screen stays awake while the card is up, so a ringing alarm never fades behind a dark lock screen.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        shown.value = from(intent)
        // On the lock screen Back is swallowed (answer the alarm to leave); when unlocked it puts the card away.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (!locked()) finish() }
        })
        setContent {
            LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                val a by shown
                val ringing by com.lifora.core.data.reminders.RingingStore.flow(this).collectAsState()
                val others = ringing.orEmpty().filter { it.id != a.id }
                val current = ringing.orEmpty().firstOrNull { it.id == a.id }
                androidx.compose.runtime.key(a.id) { Card(a, current, others.size) { others.lastOrNull()?.let { r -> shown.value = CardAlarm(r.id, r.key, r.title, r.text) } } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shown.value = from(intent)
    }

    /**
     * The card left the screen while the phone is still locked and the alarm is still ringing — this is the Home /
     * swipe-up-to-unlock gesture, which an app cannot block. Re-arm the alarm's full-screen intent so the card comes
     * back the moment the lock screen returns (e.g. after the user backs out of the PIN bouncer). Skipped when we
     * finished on purpose (answered, or opened Lifora) or when the phone is unlocked (then the banner/notification
     * carry it, so the user can use their phone).
     */
    override fun onStop() {
        super.onStop()
        if (isFinishing || !locked()) return
        val ringing = com.lifora.core.data.reminders.RingingStore.all(this)
        if (ringing.isEmpty()) return
        val id = if (ringing.any { it.id == shown.value.id }) shown.value.id else ringing.last().id
        com.lifora.core.data.reminders.AlarmService.repost(this, id)
    }

    private fun from(i: Intent) = CardAlarm(
        i.getIntExtra(ReminderScheduler.EXTRA_ID, 0), i.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty(),
        i.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(), i.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty(),
    )

    @Composable
    private fun Card(a: CardAlarm, record: Ringing?, more: Int, onNext: () -> Unit) {
        val id = a.id
        val key = a.key
        val title = a.title
        val text = a.text
        val base = key.removePrefix("snooze:")
        val kind = base.substringBefore(':')
        val canDone = kind in setOf("task", "habit", "med", "call", "prayer", "jamaat")
        val phone = if (kind == "call") Regex("""\+?\d[\d\s-]{5,}\d""").find(text)?.value?.filter { it.isDigit() || it == '+' } else null
        val haptics = LocalHapticFeedback.current
        val onLock = remember { locked() }
        var shownCard by remember { mutableStateOf(false) }
        var custom by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { shownCard = true }

        // A clock that ticks once a second, so the time, the date and the "ringing for…" counter stay live.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
        val is24 = android.text.format.DateFormat.is24HourFormat(this)
        val clock = remember(is24) { SimpleDateFormat(if (is24) "H:mm" else "h:mm", Locale.getDefault()) }
        val dateFmt = remember { SimpleDateFormat("EEE, d MMM", Locale.getDefault()) }
        val ampm = remember { SimpleDateFormat("a", Locale.getDefault()) }

        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                // Touching outside puts the card away only when unlocked; on the lock screen it stays until answered.
                .clickable(remember { MutableInteractionSource() }, null) { if (!locked()) finish() }
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(shownCard, enter = scaleIn(initialScale = 0.85f) + fadeIn()) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                        .clickable(remember { MutableInteractionSource() }, null) {}
                        // On a small screen, or with the keyboard open, everything can still be reached.
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Live clock + date, so the lock-screen card reads like a proper alarm clock.
                    Text(clock.format(Date(now)) + (if (is24) "" else " " + ampm.format(Date(now))), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                    Text(dateFmt.format(Date(now)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    // A per-kind icon inside a pulsing ring, so each alarm is recognisable at a glance.
                    val pulse = rememberInfiniteTransition(label = "ring")
                    val scale by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "s")
                    val wave by pulse.animateFloat(1f, 2.1f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "w")
                    val waveAlpha by pulse.animateFloat(0.35f, 0f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "wa")
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(56.dp).graphicsLayer { scaleX = wave; scaleY = wave; alpha = waveAlpha }.background(MaterialTheme.colorScheme.primary, CircleShape))
                        GradientIcon(iconFor(kind), LiforaThemeExtras.colors.accentGradient, size = 56.dp, iconSize = 28.dp, shape = RoundedCornerShape(18.dp), modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                    }

                    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)

                    // Live status: how long it has been ringing, or that it is resting before the next round.
                    if (record != null) {
                        if (now < record.quietAt) {
                            val secs = ((now - record.startedAt) / 1000).coerceAtLeast(0)
                            Text(stringResource(R.string.pop_ringing_for, "%d:%02d".format(secs / 60, secs % 60)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        } else {
                            Text(stringResource(R.string.pop_resting), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (more > 0) {
                        AssistChip(onClick = onNext, label = { Text(stringResource(R.string.pop_more_ringing, more)) }, leadingIcon = { Icon(Icons.Outlined.Alarm, null, Modifier.size(18.dp)) })
                    }
                    if (phone != null) {
                        GradientButton(stringResource(R.string.pop_call), icon = Icons.Outlined.Call, onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            answer(ReminderScheduler.ACTION_DONE, a)
                            runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, modifier = Modifier.fillMaxWidth())
                    }
                    if (canDone) {
                        GradientButton(
                            stringResource(if (kind == "med") R.string.pop_taken else if (kind == "prayer" || kind == "jamaat") R.string.pop_prayed else R.string.pop_done),
                            onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); answer(ReminderScheduler.ACTION_DONE, a) },
                            icon = Icons.Outlined.Check, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // Every card can stop its alarm (azan, jamaat, leave, sehri, iftar have nothing else to answer).
                    OutlinedButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); answer(ReminderScheduler.ACTION_STOP_SOUND, a) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.AlarmOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pop_stop))
                    }
                    Text(stringResource(R.string.pop_later), style = MaterialTheme.typography.labelLarge)
                    // Wraps to a new line when the screen or the font leaves no room, so no choice is ever squeezed.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                        listOf(5, 10, 20, 30, 60).forEach { m ->
                            AssistChip(
                                onClick = { snooze(a, m) },
                                label = { Text(if (m == 60) stringResource(R.string.pop_hour) else stringResource(R.string.pop_minutes, m), maxLines = 1, softWrap = false) },
                                leadingIcon = { Icon(Icons.Outlined.Snooze, null, Modifier.size(16.dp)) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            custom, { v -> custom = v.filter { it.isDigit() }.take(4) },
                            label = { Text(stringResource(R.string.pop_custom)) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { custom.toIntOrNull()?.takeIf { it > 0 }?.let { snooze(a, it) } }, enabled = custom.isNotEmpty()) {
                            Text(stringResource(R.string.pop_set))
                        }
                    }
                    // Opens Lifora; the alarm keeps ringing and Lifora shows it at the top until it is answered.
                    TextButton(onClick = {
                        startActivity(Intent(this@ReminderPopupActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }) { Text(stringResource(R.string.pop_open)) }
                    // On the lock screen, say why a tap outside no longer dismisses the card.
                    if (onLock) Text(stringResource(R.string.pop_locked_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }

    /** The icon that matches the alarm's kind, so a glance tells a prayer from a medicine from a call. */
    private fun iconFor(kind: String): ImageVector = when (kind) {
        "med" -> Icons.Outlined.Medication
        "call" -> Icons.Outlined.Call
        "prayer", "jamaat", "azan", "leave" -> Icons.Outlined.Mosque
        "sehri", "iftar" -> Icons.Outlined.Restaurant
        "habit" -> Icons.Outlined.Repeat
        "task" -> Icons.Outlined.Checklist
        else -> Icons.Outlined.Alarm
    }

    /** Answers [a]; the card then shows the next alarm still ringing, or closes. */
    private fun answer(action: String, a: CardAlarm, minutes: Int? = null) {
        val i = base(action, a.id, a.key, a.title, a.text)
        minutes?.let { i.putExtra(ReminderScheduler.EXTRA_MINUTES, it) }
        // Taken off the list at once, so the card can move on before the broadcast arrives.
        com.lifora.core.data.reminders.AlarmService.stop(this, a.id)
        sendBroadcast(i)
        val next = com.lifora.core.data.reminders.RingingStore.all(this).lastOrNull { it.id != a.id }
        if (next != null) shown.value = CardAlarm(next.id, next.key, next.title, next.text) else finish()
    }

    private fun snooze(a: CardAlarm, minutes: Int) = answer(ReminderScheduler.ACTION_SNOOZE, a, minutes)

    private fun base(action: String, id: Int, key: String, title: String, text: String) = Intent(this, ReminderReceiver::class.java).setAction(action)
        .putExtra(ReminderScheduler.EXTRA_ID, id).putExtra(ReminderScheduler.EXTRA_KEY, key)
        .putExtra(ReminderScheduler.EXTRA_TITLE, title).putExtra(ReminderScheduler.EXTRA_TEXT, text)
}
