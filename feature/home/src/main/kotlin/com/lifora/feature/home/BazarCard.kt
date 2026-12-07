package com.lifora.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Feedback
import com.lifora.core.common.FeedbackKind
import com.lifora.core.data.records.BazarRepository
import com.lifora.core.data.records.ListEntry
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.model.records.Bazar
import com.lifora.core.model.records.Record
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BazarCardViewModel @Inject constructor(private val bazar: BazarRepository) : ViewModel() {
    val list: StateFlow<List<ListEntry>> = bazar.list.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val trips: StateFlow<List<Record>> = bazar.trips.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun data(r: Record) = bazar.data(r)
    fun add(name: String) = viewModelScope.launch {
        val added = bazar.addToList(name, "1", "", null, null)
        Feedback.show(if (added) FeedbackKind.ADDED else FeedbackKind.INFO, if (added) R.string.bzc_added else R.string.bzc_more, name.trim())
    }
}

/** Home: the bazar list at a glance (how many things, about how much), a quick add, and the trip under way. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BazarHomeCard(editing: Boolean, onOpen: (String) -> Unit, viewModel: BazarCardViewModel = hiltViewModel(key = "bazar-home")) {
    val list by viewModel.list.collectAsStateWithLifecycle()
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    var text by rememberSaveable { mutableStateOf("") }
    val free = list.filter { it.data.tripId == null }
    val active = trips.filter { viewModel.data(it).stage != Bazar.DONE }.maxByOrNull { it.updatedAt }
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else ({ onOpen("") })) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(Icons.Outlined.ShoppingCart, listOf(Color(0xFF16A34A), Color(0xFF0EA5E9)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.bzc_title), style = MaterialTheme.typography.titleMedium)
                val est = free.sumOf { it.data.expectedMinor }
                Text(
                    stringResource(R.string.bzc_sub, f.number(free.size.toLong())) + if (est > 0) " · ~" + f.money(est) else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!editing) {
            LiforaTextField(text, { text = it }, stringResource(R.string.bzc_add_hint), Modifier.padding(top = 8.dp), trailing = {
                TextButton(onClick = { if (text.isNotBlank()) { viewModel.add(text); text = "" } }) { Text("+") }
            })
            if (free.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                free.take(8).forEach { e -> AssistChip(onClick = { onOpen("") }, label = { Text(e.name + if (e.data.quantity != "1" || e.data.unit.isNotBlank()) " · " + f.digits((e.data.quantity + " " + e.data.unit).trim()) else "") }) }
                if (free.size > 8) AssistChip(onClick = { onOpen("") }, label = { Text("+" + f.number((free.size - 8).toLong())) })
            }
            active?.let { r ->
                val d = viewModel.data(r)
                val bought = d.items.count { it.bought }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🛒 " + r.title, style = MaterialTheme.typography.titleSmall)
                        if (d.items.isNotEmpty()) LinearProgressIndicator(progress = { bought.toFloat() / d.items.size }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    TextButton(onClick = { onOpen(r.id) }) { Text(stringResource(R.string.bzc_continue)) }
                }
            }
        }
    }
}
