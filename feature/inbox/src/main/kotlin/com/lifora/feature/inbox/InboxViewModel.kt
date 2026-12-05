package com.lifora.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.model.InboxItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface InboxUiState {
    data object Loading : InboxUiState
    data class Ready(val items: List<InboxItem>) : InboxUiState
}

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repo: InboxRepository,
    private val records: com.lifora.core.data.records.RecordRepository,
    private val sorter: com.lifora.core.ai.InboxSorter,
) : ViewModel() {

    data class Sorting(val item: InboxItem, val proposal: com.lifora.core.ai.InboxProposal? = null, val error: String? = null)

    private val _sorting = kotlinx.coroutines.flow.MutableStateFlow<Sorting?>(null)
    val sorting: kotlinx.coroutines.flow.StateFlow<Sorting?> = _sorting

    /** Asks the AI what this note should become; the user decides. */
    fun sortWithAi(item: InboxItem) {
        _sorting.value = Sorting(item)
        viewModelScope.launch {
            _sorting.value = try {
                Sorting(item, sorter.propose(item.text))
            } catch (e: com.lifora.core.ai.AiException) {
                Sorting(item, error = e.kind.name)
            } catch (e: Exception) {
                Sorting(item, error = com.lifora.core.ai.AiException.Kind.NETWORK.name)
            }
        }
    }

    fun closeSorting() { _sorting.value = null }

    /** Accepts a task / note / idea proposal: creates it and moves the captured note to Trash. */
    fun acceptRecord(item: InboxItem, p: com.lifora.core.ai.InboxProposal) = viewModelScope.launch {
        val kind = com.lifora.core.model.records.RecordKind.entries.firstOrNull { it.name == p.kind } ?: com.lifora.core.model.records.RecordKind.NOTE
        val due = p.dueDate?.atTime(9, 0)?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        records.save(
            com.lifora.core.model.records.Record(
                id = "", kind = kind, title = p.title.ifBlank { item.text.take(60) }, body = p.body,
                status = if (kind == com.lifora.core.model.records.RecordKind.TASK) "TODO" else "",
                dueAt = if (kind == com.lifora.core.model.records.RecordKind.TASK) due else null,
            ),
        )
        repo.moveToTrash(item.id)
        _sorting.value = null
    }

    /** Files a captured item as a task, note or idea, then removes it from the Inbox (it goes to Trash). */
    fun convert(item: InboxItem, kind: com.lifora.core.model.records.RecordKind) = viewModelScope.launch {
        val lines = item.text.lines()
        val title = lines.first().take(120)
        val body = if (lines.size > 1 || item.text.length > 120) item.text else ""
        records.save(
            com.lifora.core.model.records.Record(
                id = "", kind = kind, title = title, body = body,
                status = if (kind == com.lifora.core.model.records.RecordKind.TASK) "TODO" else "",
            ),
        )
        repo.moveToTrash(item.id)
    }


    val state: StateFlow<InboxUiState> = repo.items
        .map<List<InboxItem>, InboxUiState> { InboxUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState.Loading)

    fun capture(text: String) = viewModelScope.launch { repo.capture(text) }

    fun update(id: String, text: String) = viewModelScope.launch { repo.updateText(id, text) }

    fun moveToTrash(id: String) = viewModelScope.launch { repo.moveToTrash(id) }

    fun undoTrash(id: String) = viewModelScope.launch { repo.restore(id) }
}
