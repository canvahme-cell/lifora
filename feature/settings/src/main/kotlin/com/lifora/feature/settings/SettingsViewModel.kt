package com.lifora.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.model.AutoLockTimeout
import com.lifora.core.model.DigitStyle
import com.lifora.core.model.ThemeMode
import com.lifora.core.model.UserSettings
import com.lifora.core.security.PinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val hasPin: Boolean = false,
) {
    val lockOn: Boolean get() = settings.appLockEnabled && hasPin
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    pinStore: PinStore,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = combine(repo.settings, pinStore.hasPin) { s, hasPin ->
        SettingsUiState(s, hasPin)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) = launch { repo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = launch { repo.setDynamicColor(enabled) }
    fun setDigitStyle(style: DigitStyle) = launch { repo.setDigitStyle(style) }
    fun setSouthAsianGrouping(enabled: Boolean) = launch { repo.setSouthAsianGrouping(enabled) }
    fun setBaseCurrency(code: String) = launch { repo.setBaseCurrency(code) }
    fun setBiometric(enabled: Boolean) = launch { repo.setBiometricEnabled(enabled) }
    fun setAutoLock(timeout: AutoLockTimeout) = launch { repo.setAutoLockTimeout(timeout) }
    fun setSecureScreen(enabled: Boolean) = launch { repo.setSecureScreen(enabled) }
    fun setReduceMotion(enabled: Boolean) = launch { repo.setReduceMotion(enabled) }
    fun finishOnboarding() = launch { repo.setOnboardingDone(true) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
