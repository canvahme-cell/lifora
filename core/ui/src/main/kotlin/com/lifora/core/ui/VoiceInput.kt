package com.lifora.core.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Speech to text with the phone's own recognizer (Google). Speaks Bangla when the app is in Bangla, English otherwise;
 * the recognizer's screen also lets the user switch. Returns a launcher; null result means nothing was heard.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit): () -> Boolean {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    return remember(launcher) {
        {
            val bangla = AppCompatDelegate.getApplicationLocales().toLanguageTags().startsWith("bn") ||
                (AppCompatDelegate.getApplicationLocales().isEmpty && java.util.Locale.getDefault().language == "bn")
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (bangla) "bn-BD" else "en-US")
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
