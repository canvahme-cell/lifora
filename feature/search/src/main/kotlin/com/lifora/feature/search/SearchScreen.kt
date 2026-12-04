package com.lifora.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.model.records.SearchHit
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.core.ui.kindStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.serialization.Serializable
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/** Groups for the filter chips. */
enum class SearchGroup(val label: Int, val matches: (SearchHit) -> Boolean) {
    MONEY(R.string.search_g_money, { it.entityType == "txn" || it.entityType == "due" }),
    PEOPLE(R.string.search_g_people, { it.entityType == "person" }),
    WORK(R.string.search_g_work, { it.kind in setOf("TASK", "PROJECT", "IDEA") }),
    NOTES(R.string.search_g_notes, { it.kind in setOf("NOTE", "JOURNAL", "ACTIVITY") }),
    HEALTH(R.string.search_g_health, { it.kind == "HEALTH" }),
    DOCS(R.string.search_g_docs, { it.kind == "DOCUMENT" }),
    PRICES(R.string.search_g_prices, { it.kind in setOf("PRODUCT", "PLACE", "PRICE", "SHOPPING") }),
    COLLECTIONS(R.string.search_g_collections, { it.kind == "COLLECTION_ITEM" }),
    INBOX(R.string.search_g_inbox, { it.entityType == "inbox_item" }),
}

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(private val repo: SearchRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val results: StateFlow<List<SearchHit>?> = query.debounce(200).mapLatest { q -> if (q.isBlank()) null else repo.search(q, 200) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { repo.rebuildIfEmpty() }
    }
}

@Composable
fun SearchScreen(onBack: () -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val q by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val open = LocalEntityOpener.current
    val f = LocalAppFormatter.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val shown = results.orEmpty().filter { h -> group == null || SearchGroup.valueOf(group!!).matches(h) }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.search_title), onBack = onBack, backDescription = stringResource(com.lifora.core.ui.R.string.action_back))
        Column(Modifier.padding(horizontal = 16.dp)) {
            LiforaTextField(q, { viewModel.query.value = it }, stringResource(R.string.search_hint), Modifier.focusRequester(focus), leading = Icons.Outlined.Search)
            val present = SearchGroup.entries.filter { g -> results.orEmpty().any(g.matches) }
            if (present.size > 1) {
                ChipSelector(listOf(ChipOption<String?>(null, stringResource(R.string.search_all))) + present.map { ChipOption<String?>(it.name, stringResource(it.label)) }, group, { group = it })
            }
        }
        when {
            results == null -> EmptyState(Icons.Outlined.Search, stringResource(R.string.search_title), stringResource(R.string.search_empty))
            shown.isEmpty() -> Text(stringResource(R.string.search_none, q), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(shown, key = { _, h -> h.entityType + h.entityId }) { i, h ->
                    val style = kindStyle(h.entityType, h.kind)
                    GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { open(EntityRef(h.entityType, h.entityId, h.kind)) }, contentPadding = PaddingValues(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GradientIcon(style.icon, style.colors, size = 40.dp, iconSize = 20.dp, shape = RoundedCornerShape(13.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.title.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${stringResource(style.label)} · ${f.date(h.updatedAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(h.snippet.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Serializable data object SearchRoute

fun NavGraphBuilder.searchScreen(onBack: () -> Unit) {
    composable<SearchRoute> { SearchScreen(onBack) }
}
