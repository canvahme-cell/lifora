package com.lifora.feature.life

import com.lifora.core.ui.time12
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.MedicalInformation
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.AttachmentRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.model.records.Attachment
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HealthViewModel @Inject constructor(
    records: RecordRepository,
    finance: FinanceRepository,
    private val files: AttachmentRepository,
    private val log: com.lifora.core.data.records.DailyLogRepository,
) : ViewModel() {
    /** The user's own guide entries (tips and medicines). */
    val guide: StateFlow<List<Record>> = records.observeKind(RecordKind.GUIDE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Every dose answered (for today's card, the refill alert and the doctor's report). */
    val doseLogs: StateFlow<List<Pair<Long, com.lifora.core.model.records.DoseLogData>>> = log.doseLogs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A dose answered from today's card. */
    fun dose(recordId: String, m: com.lifora.core.model.records.Medicine, slot: String, skipped: Boolean, at: Long) = viewModelScope.launch {
        val amount = com.lifora.core.model.records.MedStock.amountAt(m, slot)
        log.dose(recordId, m.name, slot, amount, skipped, at)
        if (!skipped) log.useStock(recordId, m.name, slot)
        com.lifora.core.common.Feedback.show(
            if (skipped) com.lifora.core.common.FeedbackKind.INFO else com.lifora.core.common.FeedbackKind.DONE,
            if (skipped) R.string.fb_dose_skipped else R.string.fb_dose_taken, m.name, com.lifora.core.model.records.Dose.amount(amount),
        )
    }

    /** Puts every medicine running out this week on the bazar list (what a week needs). */
    fun refillAll(items: List<Pair<Record, com.lifora.core.model.records.Medicine>>) = viewModelScope.launch {
        var n = 0
        items.forEach { (r, m) ->
            val week = (m.perDay.takeIf { it > 0 } ?: 1.0) * 7
            if (log.addToShopping(m.name, com.lifora.core.model.records.Dose.amount(week).replace("½", ".5"), com.lifora.core.model.records.ShoppingSource.MEDICINE, r.id, m.name)) n++
        }
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.ADDED, R.string.hx_refilled, n, actionRes = com.lifora.core.ui.R.string.fb_open,
            action = { com.lifora.core.common.BazarLink.open() })
    }

    val records: StateFlow<List<Record>> = records.observeKind(RecordKind.HEALTH).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    /** Photos and files kept on any record (prescriptions, reports), to show on each visit. */
    val attachments: StateFlow<List<Attachment>> = files.observeAllOf(EntityTypes.RECORD).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun thumb(id: String): android.graphics.Bitmap? = runCatching {
        files.bytes(id)?.let { b ->
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            var s = 1
            while (o.outWidth / s > 320 || o.outHeight / s > 320) s *= 2
            BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s })
        }
    }.getOrNull()
}

private enum class HealthTab(val label: Int, val type: com.lifora.core.model.records.HealthType, val newLabel: Int) {
    MEDICINES(R.string.hh_tab_meds, com.lifora.core.model.records.HealthType.MEDICINE, R.string.he_new_medicine),
    VISITS(R.string.hh_tab_visits, com.lifora.core.model.records.HealthType.VISIT, R.string.he_new_visit),
    TESTS(R.string.hh_tab_tests, com.lifora.core.model.records.HealthType.TEST, R.string.he_new_test),
    VACCINES(R.string.hh_tab_vaccines, com.lifora.core.model.records.HealthType.VACCINE, R.string.he_new_vaccine),
    GUIDE(R.string.hh_tab_guide, com.lifora.core.model.records.HealthType.MEDICINE, R.string.he_new_medicine),
}

private val MemberColors = listOf(
    listOf(Color(0xFFF43F5E), Color(0xFFFB7185)), listOf(Color(0xFF8B5CF6), Color(0xFFA78BFA)), listOf(Color(0xFF0EA5E9), Color(0xFF38BDF8)),
    listOf(Color(0xFF10B981), Color(0xFF34D399)), listOf(Color(0xFFF59E0B), Color(0xFFFBBF24)), listOf(Color(0xFFEC4899), Color(0xFFF472B6)),
)

/** Members shown in the row before "All"; the rest are a search away. */
private const val ROW_MEMBERS = 6

/**
 * Health for the whole family: a compact row of round avatars (any number of members: the most used first, "All"
 * opens a searchable list) and a summary of the chosen one; tabs for their medicines, prescriptions, tests and
 * vaccines. Each tab's New button opens a form for that kind only; tapping a row opens its page.
 */
@Composable
fun HealthScreen(
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenMedicine: (String, String) -> Unit,
    onNew: (personId: String, type: com.lifora.core.model.records.HealthType) -> Unit,
    onTrends: () -> Unit = {},
    onEmergency: () -> Unit = {},
    onOpenGuide: (String) -> Unit = {},
    onNewGuide: (type: String) -> Unit = {},
    viewModel: HealthViewModel = hiltViewModel(),
) {
    val ownGuide by viewModel.guide.collectAsStateWithLifecycle()
    val guide = GuideState(
        rememberSaveable { mutableStateOf(false) }, rememberSaveable { mutableStateOf("") },
        rememberSaveable { mutableStateOf("") }, rememberSaveable { mutableStateOf("") },
    )
    val all by viewModel.records.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val atts by viewModel.attachments.collectAsStateWithLifecycle()
    val doseLogs by viewModel.doseLogs.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var profile by rememberSaveable { mutableStateOf("") } // "" = me
    var extra by rememberSaveable { mutableStateOf(listOf<String>()) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(HealthTab.MEDICINES) }
    val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    // Members by how many records they have (me first), then the ones just added.
    val counts = all.groupingBy { it.personId.orEmpty() }.eachCount()
    val members = (listOf("") + counts.keys.filter { it.isNotBlank() }.sortedByDescending { counts[it] ?: 0 } + extra).distinct()
    val shownMembers = (members.take(ROW_MEMBERS) + profile).distinct()
    val mine = all.filter { (it.personId ?: "") == profile }.sortedByDescending { it.startAt ?: it.createdAt }
    val data = mine.map { Triple(it, runCatching { it.typed<HealthData>() }.getOrNull() ?: HealthData(), it) }.map { (r, d, _) -> Triple(r, d, com.lifora.core.model.records.HealthTypes.of(d)) }
    val byOwner = atts.groupBy { it.ownerId }
    fun name(id: String) = if (id.isEmpty()) "" else cat.personById[id]?.name ?: "?"
    fun activeMeds(id: String) = all.filter { (it.personId ?: "") == id }.sumOf { r -> runCatching { r.typed<HealthData>() }.getOrNull()?.medicines?.count { it.until == null || it.until!! >= today } ?: 0 }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.health_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back), actions = {
                GlassIconButton(Icons.Outlined.MedicalInformation, stringResource(R.string.em_screen), onEmergency)
                GlassIconButton(Icons.Outlined.MonitorHeart, stringResource(R.string.ht_title), onTrends)
            })
            // Compact member row: avatar + first name; stays tidy with any number of members.
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shownMembers, key = { it.ifEmpty { "me" } }) { id ->
                    MemberAvatar(
                        if (id.isEmpty()) stringResource(R.string.health_me) else name(id),
                        MemberColors[(members.indexOf(id)).mod(MemberColors.size)],
                        selected = id == profile,
                        badge = activeMeds(id),
                    ) { profile = id }
                }
                if (members.size > ROW_MEMBERS) item(key = "all") {
                    RoundButton("+" + f.number((members.size - ROW_MEMBERS).toLong()), stringResource(R.string.hh_all_members)) { showAll = true }
                }
                item(key = "add") { RoundButton("＋", stringResource(R.string.health_add_member)) { pick = true } }
            }
            // The chosen member in one line: name, active medicines, next visit / test.
            val nextVisit = data.mapNotNull { (_, d, _) -> d.nextVisitAt?.takeIf { it >= today } }.minOrNull()
            val pendingTests = data.count { (_, d, t) -> t == com.lifora.core.model.records.HealthType.TEST && d.tests.any { !it.done } }
            GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Text(if (profile.isEmpty()) stringResource(R.string.health_me) else name(profile), style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(
                        stringResource(R.string.hh_sum_meds, f.number(activeMeds(profile).toLong())),
                        stringResource(R.string.hh_sum_records, f.number(mine.size.toLong())),
                        nextVisit?.let { stringResource(R.string.hh_sum_visit, f.date(it)) },
                        pendingTests.takeIf { it > 0 }?.let { stringResource(R.string.hh_sum_tests, f.number(it.toLong())) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // A PDF for the doctor (shown at the end of the Medicines and Prescriptions tabs, not up here).
            val memberName = if (profile.isEmpty()) stringResource(R.string.health_me) else name(profile)
            val context = androidx.compose.ui.platform.LocalContext.current
            val res = context.resources
            val report = { shareDoctorReport(context, memberName, mine, doseLogs, { f.date(it) }, { id -> res.getString(id) }) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HealthTab.entries.forEach { t -> FilterChip(tab == t, { tab = t }, label = { Text(stringResource(t.label)) }) }
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    HealthTab.MEDICINES -> {
                        // Today's doses for the whole family, and medicines running out this week.
                        item(key = "today") { TodayDosesCard(all, doseLogs, cat) { r, m, slot, skip, at -> viewModel.dose(r.id, m, slot, skip, at) } }
                        item(key = "schedule") { DoseScheduleCard(all, doseLogs, cat) { r, m, slot, skip, at -> viewModel.dose(r.id, m, slot, skip, at) } }
                        item(key = "refill") { RefillCard(all) { viewModel.refillAll(it) } }
                        // Medicines of this member that need care together.
                        item(key = "together") {
                            val names = data.flatMap { (_, d, _) -> d.medicines.filter { it.name.isNotBlank() && (it.until == null || it.until!! >= today) }.map { it.name } }
                            InteractionCard(names)
                        }
                        // Own medicine records open their page; older records list theirs by name.
                        val meds = data.filter { it.third != com.lifora.core.model.records.HealthType.VITALS }.flatMap { (r, d, t) ->
                            d.medicines.filter { it.name.isNotBlank() }.map { m -> MedRow(r, m, t == com.lifora.core.model.records.HealthType.MEDICINE && d.medicines.size == 1, m.until == null || m.until!! >= today) }
                        }.sortedByDescending { it.active }
                        if (meds.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_meds), stringResource(R.string.hh_no_meds_msg)) }
                        itemsIndexed(meds, key = { i, mr -> "m$i:" + mr.record.id + mr.med.name }) { _, mr ->
                            val m = mr.med
                            GlassCard(Modifier.fillMaxWidth(), onClick = { if (mr.own) onOpen(mr.record.id) else onOpenMedicine(mr.record.id, m.name) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("💊", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                                        val freq = m.amounts.takeIf { it.isNotEmpty() }?.let { com.lifora.core.model.records.Dose.frequency(it) } ?: m.frequency
                                        val fmt = com.lifora.core.ui.LocalAppFormatter.current
                                        Text(listOf(m.dose, freq, m.days, m.times.joinToString(", ") { with(fmt) { time12(it) } }.let { if (m.remind && it.isNotBlank()) "⏰ $it" else "" }).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (!mr.own) Text(mr.record.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        m.stock?.let { s ->
                                            val low = com.lifora.core.model.records.MedStock.low(m)
                                            Text(
                                                stringResource(R.string.med_stock_line, com.lifora.core.model.records.Dose.amount(s), m.daysLeft()?.let { stringResource(R.string.med_stock_days, it) }.orEmpty()),
                                                style = MaterialTheme.typography.labelMedium, color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    Text(stringResource(if (mr.active) R.string.hh_active else R.string.hh_done), style = MaterialTheme.typography.labelMedium,
                                        color = if (mr.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (meds.isNotEmpty()) item(key = "report-m") { DoctorReportCard(report) }
                    }
                    HealthTab.GUIDE -> {
                        val names = all.flatMap { r -> runCatching { r.typed<HealthData>() }.getOrNull()?.medicines?.filter { it.until == null || it.until!! >= today }?.map { it.name }.orEmpty() }
                        medicineGuide(guide, names, ownGuide, onOpenGuide)
                    }
                    HealthTab.VISITS -> {
                        val visits = data.filter { it.third == com.lifora.core.model.records.HealthType.VISIT }
                        if (visits.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.health_empty_title), stringResource(R.string.health_empty_msg)) }
                        items(visits, key = { it.first.id }) { (r, d, _) ->
                            val pics = byOwner[r.id].orEmpty()
                            val linkedMeds = all.mapNotNull { o -> runCatching { o.typed<HealthData>() }.getOrNull()?.medicines?.filter { it.prescriptionId == r.id }?.map { it.name } }.flatten()
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(f.date(r.startAt ?: r.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val doctor = d.doctorId?.let { cat.personById[it]?.name } ?: d.doctor
                                val sub = listOf(doctor, d.hospital, d.diagnosis).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                val medNames = d.medicines.map { it.name } + linkedMeds
                                if (medNames.isNotEmpty()) Text("💊 " + medNames.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                d.nextVisitAt?.takeIf { it >= today }?.let { Text("📅 " + stringResource(R.string.hp_next_visit) + ": " + f.date(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                                if (pics.isNotEmpty()) Thumbs(pics, viewModel)
                            }
                        }
                        if (mine.isNotEmpty()) item(key = "report-v") { DoctorReportCard(report) }
                    }
                    HealthTab.TESTS -> {
                        val tests = data.filter { it.third != com.lifora.core.model.records.HealthType.VITALS }.flatMap { (r, d, _) -> d.tests.map { r to it } }
                            .sortedWith(compareBy<Pair<com.lifora.core.model.records.Record, com.lifora.core.model.records.LabTest>> { it.second.done }.thenByDescending { (r, t) -> t.date ?: r.startAt ?: r.createdAt })
                        if (tests.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_tests), stringResource(R.string.hh_no_tests_msg)) }
                        itemsIndexed(tests, key = { i, (r, t) -> "t$i:" + r.id + t.name }) { _, (r, t) ->
                            val pics = byOwner[r.id].orEmpty()
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("🧪", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(t.name, style = MaterialTheme.typography.titleMedium)
                                        if (!t.done) Text(stringResource(R.string.ht_pending), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFF59E0B))
                                        else if (t.result.isNotBlank()) Text(t.result + (t.unit.takeIf { it.isNotBlank() }?.let { " $it" } ?: "") + (t.range.takeIf { it.isNotBlank() }?.let { "  ($it)" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                                        Text(listOfNotNull(f.date(t.date ?: r.startAt ?: r.createdAt), t.lab.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (pics.isNotEmpty()) Thumbs(pics, viewModel)
                            }
                        }
                    }
                    HealthTab.VACCINES -> {
                        val vs = data.flatMap { (r, d, _) -> d.vaccines.map { r to it } }
                        if (vs.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_vaccines), stringResource(R.string.hh_no_vaccines_msg)) }
                        itemsIndexed(vs, key = { i, (r, v) -> "v$i:" + r.id + v.name }) { _, (r, v) ->
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Text("💉 " + v.name + (v.dose.takeIf { it > 0 }?.let { " · " + stringResource(R.string.hv_dose_n, f.number(it.toLong())) } ?: ""), style = MaterialTheme.typography.titleMedium)
                                Text(listOfNotNull(
                                    v.givenAt?.let { stringResource(R.string.hh_given, f.date(it)) },
                                    v.nextDueAt?.let { stringResource(R.string.hh_next, f.date(it)) },
                                ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = if ((v.nextDueAt ?: Long.MAX_VALUE) < today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item { Disclaimer() }
            }
        }
        if (tab != HealthTab.GUIDE) GradientButton(stringResource(tab.newLabel), { onNew(profile, tab.type) }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
        // The guide: add your own tip or medicine (whichever list is shown).
        else GradientButton(
            stringResource(if (guide.showTips.value) R.string.mg_add_tip else R.string.mg_add_med),
            { onNewGuide(if (guide.showTips.value) com.lifora.core.model.records.GuideEntryData.TIP else com.lifora.core.model.records.GuideEntryData.MED) },
            icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
        )
    }
    if (pick) {
        PickerSheet(stringResource(R.string.health_add_member), cat.people.filter { it.id !in members }.map { PickItem(it.id, it.name, it.relationship.ifBlank { null }) }, null, { id ->
            extra = extra + id
            profile = id
        }, { pick = false })
    }
    if (showAll) {
        PickerSheet(
            stringResource(R.string.hh_all_members),
            members.map { id ->
                PickItem(id, if (id.isEmpty()) stringResource(R.string.health_me) else name(id),
                    stringResource(R.string.hh_member_sub, f.number(counts[id]?.toLong() ?: 0L), f.number(activeMeds(id).toLong())))
            },
            profile,
            { profile = it },
            { showAll = false },
        )
    }
}

private data class MedRow(val record: com.lifora.core.model.records.Record, val med: com.lifora.core.model.records.Medicine, val own: Boolean, val active: Boolean)

/** A round avatar with the first name under it; a small number shows the active medicines. */
@Composable
private fun MemberAvatar(name: String, colors: List<Color>, selected: Boolean, badge: Int, onClick: () -> Unit) {
    val f = LocalAppFormatter.current
    Column(Modifier.width(64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(if (selected) Brush.linearGradient(colors) else Brush.linearGradient(listOf(colors[0].copy(alpha = 0.18f), colors[1].copy(alpha = 0.10f))))
                    .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = if (selected) Color.White else colors[0])
            }
            if (badge > 0) {
                Box(Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Text(f.number(badge.toLong()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(name.substringBefore(' '), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

/** A round button in the member row ("+3 more", "add"). */
@Composable
private fun RoundButton(symbol: String, label: String, onClick: () -> Unit) {
    Column(Modifier.width(64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
            Text(symbol, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Up to four photo thumbnails (prescriptions, reports) and a count of the rest. */
@Composable
private fun Thumbs(files: List<Attachment>, vm: HealthViewModel) {
    val images = files.filter { it.mime.startsWith("image/") }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        images.take(4).forEach { a ->
            val bmp by produceState<android.graphics.Bitmap?>(null, a.id) { value = vm.thumb(a.id) }
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                bmp?.let { Image(it.asImageBitmap(), a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
        val rest = files.size - images.take(4).size
        if (rest > 0) Text("📎 +$rest", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
