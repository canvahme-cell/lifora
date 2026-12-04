package com.lifora.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.lock.LockState
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.model.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface MainUiState {
    data object Loading : MainUiState
    data class Ready(val settings: UserSettings, val locked: Boolean) : MainUiState
}

@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    lockManager: AppLockManager,
) : ViewModel() {

    val uiState: StateFlow<MainUiState> = combine(settingsRepository.settings, lockManager.state) { settings, lock ->
        when (lock) {
            LockState.LOADING -> MainUiState.Loading
            LockState.LOCKED -> MainUiState.Ready(settings, locked = true)
            LockState.UNLOCKED -> MainUiState.Ready(settings, locked = false)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState.Loading)
}
