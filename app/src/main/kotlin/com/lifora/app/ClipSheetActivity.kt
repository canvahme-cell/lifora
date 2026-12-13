package com.lifora.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.capture.ClipboardHub
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaTheme

/**
 * The clipboard history as a sheet over any app (from the notification's "History"): search, tap a clip to copy it
 * and go back to where you were. Pinned clips first. "Open in Lifora" shows the full screen.
 */
class ClipSheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        val repo = ClipHistoryRepository.from(this)
        // From the text-selection menu of a field you can type in: the chosen clip replaces the selected text.
        val replacing = intent?.action == Intent.ACTION_PROCESS_TEXT && !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        setContent {
            LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                val clips by repo.clips.collectAsState(initial = emptyList())
                var query by remember { mutableStateOf("") }
                val shown = clips.filter { query.isBlank() || it.text.contains(query, true) || it.label.contains(query, true) }.take(60)
                Box(
                    Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f))
                        .clickable(remember { MutableInteractionSource() }, null) { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 560.dp)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .clickable(remember { MutableInteractionSource() }, null) {}
                            .padding(16.dp).navigationBarsPadding().imePadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("📋 " + stringResource(if (replacing) R.string.cs_sheet_paste else R.string.cs_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                startActivity(Intent(this@ClipSheetActivity, MainActivity::class.java).setAction(com.lifora.app.widget.QUICK_ACTION)
                                    .setData(android.net.Uri.parse("lifora://quick/clipboard")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                finish()
                            }) { Text(stringResource(R.string.cs_sheet_open)) }
                        }
                        OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.cs_sheet_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (shown.isEmpty()) Text(stringResource(R.string.cs_sheet_empty), style = MaterialTheme.typography.bodyMedium)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(shown, key = { it.id }) { c ->
                                GlassCard(Modifier.fillMaxWidth(), onClick = {
                                    if (replacing) {
                                        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, c.text))
                                        repo.addLater(c.text, "paste")
                                    } else ClipboardHub.copy(applicationContext, "clip", c.text)
                                    finish()
                                }) {
                                    Text((if (c.pinned) "📌 " else "") + c.label.ifBlank { c.text }, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    c.expiresAt?.let { Text(stringResource(R.string.cs_sheet_otp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                                    if (c.label.isNotBlank()) Text(c.text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
