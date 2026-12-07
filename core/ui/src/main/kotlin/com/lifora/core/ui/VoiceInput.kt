package com.lifora.core.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/**
 * Which language the microphone listens in: "bn" or "en". Bangla unless the user switched to English (whatever the
 * app's own language), because most speaking is in Bangla. Kept on the phone.
 */
object VoiceLang {
    private fun prefs(c: Context) = c.getSharedPreferences("voice", Context.MODE_PRIVATE)
    fun get(c: Context): String = prefs(c).getString("lang", "").orEmpty()
    fun set(c: Context, v: String) = prefs(c).edit().putString("lang", v).apply()

    /** The language used: the last one chosen, otherwise Bangla. */
    fun effective(c: Context): String = get(c).ifEmpty { "bn" }

    fun tag(lang: String): String = if (lang == "en") "en-US" else "bn-BD"
}

/**
 * Speech to text with the phone's own recognizer (Google; free). Opens Lifora's voice sheet: Bangla by default with a
 * বাংলা ⇄ English switch, the words appear while you speak, and you can correct them before they are used. When the
 * phone has no recognizer that works inside apps, Google's own voice window opens instead (same language). The
 * returned function opens it; false means the phone has no speech recognition at all.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit): () -> Boolean {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val popup = rememberGoogleVoicePopup(onText)
    if (open) VoiceSheet(onText = { open = false; onText(it) }, onFallback = { open = false; popup() }, onDismiss = { open = false })
    return remember(popup) {
        {
            if (SpeechRecognizer.isRecognitionAvailable(context)) { open = true; true } else popup()
        }
    }
}

/** Google's own voice window, listening in the chosen language (the fallback, and for phones without in-app recognition). */
@Composable
fun rememberGoogleVoicePopup(onText: (String) -> Unit): () -> Boolean {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    return remember(launcher) {
        {
            val tag = VoiceLang.tag(VoiceLang.effective(context))
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            try {
                launcher.launch(intent)
                true
            } catch (e: ActivityNotFoundException) {
                false
            }
        }
    }
}

/** A microphone button; what is heard is passed to [onText]. The language is switched inside the voice sheet. */
@Composable
fun VoiceMic(onText: (String) -> Unit) {
    val voice = rememberVoiceInput(onText)
    ActionIcon(Icons.Outlined.Mic, stringResource(R.string.voice_speak), { voice() })
}

/**
 * The voice sheet: listens at once in the chosen language and keeps listening through pauses until Stop is tapped
 * (or a minute passes with nothing said), showing the words as they come. বাংলা ⇄ English switches the language
 * (listening starts again); the text can be corrected before it is used.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSheet(onText: (String) -> Unit, onFallback: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var lang by remember { mutableStateOf(VoiceLang.effective(context)) }
    var text by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<Int?>(null) }
    // Each new value starts a fresh listening round (language switch, "say again", or after a pause).
    var round by remember { mutableIntStateOf(0) }
    // Keeps listening through pauses until Stop is tapped (Google ends a round at every short silence; a new one
    // starts at once and the words are added after the earlier ones).
    var keepOn by remember { mutableStateOf(true) }
    var lastHeard by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var restarts by remember { mutableIntStateOf(0) }
    fun next() { if (keepOn) { restarts++; round++ } }
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        if (ok) round++ else error = R.string.voice_err_permission
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.RECORD_AUDIO) }

    // One recognizer for the sheet; released when it closes.
    val recognizer = remember { runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull() }
    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true; error = null }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(code: Int) {
                listening = false
                level = 0f
                // A pause with nothing said, or the recognizer still busy / closing the last round: listen again.
                val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                val transient = code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || code == SpeechRecognizer.ERROR_CLIENT
                if (keepOn && (quiet || transient)) {
                    if (System.currentTimeMillis() - lastHeard > IDLE_LIMIT_MS) { keepOn = false; error = R.string.voice_idle_stop } else next()
                    return
                }
                keepOn = false
                error = when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_err_nothing
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> R.string.voice_err_network
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_err_permission
                    12, 13 -> R.string.voice_err_language // language not supported / not available on this phone
                    else -> R.string.voice_err_other
                }
            }
            override fun onResults(results: Bundle?) {
                listening = false
                level = 0f
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isNotBlank()) { text = (text + " " + heard).trim(); lastHeard = System.currentTimeMillis() }
                partial = ""
                // The sentence ended at a pause: carry on listening until Stop.
                if (keepOn) {
                    if (System.currentTimeMillis() - lastHeard > IDLE_LIMIT_MS) { keepOn = false; error = R.string.voice_idle_stop } else next()
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) lastHeard = System.currentTimeMillis()
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { runCatching { recognizer?.destroy() } }
    }
    LaunchedEffect(round, lang, allowed) {
        if (!allowed || recognizer == null || !keepOn) return@LaunchedEffect
        runCatching { recognizer.cancel() }
        // Some phones need a moment between the end of one round and the next.
        if (restarts > 0) kotlinx.coroutines.delay(150)
        partial = ""
        error = null
        val tag = VoiceLang.tag(lang)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // People pause while thinking: wait a little longer before deciding the sentence is over.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        runCatching { recognizer.startListening(intent) }.onFailure { error = R.string.voice_err_other }
    }
    LaunchedEffect(recognizer) { if (recognizer == null) error = R.string.voice_err_other }

    ModalBottomSheet(
        onDismissRequest = { keepOn = false; runCatching { recognizer?.cancel() }; onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Language: Bangla by default; switching starts listening again in the new language.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("bn" to "বাংলা", "en" to "English").forEach { (code, label) ->
                    FilterChip(lang == code, {
                        if (lang != code) {
                            // A new language starts listening again (also after Stop).
                            keepOn = true
                            error = null
                            lastHeard = System.currentTimeMillis()
                            lang = code
                            VoiceLang.set(context, code)
                        }
                    }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(16.dp))
            val active = keepOn && allowed && error == null
            val pulse by animateFloatAsState(if (active) 1f + level * 0.35f else 1f, label = "mic")
            Box(
                Modifier.size(88.dp).scale(pulse).clip(CircleShape)
                    .background(if (active) Brush.linearGradient(listOf(Color(0xFFEC4899), Color(0xFF8B5CF6))) else Brush.linearGradient(listOf(Color(0xFF94A3B8), Color(0xFF64748B)))),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Mic, null, tint = Color.White, modifier = Modifier.size(40.dp)) }
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    error != null -> stringResource(error!!)
                    active -> stringResource(if (lang == "en") R.string.voice_listening_en else R.string.voice_listening_bn)
                    text.isNotBlank() -> stringResource(R.string.voice_check)
                    else -> stringResource(R.string.voice_starting)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            // What was heard: can be corrected by hand before it is used; words still coming show faintly.
            LiforaTextField(
                text + if (partial.isNotBlank()) (if (text.isBlank()) "" else " ") + partial else "",
                { text = it; partial = "" },
                stringResource(R.string.voice_heard),
                singleLine = false, minLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    // Listening goes on through pauses until this is tapped.
                    TextButton(onClick = {
                        keepOn = false
                        runCatching { recognizer?.stopListening() }
                    }) { Text("⏹ " + stringResource(R.string.voice_stop), color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(onClick = {
                        if (!allowed) { ask.launch(Manifest.permission.RECORD_AUDIO); return@TextButton }
                        keepOn = true
                        error = null
                        lastHeard = System.currentTimeMillis()
                        round++
                    }) { Text("🎤 " + stringResource(if (text.isBlank()) R.string.voice_again else R.string.voice_more)) }
                }
                if (text.isNotBlank()) TextButton(onClick = { text = "" }) { Text(stringResource(R.string.voice_clear)) }
                Spacer(Modifier.weight(1f))
                if (error == R.string.voice_err_language || error == R.string.voice_err_other || recognizer == null) {
                    TextButton(onClick = onFallback) { Text(stringResource(R.string.voice_google)) }
                }
            }
            GradientButton(
                stringResource(R.string.voice_use), {
                    keepOn = false
                    runCatching { recognizer?.cancel() }
                    onText((text + " " + partial).trim())
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), enabled = (text + partial).isNotBlank(),
            )
        }
    }
}

/** Continuous listening stops by itself after this long with nothing said (so the mic is never left on by mistake). */
private const val IDLE_LIMIT_MS = 60_000L
