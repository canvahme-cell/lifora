package com.lifora.feature.life

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.GuideEntryData
import com.lifora.core.model.records.MedGuide
import com.lifora.core.model.records.Record
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.MarkdownText
import com.lifora.core.ui.Section
import com.lifora.core.ui.TagEditor

private fun Record.guide(): GuideEntryData = runCatching { typed<GuideEntryData>() }.getOrDefault(GuideEntryData())

/** Icons to pick for a tip. */
private val TIP_ICONS = listOf("💡", "🥗", "💧", "🏃", "😴", "❤️", "🧠", "🦷", "👶", "🤰", "🧴", "🩺")

/** The text shared for a guide entry. */
private fun shareText(r: Record, d: GuideEntryData): String = buildList {
    add((d.icon.ifBlank { if (d.type == GuideEntryData.MED) "💊" else "💡" }) + " " + r.title)
    if (d.brands.isNotBlank()) add(d.brands)
    listOf(d.use, d.how, d.caution).filter { it.isNotBlank() }.forEach { add(it) }
    if (r.body.isNotBlank()) add(r.body.trim())
    if (d.source.isNotBlank()) add(d.source)
}.joinToString("\n\n")

/**
 * The user's own guide entry: a tip (its text and where it came from) or a medicine (what it is for, how it works,
 * what to watch for). Can be shared, edited, linked to tasks, notes or medicines, and given files.
 */
@Composable
internal fun GuideEntryDetail(rec: Record, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val d = rec.guide()
    val med = d.type == GuideEntryData.MED
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        DetailTopBar(stringResource(if (med) R.string.mg_own_med else R.string.mg_own_tip), null, onBack, onEdit, onDelete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(Section.HEALTH.gradient)).padding(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text((d.icon.ifBlank { if (med) "💊" else "💡" }), style = MaterialTheme.typography.displaySmall)
                    Text(rec.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                    if (med && d.brands.isNotBlank()) Text(stringResource(R.string.mg_brands, d.brands), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                    if (med && d.group.isNotBlank()) Text(guideGroupLabel(d.group) + if (d.rx) "  ·  ℞ " + stringResource(R.string.mg_rx) else "", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.9f))
                }
            }
            if (med) {
                if (d.use.isNotBlank()) DetailSection("🎯 " + stringResource(R.string.mg_use)) { Text(d.use, style = MaterialTheme.typography.bodyLarge) }
                if (d.how.isNotBlank()) DetailSection("⚙️ " + stringResource(R.string.mg_how)) { Text(d.how, style = MaterialTheme.typography.bodyLarge) }
                if (d.caution.isNotBlank()) DetailSection("⚠️ " + stringResource(R.string.mg_caution)) { Text(d.caution, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
            }
            if (rec.body.isNotBlank()) DetailSection(stringResource(if (med) R.string.life_notes else R.string.mg_tip_text)) { MarkdownText(rec.body) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton(stringResource(R.string.mg_share), {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(rec, d))
                    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, icon = Icons.Outlined.Share, modifier = Modifier.weight(1f))
                if (d.source.isNotBlank()) {
                    GlassButton(stringResource(R.string.mg_open_source), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.source)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, modifier = Modifier.weight(1f))
                }
            }
            Text(stringResource(R.string.mg_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            com.lifora.core.recordui.RecordExtras(EntityTypes.RECORD, rec.id)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Writing a guide entry: a tip (icon, title, text, link) or a medicine (group, brands, use, how, caution, ℞). */
@Composable
fun GuideEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    val d = rec.guide()
    val med = d.type == GuideEntryData.MED
    fun set(n: GuideEntryData) = viewModel.update { it.withData(GuideEntryData.serializer(), n) }
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) (if (med) R.string.mg_add_med else R.string.mg_add_tip) else (if (med) R.string.mg_own_med else R.string.mg_own_tip)), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!med, { set(d.copy(type = GuideEntryData.TIP)) }, label = { Text("💡 " + stringResource(R.string.mg_tips)) })
                FilterChip(med, { set(d.copy(type = GuideEntryData.MED)) }, label = { Text("💊 " + stringResource(R.string.mg_medicines)) })
            }
            TitleField(rec.title, { v -> err = false; viewModel.update { it.copy(title = v) } }, stringResource(if (med) R.string.mg_med_name else R.string.mg_tip_title), err)
            if (med) {
                SectionLabel(stringResource(R.string.mg_group))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MedGuide.groups.forEach { g -> FilterChip(d.group == g, { set(d.copy(group = if (d.group == g) "" else g)) }, label = { Text(guideGroupLabel(g)) }) }
                }
                LiforaTextField(d.brands, { set(d.copy(brands = it)) }, stringResource(R.string.mg_brands_field))
                LiforaTextField(d.use, { set(d.copy(use = it)) }, stringResource(R.string.mg_use), singleLine = false, minLines = 2)
                LiforaTextField(d.how, { set(d.copy(how = it)) }, stringResource(R.string.mg_how), singleLine = false, minLines = 2)
                LiforaTextField(d.caution, { set(d.copy(caution = it)) }, stringResource(R.string.mg_caution), singleLine = false, minLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("℞ " + stringResource(R.string.mg_rx_field), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(d.rx, { set(d.copy(rx = it)) })
                }
                SectionLabel(stringResource(R.string.life_notes))
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TIP_ICONS.forEach { i -> FilterChip(d.icon == i, { set(d.copy(icon = i)) }, label = { Text(i) }) }
                }
                SectionLabel(stringResource(R.string.mg_tip_text))
            }
            MarkdownEditor(rec.body, { v -> viewModel.update { it.copy(body = v) } })
            LiforaTextField(d.source, { set(d.copy(source = it.trim())) }, stringResource(R.string.mg_source), leading = Icons.Outlined.Link)
            TagEditor(rec.tags, { t -> viewModel.update { it.copy(tags = t) } })
            com.lifora.core.recordui.RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { if (rec.title.isBlank()) err = true else viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
}
