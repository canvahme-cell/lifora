package com.lifora.app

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lifora.core.data.reminders.ReminderReceiver
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/** The alarm or reminder the card shows. */
private data class CardAlarm(val id: Int, val key: String, val title: String, val text: String)

/**
 * The reminder card in the middle of the screen (also on the lock screen): Done / Taken / Prayed, later in 5, 10, 20
 * or 30 minutes or after a time you type, Stop, or open Lifora. Back and touching outside only put the card away: a
 * ringing alarm goes on until it is answered here, in its notification or in Lifora's banner. When several alarms ring
 * at once, the card says so and shows the next one after each answer.
 */
class ReminderPopupActivity : ComponentActivity() {
    private val shown = mutableStateOf(CardAlarm(0, "", "", ""))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        shown.value = from(intent)
        // Back puts the card away; the alarm keeps ringing (its notification and Lifora's banner can stop it).
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finish() }
        })
        setContent {
            LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                val a by shown
                val ringing by com.lifora.core.data.reminders.RingingStore.flow(this).collectAsState()
                val others = ringing.orEmpty().filter { it.id != a.id }
                androidx.compose.runtime.key(a.id) { Card(a, others.size) { others.lastOrNull()?.let { r -> shown.value = CardAlarm(r.id, r.key, r.title, r.text) } } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shown.value = from(intent)
    }

    private fun from(i: Intent) = CardAlarm(
        i.getIntExtra(ReminderScheduler.EXTRA_ID, 0), i.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty(),
        i.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty(), i.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty(),
    )

    @Composable
    private fun Card(a: CardAlarm, more: Int, onNext: () -> Unit) {
        val id = a.id
        val key = a.key
        val title = a.title
        val text = a.text
        val base = key.removePrefix("snooze:")
        val kind = base.substringBefore(':')
        val canDone = kind in setOf("task", "habit", "med", "call", "prayer", "jamaat")
        val phone = if (kind == "call") Regex("""\+?\d[\d\s-]{5,}\d""").find(text)?.value?.filter { it.isDigit() || it == '+' } else null
        var shownCard by remember { mutableStateOf(false) }
        var custom by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { shownCard = true }
        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f))
                // Touching outside only puts the card away: the alarm is not answered by accident.
                .clickable(remember { MutableInteractionSource() }, null) { finish() },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(shownCard, enter = scaleIn(initialScale = 0.85f) + fadeIn()) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                        .clickable(remember { MutableInteractionSource() }, null) {}
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "ring")
                    val scale by pulse.animateFloat(1f, 1.12f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(500), androidx.compose.animation.core.RepeatMode.Reverse), label = "s")
                    GradientIcon(Icons.Outlined.Alarm, LiforaThemeExtras.colors.accentGradient, size = 56.dp, iconSize = 28.dp, shape = RoundedCornerShape(18.dp), modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (more > 0) {
                        AssistChip(onClick = onNext, label = { Text(stringResource(R.string.pop_more_ringing, more)) }, leadingIcon = { Icon(Icons.Outlined.Alarm, null, Modifier.size(18.dp)) })
                    }
                    if (phone != null) {
                        GradientButton(stringResource(R.string.pop_call), onClick = {
                            answer(ReminderScheduler.ACTION_DONE, a)
                            runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, modifier = Modifier.fillMaxWidth())
                    }
                    if (canDone) {
                        GradientButton(
                            stringResource(if (kind == "med") R.string.pop_taken else if (kind == "prayer" || kind == "jamaat") R.string.pop_prayed else R.string.pop_done),
                            onClick = { answer(ReminderScheduler.ACTION_DONE, a) },
                            icon = Icons.Outlined.Check, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // Every card can stop its alarm (azan, jamaat, leave, sehri, iftar have nothing else to answer).
                    OutlinedButton(onClick = { answer(ReminderScheduler.ACTION_STOP_SOUND, a) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.AlarmOff, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pop_stop))
                    }
                    Text(stringResource(R.string.pop_later), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 20, 30).forEach { m ->
                            AssistChip(onClick = { snooze(a, m) }, label = { Text(stringResource(R.string.pop_minutes, m)) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                }
            }
        }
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
