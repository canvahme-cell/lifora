package com.lifora.feature.life

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.CollectionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.CollectionDef
import com.lifora.core.model.records.CollectionValues
import com.lifora.core.model.records.CollectionView
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.FieldDef
import com.lifora.core.model.records.FieldKind
import com.lifora.core.model.records.Record
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun fkindLabel(k: FieldKind) = when (k) {
    FieldKind.TEXT -> R.string.fkind_TEXT
    FieldKind.LONG_TEXT -> R.string.fkind_LONG_TEXT
    FieldKind.NUMBER -> R.string.fkind_NUMBER
    FieldKind.MONEY -> R.string.fkind_MONEY
    FieldKind.DATE -> R.string.fkind_DATE
    FieldKind.SELECT -> R.string.fkind_SELECT
    FieldKind.MULTI_SELECT -> R.string.fkind_MULTI_SELECT
    FieldKind.CHECKBOX -> R.string.fkind_CHECKBOX
    FieldKind.PERSON -> R.string.fkind_PERSON
    FieldKind.BUSINESS -> R.string.fkind_BUSINESS
    FieldKind.RATING -> R.string.fkind_RATING
    FieldKind.LINK -> R.string.fkind_LINK
}

internal fun viewLabel(v: CollectionView) = when (v) {
    CollectionView.LIST -> R.string.view_LIST
    CollectionView.CARDS -> R.string.view_CARDS
    CollectionView.TABLE -> R.string.view_TABLE
}

@HiltViewModel
class CollectionsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: CollectionRepository,
    private val records: RecordRepository,
    finance: FinanceRepository,
) : ViewModel() {
    private val argId: String = savedState.get<String>("id").orEmpty()
    val defs: StateFlow<List<CollectionDef>> = repo.collections.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val items: StateFlow<List<Record>> = if (argId.isEmpty()) MutableStateFlow(emptyList()) else records.observeCollection(argId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val draft = MutableStateFlow<CollectionDef?>(null)
    val done = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            draft.value = if (argId.isEmpty()) CollectionDef("", "") else repo.collections.first().firstOrNull { it.id == argId }
        }
    }

    fun update(block: (CollectionDef) -> CollectionDef) { draft.value = draft.value?.let(block) }
    fun save() = viewModelScope.launch {
        draft.value?.let { repo.save(it) }
        done.value = true
    }
    fun delete() = viewModelScope.launch {
        if (argId.isNotEmpty()) repo.delete(argId)
        done.value = true
    }
}

@Composable
fun CollectionsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val defs by viewModel.defs.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.coll_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (defs.isEmpty()) item { EmptyState(Icons.Outlined.ViewModule, stringResource(R.string.coll_empty_title), stringResource(R.string.coll_empty_msg), actionLabel = stringResource(R.string.coll_new), onAction = onNew) }
                itemsIndexed(defs, key = { _, d -> d.id }) { i, d ->
                    GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { onOpen(d.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GradientIcon(FinanceIcons.of(d.icon), FinanceIcons.gradient(d.color), size = 44.dp, iconSize = 22.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text(d.fields.joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        if (defs.isNotEmpty()) GradientButton(stringResource(R.string.coll_new), onNew, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
fun CollectionDefEditorScreen(onBack: () -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val d by viewModel.draft.collectAsStateWithLifecycle()
    val done by viewModel.done.collectAsStateWithLifecycle()
    var addField by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var err by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(done) { if (done) onBack() }
    val def = d ?: return
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(if (def.id.isEmpty()) R.string.coll_new else R.string.coll_edit), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
            if (def.id.isNotEmpty()) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.life_delete), { confirm = true })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleField(def.name, { v -> err = null; viewModel.update { it.copy(name = v) } }, stringResource(R.string.coll_name), err == R.string.life_err_title)
            SectionLabel(stringResource(R.string.life_color))
            ChipSelector(FinanceIcons.colors.map { ChipOption(it, "●", color = it) }, def.color, { c -> viewModel.update { it.copy(color = c) } })
            SectionLabel(stringResource(R.string.coll_fields))
            Text(stringResource(R.string.coll_title_field), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            def.fields.forEachIndexed { i, fd ->
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 14.dp, end = 0.dp, top = 6.dp, bottom = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fd.label, style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(fkindLabel(fd.kind)) + if (fd.options.isNotEmpty()) " · " + fd.options.joinToString(", ") else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (i > 0) ActionIcon(Icons.Outlined.KeyboardArrowUp, stringResource(com.lifora.core.ui.R.string.action_move_up), { viewModel.update { it.copy(fields = it.fields.toMutableList().apply { add(i - 1, removeAt(i)) }) } })
                        if (i < def.fields.lastIndex) ActionIcon(Icons.Outlined.KeyboardArrowDown, stringResource(com.lifora.core.ui.R.string.action_move_down), { viewModel.update { it.copy(fields = it.fields.toMutableList().apply { add(i + 1, removeAt(i)) }) } })
                        ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { viewModel.update { it.copy(fields = it.fields.filterIndexed { j, _ -> j != i }) } })
                    }
                }
            }
            GlassButton(stringResource(R.string.coll_add_field), { addField = true }, modifier = Modifier.fillMaxWidth())
            if (err == R.string.coll_need_field) Text(stringResource(R.string.coll_need_field), color = MaterialTheme.colorScheme.error)
            SectionLabel(stringResource(R.string.coll_view))
            ChipSelector(CollectionView.entries.map { ChipOption(it, stringResource(viewLabel(it))) }, def.view, { v -> viewModel.update { it.copy(view = v) } })
            val moneyFields = def.fields.filter { it.kind == FieldKind.MONEY || it.kind == FieldKind.NUMBER }
            if (moneyFields.isNotEmpty()) {
                SectionLabel(stringResource(R.string.coll_money_field))
                ChipSelector(listOf(ChipOption<String?>(null, stringResource(R.string.life_none))) + moneyFields.map { ChipOption<String?>(it.key, it.label) }, def.moneyFieldKey, { k -> viewModel.update { it.copy(moneyFieldKey = k) } })
            }
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = {
                err = when {
                    def.name.isBlank() -> R.string.life_err_title
                    def.fields.isEmpty() -> R.string.coll_need_field
                    else -> null
                }
                if (err == null) viewModel.save()
            }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (addField) {
        var label by rememberSaveable { mutableStateOf("") }
        var kind by rememberSaveable { mutableStateOf(FieldKind.TEXT) }
        var options by rememberSaveable { mutableStateOf("") }
        FormSheet(
            onDismissRequest = { addField = false },
            title = { Text(stringResource(R.string.coll_add_field)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(label, { label = it }, stringResource(R.string.coll_field_label))
                    SectionLabel(stringResource(R.string.coll_field_kind))
                    ChipSelector(FieldKind.entries.map { ChipOption(it, stringResource(fkindLabel(it))) }, kind, { kind = it })
                    if (kind == FieldKind.SELECT || kind == FieldKind.MULTI_SELECT) LiforaTextField(options, { options = it }, stringResource(R.string.coll_options), singleLine = false, minLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val key = "f" + System.currentTimeMillis().toString(36)
                    viewModel.update { it.copy(fields = it.fields + FieldDef(key, label.trim(), kind, options.lines().map(String::trim).filter(String::isNotEmpty))) }
                    addField = false
                }, enabled = label.isNotBlank()) { Text(stringResource(R.string.life_add)) }
            },
            dismissButton = { TextButton(onClick = { addField = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
    if (confirm) ConfirmDialog(stringResource(R.string.coll_delete_q), stringResource(R.string.coll_delete_msg), stringResource(R.string.life_delete), viewModel::delete, { confirm = false })
}

/** Display text of one field value. */
@Composable
internal fun fieldText(fd: FieldDef, v: String?, cat: FinanceCatalog): String {
    val f = LocalAppFormatter.current
    if (v.isNullOrBlank()) return ""
    return when (fd.kind) {
        FieldKind.MONEY -> v.toLongOrNull()?.let { f.money(it) } ?: v
        FieldKind.DATE -> v.toLongOrNull()?.let { f.date(it) } ?: v
        FieldKind.CHECKBOX -> if (v == "true") "✓" else "✗"
        FieldKind.PERSON -> cat.personById[v]?.name ?: ""
        FieldKind.BUSINESS -> cat.businessById[v]?.label() ?: ""
        FieldKind.RATING -> "★".repeat(v.toIntOrNull() ?: 0)
        FieldKind.MULTI_SELECT -> v.lines().joinToString(", ")
        FieldKind.NUMBER -> f.digits(v)
        else -> v
    }
}

@Composable
fun CollectionItemsScreen(onBack: () -> Unit, onEditDef: (String) -> Unit, onOpenItem: (String) -> Unit, onNewItem: (String) -> Unit, viewModel: CollectionsViewModel = hiltViewModel()) {
    val d by viewModel.draft.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val def = d ?: return
    val values = items.associate { it.id to runCatching { it.typed<CollectionValues>().values }.getOrDefault(emptyMap()) }
    val shown = items.filter { q.isBlank() || values[it.id].orEmpty().values.any { v -> v.contains(q, true) } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(def.name, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
                GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.life_edit), { onEditDef(def.id) })
            }
            Column(Modifier.padding(horizontal = 16.dp)) { LiforaTextField(q, { q = it }, stringResource(R.string.life_search), leading = Icons.Outlined.Search) }
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) {
                Text(stringResource(R.string.coll_items_empty), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else when (def.view) {
                CollectionView.TABLE -> Column(Modifier.horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Row { def.fields.forEach { Text(it.label, Modifier.width(140.dp).padding(6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) } }
                    shown.forEach { item ->
                        GlassCard(Modifier.padding(vertical = 3.dp), onClick = { onOpenItem(item.id) }, contentPadding = PaddingValues(vertical = 6.dp)) {
                            Row { def.fields.forEach { fd -> Text(fieldText(fd, values[item.id]?.get(fd.key), cat), Modifier.width(140.dp).padding(horizontal = 6.dp), maxLines = 2, style = MaterialTheme.typography.bodyMedium) } }
                        }
                    }
                    Spacer(Modifier.height(110.dp))
                }
                CollectionView.CARDS -> LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.id }) { item ->
                        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenItem(item.id) }) {
                            def.fields.take(5).forEachIndexed { i, fd ->
                                val t = fieldText(fd, values[item.id]?.get(fd.key), cat)
                                if (t.isNotBlank()) Text(if (i == 0) t else "${fd.label}: $t", style = if (i == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                        }
                    }
                }
                CollectionView.LIST -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { item ->
                        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenItem(item.id) }) {
                            val v = values[item.id].orEmpty()
                            Text(item.title.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium)
                            Text(def.fields.drop(1).mapNotNull { fd -> fieldText(fd, v[fd.key], cat).takeIf { it.isNotBlank() }?.let { "${fd.label}: $it" } }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.coll_new_item), { onNewItem(def.id) }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun CollectionItemEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val defs by viewModel.collectionDefs.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var personFor by rememberSaveable { mutableStateOf<String?>(null) }
    var txnSheet by rememberSaveable { mutableStateOf(false) }
    var txnDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val item = r ?: return
    val def = defs.firstOrNull { it.id == item.collectionId } ?: return
    val values = runCatching { item.typed<CollectionValues>().values }.getOrDefault(emptyMap())
    fun set(key: String, v: String) {
        val nv = values + (key to v)
        viewModel.update {
            it.withData(CollectionValues.serializer(), CollectionValues(nv)).copy(title = def.fields.firstOrNull()?.let { fd -> nv[fd.key] }.orEmpty().take(120))
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(def.name, onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            def.fields.forEach { fd ->
                val v = values[fd.key].orEmpty()
                when (fd.kind) {
                    FieldKind.TEXT, FieldKind.LINK -> LiforaTextField(v, { set(fd.key, it) }, fd.label, keyboardType = if (fd.kind == FieldKind.LINK) KeyboardType.Uri else KeyboardType.Text)
                    FieldKind.LONG_TEXT -> LiforaTextField(v, { set(fd.key, it) }, fd.label, singleLine = false, minLines = 3)
                    FieldKind.NUMBER -> LiforaTextField(v, { set(fd.key, com.lifora.core.common.MoneyInput.sanitize(it, 3)) }, fd.label, keyboardType = KeyboardType.Decimal, decimals = 3)
                    FieldKind.MONEY -> GlassCard(Modifier.fillMaxWidth()) {
                        var text by rememberSaveable(fd.key) { mutableStateOf(v.toLongOrNull()?.let { com.lifora.core.common.MoneyInput.fromMinor(it) }.orEmpty()) }
                        AmountField(text, { t -> text = t; set(fd.key, com.lifora.core.common.MoneyInput.toMinor(t)?.toString().orEmpty()) }, "৳", label = fd.label)
                    }
                    FieldKind.DATE -> DateRow(fd.label, v.toLongOrNull(), { set(fd.key, it?.toString().orEmpty()) }, clearable = true)
                    FieldKind.SELECT -> {
                        SectionLabel(fd.label)
                        ChipSelector(fd.options.map { ChipOption(it, it) }, v.ifEmpty { null }, { set(fd.key, it) })
                    }
                    FieldKind.MULTI_SELECT -> {
                        SectionLabel(fd.label)
                        val sel = v.lines().filter { it.isNotEmpty() }
                        ChipSelector(fd.options.map { ChipOption(it, (if (it in sel) "✓ " else "") + it) }, null, { o -> set(fd.key, (if (o in sel) sel - o else sel + o).joinToString("\n")) })
                    }
                    FieldKind.CHECKBOX -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fd.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(v == "true", { set(fd.key, it.toString()) })
                    }
                    FieldKind.PERSON -> PickerRow(fd.label, cat.personById[v]?.name ?: stringResource(R.string.life_none), Icons.Outlined.Person, { personFor = fd.key })
                    FieldKind.BUSINESS -> {
                        SectionLabel(fd.label)
                        ChipSelector(cat.businessUnits.filter { !it.archived }.map { ChipOption(it.id, it.label(), color = it.color) }, v.ifEmpty { null }, { set(fd.key, it) })
                    }
                    FieldKind.RATING -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fd.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        (1..5).forEach { n ->
                            ActionIcon(if ((v.toIntOrNull() ?: 0) >= n) Icons.Filled.Star else Icons.Outlined.StarOutline, stringResource(com.lifora.core.ui.R.string.action_rate, n), { set(fd.key, n.toString()) }, tint = Color(0xFFF59E0B))
                        }
                    }
                }
            }
            if (def.moneyFieldKey != null && values[def.moneyFieldKey].orEmpty().isNotEmpty()) {
                GlassButton(stringResource(R.string.coll_create_txn), { txnSheet = true }, modifier = Modifier.fillMaxWidth())
                if (txnDone) Text(stringResource(R.string.coll_txn_done), color = LiforaThemeExtras.colors.income, style = MaterialTheme.typography.bodySmall)
            }
            RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
    personFor?.let { key ->
        PickerSheet(stringResource(R.string.life_person), cat.people.map { PickItem(it.id, it.name) }, values[key], { set(key, it) }, { personFor = null })
    }
    if (txnSheet) {
        val field = def.fields.firstOrNull { it.key == def.moneyFieldKey }
        val raw = values[def.moneyFieldKey].orEmpty()
        val amount = if (field?.kind == FieldKind.MONEY) raw.toLongOrNull() else com.lifora.core.common.MoneyInput.toMinor(raw)
        var type by rememberSaveable { mutableStateOf(TxnType.EXPENSE) }
        var acc by rememberSaveable { mutableStateOf(cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
        val businessField = def.fields.firstOrNull { it.kind == FieldKind.BUSINESS }?.let { values[it.key] }
        FormSheet(
            onDismissRequest = { txnSheet = false },
            title = { Text(stringResource(R.string.coll_create_txn)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(amount?.let { LocalAppFormatter.current.money(it) } ?: "—", style = MaterialTheme.typography.headlineMedium)
                    ChipSelector(listOf(ChipOption(TxnType.EXPENSE, stringResource(R.string.life_expense)), ChipOption(TxnType.INCOME, stringResource(R.string.life_income))), type, { type = it })
                    SectionLabel(stringResource(R.string.life_account))
                    ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label()) }, acc, { acc = it })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val a = acc
                    if (amount != null && amount > 0 && a != null) {
                        viewModel.createTransaction(type, amount, a, businessField?.ifEmpty { null }, "${def.name}: ${item.title}")
                        txnDone = true
                        txnSheet = false
                    }
                }) { Text(stringResource(R.string.life_save)) }
            },
            dismissButton = { TextButton(onClick = { txnSheet = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
}

