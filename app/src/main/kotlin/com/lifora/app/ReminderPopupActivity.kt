package com.lifora.app

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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

/** The "later" choices, in minutes. */
private val LATER = listOf(5, 10, 20, 30, 60)

/** The dial's next stop: fine steps for short times, wider ones for long times, from a minute to a day. */
internal fun laterStep(m: Int, up: Boolean): Int {
    val at = if (up) m else m - 1
    val step = when { at < 10 -> 1; at < 60 -> 5; at < 180 -> 15; else -> 60 }
    return (if (up) m + step else m - step).coerceIn(1, 24 * 60)
}

/** The alarm or reminder the card shows. */
private data class CardAlarm(val id: Int, val key: String, val title: String, val text: String)

/**
 * The small reminder card in the middle of the screen (also on the lock screen): Done / Taken / Prayed, Stop, one strip
 * of "later" choices with a dial for any other time, or open Lifora. On the lock screen the card stays put until it
 * is answered: Back and touching outside do nothing, so a tap can no longer hide it and force an unlock first. When the
 * phone is unlocked, Back and touching outside still only put the card away (the alarm goes on until it is answered
 * here, in its notification or in Lifora's banner). When several alarms ring at once, the card says so and shows the
 * next one after each answer. What comes back by itself (keeps reminding, repeats, a medicine) can also be finished for
 * good here, after a second question.
 */
@dagger.hilt.android.AndroidEntryPoint
class ReminderPopupActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var scheduler: ReminderScheduler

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
        // Only what comes back by itself can be finished for good.
        val ending by androidx.compose.runtime.produceState<ReminderScheduler.Ending?>(null, key) { value = runCatching { scheduler.ending(key) }.getOrNull() }
        var asking by remember { mutableStateOf(false) }
        var shownCard by remember { mutableStateOf(false) }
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

        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                // Touching outside puts the card away only when unlocked; on the lock screen it stays until answered.
                .clickable(remember { MutableInteractionSource() }, null) { if (!locked()) finish() }
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(shownCard, enter = scaleIn(initialScale = 0.85f) + fadeIn()) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).widthIn(max = 400.dp).fillMaxWidth().testTag("alarm_card")
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                        .clickable(remember { MutableInteractionSource() }, null) {}
                        // With very large text or on a tiny screen everything can still be reached.
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val status = when {
                        record == null -> null
                        now < record.quietAt -> ((now - record.startedAt) / 1000).coerceAtLeast(0).let { stringResource(R.string.pop_ringing_for, "%d:%02d".format(it / 60, it % 60)) }
                        else -> stringResource(R.string.pop_resting)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingIcon(iconFor(kind))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(clock.format(Date(now)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                            Text(dateFmt.format(Date(now)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                        }
                    }
                    // How long it has been ringing (or that it rests before the next round), and the others that ring too.
                    if (status != null || more > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(status.orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            if (more > 0) TextButton(onClick = onNext) { Text(stringResource(R.string.pop_more_ringing, more), style = MaterialTheme.typography.labelLarge) }
                        }
                    }

                    fun firmly(block: () -> Unit) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        block()
                    }
                    val stop = { firmly { answer(ReminderScheduler.ACTION_STOP_SOUND, a) } }
                    if (phone != null) {
                        GradientButton(stringResource(R.string.pop_call), icon = Icons.Outlined.Call, onClick = {
                            firmly { answer(ReminderScheduler.ACTION_DONE, a) }
                            runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, modifier = Modifier.fillMaxWidth())
                    }
                    if (canDone) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            GradientButton(
                                stringResource(if (kind == "med") R.string.pop_taken else if (kind == "prayer" || kind == "jamaat") R.string.pop_prayed else R.string.pop_done),
                                onClick = { firmly { answer(ReminderScheduler.ACTION_DONE, a) } }, icon = Icons.Outlined.Check, modifier = Modifier.weight(1.4f),
                            )
                            OutlinedButton(onClick = stop, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(18.dp)) {
                                Icon(Icons.Outlined.AlarmOff, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pop_stop), maxLines = 1)
                            }
                        }
                    } else {
                        // Azan, jamaat, leave, sehri and iftar have nothing else to answer.
                        GradientButton(stringResource(R.string.pop_stop), onClick = stop, icon = Icons.Outlined.AlarmOff, modifier = Modifier.fillMaxWidth())
                    }

                    if (ending != null) {
                        TextButton(onClick = { asking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(LiforaThemeExtras.colors.income.copy(alpha = 0.10f))) {
                            Icon(Icons.Outlined.DoneAll, null, Modifier.size(20.dp), tint = LiforaThemeExtras.colors.income)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pop_finish), style = MaterialTheme.typography.labelLarge, color = LiforaThemeExtras.colors.income, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    LaterStrip { m -> snooze(a, m) }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // On the lock screen, say why a tap outside does not dismiss the card.
                        Text(if (onLock) stringResource(R.string.pop_locked_hint) else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        // Opens Lifora; the alarm keeps ringing and Lifora shows it at the top until it is answered.
                        TextButton(onClick = {
                            startActivity(Intent(this@ReminderPopupActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            finish()
                        }) { Text(stringResource(R.string.pop_open), style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
            val what = ending
            if (asking && what != null) {
                BackHandler { asking = false }
                FinishQuestion(title, what, onNo = { asking = false }) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    asking = false
                    answer(ReminderScheduler.ACTION_FINISH, a)
                }
            }
        }
    }

    /** The second question, over the card (also on the lock screen): what ends, and that nothing is deleted. */
    @Composable
    private fun FinishQuestion(title: String, what: ReminderScheduler.Ending, onNo: () -> Unit, onYes: () -> Unit) {
        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)).clickable(remember { MutableInteractionSource() }, null, onClick = onNo),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.padding(horizontal = 28.dp, vertical = 12.dp).widthIn(max = 360.dp).fillMaxWidth().testTag("finish_card")
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GradientIcon(Icons.Outlined.DoneAll, LiforaThemeExtras.colors.accentGradient, size = 52.dp, iconSize = 26.dp, shape = CircleShape)
                Text(stringResource(R.string.pop_finish_ask), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(
                        when (what) {
                            ReminderScheduler.Ending.INSISTING_TASK -> R.string.pop_finish_task
                            ReminderScheduler.Ending.REPEATING_TASK -> R.string.pop_finish_repeat
                            ReminderScheduler.Ending.MEDICINE -> R.string.pop_finish_med
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(2.dp))
                GradientButton(stringResource(R.string.pop_finish_yes), onClick = onYes, icon = Icons.Outlined.DoneAll, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = onNo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.pop_finish_no)) }
            }
        }
    }

    /** The alarm's own icon with a wave going out of it, so each kind is recognisable at a glance. */
    @Composable
    private fun PulsingIcon(icon: ImageVector) {
        val pulse = rememberInfiniteTransition(label = "ring")
        val scale by pulse.animateFloat(1f, 1.08f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "s")
        val wave by pulse.animateFloat(1f, 1.5f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "w")
        val waveAlpha by pulse.animateFloat(0.35f, 0f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "wa")
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(44.dp).graphicsLayer { scaleX = wave; scaleY = wave; alpha = waveAlpha }.background(MaterialTheme.colorScheme.primary, CircleShape))
            GradientIcon(icon, LiforaThemeExtras.colors.accentGradient, size = 44.dp, iconSize = 22.dp, shape = RoundedCornerShape(15.dp), modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
        }
    }

    /** "Later": one slim strip of minutes. The last cell turns it into a − / + dial for any other time, without a keyboard. */
    @Composable
    private fun LaterStrip(onPick: (Int) -> Unit) {
        var dial by remember { mutableStateOf<Int?>(null) }
        val tint = MaterialTheme.colorScheme.primary
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Snooze, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.pop_later_minutes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.10f)), verticalAlignment = Alignment.CenterVertically) {
                val m = dial
                if (m == null) {
                    LATER.forEach { n ->
                        val spoken = stringResource(R.string.pop_minutes, n)
                        LaterCell({ onPick(n) }, spoken, Modifier.weight(1f)) { Text("%d".format(n), style = MaterialTheme.typography.titleMedium, color = tint, maxLines = 1, softWrap = false) }
                    }
                    LaterCell({ dial = 45 }, stringResource(R.string.pop_custom), Modifier.weight(1f)) { Icon(Icons.Outlined.Tune, null, Modifier.size(20.dp), tint = tint) }
                } else {
                    LaterCell({ dial = laterStep(m, up = false) }, stringResource(R.string.pop_less), Modifier.weight(1f)) { Icon(Icons.Outlined.Remove, null, tint = tint) }
                    Text(stringResource(R.string.pop_minutes, m), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(2f))
                    LaterCell({ dial = laterStep(m, up = true) }, stringResource(R.string.pop_more), Modifier.weight(1f)) { Icon(Icons.Outlined.Add, null, tint = tint) }
                    LaterCell({ onPick(m) }, stringResource(R.string.pop_set), Modifier.weight(1.3f).background(tint)) { Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.onPrimary) }
                }
            }
        }
    }

    @Composable
    private fun LaterCell(onClick: () -> Unit, spoken: String, modifier: Modifier, content: @Composable () -> Unit) {
        Box(modifier.clickable(onClick = onClick).semantics { contentDescription = spoken }.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { content() }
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
