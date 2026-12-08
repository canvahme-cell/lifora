package com.lifora.feature.life

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.DocumentData
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.Section
import com.lifora.core.ui.TagEditor
import com.lifora.feature.lock.findFragmentActivity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

internal val DocTypes = listOf("NID", "PASSPORT", "BIRTH", "CERTIFICATE", "LAND", "LICENSE", "WARRANTY", "INSURANCE", "OTHER")

internal fun docTypeLabel(t: String) = when (t) {
    "NID" -> R.string.dtype_NID
    "PASSPORT" -> R.string.dtype_PASSPORT
    "BIRTH" -> R.string.dtype_BIRTH
    "CERTIFICATE" -> R.string.dtype_CERTIFICATE
    "LAND" -> R.string.dtype_LAND
    "LICENSE" -> R.string.dtype_LICENSE
    "WARRANTY" -> R.string.dtype_WARRANTY
    "INSURANCE" -> R.string.dtype_INSURANCE
    else -> R.string.dtype_OTHER
}

@Composable
fun DocEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    var showNumber by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val doc = r ?: return
    val d = runCatching { doc.typed<DocumentData>() }.getOrDefault(DocumentData())
    fun set(n: DocumentData) = viewModel.update { it.withData(DocumentData.serializer(), n) }
    // Behind the Vault's lock too (it shows the number).
    VaultGate(stringResource(R.string.docs_title), onBack) {
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) R.string.docs_new else R.string.doc_edit), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleField(doc.title, { v -> err = false; viewModel.update { it.copy(title = v) } }, stringResource(R.string.life_title), err)
            SectionLabel(stringResource(R.string.doc_type))
            ChipSelector(DocTypes.map { ChipOption(it, stringResource(docTypeLabel(it))) }, d.docType.ifEmpty { "OTHER" }, { set(d.copy(docType = it)) })
            LiforaTextField(
                d.number, { set(d.copy(number = it)) }, stringResource(R.string.doc_number),
                visualTransformation = if (showNumber || d.number.isEmpty()) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                trailing = { TextButton(onClick = { showNumber = !showNumber }) { Text(stringResource(R.string.doc_show_number)) } },
            )
            DateRow(stringResource(R.string.doc_issued), d.issuedAt, { set(d.copy(issuedAt = it)) }, clearable = true)
            DateRow(stringResource(R.string.doc_expires), doc.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
            if (doc.dueAt != null) {
                LiforaTextField(d.remindDays.toString(), { v -> v.filter(Char::isDigit).take(3).toIntOrNull()?.let { set(d.copy(remindDays = it)) } }, stringResource(R.string.doc_remind), keyboardType = KeyboardType.Number)
            }
            SectionLabel(stringResource(R.string.life_notes))
            MarkdownEditor(doc.body, { v -> viewModel.update { it.copy(body = v) } })
            TagEditor(doc.tags, { t -> viewModel.update { it.copy(tags = t) } })
            RecordExtras(
                EntityTypes.RECORD, savedId, encrypt = true, onSaveFirst = { viewModel.save(close = false) },
                // A scanned passport / NID / licence fills in its expiry date if none is set yet.
                onExpiryFound = { at -> if (viewModel.record.value?.dueAt == null) viewModel.update { it.copy(dueAt = at) } },
            )
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { if (doc.title.isBlank()) err = true else viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
    }
}

/** Month by month: what expires or needs renewing (documents, warranties), expired first. */
internal fun androidx.compose.foundation.lazy.LazyListScope.expiryCalendar(items: List<Record>, onOpen: (String) -> Unit) {
    val zone = java.time.ZoneId.systemDefault()
    val dated = items.filter { it.dueAt != null }.sortedBy { it.dueAt }
    val now = System.currentTimeMillis()
    val expired = dated.filter { it.dueAt!! < now }
    val coming = dated.filter { it.dueAt!! >= now }.groupBy { java.time.YearMonth.from(java.time.Instant.ofEpochMilli(it.dueAt!!).atZone(zone)) }
    if (dated.isEmpty()) item { EmptyState(Icons.Outlined.Description, stringResource(R.string.docs_cal_empty), stringResource(R.string.docs_cal_empty_msg)) }
    if (expired.isNotEmpty()) {
        item { Text("⚠️ " + stringResource(R.string.doc_expired), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error) }
        items(expired.size) { i -> ExpiryRow(expired[i], onOpen) }
    }
    coming.forEach { (ym, list) ->
        item(key = "m$ym") {
            val f = LocalAppFormatter.current
            Text(f.pattern(ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), "MMMM yyyy"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
        }
        items(list.size, key = { list[it].id }) { i -> ExpiryRow(list[i], onOpen) }
    }
}

@Composable
private fun ExpiryRow(r: Record, onOpen: (String) -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val days = ((r.dueAt!! - System.currentTimeMillis()) / 86_400_000L)
    GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (r.kind == RecordKind.ASSET) "🧾" else "📄", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(f.date(r.dueAt!!) + if (r.kind == RecordKind.ASSET) " · " + stringResource(R.string.docs_warranty) else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                days < 0 -> Pill(stringResource(R.string.doc_expired), container = ext.expenseContainer, content = ext.expense)
                days <= 30 -> Pill(stringResource(R.string.doc_expires_in, f.number(days)), container = ext.expenseContainer, content = ext.expense)
                else -> Pill(stringResource(R.string.doc_expires_in, f.number(days)), container = ext.incomeContainer, content = ext.income)
            }
        }
    }
}
