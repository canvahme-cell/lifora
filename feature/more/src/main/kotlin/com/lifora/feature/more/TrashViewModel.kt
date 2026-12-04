package com.lifora.feature.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.trash.TrashRepository
import com.lifora.core.model.TrashedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TrashViewModel @Inject constructor(
    private val repo: TrashRepository,
) : ViewModel() {

    /** null while loading. */
    val items: StateFlow<List<TrashedItem>?> = repo.items
        .map<List<TrashedItem>, List<TrashedItem>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun restore(item: TrashedItem) = viewModelScope.launch { repo.restore(item) }

    fun deleteForever(item: TrashedItem) = viewModelScope.launch { repo.deleteForever(item) }

    fun emptyTrash() = viewModelScope.launch { repo.emptyTrash(items.value.orEmpty()) }
}
