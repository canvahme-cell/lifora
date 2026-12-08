package com.lifora.feature.life

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.records.AttachmentRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.Attachment
import com.lifora.core.model.records.DocumentData
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.feature.lock.findFragmentActivity
import com.lifora.core.ui.MarkdownText
import com.lifora.core.ui.AppFormatter
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.Section
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

// ------------------------------------------------------------------ Look of each kind of document

/** Sign and colours of a document type. */
internal data class DocLook(val emoji: String, val colors: List<Color>)

internal fun docLook(type: String): DocLook = when (type) {
    "NID" -> DocLook("🪪", listOf(Color(0xFF2563EB), Color(0xFF06B6D4)))
    "PASSPORT" -> DocLook("🛂", listOf(Color(0xFF4338CA), Color(0xFF7C3AED)))
    "BIRTH" -> DocLook("👶", listOf(Color(0xFFDB2777), Color(0xFFF472B6)))
    "CERTIFICATE" -> DocLook("🎓", listOf(Color(0xFFD97706), Color(0xFFF59E0B)))
    "LAND" -> DocLook("🏡", listOf(Color(0xFF15803D), Color(0xFF22C55E)))
    "LICENSE" -> DocLook("🚗", listOf(Color(0xFF0F766E), Color(0xFF14B8A6)))
    "WARRANTY" -> DocLook("🧾", listOf(Color(0xFFEA580C), Color(0xFFFB923C)))
    "INSURANCE" -> DocLook("🛡️", listOf(Color(0xFF7C3AED), Color(0xFFC026D3)))
    else -> DocLook("📄", listOf(Color(0xFF475569), Color(0xFF64748B)))
}

private fun Record.doc(): DocumentData = runCatching { typed<DocumentData>() }.getOrDefault(DocumentData())

/** Days until [at] (negative when past). */
private fun daysUntil(at: Long): Long = ChronoUnit.DAYS.between(LocalDate.now(), Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate())

// ------------------------------------------------------------------ Unlock: once per visit to the Vault

/**
 * The Vault asks for the fingerprint / screen lock when it is opened. Once unlocked, its documents open without
 * asking again until the user leaves the Vault, or Lifora was in the background for 30 seconds or more.
 */
object DocVault {
    var open by mutableStateOf(false)
}

/** Shows [content] only after the fingerprint / screen lock; locked again after time away. */
@Composable
internal fun VaultGate(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val sub = stringResource(R.string.docs_unlock_sub)
    val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    val hasLock = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val prompt: () -> Unit = {
        val activity = context.findFragmentActivity()
        if (!hasLock || activity == null) {
            DocVault.open = true
        } else {
            com.lifora.core.ui.AppAway.promptStarted()
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    com.lifora.core.ui.AppAway.promptEnded()
                    DocVault.open = true
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = com.lifora.core.ui.AppAway.promptEnded()
            }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(sub).setAllowedAuthenticators(authenticators).build())
        }
    }
    LaunchedEffect(Unit) { if (!DocVault.open) prompt() }
    // Back after being away: the Vault closes and asks again (even when the app lock waits longer).
    com.lifora.core.ui.RelockAfterAway { if (DocVault.open && hasLock) { DocVault.open = false; prompt() } }
    if (DocVault.open) {
        content()
    } else {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(title, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                GradientIcon(Icons.Outlined.Lock, Section.VAULT.gradient, size = 88.dp, iconSize = 40.dp, shape = RoundedCornerShape(28.dp))
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.docs_locked), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.docs_encrypted), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(18.dp))
                GradientButton(stringResource(R.string.docs_unlock), prompt)
            }
        }
    }
}

// ------------------------------------------------------------------ Data

@HiltViewModel
class DocsViewModel @Inject constructor(
    records: RecordRepository,
    private val attachments: AttachmentRepository,
    private val lock: AppLockManager,
) : ViewModel() {
    val docs: StateFlow<List<Record>> = records.observeKind(RecordKind.DOCUMENT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Things with a warranty end date, shown on the expiry calendar too. */
    val assets: StateFlow<List<Record>> = records.observeKind(RecordKind.ASSET).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Each document's files (pictures first). */
    val files: StateFlow<Map<String, List<Attachment>>> = attachments.observeAllOf(EntityTypes.RECORD)
        .map { l -> l.groupBy { it.ownerId }.mapValues { (_, v) -> v.sortedWith(compareByDescending<Attachment> { it.mime.startsWith("image/") }.thenBy { it.createdAt }) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val cache = LruCache<String, ImageBitmap>(40)

    /** A small picture of a file (decrypted in memory only). */
    suspend fun thumb(a: Attachment, max: Int): ImageBitmap? {
        val key = a.id + ":" + max
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) { decodeImage(attachments.bytes(a.id), max) }?.also { cache.put(key, it) }
    }

    suspend fun bytes(id: String): ByteArray? = attachments.bytes(id)
    suspend fun shareable(id: String): Pair<Uri, String>? = attachments.shareableUri(id)
    suspend fun shareBytes(name: String, bytes: ByteArray): Uri = attachments.shareBytes(name, bytes)

    /** Opening the share sheet must not lock the app on the way back. */
    fun beforeExternalApp() = lock.suppressLockFor()

    // Leaving the Vault closes it: opening it again asks again.
    override fun onCleared() { DocVault.open = false }
}

private fun decodeImage(bytes: ByteArray?, max: Int): ImageBitmap? {
    bytes ?: return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var s = 1
    while (o.outWidth / s > max * 2 || o.outHeight / s > max * 2) s *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
}

@Composable
private fun rememberThumb(vm: DocsViewModel, a: Attachment?, max: Int): ImageBitmap? {
    val img by produceState<ImageBitmap?>(null, a?.id, max) { value = a?.takeIf { it.mime.startsWith("image/") }?.let { vm.thumb(it, max) } }
    return img
}

// ------------------------------------------------------------------ The Vault

/**
 * The document Vault: a summary (how many, expiring soon, expired), search, type filters and the documents as cards
 * with their first picture; the expiry calendar on its own tab. Files stay encrypted on the phone.
 */
@Composable
fun DocsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onOpenAsset: (String) -> Unit = onOpen, viewModel: DocsViewModel = hiltViewModel()) {
    val title = stringResource(R.string.docs_title)
    VaultGate(title, onBack) {
        val docs by viewModel.docs.collectAsStateWithLifecycle()
        val assets by viewModel.assets.collectAsStateWithLifecycle()
        val files by viewModel.files.collectAsStateWithLifecycle()
        var view by rememberSaveable { mutableStateOf(0) }
        var query by rememberSaveable { mutableStateOf("") }
        var type by rememberSaveable { mutableStateOf("") }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                LiforaTopBar(title, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
                com.lifora.core.ui.SegmentedTabs(listOf(stringResource(R.string.docs_tab_all), stringResource(R.string.docs_tab_calendar)), view, { view = it }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (view == 0) {
                        item(key = "summary") { VaultSummary(docs) }
                        if (docs.isNotEmpty()) {
                            item(key = "search") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LiforaTextField(query, { query = it }, stringResource(R.string.docs_search), leading = Icons.Outlined.Search)
                                    val present = DocTypes.filter { t -> docs.any { it.doc().docType.ifEmpty { "OTHER" } == t } }
                                    if (present.size > 1) {
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilterChip(type.isEmpty(), { type = "" }, label = { Text(stringResource(R.string.mg_all)) })
                                            present.forEach { t ->
                                                val n = docs.count { it.doc().docType.ifEmpty { "OTHER" } == t }
                                                FilterChip(type == t, { type = if (type == t) "" else t }, label = { Text(docLook(t).emoji + " " + stringResource(docTypeLabel(t)) + " · " + LocalAppFormatter.current.number(n.toLong())) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val q = query.trim().lowercase()
                        val shown = docs
                            .filter { type.isEmpty() || it.doc().docType.ifEmpty { "OTHER" } == type }
                            .filter { d -> q.isEmpty() || (listOf(d.title, d.body) + d.tags).any { it.lowercase().contains(q) } }
                            // Expired and soon-expiring first, then the rest by name.
                            .sortedWith(compareBy<Record> { d -> d.dueAt?.let { if (daysUntil(it) <= d.doc().remindDays) 0 else 1 } ?: 1 }.thenBy { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.title })
                        if (docs.isEmpty()) item { EmptyState(Icons.Outlined.Description, stringResource(R.string.docs_empty_title), stringResource(R.string.docs_empty_msg)) }
                        else if (shown.isEmpty()) item { Text(stringResource(R.string.mg_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        // Two cards to a row.
                        shown.chunked(2).forEachIndexed { i, pair ->
                            item(key = "row-" + pair.first().id) {
                                Row(Modifier.reveal(i), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    pair.forEach { d -> DocCard(d, files[d.id].orEmpty(), viewModel, Modifier.weight(1f)) { onOpen(d.id) } }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        expiryCalendar(docs + assets.filter { it.dueAt != null }) { id -> if (assets.any { it.id == id }) onOpenAsset(id) else onOpen(id) }
                    }
                }
            }
            GradientButton(stringResource(R.string.docs_new), onNew, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
        }
    }
}

/** The Vault at a glance: documents kept, expiring soon, expired. */
@Composable
private fun VaultSummary(docs: List<Record>) {
    val f = LocalAppFormatter.current
    val expired = docs.count { d -> d.dueAt?.let { daysUntil(it) < 0 } == true }
    val soon = docs.count { d -> d.dueAt?.let { daysUntil(it) in 0..d.doc().remindDays.toLong() } == true }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(Section.VAULT.gradient)).padding(18.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Lock, null, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.docs_secure_title), style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.docs_encrypted), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(f.number(docs.size.toLong()), stringResource(R.string.docs_stat_total), Modifier.weight(1f))
                Stat(f.number(soon.toLong()), stringResource(R.string.docs_stat_soon), Modifier.weight(1f), warn = soon > 0)
                Stat(f.number(expired.toLong()), stringResource(R.string.docs_stat_expired), Modifier.weight(1f), warn = expired > 0)
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, warn: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = if (warn) 0.28f else 0.16f)).padding(vertical = 10.dp, horizontal = 12.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = if (warn) Color(0xFFFDE68A) else Color.White, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A document as a card: its first picture (or its type's sign), name, type, expiry and how many files. */
@Composable
private fun DocCard(d: Record, files: List<Attachment>, vm: DocsViewModel, modifier: Modifier, onOpen: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val data = d.doc()
    val look = docLook(data.docType.ifEmpty { "OTHER" })
    val img = rememberThumb(vm, files.firstOrNull { it.mime.startsWith("image/") }, 360)
    GlassCard(modifier, onClick = onOpen, contentPadding = PaddingValues(0.dp), shape = RoundedCornerShape(22.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.45f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Brush.linearGradient(look.colors))) {
            if (img != null) {
                Image(img, d.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
            } else {
                Text(look.emoji, style = MaterialTheme.typography.displaySmall, modifier = Modifier.align(Alignment.Center))
            }
            if (files.isNotEmpty()) {
                Text(
                    "📎 " + f.number(files.size.toLong()),
                    style = MaterialTheme.typography.labelMedium, color = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                look.emoji + " " + stringResource(docTypeLabel(data.docType.ifEmpty { "OTHER" })),
                style = MaterialTheme.typography.labelMedium, color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            val exp = d.dueAt
            if (exp == null) {
                Text(stringResource(R.string.docs_no_expiry), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val days = daysUntil(exp)
                when {
                    days < 0 -> Pill(stringResource(R.string.doc_expired), container = ext.expenseContainer, content = ext.expense)
                    days <= data.remindDays -> Pill(stringResource(R.string.doc_expires_in, f.number(days)), container = ext.expenseContainer, content = ext.expense)
                    else -> Pill(f.date(exp), container = ext.incomeContainer, content = ext.income)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ One document

/**
 * One document: a card in its type's colours with the number (hidden until shown, copyable), dates and time left,
 * its pictures to swipe through, and sharing (one PDF, all the files, or the details as text).
 */
@Composable
internal fun DocumentDetail(rec: Record, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, vm: DocsViewModel = hiltViewModel()) {
    VaultGate(rec.title, onBack) {
        val f = LocalAppFormatter.current
        val d = rec.doc()
        val type = d.docType.ifEmpty { "OTHER" }
        val look = docLook(type)
        val files by vm.files.collectAsStateWithLifecycle()
        val mine = files[rec.id].orEmpty()
        val images = mine.filter { it.mime.startsWith("image/") && !it.isSketchLike() }
        var showNumber by rememberSaveable { mutableStateOf(false) }
        var sharing by remember { mutableStateOf(false) }
        var viewing by remember { mutableStateOf<Int?>(null) }
        val context = LocalContext.current
        Column(Modifier.fillMaxSize()) {
            DetailTopBar(rec.title, null, onBack, onEdit, onDelete)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // The document as a card.
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(look.colors)).padding(20.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(look.emoji, style = MaterialTheme.typography.headlineMedium)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(docTypeLabel(type)).uppercase(), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                                Text(rec.title, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (d.number.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (showNumber) d.number else "•••• •••• " + d.number.takeLast(3),
                                    style = MaterialTheme.typography.titleLarge, color = Color.White,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, modifier = Modifier.weight(1f),
                                )
                                com.lifora.core.designsystem.component.ActionIcon(
                                    if (showNumber) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(R.string.doc_show_number),
                                    { showNumber = !showNumber }, tint = Color.White,
                                )
                                com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.doc_copy_number), { copySecret(context, d.number) }, tint = Color.White)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            d.issuedAt?.let { DocDate(stringResource(R.string.doc_issued), f.date(it)) }
                            rec.dueAt?.let { DocDate(stringResource(R.string.doc_expires), f.date(it)) }
                        }
                        rec.dueAt?.let { exp ->
                            val left = daysUntil(exp)
                            val start = d.issuedAt ?: (exp - 365L * 86_400_000L)
                            val used = ((System.currentTimeMillis() - start).toFloat() / (exp - start).coerceAtLeast(1)).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { used }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = if (left <= d.remindDays) Color(0xFFFDE68A) else Color.White, trackColor = Color.White.copy(alpha = 0.25f),
                            )
                            Text(
                                if (left < 0) stringResource(R.string.dt_expired) else stringResource(R.string.dt_days_left, f.number(left)),
                                style = MaterialTheme.typography.titleSmall, color = if (left <= d.remindDays) Color(0xFFFDE68A) else Color.White,
                            )
                        }
                    }
                }
                // Share and edit.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradientButton(stringResource(R.string.doc_share), { sharing = true }, icon = Icons.Outlined.Share, modifier = Modifier.weight(1f))
                    com.lifora.core.designsystem.component.GlassButton(stringResource(com.lifora.core.ui.R.string.action_edit), onEdit, modifier = Modifier.weight(1f))
                }
                // The pictures, to swipe through; tap for full screen (share or save from there).
                if (images.isNotEmpty()) {
                    val pager = rememberPagerState { images.size }
                    HorizontalPager(pager, Modifier.fillMaxWidth().height(230.dp), pageSpacing = 12.dp) { i ->
                        val img = rememberThumb(vm, images[i], 900)
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewing = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (img != null) Image(img, images[i].name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else CircularProgressIndicator()
                            Text(
                                f.number(i + 1L) + " / " + f.number(images.size.toLong()),
                                style = MaterialTheme.typography.labelMedium, color = Color.White,
                                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                RenewalChecklist(rec.id, type)
                if (rec.body.isNotBlank()) DetailSection(stringResource(R.string.life_notes)) { MarkdownText(rec.body) }
                if (rec.tags.isNotEmpty()) Text(rec.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                com.lifora.core.recordui.RecordExtras(EntityTypes.RECORD, rec.id, encrypt = true)
                Spacer(Modifier.height(24.dp))
            }
        }
        if (sharing) DocShareSheet(rec, mine, vm) { sharing = false }
        viewing?.let { i -> FullImages(images, i, vm) { viewing = null } }
    }
}

private fun Attachment.isSketchLike() = name.startsWith("sketch-") || name.startsWith("doodle-")

@Composable
private fun DocDate(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Color.White)
    }
}

/** Copies a document number; Android 13+ is told it is sensitive (not shown in the clipboard preview). */
private fun copySecret(context: Context, text: String) {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("number", text)
    if (Build.VERSION.SDK_INT >= 33) clip.description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) }
    cm.setPrimaryClip(clip)
}

/** Pictures full screen, to swipe; each can be shared on its own. */
@Composable
private fun FullImages(images: List<Attachment>, start: Int, vm: DocsViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = rememberPagerState(initialPage = start) { images.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                val img = rememberThumb(vm, images[i], 1600)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (img != null) Image(img, images[i].name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) else CircularProgressIndicator()
                }
            }
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_close), onDismiss, tint = Color.White)
                Spacer(Modifier.weight(1f))
                com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Share, stringResource(R.string.doc_share_image), {
                    scope.launch { vm.shareable(images[pager.currentPage].id)?.let { (uri, mime) -> shareUris(context, vm, listOf(uri), mime, null) } }
                }, tint = Color.White)
            }
        }
    }
}

/** Opens Android's share sheet for [uris] (read access granted only to the app chosen). */
private fun shareUris(context: Context, vm: DocsViewModel, uris: List<Uri>, mime: String, text: String?) {
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    text?.let { intent.putExtra(Intent.EXTRA_TEXT, it) }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Lets the receiving app read every file (not only the first) on all Android versions.
    intent.clipData = ClipData.newRawUri("", uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    vm.beforeExternalApp()
    runCatching { context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The details as text ("NID · Number: …  · Expires …"), the number only when [full]. */
private fun detailsText(context: Context, f: AppFormatter, rec: Record, full: Boolean): String {
    val d = rec.doc()
    return buildList {
        add(rec.title)
        add(context.getString(R.string.doc_type) + ": " + context.getString(docTypeLabel(d.docType.ifEmpty { "OTHER" })))
        if (d.number.isNotBlank()) add(context.getString(R.string.dt_number) + ": " + if (full) d.number else "•••• " + d.number.takeLast(3))
        d.issuedAt?.let { add(context.getString(R.string.doc_issued) + ": " + f.date(it)) }
        rec.dueAt?.let { add(context.getString(R.string.doc_expires) + ": " + f.date(it)) }
        if (rec.body.isNotBlank()) add("\n" + rec.body.trim())
    }.joinToString("\n")
}

/**
 * Share a document: as one PDF (the details on the first page, then every picture and every page of its PDFs), all
 * its files as they are, or only the details. The full number goes out only when the user turns it on. Shared copies
 * are not encrypted, so the sheet says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DocShareSheet(rec: Record, files: List<Attachment>, vm: DocsViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    var fullNumber by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hasNumber = rec.doc().number.isNotBlank()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.doc_share_title, rec.title), style = MaterialTheme.typography.titleLarge)
            Text("⚠️ " + stringResource(R.string.doc_share_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (hasNumber) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.doc_share_number), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(fullNumber, { fullNumber = it })
                }
            }
            AnimatedVisibility(busy) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            ShareOption(Icons.Outlined.PictureAsPdf, stringResource(R.string.doc_share_pdf), stringResource(R.string.doc_share_pdf_desc), enabled = !busy) {
                busy = true
                scope.launch {
                    val text = detailsText(context, f, rec, fullNumber)
                    val pdf = withContext(Dispatchers.IO) { buildDocPdf(context, rec.title, text, files, vm) }
                    val uri = vm.shareBytes(safeFileName(rec.title) + ".pdf", pdf)
                    busy = false
                    shareUris(context, vm, listOf(uri), "application/pdf", null)
                    onDismiss()
                }
            }
            if (files.isNotEmpty()) {
                ShareOption(Icons.Outlined.Image, stringResource(R.string.doc_share_files, f.number(files.size.toLong())), stringResource(R.string.doc_share_files_desc), enabled = !busy) {
                    busy = true
                    scope.launch {
                        val shared = files.mapNotNull { vm.shareable(it.id) }
                        busy = false
                        if (shared.isNotEmpty()) {
                            val mimes = shared.map { it.second }.distinct()
                            val mime = mimes.singleOrNull() ?: if (mimes.all { it.startsWith("image/") }) "image/*" else "*/*"
                            shareUris(context, vm, shared.map { it.first }, mime, detailsText(context, f, rec, fullNumber))
                        }
                        onDismiss()
                    }
                }
            }
            ShareOption(Icons.Outlined.TextSnippet, stringResource(R.string.doc_share_text), stringResource(R.string.doc_share_text_desc), enabled = !busy) {
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, detailsText(context, f, rec, fullNumber))
                vm.beforeExternalApp()
                runCatching { context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                onDismiss()
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ShareOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = if (enabled) onClick else null, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(icon, Section.VAULT.gradient, size = 40.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun safeFileName(t: String) = t.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "document" }.take(60)

/**
 * One PDF for a document (A4): its details, then each picture on a page of its own and every page of its PDF files.
 * Pictures are scaled to fit; PDFs are drawn page by page. Made in memory from the decrypted files.
 */
internal suspend fun buildDocPdf(context: Context, title: String, details: String, files: List<Attachment>, vm: DocsViewModel): ByteArray {
    val w = 595
    val h = 842
    val margin = 36f
    val pdf = PdfDocument()
    var pageNo = 0
    fun newPage() = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, ++pageNo).create())
    // Page 1: the details.
    newPage().also { page ->
        val c = page.canvas
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; isFakeBoldText = true; color = 0xFF1E1B4B.toInt() }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = 0xFF111827.toInt() }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = 0xFF6B7280.toInt() }
        c.drawRect(0f, 0f, w.toFloat(), 8f, Paint().apply { color = 0xFF7C3AED.toInt() })
        var y = margin + 24f
        c.drawText(title, margin, y, head)
        y += 28f
        details.lines().drop(1).forEach { line ->
            wrap(line, body, w - 2 * margin).forEach { part -> if (y < h - margin) { c.drawText(part, margin, y, body); y += 19f } }
        }
        c.drawText(context.getString(R.string.doc_pdf_footer), margin, h - margin, small)
        pdf.finishPage(page)
    }
    for (a in files) {
        val bytes = vm.bytes(a.id) ?: continue
        when {
            a.mime.startsWith("image/") -> {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sampleFor(bytes, 2000) }) ?: continue
                newPage().also { page -> drawFitted(page.canvas, bmp, w, h, margin); pdf.finishPage(page) }
                bmp.recycle()
            }
            a.mime == "application/pdf" -> {
                // Each page of the PDF drawn as a picture into this PDF.
                val tmp = File(context.cacheDir, "share").apply { mkdirs() }.let { File(it, "tmp-${a.id}.pdf") }
                tmp.writeBytes(bytes)
                runCatching {
                    ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        PdfRenderer(fd).use { r ->
                            for (i in 0 until r.pageCount.coerceAtMost(30)) {
                                r.openPage(i).use { p ->
                                    val scale = 2f
                                    val bmp = Bitmap.createBitmap((p.width * scale).toInt(), (p.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    newPage().also { page -> drawFitted(page.canvas, bmp, w, h, margin); pdf.finishPage(page) }
                                    bmp.recycle()
                                }
                            }
                        }
                    }
                }
                tmp.delete()
            }
        }
    }
    val out = ByteArrayOutputStream()
    pdf.writeTo(out)
    pdf.close()
    return out.toByteArray()
}

private fun sampleFor(bytes: ByteArray, max: Int): Int {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var s = 1
    while (o.outWidth / s > max || o.outHeight / s > max) s *= 2
    return s
}

private fun drawFitted(c: Canvas, bmp: Bitmap, w: Int, h: Int, margin: Float) {
    val boxW = w - 2 * margin
    val boxH = h - 2 * margin
    val s = minOf(boxW / bmp.width, boxH / bmp.height)
    val dw = bmp.width * s
    val dh = bmp.height * s
    val left = (w - dw) / 2
    val top = (h - dh) / 2
    c.drawBitmap(bmp, null, android.graphics.RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun wrap(text: String, p: Paint, width: Float): List<String> {
    if (text.isEmpty()) return listOf("")
    val out = mutableListOf<String>()
    var line = ""
    text.split(' ').forEach { word ->
        val next = if (line.isEmpty()) word else "$line $word"
        if (p.measureText(next) <= width) line = next else { if (line.isNotEmpty()) out += line; line = word }
    }
    if (line.isNotEmpty()) out += line
    return out
}
