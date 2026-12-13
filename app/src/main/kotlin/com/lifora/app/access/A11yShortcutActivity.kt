package com.lifora.app.access

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.lifora.app.ClipSheetActivity
import com.lifora.app.QuickCaptureActivity
import com.lifora.app.R
import com.lifora.app.VOICE_ACTION
import com.lifora.core.ai.AiTask
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.LinkRepository
import com.lifora.core.data.capture.ClipboardHub
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lifora's quick sheet over any app, opened by Android's Accessibility button: quick capture, a voice note, save the
 * page open in the browser to Links, summarize or translate the screen with your AI (its text was read only when the
 * button was pressed, and goes only to the AI you set up), and the clipboard.
 */
@AndroidEntryPoint
class A11yShortcutActivity : ComponentActivity() {
    @Inject lateinit var links: LinkRepository
    @Inject lateinit var assistant: AssistantRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        val url = intent.getStringExtra(EXTRA_URL)
        val screen = intent.getStringExtra(EXTRA_TEXT)
        setContent {
            LiforaTheme(darkTheme = isSystemInDarkTheme()) {
                var saving by remember { mutableStateOf(false) }
                // The AI's answer about the screen: null = not asked, "" = thinking.
                var answer by remember { mutableStateOf<String?>(null) }
                fun ask(translate: Boolean) {
                    val text = screen ?: return
                    answer = ""
                    lifecycleScope.launch {
                        answer = runCatching { assistant.complete(if (translate) TRANSLATE else SUMMARIZE, text, AiTask.ASSISTANT).trim() }
                            .getOrNull()?.takeIf { it.isNotBlank() } ?: getString(R.string.a11y_ai_failed)
                    }
                }
                Box(
                    Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f))
                        .clickable(remember { MutableInteractionSource() }, null) { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                            .clickable(remember { MutableInteractionSource() }, null) {}
                            .padding(16.dp).navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("✨ " + stringResource(R.string.a11y_sheet_title), style = MaterialTheme.typography.titleLarge)
                        Option("⚡", stringResource(R.string.a11y_sheet_capture)) { open(Intent(this@A11yShortcutActivity, QuickCaptureActivity::class.java)) }
                        Option("🎙", stringResource(R.string.a11y_sheet_voice)) { open(Intent(this@A11yShortcutActivity, QuickCaptureActivity::class.java).setAction(VOICE_ACTION)) }
                        if (url != null) {
                            Option("🔗", stringResource(R.string.a11y_sheet_link), url) {
                                if (saving) return@Option
                                saving = true
                                lifecycleScope.launch {
                                    val ok = runCatching { links.saveWithStatus(url) }.isSuccess
                                    Toast.makeText(applicationContext, if (ok) R.string.a11y_sheet_link_saved else R.string.a11y_sheet_link_failed, Toast.LENGTH_SHORT).show()
                                    finish()
                                }
                            }
                        }
                        if (screen != null && answer == null) {
                            Option("✨", stringResource(R.string.a11y_sheet_summary)) { ask(translate = false) }
                            Option("🌐", stringResource(R.string.a11y_sheet_translate)) { ask(translate = true) }
                        }
                        answer?.let { a ->
                            GlassCard(Modifier.fillMaxWidth()) {
                                if (a.isEmpty()) Text(stringResource(R.string.a11y_ai_thinking), style = MaterialTheme.typography.bodyMedium)
                                else {
                                    Text(a, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
                                    TextButton(onClick = { ClipboardHub.copy(applicationContext, "ai", a) }) { Text(stringResource(R.string.a11y_ai_copy)) }
                                }
                            }
                        }
                        Option("📋", stringResource(R.string.a11y_sheet_clips)) { open(Intent(this@A11yShortcutActivity, ClipSheetActivity::class.java)) }
                    }
                }
            }
        }
    }

    private fun open(i: Intent) {
        runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }

    @Composable
    private fun Option(icon: String, title: String, detail: String? = null, onClick: () -> Unit) {
        GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
            Text("$icon  $title", style = MaterialTheme.typography.titleMedium)
            detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_APP = "app"
        const val EXTRA_TEXT = "text"

        private val SUMMARIZE = """
            The user pressed "Summarize this screen" in a personal app. Below is the text visible on their phone screen.
            Give a short, clear summary (a few bullet points at most) of what it says. Use only that text; do not guess.
            Write in Bangla if the text is mostly Bangla, otherwise English.
        """.trimIndent()
        private val TRANSLATE = """
            The user pressed "Translate this screen" in a personal app. Below is the text visible on their phone screen.
            Translate it: into Bangla when it is not Bangla, into English when it is Bangla. Keep it readable; leave out
            menu and button labels that do not matter. Reply with the translation only.
        """.trimIndent()
    }
}
