package com.lifora.feature.life

import com.lifora.core.designsystem.component.ActionIcon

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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MedicalInformation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.LabTest
import com.lifora.core.model.records.Medicine
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.TagEditor
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HealthViewModel @Inject constructor(records: RecordRepository, finance: FinanceRepository) : ViewModel() {
    val records: StateFlow<List<Record>> = records.observeKind(RecordKind.HEALTH).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
}

@Composable
fun HealthScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: (personId: String) -> Unit, onTrends: () -> Unit = {}, onEmergency: () -> Unit = {}, viewModel: HealthViewModel = hiltViewModel()) {
    val all by viewModel.records.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var profile by rememberSaveable { mutableStateOf("") } // "" = me
    var extra by rememberSaveable { mutableStateOf(listOf<String>()) }
    var pick by rememberSaveable { mutableStateOf(false) }
    val members = (all.mapNotNull { it.personId } + extra).distinct()
    val shown = all.filter { (it.personId ?: "") == profile }.sortedByDescending { it.startAt ?: it.createdAt }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.health_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back), actions = {
                com.lifora.core.designsystem.component.GlassIconButton(androidx.compose.material.icons.Icons.Outlined.MedicalInformation, stringResource(R.string.em_screen), onEmergency)
                com.lifora.core.designsystem.component.GlassIconButton(androidx.compose.material.icons.Icons.Outlined.MonitorHeart, stringResource(R.string.ht_title), onTrends)
            })
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ChipSelector(
                        listOf(ChipOption("", stringResource(R.string.health_me), color = 0xFFF43F5E)) +
                            members.map { id -> ChipOption(id, cat.personById[id]?.name ?: "?", color = 0xFFEC4899) },
                        profile, { profile = it },
                        onAdd = { pick = true }, addLabel = stringResource(R.string.health_add_member),
                    )
                }
                item { Disclaimer() }
                if (shown.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.health_empty_title), stringResource(R.string.health_empty_msg)) }
                itemsIndexed(shown, key = { _, r -> r.id }) { i, r ->
                    val d = runCatching { r.typed<HealthData>() }.getOrDefault(HealthData())
                    GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { onOpen(r.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.date(r.startAt ?: r.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val sub = listOf(d.diagnosis, d.doctor, d.medicines.joinToString(", ") { it.name }).filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.health_new), { onNew(profile) }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (pick) {
        PickerSheet(stringResource(R.string.health_add_member), cat.people.map { PickItem(it.id, it.name, it.relationship.ifBlank { null }) }, null, { id ->
            extra = extra + id
            profile = id
        }, { pick = false })
    }
}

@Composable
internal fun Disclaimer() {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.health_disclaimer), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun HealthEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    var costSheet by rememberSaveable { mutableStateOf(false) }
    var costDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    val d = runCatching { rec.typed<HealthData>() }.getOrDefault(HealthData())
    fun set(n: HealthData) = viewModel.update { it.withData(HealthData.serializer(), n) }
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(if (savedId.isEmpty()) R.string.health_new else R.string.health_edit) + (rec.personId?.let { cat.personById[it]?.name }?.let { " · $it" } ?: ""), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TitleField(rec.title, { v -> err = false; viewModel.update { it.copy(title = v) } }, stringResource(R.string.health_problem), err)
            DateRow(stringResource(R.string.life_date), rec.startAt, { v -> v?.let { m -> viewModel.update { it.copy(startAt = m) } } })
            LiforaTextField(d.symptoms, { set(d.copy(symptoms = it)) }, stringResource(R.string.health_symptoms), singleLine = false)
            LiforaTextField(d.diagnosis, { set(d.copy(diagnosis = it)) }, stringResource(R.string.health_diagnosis))
            LiforaTextField(d.doctor, { set(d.copy(doctor = it)) }, stringResource(R.string.health_doctor))
            LiforaTextField(d.hospital, { set(d.copy(hospital = it)) }, stringResource(R.string.health_hospital))
            SectionLabel(stringResource(R.string.health_medicines))
            d.medicines.forEachIndexed { i, m ->
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 10.dp, end = 0.dp, top = 6.dp, bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("💊 ${i + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(medicines = d.medicines.filterIndexed { j, _ -> j != i })) })
                    }
                    fun upd(x: Medicine) = set(d.copy(medicines = d.medicines.mapIndexed { j, o -> if (j == i) x else o }))
                    Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiforaTextField(m.name, { upd(m.copy(name = it)) }, stringResource(R.string.health_med_name))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LiforaTextField(m.dose, { upd(m.copy(dose = it)) }, stringResource(R.string.health_med_dose), Modifier.weight(1f))
                            LiforaTextField(m.frequency, { upd(m.copy(frequency = it)) }, stringResource(R.string.health_med_freq), Modifier.weight(1f))
                        }
                        LiforaTextField(m.days, { upd(m.copy(days = it)) }, stringResource(R.string.health_med_days))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.health_med_remind), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            androidx.compose.material3.Switch(m.remind, { upd(m.copy(remind = it, times = if (it && m.times.isEmpty()) listOf("08:00", "20:00") else m.times)) })
                        }
                        if (m.remind) {
                            LiforaTextField(
                                m.times.joinToString(", "),
                                { v -> upd(m.copy(times = v.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() })) },
                                stringResource(R.string.health_med_times),
                                supporting = stringResource(R.string.health_med_times_hint),
                            )
                            com.lifora.core.ui.DateRow(stringResource(R.string.health_med_until), m.until, { upd(m.copy(until = it)) }, clearable = true)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.health_med_insist), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                androidx.compose.material3.Switch(m.insist, { upd(m.copy(insist = it)) })
                            }
                            AlertChoice(m.alert) { upd(m.copy(alert = it)) }
                        }
                    }
                }
            }
            TextButton(onClick = { set(d.copy(medicines = d.medicines + Medicine(""))) }) { Text("+ " + stringResource(R.string.health_add_medicine)) }
            SectionLabel(stringResource(R.string.health_tests))
            d.tests.forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fun upd(x: LabTest) = set(d.copy(tests = d.tests.mapIndexed { j, o -> if (j == i) x else o }))
                    LiforaTextField(t.name, { upd(t.copy(name = it)) }, stringResource(R.string.health_test_name), Modifier.weight(1f))
                    LiforaTextField(t.result, { upd(t.copy(result = it)) }, stringResource(R.string.health_test_result), Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(tests = d.tests.filterIndexed { j, _ -> j != i })) })
                }
            }
            TextButton(onClick = { set(d.copy(tests = d.tests + LabTest(""))) }) { Text("+ " + stringResource(R.string.health_add_test)) }
            // Vaccines: name, when given, next dose (Lifora reminds a week before).
            SectionLabel(stringResource(R.string.health_vaccines))
            d.vaccines.forEachIndexed { i, v ->
                fun upd(x: com.lifora.core.model.records.Vaccine) = set(d.copy(vaccines = d.vaccines.mapIndexed { j, o -> if (j == i) x else o }))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiforaTextField(v.name, { upd(v.copy(name = it)) }, stringResource(R.string.health_vaccine_name), Modifier.weight(1f))
                    ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(vaccines = d.vaccines.filterIndexed { j, _ -> j != i })) })
                }
                com.lifora.core.ui.DateRow(stringResource(R.string.health_vaccine_given), v.givenAt, { upd(v.copy(givenAt = it)) }, clearable = true)
                com.lifora.core.ui.DateRow(stringResource(R.string.health_vaccine_next), v.nextDueAt, { upd(v.copy(nextDueAt = it)) }, clearable = true)
            }
            TextButton(onClick = { set(d.copy(vaccines = d.vaccines + com.lifora.core.model.records.Vaccine(""))) }) { Text("+ " + stringResource(R.string.health_add_vaccine)) }
            LiforaTextField(d.outcome, { set(d.copy(outcome = it)) }, stringResource(R.string.health_outcome), singleLine = false)
            SectionLabel(stringResource(R.string.life_notes))
            MarkdownEditor(rec.body, { v -> viewModel.update { it.copy(body = v) } })
            TagEditor(rec.tags, { t -> viewModel.update { it.copy(tags = t) } })
            Disclaimer()
            TextButton(onClick = { costSheet = true }) { Text("+ " + stringResource(R.string.health_add_cost)) }
            if (costDone) Text(stringResource(R.string.health_cost_added), color = LiforaThemeExtras.colors.income, style = MaterialTheme.typography.bodySmall)
            RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = { if (rec.title.isBlank()) err = true else viewModel.save() }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (costSheet) {
        CostSheet(cat, onSave = { amount, acc, catId ->
            viewModel.addCost(amount, acc, catId, null, rec.title)
            costDone = true
        }, onDismiss = { costSheet = false })
    }
}

/** Amount + account + health category; records an expense linked to this record. */
@Composable
internal fun CostSheet(cat: FinanceCatalog, onSave: (Long, String, String?) -> Unit, onDismiss: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var account by rememberSaveable { mutableStateOf(cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
    val healthCats = cat.categories.filter { it.kind == CategoryKind.EXPENSE && (it.systemKey in setOf("medicine", "doctor", "medical_tests") || it.parentId == "cat_health") }
    var category by rememberSaveable { mutableStateOf(healthCats.firstOrNull()?.id) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.health_add_cost)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, "৳")
                SectionLabel(stringResource(R.string.life_account))
                ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label()) }, account, { account = it })
                if (healthCats.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.life_category))
                    ChipSelector(healthCats.map { ChipOption(it.id, it.label(), color = it.color) }, category, { category = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = com.lifora.core.common.MoneyInput.toMinor(amount)
                val a = account
                if (m != null && m > 0 && a != null) {
                    onSave(m, a, category)
                    onDismiss()
                }
            }) { Text(stringResource(R.string.life_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}
