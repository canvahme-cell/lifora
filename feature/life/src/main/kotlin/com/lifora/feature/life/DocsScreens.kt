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

/** The Vault re-checks the user's fingerprint / screen lock every time it is opened. Unlocked state lives for this screen only. */
@HiltViewModel
class DocsViewModel @Inject constructor(records: RecordRepository) : ViewModel() {
    val docs: StateFlow<List<Record>> = records.observeKind(RecordKind.DOCUMENT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Things with a warranty end date, shown on the expiry calendar too. */
    val assets: StateFlow<List<Record>> = records.observeKind(RecordKind.ASSET).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    var unlocked = false
}

@Composable
fun DocsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onOpenAsset: (String) -> Unit = onOpen, viewModel: DocsViewModel = hiltViewModel()) {
    val docs by viewModel.docs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var unlocked by rememberSaveable { mutableStateOf(viewModel.unlocked) }
    val assets by viewModel.assets.collectAsStateWithLifecycle()
    var view by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val title = stringResource(R.string.docs_title)
    val sub = stringResource(R.string.docs_unlock_sub)
    val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    val hasLock = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    val prompt: () -> Unit = {
        val activity = context.findFragmentActivity()
        if (!hasLock || activity == null) {
            unlocked = true
        } else {
            com.lifora.core.ui.AppAway.promptStarted()
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    com.lifora.core.ui.AppAway.promptEnded()
                    viewModel.unlocked = true
                    unlocked = true
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = com.lifora.core.ui.AppAway.promptEnded()
            }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(sub).setAllowedAuthenticators(authenticators).build())
        }
    }
    LaunchedEffect(Unit) { if (!unlocked) prompt() }
    // Back after being away: the Vault closes and asks again (even when the app lock waits longer).
    com.lifora.core.ui.RelockAfterAway { if (unlocked && hasLock) { viewModel.unlocked = false; unlocked = false; prompt() } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(title, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            if (!unlocked) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    GradientIcon(Icons.Outlined.Lock, Section.VAULT.gradient, size = 80.dp, iconSize = 38.dp, shape = RoundedCornerShape(26.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.docs_locked), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(16.dp))
                    GradientButton(stringResource(R.string.docs_unlock), prompt)
                }
                return@Column
            }
            com.lifora.core.ui.SegmentedTabs(listOf(stringResource(R.string.docs_tab_all), stringResource(R.string.docs_tab_calendar)), view, { view = it }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (view == 0) {
                    item { Text(stringResource(R.string.docs_encrypted), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (docs.isEmpty()) item { EmptyState(Icons.Outlined.Description, stringResource(R.string.docs_empty_title), stringResource(R.string.docs_empty_msg)) }
                    itemsIndexed(docs.sortedBy { it.dueAt ?: Long.MAX_VALUE }, key = { _, d -> d.id }) { i, d -> DocRow(d, Modifier.reveal(i)) { onOpen(d.id) } }
                } else {
                    expiryCalendar(docs + assets.filter { it.dueAt != null }) { id -> if (assets.any { it.id == id }) onOpenAsset(id) else onOpen(id) }
                }
            }
        }
        if (unlocked) GradientButton(stringResource(R.string.docs_new), onNew, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
private fun DocRow(d: Record, modifier: Modifier, onOpen: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val data = runCatching { d.typed<DocumentData>() }.getOrDefault(DocumentData())
    GlassCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(Icons.Outlined.Description, Section.VAULT.gradient, size = 42.dp, iconSize = 21.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(stringResource(docTypeLabel(data.docType)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            d.dueAt?.let { exp ->
                val days = ((exp - System.currentTimeMillis()) / 86_400_000L)
                when {
                    days < 0 -> Pill(stringResource(R.string.doc_expired), container = ext.expenseContainer, content = ext.expense)
                    days <= data.remindDays -> Pill(stringResource(R.string.doc_expires_in, f.number(days)), container = ext.expenseContainer, content = ext.expense)
                    else -> Pill(f.date(exp), container = ext.incomeContainer, content = ext.income)
                }
            }
        }
    }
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

/** Month by month: what expires or needs renewing (documents, warranties), expired first. */
private fun androidx.compose.foundation.lazy.LazyListScope.expiryCalendar(items: List<Record>, onOpen: (String) -> Unit) {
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
