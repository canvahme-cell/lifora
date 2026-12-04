package com.lifora.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.model.DashboardCard
import com.lifora.core.model.InboxItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val cards: List<DashboardCard> = DashboardCard.entries,
    val inboxCount: Int = 0,
    val recent: List<InboxItem> = emptyList(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    inboxRepository: InboxRepository,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        settingsRepository.settings,
        inboxRepository.count,
        inboxRepository.items,
    ) { settings, count, items ->
        HomeUiState(cards = settings.dashboardOrder, inboxCount = count, recent = items.take(3))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun move(card: DashboardCard, delta: Int) {
        val order = state.value.cards.toMutableList()
        val from = order.indexOf(card)
        val to = from + delta
        if (from < 0 || to !in order.indices) return
        order.removeAt(from)
        order.add(to, card)
        viewModelScope.launch { settingsRepository.setDashboardOrder(order) }
    }
}
