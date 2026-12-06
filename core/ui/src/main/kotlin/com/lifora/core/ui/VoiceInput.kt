package com.lifora.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.lifora.core.designsystem.component.ActionIcon

/** Which language the microphone listens in: "bn", "en", or "" = the app's language. Kept on the phone. */
object VoiceLang {
    private fun prefs(c: Context) = c.getSharedPreferences("voice", Context.MODE_PRIVATE)
    fun get(c: Context): String = prefs(c).getString("lang", "").orEmpty()
    fun set(c: Context, v: String) = prefs(c).edit().putString("lang", v).apply()

    /** The language actually used: the saved choice, otherwise Bangla when the app is in Bangla. */
    fun effective(c: Context): String = get(c).ifEmpty {
        val bangla = AppCompatDelegate.getApplicationLocales().toLanguageTags().startsWith("bn") ||
            (AppCompatDelegate.getApplicationLocales().isEmpty && java.util.Locale.getDefault().language == "bn")
        if (bangla) "bn" else "en"
    }
}

/**
 * Speech to text with the phone's own recognizer (Google; free, and works offline once the Bangla offline pack is
 * downloaded in the phone's voice settings). Listens in the chosen language (see [VoiceLang]). Returns a launcher;
 * false means the phone has no speech recognizer.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit): () -> Boolean {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    return remember(launcher) {
        {
            val bn = VoiceLang.effective(context) == "bn"
            val tag = if (bn) "bn-BD" else "en-US"
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            try {
                launcher.launch(intent)
                true
            } catch (e: ActivityNotFoundException) {
                false
            }
        }
    }
}

/** A microphone button with a small বাং / EN switch beside it; what is heard is passed to [onText]. */
@Composable
fun VoiceMic(onText: (String) -> Unit) {
    val context = LocalContext.current
    var lang by remember { mutableStateOf(VoiceLang.effective(context)) }
    val voice = rememberVoiceInput(onText)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = {
            lang = if (lang == "bn") "en" else "bn"
            VoiceLang.set(context, lang)
        }) { Text(if (lang == "bn") "বাং" else "EN", style = MaterialTheme.typography.labelMedium) }
        ActionIcon(Icons.Outlined.Mic, stringResource(R.string.voice_speak), { voice() })
    }
}
