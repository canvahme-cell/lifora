package com.lifora.feature.life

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Diamond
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
import com.lifora.core.model.records.AssetData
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import javax.inject.Inject

internal val AssetTypes = listOf("GOLD", "SILVER", "GADGET", "APPLIANCE", "VEHICLE", "LAND", "FURNITURE", "OTHER")

internal fun assetTypeLabel(t: String) = when (t) {
    "GOLD" -> R.string.atype_GOLD
    "SILVER" -> R.string.atype_SILVER
    "GADGET" -> R.string.atype_GADGET
    "APPLIANCE" -> R.string.atype_APPLIANCE
    "VEHICLE" -> R.string.atype_VEHICLE
    "LAND" -> R.string.atype_LAND
    "FURNITURE" -> R.string.atype_FURNITURE
    else -> R.string.atype_OTHER
}

internal fun Record.asset(): AssetData = runCatching { typed<AssetData>() }.getOrDefault(AssetData())

/** "1,250.50" → 125050 (paisa). */
internal fun parseMinor(text: String): Long? =
    text.replace(",", "").trim().takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()

internal fun minorText(v: Long?): String = v?.let { BigDecimal.valueOf(it, 2).stripTrailingZeros().toPlainString() }.orEmpty()

@HiltViewModel
class AssetsViewModel @Inject constructor(records: RecordRepository) : ViewModel() {
    val assets: StateFlow<List<Record>> = records.observeKind(RecordKind.ASSET).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun AssetsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, viewModel: AssetsViewModel = hiltViewModel()) {
    val assets by viewModel.assets.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.assets_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    val total = assets.filter { it.asset().countInNetWorth }.sumOf { it.amountMinor ?: 0 }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.assets_total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(f.money(total), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.assets_total_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (assets.isEmpty()) item { EmptyState(Icons.Outlined.Diamond, stringResource(R.string.assets_empty_title), stringResource(R.string.assets_empty_msg)) }
                itemsIndexed(assets.sortedByDescending { it.amountMinor ?: 0 }, key = { _, a -> a.id }) { i, a -> AssetRow(a, Modifier.reveal(i)) { onOpen(a.id) } }
            }
        }
        GradientButton(stringResource(R.string.assets_new), onNew, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
private fun AssetRow(a: Record, modifier: Modifier, onOpen: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val data = a.asset()
    GlassCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(Icons.Outlined.Diamond, Section.ASSETS.gradient, size = 42.dp, iconSize = 21.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    listOfNotNull(stringResource(assetTypeLabel(data.category)), a.amountMinor?.let { f.money(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            a.dueAt?.let { exp ->
                val days = (exp - System.currentTimeMillis()) / 86_400_000L
                when {
                    days < 0 -> Pill(stringResource(R.string.asset_warranty_over), container = ext.expenseContainer, content = ext.expense)
                    days <= data.remindDays -> Pill(stringResource(R.string.doc_expires_in, f.number(days)), container = ext.expenseContainer, content = ext.expense)
                    else -> Pill(stringResource(R.string.asset_warranty_until, f.date(exp)), container = ext.incomeContainer, content = ext.income)
                }
            }
        }
    }
}

@Composable
fun AssetEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    val d = rec.asset()
    var value by rememberSaveable(savedId) { mutableStateOf(minorText(rec.amountMinor)) }
    var paid by rememberSaveable(savedId) { mutableStateOf(minorText(d.purchasePriceMinor)) }
    fun set(n: AssetData) = viewModel.update { it.withData(AssetData.serializer(), n) }
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) R.string.assets_new else R.string.asset_edit), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleField(rec.title, { v -> err = false; viewModel.update { it.copy(title = v) } }, stringResource(R.string.life_title), err)
            SectionLabel(stringResource(R.string.asset_type))
            ChipSelector(AssetTypes.map { ChipOption(it, stringResource(assetTypeLabel(it))) }, d.category.ifEmpty { "OTHER" }, { set(d.copy(category = it)) })
            LiforaTextField(value, { v -> value = v; viewModel.update { it.copy(amountMinor = parseMinor(v), currency = "BDT") } }, stringResource(R.string.asset_value), keyboardType = KeyboardType.Decimal)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.asset_in_net_worth), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(d.countInNetWorth, { set(d.copy(countInNetWorth = it)) })
            }
            DateRow(stringResource(R.string.asset_bought), d.purchasedAt, { set(d.copy(purchasedAt = it)) }, clearable = true)
            LiforaTextField(paid, { v -> paid = v; set(d.copy(purchasePriceMinor = parseMinor(v))) }, stringResource(R.string.asset_paid), keyboardType = KeyboardType.Decimal)
            LiforaTextField(d.shop, { set(d.copy(shop = it)) }, stringResource(R.string.asset_shop))
            LiforaTextField(d.serial, { set(d.copy(serial = it)) }, stringResource(R.string.asset_serial))
            DateRow(stringResource(R.string.asset_warranty), rec.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
            if (rec.dueAt != null) {
                LiforaTextField(d.remindDays.toString(), { v -> v.filter(Char::isDigit).take(3).toIntOrNull()?.let { set(d.copy(remindDays = it)) } }, stringResource(R.string.doc_remind), keyboardType = KeyboardType.Number)
            }
            SectionLabel(stringResource(R.string.life_notes))
            MarkdownEditor(rec.body, { v -> viewModel.update { it.copy(body = v) } })
            TagEditor(rec.tags, { t -> viewModel.update { it.copy(tags = t) } })
            Text(stringResource(R.string.asset_attach_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RecordExtras(EntityTypes.RECORD, savedId, encrypt = false, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { if (rec.title.isBlank()) err = true else viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
}
