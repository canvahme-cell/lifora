package com.lifora.feature.life

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    // Ready checklists to start from (each line ticks on the note's page).
    var templates by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        GlassIconButton(Icons.Outlined.Checklist, stringResource(R.string.tt_templates), { templates = true })
        androidx.compose.material3.DropdownMenu(templates, { templates = false }) {
            val bn = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "bn"
            NoteTemplates.all.forEach { t ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(t.icon + " " + (if (bn) t.bn else t.en)) }, onClick = {
                    templates = false
                    val list = (if (bn) t.itemsBn else t.itemsEn).joinToString("\n") { "- [ ] $it" }
                    onBody(if (body.isBlank()) list else body.trimEnd() + "\n\n" + list)
                })
            }
        }
    }
    if (body.any { it in 'A'..'z' }) GlassIconButton(Icons.Outlined.Translate, stringResource(if (busy == "tr") R.string.tt_translating else R.string.tt_translate), {
        if (busy.isEmpty() || busy == "!") vm.toBangla(body) { onBody(body.trimEnd() + "\n\n— বাংলা —\n" + it) }
    })
}

/** Checklists people write again and again. */
internal object NoteTemplates {
    data class T(val icon: String, val bn: String, val en: String, val itemsBn: List<String>, val itemsEn: List<String>)

    val all = listOf(
        T("🧳", "সফরের প্রস্তুতি", "Travel packing", listOf("NID / পাসপোর্ট", "টিকিট", "মোবাইল চার্জার ও পাওয়ার ব্যাংক", "ঔষধ", "জামাকাপড়", "টুথব্রাশ ও পেস্ট", "টাকা / কার্ড", "ঘরের চাবি", "গ্যাস-বিদ্যুৎ বন্ধ করা"),
            listOf("NID / passport", "Tickets", "Phone charger and power bank", "Medicines", "Clothes", "Toothbrush and paste", "Cash / cards", "House keys", "Gas and power switched off")),
        T("🌙", "ঈদের প্রস্তুতি", "Eid preparation", listOf("নতুন জামা", "সালামির টাকা (নতুন নোট)", "সেমাই-চিনি-দুধ", "পোলাওয়ের চাল ও মসলা", "যাকাত-ফিতরা", "বাড়ি যাওয়ার টিকিট", "আত্মীয়দের ফোন"),
            listOf("New clothes", "Eidi money (new notes)", "Semai, sugar, milk", "Polao rice and spices", "Zakat / fitra", "Tickets home", "Call relatives")),
        T("💸", "মাসের বিল", "Monthly bills", listOf("বাসা ভাড়া", "বিদ্যুৎ বিল", "গ্যাস বিল", "পানির বিল", "ইন্টারনেট", "মোবাইল রিচার্জ", "বুয়ার বেতন", "স্কুলের বেতন"),
            listOf("Rent", "Electricity", "Gas", "Water", "Internet", "Mobile recharge", "Helper's pay", "School fees")),
        T("🛒", "সাপ্তাহিক বাজার", "Weekly bazar", listOf("চাল", "ডাল", "তেল", "পেঁয়াজ-রসুন-আদা", "আলু", "সবজি", "মাছ", "মুরগি", "ডিম", "দুধ"),
            listOf("Rice", "Dal", "Oil", "Onion, garlic, ginger", "Potatoes", "Vegetables", "Fish", "Chicken", "Eggs", "Milk")),
        T("🗒️", "মিটিং", "Meeting", listOf("আলোচ্য বিষয়", "সিদ্ধান্ত", "কে কী করবে", "পরের মিটিং"),
            listOf("Agenda", "Decisions", "Who does what", "Next meeting")),
        T("🏥", "ডাক্তারের কাছে যাওয়ার আগে", "Before the doctor", listOf("আগের প্রেসক্রিপশন", "টেস্ট রিপোর্ট", "চলতি ঔষধের তালিকা (Lifora রিপোর্ট)", "লক্ষণ কবে থেকে", "জিজ্ঞাসা করার প্রশ্ন"),
            listOf("Previous prescriptions", "Test reports", "Current medicines (Lifora report)", "Since when the symptoms", "Questions to ask")),
    )
}
