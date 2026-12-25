package com.lifora.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.lock.LockState
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.rememberAppFormatter
import com.lifora.feature.inbox.FloatingCapture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Opens the capture sheet listening (voice widget). */
const val VOICE_ACTION = "com.lifora.app.VOICE"

/**
 * The floating capture over other apps: text selection menu ("Add to Lifora"), Share, the Quick Settings tile and the
 * widget's note button. Lifora itself does not open; the user returns to where they were.
 */
@AndroidEntryPoint
class QuickCaptureActivity : androidx.fragment.app.FragmentActivity() { // the fingerprint window needs one
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var lock: AppLockManager

    /** Text copied in another app a moment ago, put into an empty sheet (ক). */
    private val pasted = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** What was heard when opened from the voice widget; the sheet starts again with it. */
    private val heard = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** The voice sheet is open (from the voice widget). */
    private val voiceOpen = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val listen = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (text.isNullOrBlank()) { if (openedEmpty) finish() } else heard.value = text
    }
    private var openedEmpty = false
    private var checkedClip = false
    /** The text the sheet was opened with; replaced when new text is shared while the sheet waits in the background. */
    private val incoming = kotlinx.coroutines.flow.MutableStateFlow("")
    /** Counts the times new text arrived, so the sheet starts fresh each time. */
    private val arrivals = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val captureVm: com.lifora.feature.inbox.CaptureFlowViewModel by viewModels()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android lets an app read the clipboard only while it has focus, so this waits for it.
        if (hasFocus) com.lifora.core.data.capture.ClipboardHub.captureIfNew(this)
        if (hasFocus && openedEmpty && !checkedClip) {
            checkedClip = true
            pasted.value = com.lifora.core.data.capture.ClipOffer.recentForSheet(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        val initial = textFrom(intent)
        incoming.value = initial
        openedEmpty = initial.isEmpty()
        if (intent?.action == VOICE_ACTION && savedInstanceState == null) {
            // Voice widget: listen at once in Lifora's voice sheet (Bangla by default, English on the switch).
            checkedClip = true
            voiceOpen.value = true
        }
        setContent {
            val clip by pasted.collectAsStateWithLifecycle()
            val voice by voiceOpen.collectAsStateWithLifecycle()
            val spoken by heard.collectAsStateWithLifecycle()
            val text by incoming.collectAsStateWithLifecycle()
            val recentClips by remember { com.lifora.core.data.capture.ClipHistoryRepository.from(this).recent(3) }.collectAsStateWithLifecycle(initialValue = emptyList())
            val arrival by arrivals.collectAsStateWithLifecycle()
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val lockState by lock.state.collectAsStateWithLifecycle()
            val userSettings = s ?: return@setContent
            val dark = when (userSettings.themeMode) {
                com.lifora.core.model.ThemeMode.SYSTEM -> isSystemInDarkTheme()
                com.lifora.core.model.ThemeMode.LIGHT -> false
                com.lifora.core.model.ThemeMode.DARK -> true
            }
            LiforaTheme(darkTheme = dark, dynamicColor = userSettings.dynamicColor, reduceMotion = userSettings.reduceMotion) {
                CompositionLocalProvider(
                    LocalAppFormatter provides rememberAppFormatter(userSettings),
                    com.lifora.core.ui.LocalEntityOpener provides { openApp("open/${android.net.Uri.encode(it.type)}/${android.net.Uri.encode(it.id)}?kind=${android.net.Uri.encode(it.kind)}") },
                ) {
                    if (voice) {
                        com.lifora.core.ui.VoiceSheet(
                            onText = { t -> voiceOpen.value = false; if (t.isNotBlank()) heard.value = t },
                            onFallback = { voiceOpen.value = false; googleVoice() },
                            onDismiss = { voiceOpen.value = false; if (openedEmpty && heard.value == null) finish() },
                            preview = { com.lifora.feature.inbox.VoiceCommandPreview(it) },
                        )
                    }
                    if (!voice) androidx.compose.runtime.key(spoken, arrival) { FloatingCapture(
                        initialText = spoken ?: text,
                        pastedText = clip,
                        // Filing straight into money or tasks needs the app unlocked; the Inbox does not.
                        canAddNow = lockState == LockState.UNLOCKED,
                        onOpenApp = {
                            openApp("quick/inbox")
                        },
                        onDone = { finish() },
                        fromVoice = spoken != null,
                        onUnlock = if (lockState == LockState.LOCKED && userSettings.biometricEnabled && com.lifora.feature.lock.canUseBiometric(this)) ::unlock else null,
                        onOpenTalk = { openApp("quick/assistant?thread=${it.orEmpty()}") },
                        recentClips = recentClips.map { it.text },
                        onOpenLinks = {
                            openApp("quick/links")
                        },
                        // A detected login is staged in memory; open the app at the Vault, which loads and encrypts it.
                        onOpenVault = {
                            openApp("quick/vault")
                        },
                    ) }
                }
            }
        }
    }

    /**
     * The sheet is "singleTask": when it still waits in the background (Home was pressed instead of Done) and new text
     * is shared or selected, Android brings the same sheet back. It starts fresh with the new text, not the old result.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val text = textFrom(intent)
        openedEmpty = text.isEmpty()
        checkedClip = intent.action == VOICE_ACTION
        pasted.value = null
        heard.value = null
        incoming.value = text
        captureVm.reset(text)
        arrivals.value++
        if (intent.action == VOICE_ACTION) voiceOpen.value = true
    }

    override fun onStop() {
        super.onStop()
        // Copies made after this moment come from other apps; earlier ones were made here.
        com.lifora.core.data.capture.ClipOffer.leftApp(this)
    }

    /** Goes on in Lifora itself, at [what]. */
    private fun openApp(what: String) {
        startActivity(
            Intent(this, MainActivity::class.java).setAction(com.lifora.app.widget.QUICK_ACTION)
                .setData(android.net.Uri.parse("lifora://$what")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    /** The fingerprint opens the app's lock from here, so that the AI may look things up. */
    private fun unlock() = com.lifora.feature.lock.showBiometricPrompt(this, getString(R.string.talk_unlock_title), getString(R.string.talk_unlock_desc), getString(android.R.string.cancel)) { lock.unlock() }

    /** Google's own voice window (when the phone can't listen inside apps), in the chosen language. */
    private fun googleVoice() {
        val tag = com.lifora.core.ui.VoiceLang.tag(com.lifora.core.ui.VoiceLang.effective(this))
        runCatching {
            listen.launch(
                Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, tag)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.w_voice_prompt)),
            )
        }.onFailure { finish() }
    }

    private fun textFrom(i: Intent?): String = com.lifora.feature.inbox.SharedText.from(
        i?.action, i?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT), i?.getStringExtra(Intent.EXTRA_SUBJECT), i?.getStringExtra(Intent.EXTRA_TEXT),
    )
}
