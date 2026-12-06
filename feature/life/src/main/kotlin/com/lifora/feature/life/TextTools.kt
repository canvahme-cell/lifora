package com.lifora.feature.life

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.scan.OfflineTranslator
import com.lifora.core.scan.ScanEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class TextToolsViewModel @Inject constructor(private val scan: ScanEngine, private val translator: OfflineTranslator) : ViewModel() {
    /** "" idle, "read" reading a photo, "tr" translating, "!" failed. */
    val busy = MutableStateFlow("")

    fun readPhoto(context: Context, uri: Uri, onText: (String) -> Unit) = viewModelScope.launch {
        busy.value = "read"
        val bytes = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
        val text = bytes?.let { runCatching { scan.readAnyText(it).first }.getOrNull() }.orEmpty()
        busy.value = if (text.isBlank()) "!" else ""
        if (text.isNotBlank()) onText(text)
    }

    fun toBangla(text: String, onText: (String) -> Unit) = viewModelScope.launch {
        busy.value = "tr"
        val out = runCatching { translator.toBangla(text) }.getOrNull()
        busy.value = if (out == null) "!" else ""
        out?.let(onText)
    }
}

/**
 * Two top-bar tools for a note: text from a photo (printed English on the phone; Bangla and handwriting with the
 * photo AI when set up) and English → Bangla translation on the phone.
 */
@Composable
internal fun NoteTextTools(body: String, onBody: (String) -> Unit, vm: TextToolsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.readPhoto(context, it) { t -> onBody(if (body.isBlank()) t else body.trimEnd() + "\n\n" + t) } }
    }
    GlassIconButton(Icons.Outlined.DocumentScanner, stringResource(if (busy == "read") R.string.tt_reading else R.string.tt_photo_text), {
        if (busy.isEmpty() || busy == "!") pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    })
    if (body.any { it in 'A'..'z' }) GlassIconButton(Icons.Outlined.Translate, stringResource(if (busy == "tr") R.string.tt_translating else R.string.tt_translate), {
        if (busy.isEmpty() || busy == "!") vm.toBangla(body) { onBody(body.trimEnd() + "\n\n— বাংলা —\n" + it) }
    })
}
