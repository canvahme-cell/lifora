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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.PersonRole
import com.lifora.core.model.records.Dose
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.HealthType
import com.lifora.core.model.records.HealthTypes
import com.lifora.core.model.records.LabTest
import com.lifora.core.model.records.Medicine
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.Vaccine
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.TagEditor
import com.lifora.core.ui.label
import kotlinx.coroutines.launch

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

/**
 * One editor for health, with only the fields of the record's type: a prescription (doctor visit), a medicine,
 * a test or report, or a vaccine. Each Health tab's "New" opens its own type.
 */
@Composable
fun HealthEditorScreen(onBack: () -> Unit, viewModel: RecordEditorViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val savedId by viewModel.savedId.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    var err by rememberSaveable { mutableStateOf(false) }
    var costSheet by rememberSaveable { mutableStateOf(false) }
    var costDone by rememberSaveable { mutableStateOf(false) }
    var pickPatient by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r ?: return
    val d = runCatching { rec.typed<HealthData>() }.getOrDefault(HealthData())
    val type = HealthTypes.of(d)
    fun set(n: HealthData) = viewModel.update { it.withData(HealthData.serializer(), n) }
    val titleRes = when (type) {
        HealthType.MEDICINE -> if (savedId.isEmpty()) R.string.he_new_medicine else R.string.he_edit_medicine
        HealthType.TEST -> if (savedId.isEmpty()) R.string.he_new_test else R.string.he_edit_test
        HealthType.VACCINE -> if (savedId.isEmpty()) R.string.he_new_vaccine else R.string.he_edit_vaccine
        else -> if (savedId.isEmpty()) R.string.he_new_visit else R.string.he_edit_visit
    }
    val patient = rec.personId?.takeIf { it.isNotBlank() }?.let { cat.personById[it]?.name } ?: stringResource(R.string.health_me)
    Column(Modifier.fillMaxSize().imePadding()) {
        EditorTopBar(stringResource(titleRes), onBack, savedId.isNotEmpty(), viewModel::delete)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PickerRow(stringResource(R.string.he_patient), patient, Icons.Outlined.Person, { pickPatient = true })
            when (type) {
                HealthType.MEDICINE -> {
                    val m = d.medicines.firstOrNull() ?: Medicine("")
                    MedicineFields(m, rec.startAt, nameError = err, showRemove = false, onRemove = {}) { nm -> err = false; set(d.copy(medicines = listOf(nm))) }
                    DateRow(stringResource(R.string.md_started), m.startAt ?: rec.startAt, { v -> set(d.copy(medicines = listOf(m.copy(startAt = v)))); viewModel.update { it.copy(startAt = v ?: it.startAt) } })
                }
                HealthType.TEST -> {
                    val t = d.tests.firstOrNull() ?: LabTest("")
                    fun upd(x: LabTest) = set(d.copy(tests = listOf(x)))
                    LiforaTextField(t.name, { err = false; upd(t.copy(name = it)) }, stringResource(R.string.health_test_name), isError = err)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ht_done_q), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(t.done, { upd(t.copy(done = it, date = if (it) t.date ?: System.currentTimeMillis() else t.date)) })
                    }
                    if (t.done) {
                        DateRow(stringResource(R.string.life_date), t.date, { upd(t.copy(date = it)) })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiforaTextField(t.result, { upd(t.copy(result = it)) }, stringResource(R.string.health_test_result), Modifier.weight(1.3f))
                            LiforaTextField(t.unit, { upd(t.copy(unit = it)) }, stringResource(R.string.ht_unit), Modifier.weight(1f))
                        }
                        LiforaTextField(t.range, { upd(t.copy(range = it)) }, stringResource(R.string.ht_range), supporting = stringResource(R.string.ht_range_hint))
                        LiforaTextField(t.lab, { upd(t.copy(lab = it)) }, stringResource(R.string.ht_lab))
                    } else {
                        Text(stringResource(R.string.ht_pending_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HealthType.VACCINE -> {
                    val v = d.vaccines.firstOrNull() ?: Vaccine("")
                    fun upd(x: Vaccine) = set(d.copy(vaccines = listOf(x)))
                    LiforaTextField(v.name, { err = false; upd(v.copy(name = it)) }, stringResource(R.string.health_vaccine_name), isError = err)
                    SectionLabel(stringResource(R.string.hv_dose))
                    ChipSelector((1..5).map { ChipOption(it, it.toString()) }, v.dose.takeIf { it > 0 }, { upd(v.copy(dose = if (v.dose == it) 0 else it)) })
                    DateRow(stringResource(R.string.health_vaccine_given), v.givenAt, { upd(v.copy(givenAt = it)) }, clearable = true)
                    LiforaTextField(v.place, { upd(v.copy(place = it)) }, stringResource(R.string.hv_place))
                    DateRow(stringResource(R.string.health_vaccine_next), v.nextDueAt, { upd(v.copy(nextDueAt = it)) }, clearable = true)
                }
                else -> VisitFields(rec, d, err, cat, viewModel, { err = false }, ::set)
            }
            SectionLabel(stringResource(R.string.life_notes))
            MarkdownEditor(rec.body, { v -> viewModel.update { it.copy(body = v) } })
            if (type == HealthType.VISIT) TagEditor(rec.tags, { t -> viewModel.update { it.copy(tags = t) } })
            TextButton(onClick = { costSheet = true }) { Text("+ " + stringResource(if (type == HealthType.MEDICINE) R.string.he_buy_cost else R.string.health_add_cost)) }
            if (costDone) Text(stringResource(R.string.health_cost_added), color = LiforaThemeExtras.colors.income, style = MaterialTheme.typography.bodySmall)
            if (type == HealthType.VISIT || type == HealthType.TEST) {
                Text(stringResource(if (type == HealthType.VISIT) R.string.he_photo_hint else R.string.ht_photo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RecordExtras(EntityTypes.RECORD, savedId, onSaveFirst = { viewModel.save(close = false) })
            Disclaimer()
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.life_save), onClick = {
                val ok = when (type) {
                    HealthType.MEDICINE -> d.medicines.firstOrNull()?.name?.isNotBlank() == true
                    HealthType.TEST -> d.tests.firstOrNull()?.name?.isNotBlank() == true
                    HealthType.VACCINE -> d.vaccines.firstOrNull()?.name?.isNotBlank() == true
                    else -> rec.title.isNotBlank()
                }
                if (!ok) err = true else viewModel.saveHealth()
            }, modifier = Modifier.fillMaxWidth())
        }
    }
    if (pickPatient) {
        PickerSheet(
            stringResource(R.string.he_patient),
            listOf(PickItem("", stringResource(R.string.health_me))) + cat.people.map { PickItem(it.id, it.name, it.relationship.ifBlank { null }) },
            rec.personId.orEmpty(),
            { id -> viewModel.update { it.copy(personId = id.ifEmpty { null }) } },
            { pickPatient = false },
        )
    }
    if (costSheet) {
        CostSheet(cat, onSave = { amount, acc, catId ->
            viewModel.addCost(amount, acc, catId, null, rec.title.ifBlank { d.medicines.firstOrNull()?.name.orEmpty() })
            costDone = true
        }, onDismiss = { costSheet = false })
    }
}

/** Prescription / doctor visit: the doctor, what was wrong, the medicines and tests given, and the next visit. */
@Composable
private fun VisitFields(rec: Record, d: HealthData, err: Boolean, cat: FinanceCatalog, viewModel: RecordEditorViewModel, clearErr: () -> Unit, set: (HealthData) -> Unit) {
    var pickDoctor by rememberSaveable { mutableStateOf(false) }
    var newDoctor by rememberSaveable { mutableStateOf<String?>(null) }
    var newTest by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    TitleField(rec.title, { v -> clearErr(); viewModel.update { it.copy(title = v) } }, stringResource(R.string.he_visit_title), err)
    DateRow(stringResource(R.string.life_date), rec.startAt, { v -> v?.let { m -> viewModel.update { it.copy(startAt = m) } } })
    val doctorName = d.doctorId?.let { cat.personById[it]?.name } ?: d.doctor.ifBlank { null }
    PickerRow(stringResource(R.string.health_doctor), doctorName ?: stringResource(R.string.he_pick_doctor), Icons.Outlined.MedicalServices, { pickDoctor = true })
    LiforaTextField(d.hospital, { set(d.copy(hospital = it)) }, stringResource(R.string.health_hospital))
    LiforaTextField(d.symptoms, { set(d.copy(symptoms = it)) }, stringResource(R.string.health_symptoms), singleLine = false)
    LiforaTextField(d.diagnosis, { set(d.copy(diagnosis = it)) }, stringResource(R.string.health_diagnosis))
    // Medicines given: each becomes its own medicine (Medicines tab) when saved, linked to this prescription.
    SectionLabel(stringResource(R.string.he_meds_given))
    Text(stringResource(R.string.he_meds_given_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    d.medicines.forEachIndexed { i, m ->
        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 10.dp, end = 0.dp, top = 6.dp, bottom = 10.dp)) {
            MedicineFields(m, rec.startAt, nameError = false, showRemove = true, onRemove = { set(d.copy(medicines = d.medicines.filterIndexed { j, _ -> j != i })) }) { x ->
                set(d.copy(medicines = d.medicines.mapIndexed { j, o -> if (j == i) x else o }))
            }
        }
    }
    TextButton(onClick = { set(d.copy(medicines = d.medicines + Medicine(""))) }) { Text("+ " + stringResource(R.string.health_add_medicine)) }
    // Tests advised: each becomes a test waiting for its result (Tests tab).
    SectionLabel(stringResource(R.string.he_tests_given))
    d.tests.forEachIndexed { i, t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🧪 " + t.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { set(d.copy(tests = d.tests.filterIndexed { j, _ -> j != i })) })
        }
    }
    LiforaTextField(newTest, { newTest = it }, stringResource(R.string.health_test_name), trailing = {
        TextButton(onClick = {
            if (newTest.isNotBlank()) set(d.copy(tests = d.tests + LabTest(newTest.trim(), done = false)))
            newTest = ""
        }) { Text(stringResource(R.string.life_add)) }
    })
    DateRow(stringResource(R.string.hp_next_visit), d.nextVisitAt, { set(d.copy(nextVisitAt = it)) }, clearable = true)
    LiforaTextField(d.outcome, { set(d.copy(outcome = it)) }, stringResource(R.string.health_outcome), singleLine = false)

    if (pickDoctor) {
        val doctors = cat.people.sortedByDescending { PersonRole.DOCTOR in it.roles }
        PickerSheet(
            stringResource(R.string.health_doctor),
            listOf(PickItem("", stringResource(R.string.he_no_doctor))) + doctors.map { PickItem(it.id, it.name, if (PersonRole.DOCTOR in it.roles) stringResource(R.string.he_doctor_role) else it.relationship.ifBlank { null }) },
            d.doctorId.orEmpty(),
            { id -> set(d.copy(doctorId = id.ifEmpty { null }, doctor = cat.personById[id]?.name ?: if (id.isEmpty()) "" else d.doctor)) },
            { pickDoctor = false },
            onAdd = { newDoctor = "" },
            addLabel = stringResource(R.string.he_add_doctor),
        )
    }
    newDoctor?.let { typed ->
        var name by rememberSaveable { mutableStateOf(typed) }
        var phone by rememberSaveable { mutableStateOf("") }
        FormSheet(
            onDismissRequest = { newDoctor = null },
            title = { Text(stringResource(R.string.he_add_doctor)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(name, { name = it }, stringResource(R.string.he_doctor_name))
                    LiforaTextField(phone, { phone = it }, stringResource(R.string.call_phone), keyboardType = KeyboardType.Phone)
                    Text(stringResource(R.string.he_doctor_saved_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) scope.launch {
                        val id = viewModel.addDoctor(name, phone)
                        set(d.copy(doctorId = id, doctor = name.trim()))
                        newDoctor = null
                    }
                }) { Text(stringResource(R.string.life_save)) }
            },
            dismissButton = { TextButton(onClick = { newDoctor = null }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }
}

/** Name, strength, dose buttons, stock and reminder of one medicine. */
@Composable
internal fun MedicineFields(m: Medicine, startAt: Long?, nameError: Boolean, showRemove: Boolean, onRemove: () -> Unit, upd: (Medicine) -> Unit) {
    Column(Modifier.padding(end = if (showRemove) 10.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { LiforaTextField(m.name, { upd(m.copy(name = it)) }, stringResource(R.string.health_med_name), isError = nameError) }
            if (showRemove) ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), onRemove)
        }
        LiforaTextField(m.dose, { upd(m.copy(dose = it)) }, stringResource(R.string.health_med_strength))
        DosePicker(m, m.startAt ?: startAt) { upd(it) }
        // Stock at home: goes down with each "Taken"; a warning and a shopping-list item when 3 days are left.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LiforaTextField(
                m.stock?.let { Dose.amount(it).replace("½", ".5") }.orEmpty(),
                { v ->
                    val n = com.lifora.core.common.MoneyInput.sanitize(v, 1).toDoubleOrNull()
                    upd(m.copy(stock = n, stockCounted = n, stockCountedAt = n?.let { System.currentTimeMillis() }))
                },
                stringResource(R.string.med_stock), Modifier.weight(1f),
                keyboardType = KeyboardType.Decimal, decimals = 1,
                supporting = m.daysLeft()?.let { stringResource(R.string.med_stock_days, it) },
            )
            listOf(10, 30).forEach { n ->
                TextButton(onClick = {
                    val v = (m.stock ?: 0.0) + n
                    upd(m.copy(stock = v, stockCounted = v, stockCountedAt = System.currentTimeMillis()))
                }) { Text("+$n") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.health_med_remind), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(m.remind, { on ->
                val fromDose = Dose.times(m.amounts.ifEmpty { Dose.parse(m.frequency) })
                upd(m.copy(remind = on, times = if (on && m.times.isEmpty()) fromDose.ifEmpty { listOf("08:00", "20:00") } else m.times))
            })
        }
        if (m.remind) {
            // Each reminder time as a chip; tapping one (or "Add time") opens the smart clock with meal times ready.
            com.lifora.core.ui.TimesEditor(
                stringResource(R.string.health_med_times), m.times, { upd(m.copy(times = it)) },
                presets = medicinePresets(),
            )
            DateRow(stringResource(R.string.health_med_until), m.until, { upd(m.copy(until = it)) }, clearable = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.health_med_insist), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(m.insist, { upd(m.copy(insist = it)) })
            }
            AlertChoice(m.alert) { upd(m.copy(alert = it)) }
        }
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


/** Ready times for medicines: before / after the usual meals and at bedtime. */
@Composable
internal fun medicinePresets(): List<com.lifora.core.ui.TimePreset> = listOf(
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(7, 0), stringResource(R.string.med_t_empty)),
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(8, 30), stringResource(R.string.med_t_breakfast)),
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(14, 0), stringResource(R.string.med_t_lunch)),
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(18, 0), stringResource(R.string.med_t_evening)),
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(21, 30), stringResource(R.string.med_t_dinner)),
    com.lifora.core.ui.TimePreset(java.time.LocalTime.of(22, 30), stringResource(R.string.med_t_bed)),
)
