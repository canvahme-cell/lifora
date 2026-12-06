package com.lifora.feature.pricebook

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.HBar
import com.lifora.core.designsystem.component.HorizontalBars
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.Sparkline
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.ProductData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.ShoppingData
import com.lifora.core.recordui.RecordExtras
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.Section
import com.lifora.core.ui.TagEditor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private fun productLine(d: ProductData): String = listOf(d.brand, d.variant, d.size.takeIf { it.isNotBlank() }?.let { "$it ${d.unit.lowercase()}" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
fun PriceBookScreen(onBack: () -> Unit, onOpenProduct: (String) -> Unit, onNewProduct: () -> Unit, viewModel: PriceBookViewModel = hiltViewModel()) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val places by viewModel.places.collectAsStateWithLifecycle()
    val prices by viewModel.prices.collectAsStateWithLifecycle()
    val shopping by viewModel.shopping.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    var item by rememberSaveable { mutableStateOf("") }
    var editPlace by rememberSaveable { mutableStateOf<String?>(null) }
    var buying by rememberSaveable { mutableStateOf<String?>(null) }
    var quick by rememberSaveable { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.pb_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
                GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.pb_new_product), onNewProduct)
            }
            SegmentedTabs(listOf(R.string.pb_tab_products, R.string.pb_tab_places, R.string.pb_tab_list).map { stringResource(it) }, tab, { tab = it }, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    0 -> {
                        item { LiforaTextField(q, { q = it }, stringResource(R.string.pb_search), leading = Icons.Outlined.Search) }
                        val shown = products.filter { p -> q.isBlank() || (p.title + " " + productLine(viewModel.productData(p))).contains(q, true) }
                        if (products.isEmpty()) item { EmptyState(Icons.Outlined.Sell, stringResource(R.string.pb_empty_title), stringResource(R.string.pb_empty_msg)) }
                        itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                            val obs = viewModel.observations(p.id)
                            val latest = obs.firstOrNull()
                            val low = obs.minByOrNull { it.unitPrice }
                            GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { onOpenProduct(p.id) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GradientIcon(Icons.Outlined.Sell, Section.PRICE_BOOK.gradient, size = 40.dp, iconSize = 20.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val line = productLine(viewModel.productData(p))
                                        if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        latest?.let { Text(f.money(it.record.amountMinor ?: 0), style = MaterialTheme.typography.titleMedium) }
                                        // Price alert: up or down 10% or more since the last time.
                                        val trend = remember(prices) { com.lifora.core.model.records.Shopping.trend(p.id, viewModel.points(), System.currentTimeMillis()) }
                                        trend?.takeIf { it.alert }?.changePercent?.let { c ->
                                            Text(
                                                (if (c > 0) "↑ " else "↓ ") + f.number(kotlin.math.abs(c).toLong()) + "%",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (c > 0) LiforaThemeExtras.colors.expense else LiforaThemeExtras.colors.income,
                                            )
                                        }
                                        low?.let { l -> places.firstOrNull { it.id == l.data.placeId }?.let { Text("↓ " + it.title, style = MaterialTheme.typography.labelSmall, color = LiforaThemeExtras.colors.income) } }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (places.isEmpty()) item { Text(stringResource(R.string.pb_places_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                        items(places, key = { it.id }) { p ->
                            val d = viewModel.placeData(p)
                            val count = prices.count { (runCatching { it.typed<com.lifora.core.model.records.PriceData>().placeId }.getOrNull()) == p.id }
                            GlassCard(Modifier.fillMaxWidth(), onClick = { editPlace = p.id }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Store, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.title, style = MaterialTheme.typography.titleMedium)
                                        Text(listOf(d.area, d.city, d.url).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                    Pill(stringResource(if (d.online) R.string.pb_online_short else R.string.pb_offline), container = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), content = MaterialTheme.colorScheme.primary)
                                    Text("  ${f.number(count.toLong())}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    else -> {
                        item {
                            LiforaTextField(item, { item = it }, stringResource(R.string.pb_list_hint), trailing = {
                                TextButton(onClick = {
                                    val match = products.firstOrNull { it.title.equals(item.trim(), true) }
                                    viewModel.addToList(item, match?.id)
                                    item = ""
                                }) { Text("+") }
                            })
                            if (item.isNotBlank()) {
                                val sug = matchProducts(products, item).filter { !it.title.equals(item.trim(), true) }.take(5)
                                if (sug.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sug.forEach { p -> androidx.compose.material3.AssistChip(onClick = { viewModel.addToList(p.title, p.id); item = "" }, label = { Text(p.title) }) }
                                }
                            }
                        }
                        // Buy again: things you usually buy by now (from your purchase history).
                        val onList = shopping.mapNotNull { runCatching { it.typed<ShoppingData>().productId }.getOrNull() }.toSet()
                        val again = com.lifora.core.model.records.Shopping.dueAgain(viewModel.points(), onList, System.currentTimeMillis())
                            .mapNotNull { id -> products.firstOrNull { it.id == id } }
                        if (again.isNotEmpty()) item {
                            Text(stringResource(R.string.pb_buy_again), style = MaterialTheme.typography.labelLarge)
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                again.forEach { p -> androidx.compose.material3.AssistChip(onClick = { viewModel.addToList(p.title, p.id) }, label = { Text("+ " + p.title) }) }
                            }
                        }
                        if (shopping.isEmpty()) item { Text(stringResource(R.string.pb_list_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                        // Grouped by the shop where each thing is cheapest, so one trip per shop.
                        fun shopOf(s: com.lifora.core.model.records.Record): String {
                            val pid = runCatching { s.typed<ShoppingData>().productId }.getOrNull() ?: products.firstOrNull { it.title.equals(s.title, true) }?.id
                            return pid?.let { viewModel.observations(it).minByOrNull { o -> o.unitPrice }?.data?.placeId }?.let { id -> places.firstOrNull { it.id == id }?.title }.orEmpty()
                        }
                        val sorted = shopping.sortedWith(compareBy<com.lifora.core.model.records.Record> { runCatching { it.typed<ShoppingData>().checked }.getOrDefault(false) }.thenBy { shopOf(it) })
                        items(sorted, key = { it.id }) { s ->
                            val d = runCatching { s.typed<ShoppingData>() }.getOrDefault(ShoppingData())
                            val pid = d.productId ?: products.firstOrNull { it.title.equals(s.title, true) }?.id
                            val obs = pid?.let { viewModel.observations(it) }.orEmpty()
                            val cheapest = obs.minByOrNull { it.unitPrice }
                            GlassCard(Modifier.fillMaxWidth().animateItem(), contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ActionIcon(Icons.Outlined.Check, stringResource(com.lifora.core.ui.R.string.action_check), { viewModel.toggleItem(s) }, tint = if (d.checked) LiforaThemeExtras.colors.income else MaterialTheme.colorScheme.outline)
                                    Column(Modifier.weight(1f)) {
                                        Text(s.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (d.checked) TextDecoration.LineThrough else null)
                                        val hint = listOfNotNull(
                                            obs.firstOrNull()?.let { stringResource(R.string.pb_last_price, f.money(it.record.amountMinor ?: 0)) },
                                            cheapest?.data?.placeId?.let { id -> places.firstOrNull { it.id == id }?.title }?.let { stringResource(R.string.pb_cheapest_at, it) },
                                        ).joinToString(" · ")
                                        if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (d.checked && pid != null) TextButton(onClick = { buying = pid }) { Text(stringResource(R.string.pb_record_buy)) }
                                }
                            }
                        }
                        if (shopping.any { runCatching { it.typed<ShoppingData>().checked }.getOrDefault(false) }) {
                            item { TextButton(onClick = viewModel::clearChecked) { Text(stringResource(R.string.pb_clear_checked)) } }
                        }
                    }
                }
            }
        }
        when (tab) {
            0 -> GradientButton(stringResource(R.string.pb_quick_price), { quick = true }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
            1 -> GradientButton(stringResource(R.string.pb_new_place), { editPlace = "" }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
        }
    }
    editPlace?.let { id ->
        val existing = places.firstOrNull { it.id == id }
        PlaceSheet(existing, viewModel, onSaved = { name, data -> viewModel.savePlace(id, name, data) }, onDismiss = { editPlace = null })
    }
    buying?.let { pid -> products.firstOrNull { it.id == pid }?.let { PriceSheet(viewModel, it) { buying = null } } }
    if (quick) ProductPicker(products, { viewModel.observations(it).firstOrNull()?.let { o -> f.money(o.record.amountMinor ?: 0) } }, onPick = { id -> quick = false; buying = id }, onCreate = { name ->
        quick = false
        scope.launch { buying = viewModel.createProduct(name) }
    }, onDismiss = { quick = false })
}

/** Products whose name matches what is typed: starts-with first, then contains (case and spaces ignored). */
internal fun matchProducts(all: List<com.lifora.core.model.records.Record>, typed: String): List<com.lifora.core.model.records.Record> {
    val t = typed.trim().lowercase().replace(Regex("\\s+"), " ")
    if (t.isEmpty()) return all.sortedByDescending { it.updatedAt }.take(8)
    val starts = all.filter { it.title.lowercase().startsWith(t) }
    val has = all.filter { it !in starts && it.title.lowercase().contains(t) }
    return (starts + has).take(8)
}

/**
 * Type a product name: saved products that match drop down with their last price; pick one, or keep the new name
 * and a new product is made. Then the price form opens.
 */
@Composable
private fun ProductPicker(
    products: List<com.lifora.core.model.records.Record>,
    lastPrice: (String) -> String?,
    onPick: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val matches = matchProducts(products, name)
    val exact = products.firstOrNull { it.title.trim().equals(name.trim(), true) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pb_quick_price)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.pb_name), leading = Icons.Outlined.Search)
                matches.forEach { p ->
                    Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).clickable { onPick(p.id) }.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Sell, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        lastPrice(p.id)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (name.isNotBlank() && exact == null) {
                    androidx.compose.material3.OutlinedButton(onClick = { onCreate(name.trim()) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.pb_create_named, name.trim()))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}

@Composable
fun ProductDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: PriceBookViewModel = hiltViewModel()) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val places by viewModel.places.collectAsStateWithLifecycle()
    viewModel.prices.collectAsStateWithLifecycle().value
    val f = LocalAppFormatter.current
    var sheet by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val p = products.firstOrNull { it.id == viewModel.productId } ?: return
    val d = viewModel.productData(p)
    val obs = viewModel.observations(p.id)
    val base = stringResource(baseUnitLabel(d.unit))
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(p.title, subtitle = productLine(d).ifBlank { null }, onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
                GlassIconButton(Icons.Outlined.Edit, stringResource(R.string.pb_edit), { onEdit(p.id) })
            }
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (obs.isEmpty()) {
                    item { Text(stringResource(R.string.pb_no_prices), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                } else {
                    item {
                        GradientCard(Modifier.fillMaxWidth()) {
                            Column {
                                Text(stringResource(R.string.pb_per_unit, base), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                                Row(Modifier.fillMaxWidth()) {
                                    listOf(
                                        R.string.pb_lowest to obs.minOf { it.unitPrice },
                                        R.string.pb_average to obs.map { it.unitPrice }.average().toLong(),
                                        R.string.pb_highest to obs.maxOf { it.unitPrice },
                                    ).forEach { (l, v) ->
                                        Column(Modifier.weight(1f)) {
                                            Text(stringResource(l), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                                            Text(f.money(v), color = Color.White, style = MaterialTheme.typography.titleLarge)
                                        }
                                    }
                                }
                                if (obs.size > 1) {
                                    val last = obs[0].unitPrice
                                    val before = obs[1].unitPrice
                                    if (before > 0) {
                                        val pct = kotlin.math.round((last - before) * 100.0 / before).toLong()
                                        Text(
                                            stringResource(if (pct > 0) R.string.pb_trend_up else if (pct < 0) R.string.pb_trend_down else R.string.pb_trend_same, f.number(kotlin.math.abs(pct))),
                                            color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp),
                                        )
                                    }
                                    val series = obs.reversed().map { it.unitPrice }
                                    val lo = series.min().toFloat()
                                    val hi = series.max().toFloat().coerceAtLeast(lo + 1)
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(R.string.pb_history), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                                    Sparkline(series.map { (it - lo) / (hi - lo) }, Modifier.fillMaxWidth().height(60.dp))
                                }
                            }
                        }
                    }
                    item {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.pb_by_place), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            val latestPerPlace = obs.groupBy { it.data.placeId }.mapValues { it.value.first() }.entries.sortedBy { it.value.unitPrice }
                            val min = latestPerPlace.minOfOrNull { it.value.unitPrice }
                            HorizontalBars(
                                latestPerPlace.map { (pid, o) ->
                                    val pl = places.firstOrNull { it.id == pid }
                                    val pd = pl?.let { viewModel.placeData(it) }
                                    HBar(
                                        listOfNotNull(pl?.title ?: stringResource(R.string.pb_unknown_place), pd?.city?.ifBlank { null }, if (pd?.online == true) "🌐" else null).joinToString(" · "),
                                        o.unitPrice,
                                        f.money(o.record.amountMinor ?: 0) + if (o.unitPrice == min) "  ✓" else "",
                                        Section.PRICE_BOOK.gradient,
                                    )
                                },
                            )
                        }
                    }
                    val withPlace = obs.mapNotNull { o -> places.firstOrNull { it.id == o.data.placeId }?.let { o to viewModel.placeData(it) } }
                    val byCity = withPlace.filter { it.second.city.isNotBlank() }.groupBy { it.second.city }
                    if (byCity.size > 1) {
                        item {
                            GlassCard(Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.pb_by_city), style = MaterialTheme.typography.titleMedium)
                                byCity.forEach { (city, l) ->
                                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                        Text(city, Modifier.weight(1f))
                                        Text(f.money(l.map { it.first.unitPrice }.average().toLong()) + " / " + base, style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }
                    val on = withPlace.filter { it.second.online }
                    val off = withPlace.filter { !it.second.online }
                    if (on.isNotEmpty() && off.isNotEmpty()) {
                        item {
                            GlassCard(Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.pb_online_vs), style = MaterialTheme.typography.titleMedium)
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                    Text("🌐 " + stringResource(R.string.pb_online_short) + ": " + f.money(on.map { it.first.unitPrice }.average().toLong()), Modifier.weight(1f))
                                    Text("🏪 " + stringResource(R.string.pb_offline) + ": " + f.money(off.map { it.first.unitPrice }.average().toLong()))
                                }
                            }
                        }
                    }
                    item { Text(stringResource(R.string.pb_entries), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
                    // Timeline: newest first, each entry compared with the one before it.
                    itemsIndexed(obs, key = { _, o -> o.record.id }) { i, o ->
                        val prev = obs.getOrNull(i + 1)
                        val change = prev?.takeIf { it.unitPrice > 0 }?.let { (o.unitPrice - it.unitPrice) * 100.0 / it.unitPrice }
                        val up = (change ?: 0.0) > 0.5
                        val down = (change ?: 0.0) < -0.5
                        val ext = com.lifora.core.designsystem.theme.LiforaThemeExtras.colors
                        val tone = when { up -> ext.expense; down -> ext.income; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                            Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.width(2.dp).height(14.dp).background(if (i == 0) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
                                Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tone))
                                Box(Modifier.width(2.dp).weight(1f).background(if (i == obs.lastIndex) Color.Transparent else MaterialTheme.colorScheme.outlineVariant))
                            }
                            GlassCard(Modifier.weight(1f).padding(bottom = 6.dp), contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(f.money(o.record.amountMinor ?: 0) + "  ·  " + f.digits(o.data.quantity) + " " + stringResource(unitLabel(o.data.unit)), style = MaterialTheme.typography.titleSmall)
                                        val pl = places.firstOrNull { it.id == o.data.placeId }?.title
                                        Text(listOfNotNull(f.date(o.at), pl, stringResource(if (o.data.purchased) R.string.pb_bought else R.string.pb_checked_price)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(f.money(o.unitPrice) + "/" + base, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        if (change != null) Text(
                                            when { up -> "▲ "; down -> "▼ "; else -> "= " } + f.number(kotlin.math.abs(kotlin.math.round(change)).toLong()) + "%",
                                            style = MaterialTheme.typography.labelMedium, color = tone,
                                        )
                                    }
                                    ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.pb_delete), { deleting = o.record.id })
                                }
                            }
                        }
                    }
                }
                item { RecordExtras(EntityTypes.RECORD, p.id) }
            }
        }
        GradientButton(stringResource(R.string.pb_add_price), { sheet = true }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (sheet) PriceSheet(viewModel, p) { sheet = false }
    deleting?.let { id -> ConfirmDialog(stringResource(R.string.pb_delete) + "?", "", stringResource(R.string.pb_delete), { viewModel.deletePrice(id) }, { deleting = null }) }
}

@HiltViewModel
class ProductEditorViewModel @Inject constructor(savedState: SavedStateHandle, private val records: RecordRepository) : ViewModel() {
    private val argId = savedState.get<String>("id").orEmpty()
    val product = MutableStateFlow<Record?>(null)
    val done = MutableStateFlow(false)
    val all = records.observeKind(RecordKind.PRODUCT)

    init {
        viewModelScope.launch { product.value = if (argId.isEmpty()) Record("", RecordKind.PRODUCT) else records.get(argId) }
    }

    fun update(block: (Record) -> Record) { product.value = product.value?.let(block) }
    fun save() = viewModelScope.launch {
        product.value?.let { records.save(it) }
        done.value = true
    }
    fun delete() = viewModelScope.launch {
        if (argId.isNotEmpty()) records.moveToTrash(argId)
        done.value = true
    }
}

@Composable
fun ProductEditorScreen(onBack: () -> Unit, onOpenExisting: (String) -> Unit, viewModel: ProductEditorViewModel = hiltViewModel()) {
    val r by viewModel.product.collectAsStateWithLifecycle()
    val all by viewModel.all.collectAsStateWithLifecycle(emptyList())
    val done by viewModel.done.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(done) { if (done) onBack() }
    val p = r ?: return
    val d = runCatching { p.typed<ProductData>() }.getOrDefault(ProductData())
    fun set(n: ProductData) = viewModel.update { it.withData(ProductData.serializer(), n) }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(if (p.id.isEmpty()) R.string.pb_new_product else R.string.pb_product), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back)) {
            if (p.id.isNotEmpty()) GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.pb_delete), { confirm = true })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LiforaTextField(p.title, { v -> viewModel.update { it.copy(title = v) } }, stringResource(R.string.pb_name), textStyle = MaterialTheme.typography.titleLarge)
            // Avoid duplicates: suggest products with a similar name while typing.
            val similar = if (p.id.isEmpty() && p.title.length >= 2) all.filter { it.title.contains(p.title.trim(), true) }.take(4) else emptyList()
            if (similar.isNotEmpty()) {
                Text(stringResource(R.string.pb_similar), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChipSelector(similar.map { ChipOption(it.id, it.title) }, null, onOpenExisting)
            }
            LiforaTextField(d.brand, { set(d.copy(brand = it)) }, stringResource(R.string.pb_brand))
            LiforaTextField(d.variant, { set(d.copy(variant = it)) }, stringResource(R.string.pb_variant))
            LiforaTextField(d.size, { set(d.copy(size = com.lifora.core.common.MoneyInput.sanitize(it, 3))) }, stringResource(R.string.pb_size), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
            ChipSelector(listOf("G", "KG", "ML", "L", "PIECE", "DOZEN").map { ChipOption(it, stringResource(unitLabel(it))) }, d.unit, { set(d.copy(unit = it)) })
            LiforaTextField(d.barcode, { set(d.copy(barcode = it)) }, stringResource(R.string.pb_barcode), keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            TagEditor(p.tags, { t -> viewModel.update { it.copy(tags = t) } })
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.pb_save), onClick = viewModel::save, enabled = p.title.isNotBlank(), modifier = Modifier.fillMaxWidth())
        }
    }
    if (confirm) ConfirmDialog(stringResource(R.string.pb_delete) + "?", "", stringResource(R.string.pb_delete), viewModel::delete, { confirm = false })
}

