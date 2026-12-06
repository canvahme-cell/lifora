package com.lifora.feature.life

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
import javax.inject.Inject

@HiltViewModel
class HealthViewModel @Inject constructor(records: RecordRepository, finance: FinanceRepository, private val files: AttachmentRepository) : ViewModel() {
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

private enum class HealthTab(val label: Int) { MEDICINES(R.string.hh_tab_meds), VISITS(R.string.hh_tab_visits), TESTS(R.string.hh_tab_tests), VACCINES(R.string.hh_tab_vaccines) }

private val MemberColors = listOf(
    listOf(Color(0xFFF43F5E), Color(0xFFFB7185)), listOf(Color(0xFF8B5CF6), Color(0xFFA78BFA)), listOf(Color(0xFF0EA5E9), Color(0xFF38BDF8)),
    listOf(Color(0xFF10B981), Color(0xFF34D399)), listOf(Color(0xFFF59E0B), Color(0xFFFBBF24)), listOf(Color(0xFFEC4899), Color(0xFFF472B6)),
)

/**
 * Health for the whole family: one card per person at the top; for the chosen person, tabs for the medicines they
 * take now, every visit / prescription (with its photos), all tests and reports, and vaccines.
 */
@Composable
fun HealthScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: (personId: String) -> Unit, onTrends: () -> Unit = {}, onEmergency: () -> Unit = {}, viewModel: HealthViewModel = hiltViewModel()) {
    val all by viewModel.records.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val atts by viewModel.attachments.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var profile by rememberSaveable { mutableStateOf("") } // "" = me
    var extra by rememberSaveable { mutableStateOf(listOf<String>()) }
    var pick by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(HealthTab.MEDICINES) }
    val members = (listOf("") + all.mapNotNull { it.personId?.takeIf { p -> p.isNotBlank() } } + extra).distinct()
    val mine = all.filter { (it.personId ?: "") == profile }.sortedByDescending { it.startAt ?: it.createdAt }
    val data = mine.map { it to (runCatching { it.typed<HealthData>() }.getOrNull() ?: HealthData()) }
    val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val byOwner = atts.groupBy { it.ownerId }
    fun name(id: String) = if (id.isEmpty()) "" else cat.personById[id]?.name ?: "?"

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.health_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back), actions = {
                GlassIconButton(Icons.Outlined.MedicalInformation, stringResource(R.string.em_screen), onEmergency)
                GlassIconButton(Icons.Outlined.MonitorHeart, stringResource(R.string.ht_title), onTrends)
            })
            // One card per family member.
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(members, key = { it.ifEmpty { "me" } }) { id ->
                    val recs = all.filter { (it.personId ?: "") == id }
                    val meds = recs.sumOf { r -> runCatching { r.typed<HealthData>() }.getOrNull()?.medicines?.count { it.until == null || it.until!! >= today } ?: 0 }
                    MemberCard(
                        if (id.isEmpty()) stringResource(R.string.health_me) else name(id),
                        stringResource(R.string.hh_member_sub, f.number(recs.size.toLong()), f.number(meds.toLong())),
                        MemberColors[(members.indexOf(id)).mod(MemberColors.size)],
                        selected = id == profile,
                    ) { profile = id }
                }
                item(key = "add") {
                    Column(
                        Modifier.width(96.dp).height(118.dp).clip(RoundedCornerShape(20.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).clickable { pick = true }.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Outlined.PersonAdd, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.health_add_member), style = MaterialTheme.typography.labelMedium, maxLines = 2)
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HealthTab.entries.forEach { t -> FilterChip(tab == t, { tab = t }, label = { Text(stringResource(t.label)) }) }
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    HealthTab.MEDICINES -> {
                        val meds = data.flatMap { (r, d) -> d.medicines.map { Triple(r, it, it.until == null || it.until!! >= today) } }.sortedByDescending { it.third }
                        if (meds.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_meds), stringResource(R.string.hh_no_meds_msg)) }
                        itemsIndexed(meds, key = { i, (r, m, _) -> "m$i:" + r.id + m.name }) { _, (r, m, active) ->
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("💊", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                                        Text(listOf(m.dose, m.frequency, m.days, m.times.joinToString(", ").let { if (m.remind && it.isNotBlank()) "⏰ $it" else "" }).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(r.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        m.stock?.let { s ->
                                            val low = com.lifora.core.model.records.MedStock.low(m)
                                            Text(
                                                stringResource(R.string.med_stock_line, com.lifora.core.model.records.Dose.amount(s), m.daysLeft()?.let { stringResource(R.string.med_stock_days, it) }.orEmpty()),
                                                style = MaterialTheme.typography.labelMedium, color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    Text(stringResource(if (active) R.string.hh_active else R.string.hh_done), style = MaterialTheme.typography.labelMedium,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    HealthTab.VISITS -> {
                        if (data.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.health_empty_title), stringResource(R.string.health_empty_msg)) }
                        items(data, key = { it.first.id }) { (r, d) ->
                            val pics = byOwner[r.id].orEmpty()
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(f.date(r.startAt ?: r.createdAt), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val sub = listOf(d.doctor, d.hospital, d.diagnosis).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                if (d.medicines.isNotEmpty()) Text("💊 " + d.medicines.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                if (pics.isNotEmpty()) Thumbs(pics, viewModel)
                            }
                        }
                    }
                    HealthTab.TESTS -> {
                        val tests = data.flatMap { (r, d) -> d.tests.map { r to it } }.sortedByDescending { (r, t) -> t.date ?: r.startAt ?: r.createdAt }
                        if (tests.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_tests), stringResource(R.string.hh_no_tests_msg)) }
                        itemsIndexed(tests, key = { i, (r, t) -> "t$i:" + r.id + t.name }) { _, (r, t) ->
                            val pics = byOwner[r.id].orEmpty()
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("🧪", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(t.name, style = MaterialTheme.typography.titleMedium)
                                        if (t.result.isNotBlank()) Text(t.result, style = MaterialTheme.typography.bodyMedium)
                                        Text(listOfNotNull(f.date(t.date ?: r.startAt ?: r.createdAt), r.title).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (pics.isNotEmpty()) Thumbs(pics, viewModel)
                            }
                        }
                    }
                    HealthTab.VACCINES -> {
                        val vs = data.flatMap { (r, d) -> d.vaccines.map { r to it } }
                        if (vs.isEmpty()) item { EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hh_no_vaccines), stringResource(R.string.hh_no_vaccines_msg)) }
                        itemsIndexed(vs, key = { i, (r, v) -> "v$i:" + r.id + v.name }) { _, (r, v) ->
                            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                                Text("💉 " + v.name, style = MaterialTheme.typography.titleMedium)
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
private fun MemberCard(name: String, sub: String, colors: List<Color>, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.width(118.dp).height(118.dp).clip(shape)
            .background(if (selected) Brush.linearGradient(colors) else Brush.linearGradient(listOf(colors[0].copy(alpha = 0.14f), colors[1].copy(alpha = 0.08f))), shape)
            .clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (selected) Color.White.copy(alpha = 0.25f) else colors[0].copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = if (selected) Color.White else colors[0])
        }
        Column {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
            Text(sub, style = MaterialTheme.typography.labelSmall, maxLines = 2, color = if (selected) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
