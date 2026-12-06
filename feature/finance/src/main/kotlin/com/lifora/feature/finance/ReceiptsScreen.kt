package com.lifora.feature.finance

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.AttachmentRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.records.Attachment
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.ZoneId
import javax.inject.Inject

@Serializable data object ReceiptsRoute

data class ReceiptRow(val file: Attachment, val txn: Transaction?)

@HiltViewModel
class ReceiptsViewModel @Inject constructor(
    private val files: AttachmentRepository,
    private val txns: TransactionRepository,
    private val records: RecordRepository,
) : ViewModel() {
    val rows: StateFlow<List<ReceiptRow>> = files.observeAllOf(EntityTypes.TXN).map { l -> l.map { ReceiptRow(it, txns.get(it.ownerId)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun image(a: Attachment): ByteArray? = if (a.mime.startsWith("image/")) files.bytes(a.id) else null

    /** Keeps the bought thing with its warranty end, so Lifora reminds before it runs out. */
    fun addWarranty(row: ReceiptRow, months: Int, name: String) = viewModelScope.launch {
        val t = row.txn ?: return@launch
        val end = java.time.Instant.ofEpochMilli(t.occurredAt).atZone(ZoneId.systemDefault()).plusMonths(months.toLong()).toInstant().toEpochMilli()
        records.save(Record("", RecordKind.ASSET, title = name.ifBlank { t.description.take(60) }, amountMinor = t.amountMinor, currency = t.currency, dueAt = end))
    }
}

/** All receipts kept with transactions: picture, amount, date; tap to open the transaction, or add its warranty. */
@Composable
fun ReceiptsScreen(onBack: () -> Unit, onOpenTxn: (String) -> Unit, viewModel: ReceiptsViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var warranty by remember { mutableStateOf<ReceiptRow?>(null) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.rv_title), onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
            InfoTip(stringResource(R.string.rv_title), stringResource(R.string.rv_info))
        })
        if (rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Icons.Outlined.ReceiptLong, stringResource(R.string.rv_empty_title), stringResource(R.string.rv_empty_msg))
            }
            return@Column
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows, key = { it.file.id }) { r ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { r.txn?.let { onOpenTxn(it.id) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bytes by produceState<ByteArray?>(null, r.file.id) { value = viewModel.image(r.file) }
                        val bmp = remember(bytes) { bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
                        if (bmp != null) {
                            Image(bmp, null, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                        } else {
                            Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(48.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.txn?.description?.ifBlank { null } ?: r.file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(r.txn?.let { f.money(it.amountMinor, it.currency) }, r.txn?.let { f.date(it.occurredAt) }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (r.txn != null) TextButton(onClick = { warranty = r }) { Text(stringResource(R.string.rv_warranty)) }
                    }
                }
            }
        }
    }
    warranty?.let { r ->
        var months by remember { mutableStateOf("12") }
        var name by remember { mutableStateOf(r.txn?.description?.take(60).orEmpty()) }
        AlertDialog(
            onDismissRequest = { warranty = null },
            title = { Text(stringResource(R.string.rv_warranty)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.rv_item)) }, singleLine = true)
                    OutlinedTextField(months, { v -> months = v.filter { it.isDigit() }.take(3) }, label = { Text(stringResource(R.string.rv_months)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text(stringResource(R.string.rv_warranty_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = (months.toIntOrNull() ?: 0) > 0, onClick = { viewModel.addWarranty(r, months.toInt(), name); warranty = null }) { Text(stringResource(R.string.rv_save)) }
            },
            dismissButton = { TextButton(onClick = { warranty = null }) { Text(stringResource(R.string.rv_cancel)) } },
        )
    }
}
