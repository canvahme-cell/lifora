package com.lifora.feature.kit

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Feedback
import com.lifora.core.common.FeedbackKind
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.BazarRepository
import com.lifora.core.data.records.ListEntry
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.PersonRole
import com.lifora.core.model.records.Bazar
import com.lifora.core.model.records.BazarCheckout
import com.lifora.core.model.records.BazarData
import com.lifora.core.model.records.BazarItem
import com.lifora.core.model.records.BazarList
import com.lifora.core.model.records.ProductCatalog
import com.lifora.core.model.records.BazarPayment
import com.lifora.core.model.records.ProductData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.ShoppingData
import com.lifora.core.model.records.ShoppingSource
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BazarViewModel @Inject constructor(
    private val bazar: BazarRepository,
    private val records: RecordRepository,
    finance: FinanceRepository,
) : ViewModel() {
    val trips: StateFlow<List<Record>> = bazar.trips.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val list: StateFlow<List<ListEntry>> = bazar.list.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val products: StateFlow<List<Record>> = bazar.products.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val places: StateFlow<List<Record>> = records.observeKind(com.lifora.core.model.records.RecordKind.PLACE).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Things usually bought again by now (from what was bought before), not already on the list. */
    val staples = MutableStateFlow<List<String>>(emptyList())

    init {
        viewModelScope.launch {
            runCatching { bazar.seedProductsOnce() }
            refreshStaples()
        }
    }

    fun refreshStaples() = viewModelScope.launch {
        val on = list.value.map { it.name.lowercase() }.toSet()
        staples.value = runCatching { BazarList.staplesDue(bazar.boughtTimes(), on, System.currentTimeMillis()) }.getOrDefault(emptyList())
    }

    fun trip(id: String): Flow<Record?> = records.observe(id)
    fun data(r: Record): BazarData = bazar.data(r)
    fun shelfOf(name: String, productId: String?): BazarList.Shelf = bazar.shelfOf(name, products.value.firstOrNull { it.id == productId })
    fun resolve(idOrKey: String?): String? = bazar.resolve(catalog.value, idOrKey)

    fun addToList(name: String, qty: String, unit: String, productId: String?, urgent: Boolean = false, source: String = ShoppingSource.MANUAL) = viewModelScope.launch {
        val added = bazar.addToList(name, qty, unit, null, productId, source, urgent)
        Feedback.show(if (added) FeedbackKind.ADDED else FeedbackKind.INFO, if (added) R.string.bz_fb_added else R.string.bz_fb_more, name.trim(), (qty.ifBlank { "1" } + " " + unit).trim())
        refreshStaples()
    }

    fun updateEntry(e: ListEntry, d: ShoppingData, name: String = e.name) = viewModelScope.launch {
        bazar.updateEntry(ListEntry(e.record.copy(title = name.trim().ifBlank { e.name }), e.data), d)
        Feedback.show(FeedbackKind.SAVED, com.lifora.core.ui.R.string.fb_saved, name)
    }

    fun removeEntry(e: ListEntry) = viewModelScope.launch {
        bazar.removeFromList(e.id)
        Feedback.show(FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, e.name, actionRes = com.lifora.core.ui.R.string.fb_undo, action = Feedback.later { records.restore(e.id) })
    }

    suspend fun createTrip(title: String, at: Long?, kind: String, take: Collection<String>): String {
        val id = bazar.newTrip(title, at, kind)
        if (take.isNotEmpty()) bazar.takeFromList(id, take)
        Feedback.show(FeedbackKind.CREATED, R.string.bz_fb_trip, title, detail = if (take.isNotEmpty()) take.size.toString() else "")
        return id
    }

    fun take(tripId: String, ids: Collection<String>) = viewModelScope.launch {
        bazar.takeFromList(tripId, ids)
        Feedback.show(FeedbackKind.ADDED, R.string.bz_fb_taken, ids.size)
    }

    fun addToTrip(tripId: String, name: String, qty: String, unit: String, price: Long?, productId: String?) = viewModelScope.launch {
        bazar.addToTrip(tripId, name, qty, unit, price, null, productId)
        Feedback.show(FeedbackKind.ADDED, com.lifora.core.ui.R.string.fb_created, name.trim())
    }

    fun save(r: Record, d: BazarData) = viewModelScope.launch { bazar.save(r, d) }

    fun removeFromTrip(tripId: String, i: BazarItem) = viewModelScope.launch {
        bazar.removeFromTrip(tripId, i.id)
        Feedback.show(FeedbackKind.INFO, if (i.shoppingId != null) R.string.bz_fb_back_to_list else com.lifora.core.ui.R.string.fb_trashed, i.name)
    }

    suspend fun checkout(tripId: String, items: Set<String>, shop: String, payments: List<BazarPayment>, credit: String?, due: Long?, creditAccount: String?): BazarCheckout? {
        val co = bazar.checkout(tripId, items, shop, payments, credit, due, creditAccount)
        if (co != null) {
            val cur = catalog.value.baseCurrency
            Feedback.show(
                FeedbackKind.PAID, R.string.bz_fb_paid, "#" + co.number + (co.shop.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                Currencies.byCode(cur).symbol + " " + MoneyInput.fromMinor(co.totalMinor),
                detail = if (co.creditMinor > 0) Currencies.byCode(cur).symbol + " " + MoneyInput.fromMinor(co.creditMinor) else "",
            )
        }
        return co
    }

    fun finish(tripId: String, returnRest: Boolean) = viewModelScope.launch {
        val r = records.get(tripId)
        if (bazar.finishTrip(tripId, returnRest)) Feedback.show(FeedbackKind.DONE, R.string.bz_fb_finished, r?.title.orEmpty())
    }

    fun repeat(r: Record, title: String, then: (String) -> Unit) = viewModelScope.launch {
        bazar.repeatTrip(r.id, title)?.let { id ->
            Feedback.show(FeedbackKind.CREATED, R.string.bz_fb_trip, title)
            then(id)
        }
    }

    fun delete(r: Record) = viewModelScope.launch {
        bazar.deleteTrip(r.id)
        Feedback.show(FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, r.title, actionRes = com.lifora.core.ui.R.string.fb_undo, action = Feedback.later { records.restore(r.id) })
    }
}

private fun stageLabel(s: String) = when (s) {
    Bazar.SHOP -> R.string.bz_stage_shop
    Bazar.DONE -> R.string.bz_stage_done
    else -> R.string.bz_stage_plan
}

@Composable
internal fun shelfLabel(s: BazarList.Shelf): String = stringResource(
    when (s) {
        BazarList.Shelf.RICE -> R.string.sh_rice
        BazarList.Shelf.PULSES -> R.string.sh_pulses
        BazarList.Shelf.OIL -> R.string.sh_oil
        BazarList.Shelf.SPICES -> R.string.sh_spices
        BazarList.Shelf.VEGETABLES -> R.string.sh_vegetables
        BazarList.Shelf.FRUITS -> R.string.sh_fruits
        BazarList.Shelf.FISH -> R.string.sh_fish
        BazarList.Shelf.MEAT -> R.string.sh_meat
        BazarList.Shelf.DAIRY -> R.string.sh_dairy
        BazarList.Shelf.BAKERY -> R.string.sh_bakery
        BazarList.Shelf.DRINKS -> R.string.sh_drinks
        BazarList.Shelf.CLEANING -> R.string.sh_cleaning
        BazarList.Shelf.CARE -> R.string.sh_care
        BazarList.Shelf.BABY -> R.string.sh_baby
        BazarList.Shelf.MEDICINE -> R.string.sh_medicine
        BazarList.Shelf.FUEL -> R.string.sh_fuel
        BazarList.Shelf.OTHER -> R.string.sh_other
    },
)

private val UNITS = listOf("কেজি", "গ্রাম", "লিটার", "মিলি", "পিস", "ডজন", "হালি", "প্যাকেট", "আঁটি", "পাতা", "বোতল")

private fun entryShelf(e: ListEntry, vm: BazarViewModel): BazarList.Shelf =
    if (e.data.source == ShoppingSource.MEDICINE || e.data.medName != null) BazarList.Shelf.MEDICINE else vm.shelfOf(e.name, e.data.productId)

private fun itemShelf(i: BazarItem, vm: BazarViewModel): BazarList.Shelf =
    BazarList.Shelf.entries.firstOrNull { it.key == i.shelf } ?: if (i.medName != null) BazarList.Shelf.MEDICINE else vm.shelfOf(i.name, i.productId)

// =====================================================================================================================
// The bazar: list + trips

/**
 * The bazar section (More → Bazar, the Home card, the widget): the list of what is needed, grouped by shelf, with
 * suggestions as you type and "usually bought by now"; and the shopping trips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BazarHomeScreen(onBack: () -> Unit, onOpenTrip: (String) -> Unit, startTab: Int = 0, viewModel: BazarViewModel = hiltViewModel()) {
    val list by viewModel.list.collectAsStateWithLifecycle()
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val staples by viewModel.staples.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var starting by rememberSaveable { mutableStateOf(false) }
    val base = cat.baseCurrency
    val free = list.filter { it.data.tripId == null }
    val inTrips = list.filter { it.data.tripId != null }
    val estimate = free.sumOf { it.data.expectedMinor }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.bz_section), onBack = onBack, backDescription = stringResource(R.string.kt_back)) {
                if (free.isNotEmpty()) GlassIconButton(Icons.Outlined.Share, stringResource(R.string.bz_share), {
                    val text = BazarList.byShelf(free) { entryShelf(it, viewModel) }.joinToString("\n\n") { (s, l) ->
                        s.emoji + " " + l.joinToString("\n") { e -> "• " + e.name + " — " + (e.data.quantity + " " + e.data.unit).trim() }
                    }
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "🛒\n$text"), null)) }
                })
            }
            SegmentedTabs(listOf(stringResource(R.string.bz_tab_list) + " (" + f.number(free.size.toLong()) + ")", stringResource(R.string.bz_tab_trips)), tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tab == 0) {
                    item(key = "add") { QuickAdd(viewModel) { name, q, u, pid -> viewModel.addToList(name, q, u, pid) } }
                    if (staples.isNotEmpty()) item(key = "staples") {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                            Text("🔁 " + stringResource(R.string.bz_usually), style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                staples.forEach { n -> FilterChip(false, { viewModel.addToList(n, "1", "", null, source = ShoppingSource.STAPLE) }, label = { Text("+ $n") }) }
                            }
                        }
                    }
                    item(key = "sum") {
                        GlassCard(Modifier.fillMaxWidth(), strong = true, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.bz_list_n, f.number(free.size.toLong())), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        listOfNotNull(
                                            estimate.takeIf { it > 0 }?.let { stringResource(R.string.bz_estimate, f.money(it, base)) },
                                            free.count { it.data.urgent }.takeIf { it > 0 }?.let { stringResource(R.string.bz_urgent_n, f.number(it.toLong())) },
                                            inTrips.size.takeIf { it > 0 }?.let { stringResource(R.string.bz_in_trip_n, f.number(it.toLong())) },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (free.isNotEmpty()) GradientButton(stringResource(R.string.bz_go), { starting = true }, icon = Icons.Outlined.ShoppingCart)
                            }
                        }
                    }
                    if (free.isEmpty()) item(key = "empty") { EmptyTool("📝", stringResource(R.string.bz_list_empty), stringResource(R.string.bz_list_empty_msg)) }
                    BazarList.byShelf(free.sortedByDescending { it.data.urgent }) { entryShelf(it, viewModel) }.forEach { (shelf, entries) ->
                        item(key = "s" + shelf.key) { ShelfHeader(shelf, entries.size) }
                        entries.forEach { e ->
                            item(key = e.id) { ListRow(e, base) { editing = e.id } }
                        }
                    }
                    if (inTrips.isNotEmpty()) {
                        item(key = "intrip") { Text(stringResource(R.string.bz_taken_header), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                        inTrips.forEach { e ->
                            item(key = e.id) {
                                Text("🛒 " + e.name + " · " + trips.firstOrNull { it.id == e.data.tripId }?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clickable { e.data.tripId?.let(onOpenTrip) }.padding(vertical = 4.dp))
                            }
                        }
                    }
                } else {
                    tripsList(trips, viewModel, base, f, onOpenTrip)
                }
            }
        }
        GradientButton(
            stringResource(if (tab == 0) R.string.bz_go else R.string.bz_new), { starting = true },
            icon = if (tab == 0) Icons.Outlined.ShoppingCart else Icons.Filled.Add,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
        )
    }
    editing?.let { id ->
        val e = list.firstOrNull { it.id == id } ?: return@let
        EditEntrySheet(e, viewModel, onDismiss = { editing = null })
    }
    if (starting) StartTripSheet(free, viewModel, onStarted = { id -> starting = false; onOpenTrip(id) }, onDismiss = { starting = false })
}

private fun androidx.compose.foundation.lazy.LazyListScope.tripsList(trips: List<Record>, vm: BazarViewModel, base: String, f: com.lifora.core.ui.AppFormatter, onOpen: (String) -> Unit) {
    val open = trips.filter { vm.data(it).stage != Bazar.DONE }.sortedBy { it.dueAt ?: it.createdAt }
    val done = trips.filter { vm.data(it).stage == Bazar.DONE }.sortedByDescending { it.doneAt ?: it.updatedAt }
    if (trips.isEmpty()) item(key = "noneTrips") { EmptyTool("🛒", stringResource(R.string.bz_empty), stringResource(R.string.bz_empty_msg)) }
    if (done.isNotEmpty()) item(key = "month") {
        val zone = java.time.ZoneId.systemDefault()
        val monthStart = java.time.LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        GlassCard(Modifier.fillMaxWidth(), strong = true) {
            Text(stringResource(R.string.bz_month_total, f.money(done.filter { (it.doneAt ?: 0) >= monthStart }.sumOf { it.amountMinor ?: 0 }, base)), style = MaterialTheme.typography.titleMedium)
        }
    }
    (open + done).forEach { r ->
        item(key = r.id) {
            val d = vm.data(r)
            val bought = d.items.count { it.bought }
            GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (d.stage == Bazar.DONE) "✅" else "🛒", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title.ifBlank { stringResource(R.string.bz_untitled) }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                stringResource(stageLabel(d.stage)),
                                (r.doneAt ?: r.dueAt)?.let { f.date(it) },
                                d.checkouts.size.takeIf { it > 0 }?.let { stringResource(R.string.bz_receipts_n, f.number(it.toLong())) },
                                stringResource(R.string.bz_items_n, f.number(bought.toLong()), f.number(d.items.size.toLong())),
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(f.money(if (d.stage == Bazar.DONE) r.amountMinor ?: 0 else Bazar.paidTotal(d).takeIf { it > 0 } ?: Bazar.expected(d), base), style = MaterialTheme.typography.titleMedium,
                        color = if (d.stage == Bazar.DONE) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.primary)
                }
                if (d.stage != Bazar.DONE && d.items.isNotEmpty()) LinearProgressIndicator(progress = { bought.toFloat() / d.items.size }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                if (d.stage == Bazar.DONE && d.items.isNotEmpty()) {
                    val again = stringResource(R.string.bz_default_title, f.date(System.currentTimeMillis()))
                    TextButton(onClick = { vm.repeat(r, again, onOpen) }, contentPadding = PaddingValues(0.dp)) { Text("🔁 " + stringResource(R.string.bz_repeat)) }
                }
            }
        }
    }
}

@Composable
private fun ShelfHeader(s: BazarList.Shelf, n: Int) {
    val f = LocalAppFormatter.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(s.emoji + " " + shelfLabel(s), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Text(f.number(n.toLong()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ListRow(e: ListEntry, base: String, onClick: () -> Unit) {
    val f = LocalAppFormatter.current
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((if (e.data.urgent) "❗ " else "") + e.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val badge = when (e.data.source) {
                    ShoppingSource.MEDICINE -> "💊 " + stringResource(R.string.bz_src_medicine)
                    ShoppingSource.STAPLE -> "🔁 " + stringResource(R.string.bz_src_staple)
                    ShoppingSource.FAMILY -> "👪 " + stringResource(R.string.bz_src_family)
                    else -> null
                }
                Text(listOfNotNull(badge, e.data.note.ifBlank { null }, e.data.expectedMinor.takeIf { it > 0 }?.let { "~" + f.money(it, base) }).joinToString(" · ").ifBlank { " " },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(f.digits((e.data.quantity + " " + e.data.unit).trim()), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}


/** A name to suggest: from the Price Book's products or the built-in list of everyday things. */
private data class Sug(val name: String, val unit: String, val productId: String?)

/** Matches what is typed (Bangla, English or Banglish) against products first, then the everyday list. */
private fun suggest(products: List<Record>, typed: String, max: Int): List<Sug> {
    fun alias(r: Record) = runCatching { r.typed<ProductData>().alias }.getOrDefault("")
    fun unitOf(r: Record) = runCatching { r.typed<ProductData>().countUnit }.getOrDefault("")
    val own = BazarList.match(products, typed, { it.title }, ::alias, max).map { Sug(it.title, unitOf(it), it.id) }
    val have = own.map { it.name.lowercase() }.toSet()
    val byTitle = products.associateBy { it.title.lowercase() }
    val builtIn = BazarList.match(ProductCatalog.all.filter { it.bn.lowercase() !in have }, typed, { it.bn }, { it.en }, max)
        .map { e -> Sug(e.bn, e.unit, byTitle[e.bn.lowercase()]?.id) }
    return (own + builtIn).distinctBy { it.name.lowercase() }.take(max)
}

/** Everyday things as one-tap chips (before anything is typed), leaving out what is already there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommonPicks(exclude: Set<String>, products: List<Record>, onPick: (Sug) -> Unit) {
    var more by rememberSaveable { mutableStateOf(false) }
    val byTitle = remember(products) { products.associateBy { it.title.lowercase() } }
    val names = ProductCatalog.popular.filter { it.lowercase() !in exclude }
    if (names.isEmpty()) return
    Text("⚡ " + stringResource(R.string.bz_common), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.take(if (more) names.size else 14).forEach { n ->
            val e = ProductCatalog.find(n)
            FilterChip(false, { onPick(Sug(n, e?.unit.orEmpty(), byTitle[n.lowercase()]?.id)) }, label = { Text((e?.shelf?.emoji?.plus(" ") ?: "") + n) })
        }
        if (names.size > 14) TextButton(onClick = { more = !more }) { Text(stringResource(if (more) R.string.bz_less else R.string.bz_more_common)) }
    }
}

/** Typing a name suggests products (Bangla or English) with their usual unit; pick one or add the typed name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAdd(vm: BazarViewModel, onAdd: (String, String, String, String?) -> Unit) {
    val products by vm.products.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("1") }
    var unit by rememberSaveable { mutableStateOf("") }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    val listNames by remember(vm) { vm.list }.collectAsStateWithLifecycle()
    val sug = remember(name, products) { if (productId != null) emptyList() else suggest(products, name, 8) }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiforaTextField(name, { name = it; productId = null }, stringResource(R.string.bz_add_hint), Modifier.weight(1f),
                // Say it: "আলু দুই কেজি" fills the name and, when said, the quantity and unit.
                trailing = {
                    com.lifora.core.ui.VoiceMic { heard ->
                        val (n, q, u) = BazarList.spoken(heard)
                        name = n; productId = null
                        if (q.isNotBlank()) qty = q
                        if (u.isNotBlank()) unit = u
                    }
                })
            LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_qty), Modifier.width(76.dp), keyboardType = KeyboardType.Decimal, decimals = 3)
        }
        if (sug.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            sug.forEach { p ->
                FilterChip(false, { name = p.name; productId = p.productId ?: ""; unit = p.unit }, label = { Text(p.name + (p.unit.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")) })
            }
        }
        if (name.isBlank()) Column(Modifier.padding(top = 6.dp)) {
            // One tap puts an everyday thing straight on the list.
            CommonPicks(listNames.map { it.name.lowercase() }.toSet(), products) { p -> onAdd(p.name, "1", p.unit, p.productId) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            UNITS.forEach { u -> FilterChip(unit == u, { unit = if (unit == u) "" else u }, label = { Text(u) }) }
        }
        GradientButton(stringResource(R.string.bz_add_to_list), {
            if (name.isNotBlank()) {
                onAdd(name, qty, unit, productId?.ifEmpty { null })
                name = ""; qty = "1"; unit = ""; productId = null
            }
        }, icon = Icons.AutoMirrored.Outlined.PlaylistAdd, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), enabled = name.isNotBlank())
    }
}

@Composable
private fun EditEntrySheet(e: ListEntry, vm: BazarViewModel, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(e.name) }
    var qty by rememberSaveable { mutableStateOf(e.data.quantity) }
    var unit by rememberSaveable { mutableStateOf(e.data.unit) }
    var note by rememberSaveable { mutableStateOf(e.data.note) }
    var urgent by rememberSaveable { mutableStateOf(e.data.urgent) }
    var price by rememberSaveable { mutableStateOf(if (e.data.expectedMinor > 0) MoneyInput.fromMinor(e.data.expectedMinor) else "") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(e.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.bz_item_name))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { qty = BazarList.addQuantity(qty, "-1").let { if ((it.toDoubleOrNull() ?: 1.0) < 1) "1" else it } }) { Text("−") }
                    LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_qty), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, decimals = 3)
                    TextButton(onClick = { qty = BazarList.addQuantity(qty, "1") }) { Text("+") }
                }
                ChipSelector(UNITS.map { ChipOption(it, it) }, unit.ifBlank { null }, { unit = if (unit == it) "" else it })
                LiforaTextField(price, { price = MoneyInput.sanitizeExpression(it) }, stringResource(R.string.bz_guess), keyboardType = KeyboardType.Decimal)
                LiforaTextField(note, { note = it }, stringResource(R.string.bz_note))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("❗ " + stringResource(R.string.bz_urgent), Modifier.weight(1f))
                    androidx.compose.material3.Switch(urgent, { urgent = it })
                }
                TextButton(onClick = { deleting = true }) { Text(stringResource(R.string.bz_remove_from_list), color = LiforaThemeExtras.colors.expense) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.updateEntry(e, e.data.copy(quantity = qty.ifBlank { "1" }, unit = unit, note = note.trim(), urgent = urgent, expectedMinor = MoneyInput.toMinor(price) ?: 0), name)
                onDismiss()
            }) { Text(stringResource(com.lifora.core.ui.R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
    if (deleting) ConfirmDialog(stringResource(R.string.bz_remove_from_list), e.name, stringResource(R.string.kt_delete), { vm.removeEntry(e); onDismiss() }, { deleting = false })
}

/** A new trip: name, day, kind, and which things from the list to take (none are taken without asking). */
@Composable
private fun StartTripSheet(free: List<ListEntry>, vm: BazarViewModel, onStarted: (String) -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val defTitle = stringResource(R.string.bz_default_title, f.date(System.currentTimeMillis()))
    var title by rememberSaveable { mutableStateOf("") }
    var at by rememberSaveable { mutableStateOf<Long?>(System.currentTimeMillis()) }
    var kind by rememberSaveable { mutableStateOf("DAILY") }
    var chosen by rememberSaveable { mutableStateOf(free.filter { it.data.urgent }.map { it.id }.toSet()) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bz_new)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(title, { title = it }, stringResource(R.string.bz_title), supporting = stringResource(R.string.bz_title_hint))
                DateRow(stringResource(R.string.bz_when), at, { at = it })
                ChipSelector(listOf(ChipOption("DAILY", stringResource(R.string.bz_kind_daily)), ChipOption("MONTHLY", stringResource(R.string.bz_kind_monthly)), ChipOption("FESTIVAL", stringResource(R.string.bz_kind_festival))), kind, { kind = it })
                if (free.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.bz_take_which), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { chosen = if (chosen.size == free.size) emptySet() else free.map { it.id }.toSet() }) {
                            Text(stringResource(if (chosen.size == free.size) R.string.bz_select_none else R.string.bz_select_all))
                        }
                    }
                    BazarList.byShelf(free) { entryShelf(it, vm) }.forEach { (s, l) ->
                        Text(s.emoji + " " + shelfLabel(s), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        l.forEach { e ->
                            Row(Modifier.fillMaxWidth().clickable { chosen = if (e.id in chosen) chosen - e.id else chosen + e.id }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(e.id in chosen, { chosen = if (it) chosen + e.id else chosen - e.id })
                                Text(e.name, Modifier.weight(1f))
                                Text(f.digits((e.data.quantity + " " + e.data.unit).trim()), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { scope.launch { onStarted(vm.createTrip(title.ifBlank { defTitle }, at, kind, chosen)) } }) {
                Text(stringResource(R.string.bz_create) + if (chosen.isNotEmpty()) " (" + f.number(chosen.size.toLong()) + ")" else "")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}

// =====================================================================================================================
// One trip

/**
 * A trip: what is still to get (by shelf), the cart (bought, not yet paid; things bought together sit in one framed
 * box), and the receipts — one per shop, each paid on its own. The trip stays open until "Finish bazar".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BazarTripScreen(id: String, onBack: () -> Unit, viewModel: BazarViewModel = hiltViewModel()) {
    val flow = remember(id) { viewModel.trip(id) }
    val rec by flow.collectAsStateWithLifecycle(null)
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val list by viewModel.list.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var adding by rememberSaveable { mutableStateOf(false) }
    var taking by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf<String?>(null) }
    var paying by rememberSaveable { mutableStateOf(false) }
    var finishing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var openReceipt by rememberSaveable { mutableStateOf<String?>(null) }
    val r = rec ?: run {
        ToolScaffold(stringResource(R.string.bz_section), onBack) {}
        return
    }
    val d = viewModel.data(r)
    val base = cat.baseCurrency
    fun money(v: Long) = f.money(v, base)
    @Composable fun catName(id: String?): String = viewModel.resolve(id)?.let { cat.categoryById[it]?.label() }.orEmpty()
    val toGet = Bazar.toGet(d)
    val cart = Bazar.cart(d)
    val skipped = d.items.filter { it.skipped && it.checkoutId == null }
    val cartTotal = Bazar.lots(cart).sumOf { it.amountMinor }
    val done = d.stage == Bazar.DONE
    val freeList = list.filter { it.data.tripId == null }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(r.title.ifBlank { stringResource(R.string.bz_untitled) }, onBack = onBack, backDescription = stringResource(R.string.kt_back)) {
                // Send what is still to buy (by shelf) to whoever goes to the shop.
                val toBuy = d.items.filter { !it.bought && it.checkoutId == null }
                if (!done && toBuy.isNotEmpty()) {
                    val shareCtx = LocalContext.current
                    val groups = BazarList.byShelf(toBuy) { BazarList.Shelf.entries.firstOrNull { s -> s.key == it.shelf } ?: BazarList.Shelf.OTHER }
                    val labels = groups.map { (s, _) -> s to shelfLabel(s) }.toMap()
                    GlassIconButton(Icons.Outlined.Share, stringResource(R.string.bz_share), {
                        val text = "🛒 " + r.title + "\n\n" + groups.joinToString("\n\n") { (s, l) -> s.emoji + " " + labels[s] + "\n" + l.joinToString("\n") { "• " + Bazar.label(it) } }
                        runCatching { shareCtx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
                    })
                }
                if (!done) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.kt_delete), { deleting = true })
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 150.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Totals.
                item(key = "head") {
                    GlassCard(Modifier.fillMaxWidth(), strong = true, onClick = if (!done) ({ editing = true }) else null) {
                        Text(listOfNotNull(stringResource(stageLabel(d.stage)), (r.doneAt ?: r.dueAt)?.let { f.date(it) }, d.shop.ifBlank { null }).joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            Total(stringResource(R.string.bz_expected), money(Bazar.expected(d)), Modifier.weight(1f))
                            Total(stringResource(R.string.bz_cart), money(cartTotal), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                            Total(stringResource(R.string.bz_paid), money(Bazar.paidTotal(d)), Modifier.weight(1f), ext.income)
                        }
                        if (d.budgetMinor > 0) {
                            val used = Bazar.paidTotal(d) + cartTotal
                            val left = d.budgetMinor - used
                            LinearProgressIndicator(progress = { (used.toFloat() / d.budgetMinor).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                color = if (left < 0) ext.expense else MaterialTheme.colorScheme.primary)
                            Text(stringResource(if (left >= 0) R.string.bz_budget_left else R.string.bz_budget_over, money(kotlin.math.abs(left))),
                                style = MaterialTheme.typography.bodySmall, color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else ext.expense)
                        }
                        val over = Bazar.overGuess(d.items.filter { it.bought })
                        if (over != 0L) Text(stringResource(if (over > 0) R.string.bz_over_guess else R.string.bz_under_guess, money(kotlin.math.abs(over))),
                            style = MaterialTheme.typography.bodySmall, color = if (over > 0) ext.expense else ext.income)
                    }
                }
                if (!done) {
                    item(key = "actions") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GradientButton(stringResource(R.string.bz_add_item), { adding = true }, icon = Icons.Filled.Add, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { taking = true }, modifier = Modifier.weight(1f).height(52.dp), enabled = freeList.isNotEmpty()) {
                                Text("📝 " + stringResource(R.string.bz_from_list) + if (freeList.isNotEmpty()) " (" + f.number(freeList.size.toLong()) + ")" else "")
                            }
                        }
                    }
                    // Still to get, by shelf.
                    if (toGet.isNotEmpty()) {
                        item(key = "toget") { SectionHead(stringResource(R.string.bz_to_get), toGet.size) }
                        BazarList.byShelf(toGet) { itemShelf(it, viewModel) }.forEach { (s, l) ->
                            item(key = "ts" + s.key) { Text(s.emoji + " " + shelfLabel(s), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp)) }
                            l.forEach { i ->
                                item(key = i.id) {
                                    GlassCard(Modifier.fillMaxWidth(), onClick = { pricing = i.id }, contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(false, { pricing = i.id })
                                            Column(Modifier.weight(1f)) {
                                                Text(Bazar.label(i), style = MaterialTheme.typography.titleSmall)
                                                Text(listOfNotNull(catName(i.categoryId), i.medName?.let { "💊" }, i.expectedMinor.takeIf { it > 0 }?.let { "~" + money(it) }).joinToString(" · "),
                                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            TextButton(onClick = { viewModel.save(r, d.copy(items = d.items.map { if (it.id == i.id) it.copy(skipped = true) else it })) }) { Text(stringResource(R.string.bz_skip)) }
                                            ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { viewModel.removeFromTrip(r.id, i) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // The cart: bought here, not yet paid. Groups in a framed box with one price.
                    if (cart.isNotEmpty()) {
                        item(key = "carth") { SectionHead("🛍️ " + stringResource(R.string.bz_cart_title, money(cartTotal)), cart.size) }
                        val seen = HashSet<String>()
                        cart.forEach { i ->
                            val g = i.groupId
                            if (g == null) {
                                item(key = "c" + i.id) { CartRow(i, money(i.actualMinor ?: i.expectedMinor)) { pricing = i.id } }
                            } else if (seen.add(g)) {
                                val members = cart.filter { it.groupId == g }
                                item(key = "g$g") {
                                    Column(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                            .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)), RoundedCornerShape(18.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)).padding(10.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("🔗 " + stringResource(R.string.bz_group_box), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                            Text(money(members.sumOf { it.actualMinor ?: 0 }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                        members.forEach { m ->
                                            Row(Modifier.fillMaxWidth().clickable { pricing = members.first().id }.padding(vertical = 3.dp)) {
                                                Text("✓ " + Bazar.label(m), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                Text(catName(m.categoryId), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "pay") {
                            GradientButton(stringResource(R.string.bz_pay_shop, money(cartTotal)), { paying = true }, icon = Icons.Outlined.ShoppingCart, modifier = Modifier.fillMaxWidth())
                            Text(stringResource(R.string.bz_pay_shop_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (skipped.isNotEmpty()) {
                        item(key = "skh") { SectionHead(stringResource(R.string.bz_skipped), skipped.size) }
                        skipped.forEach { i ->
                            item(key = "sk" + i.id) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(Bazar.label(i), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = { viewModel.save(r, d.copy(items = d.items.map { if (it.id == i.id) it.copy(skipped = false) else it })) }) { Text(stringResource(R.string.bz_unskip)) }
                                }
                            }
                        }
                    }
                    if (d.items.isEmpty()) item(key = "noitems") { EmptyTool("📝", stringResource(R.string.bz_no_items), stringResource(R.string.bz_no_items_msg)) }
                }
                // Receipts, one per shop.
                if (d.checkouts.isNotEmpty()) {
                    item(key = "rech") { SectionHead("🧾 " + stringResource(R.string.bz_receipts), d.checkouts.size) }
                    d.checkouts.sortedByDescending { it.at }.forEach { c ->
                        item(key = "r" + c.id) { ReceiptCard(c, d, cat, money = ::money, catName = { catName(it) }, open = openReceipt == c.id, onToggle = { openReceipt = if (openReceipt == c.id) null else c.id }) }
                    }
                }
                // Trips finished before receipts existed.
                if (done && d.checkouts.isEmpty() && d.breakdown.isNotEmpty()) item(key = "legacy") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.bz_recorded), style = MaterialTheme.typography.titleSmall)
                        d.breakdown.forEach { s -> Row(Modifier.fillMaxWidth()) { Text(catName(s.categoryId), Modifier.weight(1f)); Text(money(s.amountMinor)) } }
                    }
                }
                if (done && d.breakdown.isNotEmpty()) item(key = "bycat") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.bz_by_category), style = MaterialTheme.typography.titleSmall)
                        d.breakdown.groupBy { viewModel.resolve(it.categoryId) }.forEach { (c, l) ->
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                Text(c?.let { cat.categoryById[it]?.label() }.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(money(l.sumOf { it.amountMinor }), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
        if (!done) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { finishing = true }, modifier = Modifier.weight(1f).height(52.dp)) { Text("✅ " + stringResource(R.string.bz_finish_trip)) }
            }
        }
    }

    if (adding) AddItemSheet(viewModel, onAdd = { name, qty, unit, price, pid -> viewModel.addToTrip(r.id, name, qty, unit, price, pid) }, onDismiss = { adding = false }, exclude = d.items.map { it.name.lowercase() }.toSet())

    if (taking) {
        var chosen by rememberSaveable { mutableStateOf(setOf<String>()) }
        FormSheet(
            onDismissRequest = { taking = false },
            title = { Text(stringResource(R.string.bz_from_list)) },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { chosen = if (chosen.size == freeList.size) emptySet() else freeList.map { it.id }.toSet() }) {
                        Text(stringResource(if (chosen.size == freeList.size) R.string.bz_select_none else R.string.bz_select_all))
                    }
                    BazarList.byShelf(freeList) { entryShelf(it, viewModel) }.forEach { (s, l) ->
                        Text(s.emoji + " " + shelfLabel(s), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        l.forEach { e ->
                            Row(Modifier.fillMaxWidth().clickable { chosen = if (e.id in chosen) chosen - e.id else chosen + e.id }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(e.id in chosen, { chosen = if (it) chosen + e.id else chosen - e.id })
                                Text(e.name, Modifier.weight(1f))
                                Text(f.digits((e.data.quantity + " " + e.data.unit).trim()), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { if (chosen.isNotEmpty()) viewModel.take(r.id, chosen); taking = false }, enabled = chosen.isNotEmpty()) { Text(stringResource(R.string.bz_add) + " (" + f.number(chosen.size.toLong()) + ")") } },
            dismissButton = { TextButton(onClick = { taking = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    pricing?.let { pid ->
        val i = d.items.firstOrNull { it.id == pid } ?: return@let
        PriceSheet(i, d, onSave = { price, qty, together ->
            // Bought together: one price for the group, kept on this item; the others count 0.
            val g = if (together.isEmpty()) null else (i.groupId ?: "g" + i.id)
            viewModel.save(r, d.copy(stage = Bazar.SHOP, items = d.items.map { o ->
                when {
                    o.id == i.id -> o.copy(bought = true, skipped = false, actualMinor = price, quantity = qty.ifBlank { o.quantity }, groupId = g)
                    o.id in together -> o.copy(bought = true, skipped = false, actualMinor = 0, groupId = g)
                    g == null && o.groupId != null && o.groupId == i.groupId -> o.copy(groupId = null)
                    else -> o
                }
            }))
            Feedback.show(FeedbackKind.ADDED, R.string.bz_fb_cart, i.name + if (together.isNotEmpty()) " +" + together.size else "", money(price))
        }, onUnbuy = {
            viewModel.save(r, d.copy(items = d.items.map { o -> if (o.id == i.id || (i.groupId != null && o.groupId == i.groupId)) o.copy(bought = false, actualMinor = null, groupId = null) else o }))
        }, onDismiss = { pricing = null })
    }

    if (paying) CheckoutSheet(r, d, viewModel, cat, onDone = { paying = false }, onDismiss = { paying = false })

    if (finishing) {
        val rest = d.items.filter { it.checkoutId == null }
        AlertDialog(
            onDismissRequest = { finishing = false },
            title = { Text(stringResource(R.string.bz_finish_trip)) },
            text = {
                Text(
                    if (cart.isNotEmpty()) stringResource(R.string.bz_finish_cart_warn, f.number(cart.size.toLong()))
                    else if (rest.isEmpty()) stringResource(R.string.bz_finish_all_done)
                    else stringResource(R.string.bz_finish_rest, f.number(rest.size.toLong())),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.finish(r.id, true); finishing = false }) { Text(stringResource(if (rest.isEmpty()) R.string.bz_finish_trip else R.string.bz_finish_return)) }
            },
            dismissButton = {
                Row {
                    if (rest.isNotEmpty()) TextButton(onClick = { viewModel.finish(r.id, false); finishing = false }) { Text(stringResource(R.string.bz_finish_drop)) }
                    TextButton(onClick = { finishing = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) }
                }
            },
        )
    }

    if (editing) {
        var title by rememberSaveable { mutableStateOf(r.title) }
        var shop by rememberSaveable { mutableStateOf(d.shop) }
        var budget by rememberSaveable { mutableStateOf(if (d.budgetMinor > 0) MoneyInput.fromMinor(d.budgetMinor) else "") }
        var at by rememberSaveable { mutableStateOf(r.dueAt) }
        var bu by rememberSaveable { mutableStateOf(d.businessUnitId) }
        var kind by rememberSaveable { mutableStateOf(d.kind) }
        FormSheet(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.bz_details)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(title, { title = it }, stringResource(R.string.bz_title))
                    LiforaTextField(shop, { shop = it }, stringResource(R.string.bz_shop))
                    DateRow(stringResource(R.string.bz_when), at, { at = it }, clearable = true)
                    ChipSelector(listOf(ChipOption("DAILY", stringResource(R.string.bz_kind_daily)), ChipOption("MONTHLY", stringResource(R.string.bz_kind_monthly)), ChipOption("FESTIVAL", stringResource(R.string.bz_kind_festival))), kind, { kind = it })
                    LiforaTextField(budget, { budget = MoneyInput.sanitizeExpression(it) }, stringResource(R.string.bz_budget), keyboardType = KeyboardType.Decimal)
                    if (cat.businessUnits.size > 1) {
                        Text(stringResource(R.string.bz_business), style = MaterialTheme.typography.labelLarge)
                        ChipSelector(cat.businessUnits.filter { !it.archived }.map { ChipOption(it.id, it.label()) }, bu, { bu = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.save(r.copy(title = title.trim(), dueAt = at), d.copy(shop = shop.trim(), budgetMinor = MoneyInput.toMinor(budget) ?: 0, businessUnitId = bu, kind = kind))
                    editing = false
                }) { Text(stringResource(com.lifora.core.ui.R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
        )
    }

    if (deleting) ConfirmDialog(stringResource(R.string.kt_delete_q), stringResource(R.string.bz_delete_msg), stringResource(R.string.kt_delete), { viewModel.delete(r); onBack() }, { deleting = false })
}

@Composable
private fun SectionHead(title: String, n: Int) {
    val f = LocalAppFormatter.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text(f.number(n.toLong()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CartRow(i: BazarItem, price: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✓ " + Bazar.label(i), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            PriceChange(i)
            Text(price, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** "▲ 20%" (dearer than last time) or "▼ 10%"; nothing for small changes. */
@Composable
private fun PriceChange(i: BazarItem) {
    val pct = Bazar.priceChangePct(i) ?: return
    if (kotlin.math.abs(pct) < 5) return
    val f = LocalAppFormatter.current
    val up = pct > 0
    Text(
        (if (up) "▲ " else "▼ ") + f.number(kotlin.math.abs(pct).toLong()) + "%  ",
        style = MaterialTheme.typography.labelMedium,
        color = if (up) LiforaThemeExtras.colors.expense else LiforaThemeExtras.colors.income,
    )
}

@Composable
private fun ReceiptCard(c: BazarCheckout, d: BazarData, cat: FinanceCatalog, money: (Long) -> String, catName: @Composable (String?) -> String, open: Boolean, onToggle: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    GlassCard(Modifier.fillMaxWidth(), onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF7C3AED).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Text("#" + f.number(c.number.toLong()), style = MaterialTheme.typography.labelLarge, color = Color(0xFF7C3AED))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.shop.ifBlank { stringResource(R.string.bz_receipt_n, f.number(c.number.toLong())) }, style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(f.dateTime(c.at), stringResource(R.string.bz_items_short, f.number(c.itemIds.size.toLong()))).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(money(c.totalMinor), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        c.payments.forEach { p ->
            Text("💳 " + cat.accountById[p.accountId]?.label().orEmpty() + " · " + money(p.amountMinor), style = MaterialTheme.typography.bodySmall)
        }
        if (c.creditMinor > 0) Text("🤝 " + stringResource(R.string.bz_on_credit, c.creditPersonId?.let { cat.personById[it]?.name }.orEmpty()) + " · " + money(c.creditMinor), style = MaterialTheme.typography.bodySmall, color = ext.expense)
        if (open) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.bz_by_category), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            c.breakdown.groupBy { it.categoryId }.forEach { (cid, l) ->
                Row(Modifier.fillMaxWidth()) { Text(catName(cid), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); Text(money(l.sumOf { it.amountMinor }), style = MaterialTheme.typography.bodySmall) }
            }
            Spacer(Modifier.height(4.dp))
            d.items.filter { it.id in c.itemIds }.forEach { i ->
                Row(Modifier.fillMaxWidth()) {
                    Text("• " + Bazar.label(i), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    if ((i.actualMinor ?: 0) > 0) Text(money(i.actualMinor ?: 0), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/**
 * Paying at one shop: choose which things from the cart were bought here (groups go together), the shop, how it was
 * paid (one or more accounts; the rest on the shop's credit). Shows what will be recorded before it is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckoutSheet(r: Record, d: BazarData, vm: BazarViewModel, cat: FinanceCatalog, onDone: () -> Unit, onDismiss: () -> Unit) {
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val scope = rememberCoroutineScope()
    val places by vm.places.collectAsStateWithLifecycle()
    val cart = Bazar.cart(d)
    var chosen by rememberSaveable { mutableStateOf(cart.map { it.id }.toSet()) }
    var shop by rememberSaveable { mutableStateOf(d.shop) }
    var payments by remember { mutableStateOf(listOf<BazarPayment>()) }
    var acc by rememberSaveable { mutableStateOf(cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
    var amount by rememberSaveable { mutableStateOf("") }
    var creditPerson by rememberSaveable { mutableStateOf<String?>(null) }
    var creditDue by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickPerson by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val ids = Bazar.withGroups(d, chosen)
    val items = cart.filter { it.id in ids }
    val total = Bazar.lots(items).sumOf { it.amountMinor }
    val paid = payments.sumOf { it.amountMinor }
    val rest = (total - paid).coerceAtLeast(0)
    LaunchedEffect(total, paid) { if (amount.isBlank() && rest > 0) amount = MoneyInput.fromMinor(rest) }
    fun money(v: Long) = f.money(v, cat.baseCurrency)
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bz_pay_title)) },
        text = {
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.bz_pay_which), style = MaterialTheme.typography.labelLarge)
                cart.filter { it.groupId == null || cart.first { c -> c.groupId == it.groupId }.id == it.id }.forEach { i ->
                    val groupNames = i.groupId?.let { g -> cart.filter { it.groupId == g }.joinToString(" + ") { it.name } }
                    Row(Modifier.fillMaxWidth().clickable { chosen = if (i.id in ids) chosen - Bazar.withGroups(d, setOf(i.id)) else chosen + i.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i.id in ids, { on -> chosen = if (on) chosen + i.id else chosen - Bazar.withGroups(d, setOf(i.id)) })
                        Text((if (groupNames != null) "🔗 $groupNames" else Bazar.label(i)), Modifier.weight(1f), maxLines = 2)
                        Text(money(if (i.groupId != null) cart.filter { it.groupId == i.groupId }.sumOf { it.actualMinor ?: 0 } else i.actualMinor ?: i.expectedMinor), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(R.string.bz_pay_total, money(total)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                LiforaTextField(shop, { shop = it }, stringResource(R.string.bz_shop))
                val placeSug = places.filter { shop.isBlank() || it.title.contains(shop, true) }.take(5)
                if (placeSug.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { placeSug.forEach { p -> FilterChip(shop == p.title, { shop = p.title }, label = { Text(p.title) }) } }
                // Payments.
                payments.forEachIndexed { idx, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("💳 " + cat.accountById[p.accountId]?.label().orEmpty(), Modifier.weight(1f))
                        Text(money(p.amountMinor), color = ext.income)
                        ActionIcon(Icons.Outlined.Close, stringResource(com.lifora.core.ui.R.string.action_remove), { payments = payments.filterIndexed { j, _ -> j != idx }; amount = "" })
                    }
                }
                if (rest > 0) {
                    Text(stringResource(R.string.bz_add_payment), style = MaterialTheme.typography.labelLarge)
                    ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label()) }, acc, { acc = it })
                    val balance = cat.accounts.firstOrNull { it.account.id == acc }?.balanceMinor
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { AmountField(amount, { amount = it }, Currencies.byCode(cat.baseCurrency).symbol) }
                        TextButton(onClick = {
                            val m = MoneyInput.toMinor(amount)
                            val a = acc
                            if (m != null && m > 0 && a != null) { payments = payments + BazarPayment(a, minOf(m, rest)); amount = "" }
                        }) { Text(stringResource(R.string.bz_add)) }
                    }
                    val m = MoneyInput.toMinor(amount)
                    if (balance != null && m != null && m > balance) Text(stringResource(R.string.bz_low_balance, money(balance)), color = ext.expense, style = MaterialTheme.typography.bodySmall)
                }
                if (rest > 0 && payments.isNotEmpty() || (rest > 0 && amount.isBlank())) {
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
                        Text(stringResource(R.string.bz_credit_left, money(rest)), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                        Text(stringResource(R.string.bz_credit_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { pickPerson = true }) {
                            Text(creditPerson?.let { cat.personById[it]?.name }?.let { stringResource(R.string.bz_credit_to, it) } ?: stringResource(R.string.bz_credit_pick))
                        }
                        DateRow(stringResource(R.string.bz_credit_due), creditDue, { creditDue = it }, clearable = true)
                    }
                }
                // What will be recorded.
                val charges = Bazar.allocate(Bazar.lots(items), payments, rest)
                if (charges.isNotEmpty()) {
                    Text(stringResource(R.string.bz_will_record), style = MaterialTheme.typography.labelLarge)
                    charges.forEach { c ->
                        Row(Modifier.fillMaxWidth()) {
                            Text((if (c.credit) "🤝 " else "💳 ") + (c.accountId?.let { cat.accountById[it]?.label() } ?: stringResource(R.string.bz_credit_short)) + " · " + vm.resolve(c.categoryId)?.let { cat.categoryById[it]?.label() }.orEmpty(),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(money(c.totalMinor), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(stringResource(R.string.bz_one_card_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (failed) Text(stringResource(R.string.bz_finish_failed), color = ext.expense)
            }
        },
        confirmButton = {
            val ready = total > 0 && (rest == 0L || creditPerson != null)
            TextButton(onClick = {
                scope.launch {
                    val co = vm.checkout(r.id, ids, shop, payments, creditPerson.takeIf { rest > 0 }, creditDue, acc)
                    if (co == null) failed = true else onDone()
                }
            }, enabled = ready) { Text(stringResource(R.string.bz_pay_confirm, money(total))) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
    if (pickPerson) {
        PickerSheet(
            stringResource(R.string.bz_credit_pick),
            cat.people.sortedByDescending { PersonRole.SHOP in it.roles || PersonRole.SUPPLIER in it.roles }.map { PickItem(it.id, it.name, it.phone.ifBlank { null }) },
            creditPerson, { creditPerson = it }, { pickPerson = false },
        )
    }
}

@Composable
private fun Total(label: String, value: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Name (suggested from products as you type), how much, roughly for how much. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddItemSheet(vm: BazarViewModel, onAdd: (String, String, String, Long?, String?) -> Unit, onDismiss: () -> Unit, exclude: Set<String> = emptySet()) {
    val products by vm.products.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("1") }
    var unit by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    val sug = remember(name, products) { if (productId != null) emptyList() else suggest(products, name, 10) }
    var added by remember { mutableStateOf(setOf<String>()) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bz_add_item)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it; productId = null }, stringResource(R.string.bz_item_name), supporting = stringResource(R.string.bz_item_hint),
                    trailing = {
                        com.lifora.core.ui.VoiceMic { heard ->
                            val (n, q, u) = BazarList.spoken(heard)
                            name = n; productId = null
                            if (q.isNotBlank()) qty = q
                            if (u.isNotBlank()) unit = u
                        }
                    })
                if (sug.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sug.forEach { p ->
                        FilterChip(false, { name = p.name; productId = p.productId ?: ""; unit = p.unit }, label = { Text(p.name + (p.unit.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")) })
                    }
                }
                if (name.isBlank()) CommonPicks(exclude + added, products) { p ->
                    onAdd(p.name, "1", p.unit, null, p.productId)
                    added = added + p.name.lowercase()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_qty), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, decimals = 3)
                    LiforaTextField(price, { price = MoneyInput.sanitizeExpression(it) }, stringResource(R.string.bz_guess), Modifier.weight(1.3f), keyboardType = KeyboardType.Decimal)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { UNITS.forEach { u -> FilterChip(unit == u, { unit = if (unit == u) "" else u }, label = { Text(u) }) } }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    onAdd(name, qty, unit, MoneyInput.toMinor(price), productId?.ifEmpty { null })
                    added = added + name.trim().lowercase()
                    name = ""; qty = "1"; unit = ""; price = ""; productId = null
                }
            }) { Text(stringResource(R.string.bz_add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bz_done_adding)) } },
    )
}

/** The real price at the shop; optionally the other things bought together for this one price. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceSheet(i: BazarItem, d: BazarData, onSave: (Long, String, Set<String>) -> Unit, onUnbuy: () -> Unit, onDismiss: () -> Unit) {
    var price by rememberSaveable { mutableStateOf((i.actualMinor?.takeIf { it > 0 } ?: i.expectedMinor).takeIf { it > 0 }?.let { MoneyInput.fromMinor(it) }.orEmpty()) }
    var qty by rememberSaveable { mutableStateOf(i.quantity) }
    var together by rememberSaveable { mutableStateOf(d.items.filter { it.groupId != null && it.groupId == i.groupId && it.id != i.id }.map { it.id }.toSet()) }
    val others = d.items.filter { it.id != i.id && it.checkoutId == null && (!it.bought || (it.groupId == i.groupId && i.groupId != null)) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(Bazar.label(i)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(price, { price = it }, "৳", label = stringResource(if (together.isEmpty()) R.string.bz_real_price else R.string.bz_group_price))
                LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.bz_real_qty), keyboardType = KeyboardType.Decimal, decimals = 3, supporting = i.unit.ifBlank { null })
                // Compared with what it cost last time (same quantity).
                val typed = MoneyInput.toMinor(price)
                if (typed != null && typed > 0 && i.expectedMinor > 0 && together.isEmpty() && qty == i.quantity) {
                    val pct = Math.round((typed - i.expectedMinor) * 100.0 / i.expectedMinor).toInt()
                    if (pct >= 5) Text("▲ " + stringResource(R.string.bz_dearer, LocalAppFormatter.current.number(pct.toLong()), MoneyInput.fromMinor(i.expectedMinor)), color = LiforaThemeExtras.colors.expense, style = MaterialTheme.typography.bodySmall)
                    else if (pct <= -5) Text("▼ " + stringResource(R.string.bz_cheaper, LocalAppFormatter.current.number((-pct).toLong()), MoneyInput.fromMinor(i.expectedMinor)), color = LiforaThemeExtras.colors.income, style = MaterialTheme.typography.bodySmall)
                }
                if (others.isNotEmpty()) {
                    Text(stringResource(R.string.bz_together_q), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { o -> FilterChip(o.id in together, { together = if (o.id in together) together - o.id else together + o.id }, label = { Text(o.name) }) }
                    }
                }
                if (i.bought) TextButton(onClick = { onUnbuy(); onDismiss() }) { Text(stringResource(R.string.bz_unbuy)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = MoneyInput.toMinor(price)
                if (m != null && m >= 0) {
                    onSave(m, qty, together)
                    onDismiss()
                }
            }) { Text(stringResource(R.string.bz_bought)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}

@Suppress("unused")
private val unusedCategoryKind = CategoryKind.EXPENSE
