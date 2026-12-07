package com.lifora.feature.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.records.KitTool
import kotlinx.serialization.Serializable

@Serializable data object ToolsRoute
@Serializable data class ToolRoute(val tool: String, val id: String = "")

/** The bazar (its own section): the list, or one trip when [tripId] is set; [tab] 1 opens the trips. */
@Serializable data class BazarRoute(val tripId: String = "", val tab: Int = 0)

fun NavGraphBuilder.kitGraph(nav: NavController, onShopCredit: () -> Unit = {}) {
    val back: () -> Unit = { nav.popBackStack() }
    composable<ToolsRoute> { ToolsScreen(back, onOpen = { nav.navigate(ToolRoute(it.name)) }, onShopCredit = onShopCredit) }
    composable<BazarRoute> { entry ->
        val r = entry.toRoute<BazarRoute>()
        if (r.tripId.isEmpty()) BazarHomeScreen(back, onOpenTrip = { nav.navigate(BazarRoute(tripId = it)) }, startTab = r.tab)
        else BazarTripScreen(r.tripId, back)
    }
    composable<ToolRoute> { entry ->
        val r = entry.toRoute<ToolRoute>()
        val open: (String) -> Unit = { id -> nav.navigate(ToolRoute(r.tool, id)) }
        when (KitTool.valueOf(r.tool)) {
            KitTool.FESTIVAL -> if (r.id.isEmpty()) FestivalListScreen(back, open) else FestivalScreen(r.id, back)
            KitTool.RENT -> RentScreen(back)
            KitTool.VEHICLE -> if (r.id.isEmpty()) VehicleListScreen(back, open) else VehicleScreen(r.id, back)
            KitTool.STUDY -> StudyScreen(back)
            KitTool.SLEEP_WATER -> SleepWaterScreen(back)
            KitTool.LENT -> LentScreen(back)
            KitTool.FOOD -> FoodScreen(back)
            KitTool.QURAN -> QuranScreen(back)
            KitTool.DOCTOR -> DoctorScreen(back)
            KitTool.METER -> if (r.id.isEmpty()) MeterListScreen(back, open) else MeterScreen(r.id, back)
            KitTool.SHOP_SPEND -> if (r.id.isEmpty()) BazarHomeScreen(back, onOpenTrip = { nav.navigate(BazarRoute(tripId = it)) }) else BazarTripScreen(r.id, back)
        }
    }
}

internal data class ToolInfo(val tool: KitTool, val emoji: String, val title: Int, val desc: Int, val colors: List<Color>)

internal val Tools = listOf(
    ToolInfo(KitTool.FESTIVAL, "🌙", R.string.kt_festival, R.string.kt_festival_d, listOf(Color(0xFF059669), Color(0xFFCA8A04))),
    ToolInfo(KitTool.RENT, "🏠", R.string.kt_rent, R.string.kt_rent_d, listOf(Color(0xFF0EA5E9), Color(0xFF6366F1))),
    ToolInfo(KitTool.VEHICLE, "🏍️", R.string.kt_vehicle, R.string.kt_vehicle_d, listOf(Color(0xFFEF4444), Color(0xFFF97316))),
    ToolInfo(KitTool.STUDY, "🎓", R.string.kt_study, R.string.kt_study_d, listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))),
    ToolInfo(KitTool.SLEEP_WATER, "💧", R.string.kt_sleep, R.string.kt_sleep_d, listOf(Color(0xFF3B82F6), Color(0xFF06B6D4))),
    ToolInfo(KitTool.LENT, "📦", R.string.kt_lent, R.string.kt_lent_d, listOf(Color(0xFFF59E0B), Color(0xFFF97316))),
    ToolInfo(KitTool.QURAN, "📖", R.string.kt_quran, R.string.kt_quran_d, listOf(Color(0xFF059669), Color(0xFF0F766E))),
    ToolInfo(KitTool.DOCTOR, "🩺", R.string.kt_doctor, R.string.kt_doctor_d, listOf(Color(0xFFF43F5E), Color(0xFFEC4899))),
    ToolInfo(KitTool.METER, "⚡", R.string.kt_meter, R.string.kt_meter_d, listOf(Color(0xFFEAB308), Color(0xFFF97316))),
    ToolInfo(KitTool.SHOP_SPEND, "🛒", R.string.kt_shopspend, R.string.kt_shopspend_d, listOf(Color(0xFF16A34A), Color(0xFF0EA5E9))),
    ToolInfo(KitTool.FOOD, "🍛", R.string.kt_food, R.string.kt_food_d, listOf(Color(0xFF22C55E), Color(0xFF14B8A6))),
)

@Composable
fun ToolsScreen(onBack: () -> Unit, onOpen: (KitTool) -> Unit, onShopCredit: () -> Unit = {}, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.kt_title), onBack = onBack, backDescription = stringResource(R.string.kt_back))
        LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "shop_credit") {
                GlassCard(Modifier.fillMaxWidth(), onClick = onShopCredit) {
                    EmojiBadge("🏪", listOf(Color(0xFF10B981), Color(0xFF06B6D4)), Modifier.padding(bottom = 6.dp))
                    Text(stringResource(R.string.kt_shopcredit), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.kt_shopcredit_d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                }
            }
            items(Tools, key = { it.tool.name }) { t ->
                val n = all.count { it.status == t.tool.name }
                GlassCard(Modifier.fillMaxWidth().reveal(Tools.indexOf(t)), onClick = { onOpen(t.tool) }) {
                    EmojiBadge(t.emoji, t.colors, Modifier.padding(bottom = 6.dp))
                    Text(stringResource(t.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(t.desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                    if (n > 0) Text(stringResource(R.string.kt_count, n), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** A tool screen: top bar, a scrolling list and an add button. */
@Composable
internal fun ToolScaffold(title: String, onBack: () -> Unit, addLabel: String? = null, onAdd: () -> Unit = {}, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(title, onBack = onBack, backDescription = stringResource(R.string.kt_back), actions = { actions() })
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
        if (addLabel != null) GradientButton(addLabel, onAdd, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}

@Composable
internal fun StatRow(vararg cells: Pair<String, String>) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            cells.forEachIndexed { i, (label, value) ->
                if (i > 0) Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
internal fun EmojiBadge(emoji: String, colors: List<Color>, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
}

/** Empty list message with the tool's emoji. */
@Composable
internal fun EmptyTool(emoji: String, title: String, message: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, style = MaterialTheme.typography.displaySmall)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
