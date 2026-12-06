package com.lifora.feature.finance

import com.lifora.core.designsystem.component.ActionIcon

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.AttachmentRepository
import com.lifora.core.data.records.PriceBookRepository
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.scan.ScanEngine
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

data class ReceiptLineDraft(val key: Int, val name: String, val amount: String)

data class ReceiptForm(
    val stage: Int = 0, // 0 = choose a photo, 1 = reading, 2 = review
    val photo: String? = null,
    val source: String = "",
    val shop: String = "",
    val date: Long = System.currentTimeMillis(),
    val total: String = "",
    val lines: List<ReceiptLineDraft> = emptyList(),
    val businessUnitId: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val toPriceBook: Boolean = true,
    val error: Boolean = false,
    val savedId: String? = null,
)

@HiltViewModel
class ReceiptViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val scan: ScanEngine,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val attachments: AttachmentRepository,
    private val priceBook: PriceBookRepository,
    private val translator: com.lifora.core.scan.OfflineTranslator,
) : ViewModel() {
    /** "" idle, "…" translating, "!" the Bangla pack could not be downloaded. */
    val translating = MutableStateFlow("")

    /** English item names and shop → Bangla, on the phone (the pack downloads once). */
    fun toBangla() = viewModelScope.launch {
        translating.value = "…"
        val f = _form.value
        val joined = (listOf(f.shop) + f.lines.map { it.name }).joinToString("\n")
        val out = translator.toBangla(joined)?.lines()
        if (out == null || out.size != f.lines.size + 1) { translating.value = "!"; return@launch }
        _form.update { it.copy(shop = out[0], lines = it.lines.mapIndexed { i, l -> l.copy(name = out[i + 1]) }) }
        translating.value = ""
    }
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    private val _form = MutableStateFlow(ReceiptForm())
    val form: StateFlow<ReceiptForm> = _form.asStateFlow()

    init {
        savedState.get<String>("image")?.takeIf { it.isNotEmpty() }?.let { read(it) }
    }

    fun cameraUri(): Uri = attachments.newCameraUri()

    fun update(block: (ReceiptForm) -> ReceiptForm) = _form.update { block(it).copy(error = false) }

    fun setBusiness(id: String) = update {
        val list = accountsOf(catalog.value, id)
        it.copy(businessUnitId = id, accountId = it.accountId?.takeIf { a -> list.any { x -> x.id == a } } ?: list.firstOrNull()?.id)
    }

    /** Reads the photo (AI when set up, else on the phone) and fills the form. */
    fun read(uri: String) {
        _form.update { it.copy(stage = 1, photo = uri) }
        viewModelScope.launch {
            val cat = finance.catalog.first()
            val last = txns.lastUsed(TxnType.EXPENSE)
            val bu = last.businessUnitId ?: cat.businessUnits.firstOrNull()?.id
            val acc = accountsOf(cat, bu).firstOrNull { it.id == last.accountId }?.id ?: accountsOf(cat, bu).firstOrNull()?.id
            val bytes = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { scanBytes(uri) } }.getOrNull()
            val r = bytes?.let { runCatching { scan.readReceipt(it) }.getOrNull() }
            _form.update { f ->
                f.copy(
                    stage = 2,
                    source = r?.source.orEmpty(),
                    shop = r?.shop.orEmpty(),
                    date = r?.date?.atTime(12, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis(),
                    total = r?.totalMinor?.let { MoneyInput.fromMinor(it) }.orEmpty(),
                    lines = r?.items.orEmpty().mapIndexed { i, it -> ReceiptLineDraft(i, it.name, MoneyInput.fromMinor(it.totalMinor)) },
                    businessUnitId = bu, accountId = acc, categoryId = last.categoryId ?: "cat_groceries",
                )
            }
        }
    }

    private var contentReader: ((String) -> ByteArray?)? = null
    fun bindReader(r: (String) -> ByteArray?) { contentReader = r }
    private fun scanBytes(uri: String): ByteArray? = contentReader?.invoke(uri)

    fun removeLine(key: Int) = update { f -> f.copy(lines = f.lines.filterNot { it.key == key }) }

    fun save(context: android.content.Context) {
        val f = _form.value
        val cat = catalog.value
        val currency = f.accountId?.let { cat.accountById[it]?.currency } ?: cat.baseCurrency
        val total = MoneyInput.toMinor(f.total, Currencies.byCode(currency).minorDigits)
        if (total == null || total <= 0 || f.accountId == null) {
            _form.update { it.copy(error = true) }
            return
        }
        viewModelScope.launch {
            val summary = f.lines.joinToString(", ") { it.name }.take(150)
            val id = txns.save(
                Transaction(
                    id = "", type = TxnType.EXPENSE, amountMinor = total, currency = currency, occurredAt = f.date, accountId = f.accountId,
                    businessUnitId = f.businessUnitId, categoryId = f.categoryId,
                    description = listOf(f.shop, summary).filter { it.isNotBlank() }.joinToString(" · "),
                ),
            )
            // The receipt photo stays with the expense, and its text becomes searchable.
            f.photo?.let { p ->
                runCatching {
                    val attId = attachments.import(Uri.parse(p), EntityTypes.TXN, id, false)
                    if (attId != null) scanBytes(p)?.let { b -> scan.readText(b) }?.let { attachments.saveOcr(attId, it) }
                }
            }
            if (f.toPriceBook) {
                runCatching {
                    priceBook.recordReceipt(
                        f.shop, f.date,
                        f.lines.mapNotNull { l -> MoneyInput.toMinor(l.amount)?.let { PriceBookRepository.ReceiptLine(l.name, "1", "PIECE", it) } },
                        currency, id,
                    )
                }
            }
            _form.update { it.copy(savedId = id) }
        }
    }
}

@Composable
fun ReceiptScreen(onBack: () -> Unit, onSaved: (String) -> Unit, viewModel: ReceiptViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pickCategory by rememberSaveable { mutableStateOf(false) }
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        viewModel.bindReader { u -> runCatching { context.contentResolver.openInputStream(Uri.parse(u))?.use { it.readBytes() } }.getOrNull() }
    }
    LaunchedEffect(form.savedId) { form.savedId?.let(onSaved) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) pendingCamera?.let { viewModel.read(it) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { viewModel.read(it.toString()) } }

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.rc_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        when (form.stage) {
            0 -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.rc_intro), style = MaterialTheme.typography.bodyMedium)
                }
                GradientButton(stringResource(R.string.rc_camera), {
                    val uri = viewModel.cameraUri()
                    pendingCamera = uri.toString()
                    camera.launch(uri)
                }, icon = Icons.Outlined.PhotoCamera, modifier = Modifier.fillMaxWidth())
                GlassButton(stringResource(R.string.rc_gallery), onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth())
            }
            1 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.rc_reading))
                }
            }
            else -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(if (form.source == "ai") R.string.rc_read_ai else R.string.rc_read_phone),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LiforaTextField(form.shop, { v -> viewModel.update { it.copy(shop = v) } }, stringResource(R.string.rc_shop))
                    LiforaTextField(form.total, { v -> viewModel.update { it.copy(total = MoneyInput.sanitize(v)) } }, stringResource(R.string.rc_total), keyboardType = KeyboardType.Decimal)
                    if (form.error) ErrorText(stringResource(R.string.fin_err_amount))
                    DateRow(stringResource(R.string.fin_date), form.date, { v -> v?.let { m -> viewModel.update { it.copy(date = m) } } })
                    Label(stringResource(R.string.fin_business))
                    ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, viewModel::setBusiness)
                    Label(stringResource(R.string.fin_paid_from))
                    ChipSelector(
                        accountsOf(cat, form.businessUnitId, keep = form.accountId).map { ChipOption(it.id, it.label(), FinanceIcons.of(it.type), FinanceIcons.accountColor(it.type)) },
                        form.accountId, { id -> viewModel.update { it.copy(accountId = id) } },
                    )
                    val c = form.categoryId?.let { cat.categoryById[it] }
                    PickerRow(stringResource(R.string.fin_category), c?.label() ?: stringResource(R.string.fin_choose_category), c?.let { FinanceIcons.of(it.icon) } ?: Icons.Outlined.Category, { pickCategory = true })
                    if (form.lines.isNotEmpty()) {
                        val tr by viewModel.translating.collectAsStateWithLifecycle()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label(stringResource(R.string.rc_items))
                            Spacer(Modifier.weight(1f))
                            if (form.lines.any { l -> l.name.none { it in '\u0980'..'\u09FF' } && l.name.any { it.isLetter() } }) {
                                androidx.compose.material3.TextButton(onClick = viewModel::toBangla, enabled = tr != "…") { Text(stringResource(if (tr == "…") R.string.rc_translating else R.string.rc_to_bangla)) }
                            }
                        }
                        if (tr == "!") Text(stringResource(R.string.rc_translate_fail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        form.lines.forEach { l ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(l.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("৳ " + l.amount, style = MaterialTheme.typography.bodyMedium)
                                ActionIcon(Icons.Outlined.Close, stringResource(R.string.fin_delete), { viewModel.removeLine(l.key) }, iconModifier = Modifier.size(18.dp))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.rc_to_price_book), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(form.toPriceBook, { v -> viewModel.update { it.copy(toPriceBook = v) } })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    GradientButton(stringResource(R.string.rc_save), { viewModel.save(context) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    if (pickCategory) {
        PickerSheet(stringResource(R.string.fin_category), categoryItems(cat, CategoryKind.EXPENSE), form.categoryId, { id -> viewModel.update { it.copy(categoryId = id) } }, { pickCategory = false })
    }
}
