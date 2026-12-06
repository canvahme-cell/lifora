package com.lifora.feature.finance

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import javax.inject.Inject

@Serializable data object LegacyRoute

/** Lines of the overview: (heading, lines). Amounts already formatted by the screen. */
data class LegacyData(val accounts: List<Pair<String, Long>>, val owedToMe: List<Pair<String, Long>>, val iOwe: List<Pair<String, Long>>, val assets: List<Pair<String, Long?>>, val documents: List<String>)

@HiltViewModel
class LegacyViewModel @Inject constructor(finance: FinanceRepository, ledger: LedgerRepository, private val records: RecordRepository) : ViewModel() {
    val data: StateFlow<LegacyData?> = combine(finance.catalog, ledger.dues, records.observeKinds(listOf(RecordKind.ASSET, RecordKind.DOCUMENT))) { cat, dues, recs ->
        val open = dues.filter { !it.settled }
        fun who(id: String) = cat.personById[id]?.name ?: "?"
        LegacyData(
            cat.accounts.filter { !it.account.archived }.map { (it.account.name ?: "").ifBlank { it.account.type.name } to it.balanceMinor },
            open.filter { it.due.direction == DueDirection.RECEIVABLE }.map { who(it.due.personId) to it.remainingMinor },
            open.filter { it.due.direction == DueDirection.PAYABLE }.map { who(it.due.personId) to it.remainingMinor },
            recs.filter { it.kind == RecordKind.ASSET }.map { it.title to it.amountMinor },
            recs.filter { it.kind == RecordKind.DOCUMENT && it.title != NOTE_TITLE }.map { it.title },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val instructions = kotlinx.coroutines.flow.MutableStateFlow("")
    init { viewModelScope.launch { instructions.value = note()?.body.orEmpty() } }

    private suspend fun note(): Record? = records.observeKind(RecordKind.DOCUMENT).first().firstOrNull { it.title == NOTE_TITLE }

    /** Kept as a document (in the app's encrypted database), never synced in plain text elsewhere. */
    fun save(text: String) = viewModelScope.launch {
        instructions.value = text
        records.save((note() ?: Record("", RecordKind.DOCUMENT, title = NOTE_TITLE)).copy(body = text))
    }

    companion object { const val NOTE_TITLE = "Legacy note" }
}

/** Everything a trusted person would need to know: an overview made from your data, and your own instructions. */
@Composable
fun LegacyScreen(onBack: () -> Unit, viewModel: LegacyViewModel = hiltViewModel()) {
    val d by viewModel.data.collectAsStateWithLifecycle()
    val saved by viewModel.instructions.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(saved) { if (text.isEmpty()) text = saved }
    var sharing by remember { mutableStateOf(false) }
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    val data = d ?: return
    val sections = listOf(
        stringResource(R.string.lg_accounts) to data.accounts.map { (n, v) -> "$n: ${f.money(v)}" },
        stringResource(R.string.lg_owed_to_me) to data.owedToMe.map { (n, v) -> "$n: ${f.money(v)}" },
        stringResource(R.string.lg_i_owe) to data.iOwe.map { (n, v) -> "$n: ${f.money(v)}" },
        stringResource(R.string.lg_assets) to data.assets.map { (n, v) -> n + (v?.let { ": " + f.money(it) } ?: "") },
        stringResource(R.string.lg_documents) to data.documents,
    ).filter { it.second.isNotEmpty() }
    val title = stringResource(R.string.lg_title)
    val instrLabel = stringResource(R.string.lg_instructions)
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(title, onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = { InfoTip(title, stringResource(R.string.lg_info)) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sections.forEach { (h, lines) ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(h, style = MaterialTheme.typography.titleSmall)
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            LiforaTextField(text, { text = it }, instrLabel, singleLine = false)
            TextButton(onClick = { viewModel.save(text) }) { Text(stringResource(R.string.lg_save)) }
        }
        GradientButton(stringResource(R.string.lg_share), { viewModel.save(text); sharing = true }, modifier = Modifier.fillMaxWidth().padding(16.dp))
    }
    if (sharing) {
        ConfirmDialog(
            stringResource(R.string.lg_share_q), stringResource(R.string.lg_share_warn), stringResource(R.string.lg_share),
            { sharePdf(context, title, sections + (instrLabel to text.lines().filter { it.isNotBlank() })) }, { sharing = false }, destructive = false,
        )
    }
}

private fun sharePdf(context: Context, title: String, sections: List<Pair<String, List<String>>>) {
    val doc = PdfDocument()
    var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    var y = 50f
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f }
    val h = Paint(p).apply { isFakeBoldText = true; textSize = 13f }
    fun line(text: String, paint: Paint) {
        if (y > 800) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, doc.pages.size + 1).create()); y = 50f }
        page.canvas.drawText(text.take(95), 40f, y, paint); y += paint.textSize + 6
    }
    line(title, Paint(h).apply { textSize = 18f })
    sections.forEach { (head, lines) -> y += 6; line(head, h); lines.forEach { line("• $it", p) } }
    doc.finishPage(page)
    val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "legacy-note.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
}
