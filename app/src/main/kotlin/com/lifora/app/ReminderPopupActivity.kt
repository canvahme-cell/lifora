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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/**
 * The reminder card in the middle of the screen (also on the lock screen): Done / Taken, later in 5, 10, 20 or 30
 * minutes or after a time you type, or open Lifora. Touching outside closes it; an important reminder comes back.
 */
class ReminderPopupActivity : ComponentActivity() {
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
        val id = intent.getIntExtra(ReminderScheduler.EXTRA_ID, 0)
        val key = intent.getStringExtra(ReminderScheduler.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(ReminderScheduler.EXTRA_TEXT).orEmpty()
        val base = key.removePrefix("snooze:")
        val canDone = base.startsWith("task:") || base.startsWith("habit:") || base.startsWith("med:") || base.startsWith("call:") || base.startsWith("prayer:")
        val phone = if (base.startsWith("call:")) Regex("""\+?\d[\d\s-]{5,}\d""").find(text)?.value?.filter { it.isDigit() || it == '+' } else null
        setContent {
            LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                var shown by remember { mutableStateOf(false) }
                var custom by remember { mutableStateOf("") }
                LaunchedEffect(Unit) { shown = true }
                Box(
                    Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f))
                        // Touching outside closes the card and stops the sound (an important one comes back later).
                        .clickable(remember { MutableInteractionSource() }, null) { send(ReminderScheduler.ACTION_STOP_SOUND, id, key, title, text); finish() },
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedVisibility(shown, enter = scaleIn(initialScale = 0.85f) + fadeIn()) {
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
                            if (phone != null) {
                                GradientButton(stringResource(R.string.pop_call), onClick = {
                                    send(ReminderScheduler.ACTION_DONE, id, key, title, text)
                                    runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    finish()
                                }, modifier = Modifier.fillMaxWidth())
                            }
                            if (canDone) {
                                GradientButton(
                                    stringResource(if (base.startsWith("med:")) R.string.pop_taken else if (base.startsWith("prayer:")) R.string.pop_prayed else R.string.pop_done),
                                    onClick = { send(ReminderScheduler.ACTION_DONE, id, key, title, text); finish() },
                                    icon = Icons.Outlined.Check, modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Text(stringResource(R.string.pop_later), style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5, 10, 20, 30).forEach { m ->
                                    AssistChip(onClick = { snooze(id, key, title, text, m) }, label = { Text(stringResource(R.string.pop_minutes, m)) })
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    custom, { v -> custom = v.filter { it.isDigit() }.take(4) },
                                    label = { Text(stringResource(R.string.pop_custom)) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { custom.toIntOrNull()?.takeIf { it > 0 }?.let { snooze(id, key, title, text, it) } }, enabled = custom.isNotEmpty()) {
                                    Text(stringResource(R.string.pop_set))
                                }
                            }
                            TextButton(onClick = {
                                startActivity(Intent(this@ReminderPopupActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                finish()
                            }) { Text(stringResource(R.string.pop_open)) }
                        }
                    }
                }
            }
        }
    }

    private fun snooze(id: Int, key: String, title: String, text: String, minutes: Int) {
        sendBroadcast(base(ReminderScheduler.ACTION_SNOOZE, id, key, title, text).putExtra(ReminderScheduler.EXTRA_MINUTES, minutes))
        finish()
    }

    private fun send(action: String, id: Int, key: String, title: String, text: String) = sendBroadcast(base(action, id, key, title, text))

    private fun base(action: String, id: Int, key: String, title: String, text: String) = Intent(this, ReminderReceiver::class.java).setAction(action)
        .putExtra(ReminderScheduler.EXTRA_ID, id).putExtra(ReminderScheduler.EXTRA_KEY, key)
        .putExtra(ReminderScheduler.EXTRA_TITLE, title).putExtra(ReminderScheduler.EXTRA_TEXT, text)
}
