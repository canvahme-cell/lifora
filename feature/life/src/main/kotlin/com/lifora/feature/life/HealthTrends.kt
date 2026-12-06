package com.lifora.feature.life

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Vital
import com.lifora.core.model.records.VitalFlag
import com.lifora.core.model.records.VitalType
import com.lifora.core.model.records.Vitals
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import javax.inject.Inject

@Serializable data object HealthTrendsRoute

@HiltViewModel
class HealthTrendsViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    /** All health records: the "Vitals" one holds the measurements; others give medicines for the report. */
    val health: StateFlow<List<Record>> = records.observeKind(RecordKind.HEALTH).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val vitals: StateFlow<List<Vital>> = health.map { l -> l.flatMap { r -> runCatching { r.typed<HealthData>().vitals }.getOrDefault(emptyList()) }.sortedByDescending { it.at } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun add(v: Vital, holderTitle: String) = viewModelScope.launch {
        val holder = health.value.firstOrNull { it.title == holderTitle }
        val data = holder?.let { runCatching { it.typed<HealthData>() }.getOrNull() } ?: HealthData()
        records.save((holder ?: Record("", RecordKind.HEALTH, title = holderTitle)).withData(HealthData.serializer(), data.copy(vitals = data.vitals + v)))
    }
}

private fun unit(t: VitalType) = when (t) { VitalType.WEIGHT -> "kg"; VitalType.BP -> "mmHg"; VitalType.SUGAR -> "mmol/L"; VitalType.PULSE -> "bpm" }
private fun show(v: Vital) = (v.value2?.let { d -> "${v.value.toInt()}/${d.toInt()}" } ?: ("%.1f".format(v.value).removeSuffix(".0"))) + " " + unit(v.type)

/** Weight, blood pressure, sugar and pulse over time, with out-of-range marks and a PDF for the doctor. */
@Composable
fun HealthTrendsScreen(onBack: () -> Unit, viewModel: HealthTrendsViewModel = hiltViewModel()) {
    val all by viewModel.vitals.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val type = VitalType.entries[tab]
    val list = all.filter { it.type == type }
    val holder = stringResource(R.string.ht_holder)
    val labels = VitalType.entries.map { stringResource(label(it)) }
    val reportTitle = stringResource(R.string.ht_report_title)
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ht_title), onBack = onBack, backDescription = stringResource(R.string.idea_back), actions = {
            ActionIcon(Icons.Outlined.PictureAsPdf, stringResource(R.string.ht_pdf), { sharePdf(context, reportTitle, all, health, labels, f::date) }, enabled = all.isNotEmpty() || health.isNotEmpty())
            ActionIcon(Icons.Outlined.Add, stringResource(R.string.ht_add), { adding = true })
            InfoTip(stringResource(R.string.ht_title), stringResource(R.string.ht_info))
        })
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SegmentedTabs(labels, tab, { tab = it }) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    if (list.isEmpty()) Text(stringResource(R.string.ht_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else {
                        Vitals.change(list)?.let { c -> Text(stringResource(R.string.ht_change, (if (c > 0) "+" else "") + "%.1f".format(c) + " " + unit(type)), style = MaterialTheme.typography.titleSmall) }
                        Line(list.sortedBy { it.at }, Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp))
                    }
                }
            }
            items(list) { v ->
                val flag = Vitals.flag(v)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(show(v), style = MaterialTheme.typography.bodyLarge)
                        Text(f.dateTime(v.at) + (v.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (flag != VitalFlag.NORMAL) Text(stringResource(if (flag == VitalFlag.HIGH) R.string.ht_high else R.string.ht_low), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (adding) {
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(labels[tab]) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(a, { a = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(stringResource(if (type == VitalType.BP) R.string.ht_sys else R.string.ht_value) + " (" + unit(type) + ")") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (type == VitalType.BP) OutlinedTextField(b, { b = it.filter { c -> c.isDigit() } }, label = { Text(stringResource(R.string.ht_dia)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(note, { note = it.take(60) }, label = { Text(stringResource(R.string.ht_note)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = a.toDoubleOrNull() != null && (type != VitalType.BP || b.toDoubleOrNull() != null), onClick = {
                    viewModel.add(Vital(type, a.toDouble(), b.toDoubleOrNull()?.takeIf { type == VitalType.BP }, System.currentTimeMillis(), note), holder)
                    adding = false
                }) { Text(stringResource(R.string.ht_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.idea_cancel)) } },
        )
    }
}

private fun label(t: VitalType) = when (t) {
    VitalType.WEIGHT -> R.string.ht_weight
    VitalType.BP -> R.string.ht_bp
    VitalType.SUGAR -> R.string.ht_sugar
    VitalType.PULSE -> R.string.ht_pulse
}

@Composable
private fun Line(list: List<Vital>, modifier: Modifier) {
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.tertiary
    Canvas(modifier) {
        if (list.size < 2) return@Canvas
        val vals = list.flatMap { listOfNotNull(it.value, it.value2) }
        val min = vals.min(); val max = vals.max(); val span = (max - min).takeIf { it > 0 } ?: 1.0
        val step = size.width / (list.size - 1)
        fun y(v: Double) = (size.height - (v - min) / span * size.height).toFloat()
        fun draw(sel: (Vital) -> Double?, color: androidx.compose.ui.graphics.Color) {
            val p = Path()
            var started = false
            list.forEachIndexed { i, v -> sel(v)?.let { if (!started) { p.moveTo(i * step, y(it)); started = true } else p.lineTo(i * step, y(it)) } }
            drawPath(p, color, style = Stroke(5f))
            list.forEachIndexed { i, v -> sel(v)?.let { drawCircle(color, 6f, Offset(i * step, y(it))) } }
        }
        draw({ it.value }, c1)
        if (list.any { it.value2 != null }) draw({ it.value2 }, c2)
    }
}

/** A one-page PDF for the doctor: measurements (newest first) and current medicines; opens Android's share sheet. */
private fun sharePdf(context: Context, title: String, vitals: List<Vital>, health: List<Record>, labels: List<String>, date: (Long) -> String) {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val c = page.canvas
    val p = Paint().apply { textSize = 12f; isAntiAlias = true }
    val h = Paint(p).apply { textSize = 18f; isFakeBoldText = true }
    var y = 50f
    c.drawText(title, 40f, y, h); y += 28f
    VitalType.entries.forEach { t ->
        val l = vitals.filter { it.type == t }.take(12)
        if (l.isEmpty()) return@forEach
        c.drawText(labels[t.ordinal], 40f, y, Paint(p).apply { isFakeBoldText = true }); y += 18f
        l.forEach { v ->
            val mark = when (Vitals.flag(v)) { VitalFlag.HIGH -> "  (high)"; VitalFlag.LOW -> "  (low)"; else -> "" }
            c.drawText(date(v.at) + "    " + show(v) + mark + (if (v.note.isNotBlank()) "    " + v.note else ""), 52f, y, p); y += 16f
        }
        y += 10f
    }
    val meds = health.flatMap { r -> runCatching { r.typed<HealthData>().medicines }.getOrDefault(emptyList()) }.filter { it.name.isNotBlank() }
    if (meds.isNotEmpty() && y < 760) {
        c.drawText("Medicines", 40f, y, Paint(p).apply { isFakeBoldText = true }); y += 18f
        meds.take(20).forEach { m -> if (y < 820) { c.drawText("• " + m.name + listOf(m.dose, m.times.joinToString(", ")).filter { it.isNotBlank() }.joinToString("  ", "  "), 52f, y, p); y += 16f } }
    }
    doc.finishPage(page)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "health-report.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
}
