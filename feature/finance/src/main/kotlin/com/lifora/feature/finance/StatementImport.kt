package com.lifora.feature.finance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.Statement
import com.lifora.core.model.finance.StatementRow
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.scan.ScanEngine
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object StatementImportRoute

data class ImportState(
    val rows: List<StatementRow> = emptyList(),
    val selected: Set<Int> = emptySet(),
    val duplicates: Set<Int> = emptySet(),
    /** "" idle, "read" reading the file, "none" nothing found, "done:N" imported N. */
    val status: String = "",
)

@HiltViewModel
class StatementImportViewModel @Inject constructor(
    finance: FinanceRepository,
    private val txns: TransactionRepository,
    private val scan: ScanEngine,
) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val account = MutableStateFlow<String?>(null)
    val state = MutableStateFlow(ImportState())

    fun read(context: Context, uri: Uri) = viewModelScope.launch {
        state.value = ImportState(status = "read")
        val mime = context.contentResolver.getType(uri).orEmpty()
        val rows = withContext(Dispatchers.IO) {
            runCatching {
                if (mime.contains("pdf") || uri.toString().endsWith(".pdf", true)) Statement.text(pdfText(context, uri))
                else {
                    val text = context.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) }.orEmpty()
                    Statement.csv(text).ifEmpty { Statement.text(text) }
                }
            }.getOrDefault(emptyList())
        }
        check(rows)
    }

    /** Statement PDFs: each page is drawn and its text read on the phone (no internet). */
    private suspend fun pdfText(context: Context, uri: Uri): String {
        val fd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return ""
        val out = StringBuilder()
        PdfRenderer(fd).use { pdf ->
            for (i in 0 until minOf(pdf.pageCount, 30)) {
                pdf.openPage(i).use { page ->
                    val scale = 2
                    val bmp = Bitmap.createBitmap(page.width * scale, page.height * scale, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val jpeg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
                    out.append(scan.readText(jpeg)).append('\n')
                }
            }
        }
        return out.toString()
    }

    private suspend fun check(rows: List<StatementRow>) {
        val acc = account.value
        val dups = if (acc == null || rows.isEmpty()) emptySet() else {
            val from = rows.minOf { it.date }.minusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val to = rows.maxOf { it.date }.plusDays(2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            Statement.duplicates(rows, txns.allActive().filter { it.occurredAt in from..to }, acc, ZoneId.systemDefault())
        }
        state.value = ImportState(rows, rows.indices.toSet() - dups, dups, if (rows.isEmpty()) "none" else "")
    }

    fun setAccount(id: String) = viewModelScope.launch { account.value = id; check(state.value.rows) }

    fun toggle(i: Int) = state.value.let { s -> state.value = s.copy(selected = if (i in s.selected) s.selected - i else s.selected + i) }

    fun import() = viewModelScope.launch {
        val acc = account.value ?: return@launch
        val cur = catalog.value.accountById[acc]?.currency ?: "BDT"
        val s = state.value
        var n = 0
        s.selected.sorted().forEach { i ->
            val r = s.rows[i]
            val at = r.date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            runCatching { txns.save(Transaction("", if (r.incoming) TxnType.INCOME else TxnType.EXPENSE, r.amountMinor, cur, at, acc, description = r.description.take(200))) }.onSuccess { n++ }
        }
        state.value = ImportState(status = "done:$n")
    }
}

/** Bank / wallet statement (CSV or PDF) → transactions; ones already in the app are found and left out. */
@Composable
fun StatementImportScreen(onBack: () -> Unit, viewModel: StatementImportViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val acc by viewModel.account.collectAsStateWithLifecycle()
    val s by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { viewModel.read(context, it) } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.si_title), onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
                InfoTip(stringResource(R.string.si_title), stringResource(R.string.si_info))
            })
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(R.string.si_account), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(accountChips(cat), acc, viewModel::setAccount)
                }
                item {
                    GlassCard(Modifier.fillMaxWidth(), onClick = { pick.launch(arrayOf("text/*", "application/pdf", "application/vnd.ms-excel", "application/octet-stream")) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Icon(Icons.Outlined.FileUpload, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(stringResource(R.string.si_pick), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.si_pick_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                when {
                    s.status == "read" -> item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.padding(8.dp)); Text(stringResource(R.string.si_reading)) } }
                    s.status == "none" -> item { Text(stringResource(R.string.si_none), color = MaterialTheme.colorScheme.error) }
                    s.status.startsWith("done:") -> item { Text(stringResource(R.string.si_done, s.status.removePrefix("done:").toInt()), color = ext.income, style = MaterialTheme.typography.titleMedium) }
                }
                if (s.rows.isNotEmpty()) item {
                    Text(
                        stringResource(R.string.si_found, s.rows.size, s.duplicates.size) + if (acc == null) "  " + stringResource(R.string.si_pick_account) else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                itemsIndexed(s.rows) { i, r ->
                    val dup = i in s.duplicates
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(i in s.selected, { viewModel.toggle(i) })
                            Column(Modifier.weight(1f)) {
                                Text(r.description.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, textDecoration = if (dup && i !in s.selected) TextDecoration.LineThrough else null)
                                Text(f.date(r.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()) + if (dup) " · " + stringResource(R.string.si_dup) else "",
                                    style = MaterialTheme.typography.bodySmall, color = if (dup) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text((if (r.incoming) "+" else "−") + f.money(r.amountMinor), color = if (r.incoming) ext.income else ext.expense, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
        if (s.rows.isNotEmpty()) GradientButton(
            stringResource(R.string.si_import, s.selected.size), viewModel::import,
            enabled = acc != null && s.selected.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
        )
    }
}
