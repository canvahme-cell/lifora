package com.lifora.feature.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.security.PinCheck
import com.lifora.core.security.PinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LockUiState(
    val pinLength: Int = 4,
    val entered: String = "",
    val error: LockError? = null,
    val lockoutUntil: Long = 0L,
    val biometricEnabled: Boolean = false,
    val checking: Boolean = false,
    /** Increments on every wrong attempt so the screen can shake each time. */
    val errorCount: Int = 0,
)

sealed interface LockError {
    data class Wrong(val attemptsLeft: Int) : LockError
    data object LockedOut : LockError
}

@HiltViewModel
class LockViewModel @Inject constructor(
    private val pinStore: PinStore,
    private val lockManager: AppLockManager,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val input = MutableStateFlow(LockUiState())

    val state: StateFlow<LockUiState> = combine(
        input,
        pinStore.pinLength,
        pinStore.lockoutUntil,
        settingsRepository.settings,
    ) { s, length, lockout, settings ->
        s.copy(pinLength = length.coerceAtLeast(4), lockoutUntil = lockout, biometricEnabled = settings.biometricEnabled)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LockUiState())

    private val _lockoutRemaining = MutableStateFlow(0L)
    val lockoutRemaining: StateFlow<Long> = _lockoutRemaining.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                val remaining = state.value.lockoutUntil - System.currentTimeMillis()
                _lockoutRemaining.value = remaining.coerceAtLeast(0)
                delay(500)
            }
        }
    }

    fun onDigit(d: Char) {
        val s = state.value
        if (s.checking || lockoutRemaining.value > 0 || s.entered.length >= s.pinLength) return
        val next = s.entered + d
        input.update { it.copy(entered = next, error = null) }
        if (next.length == s.pinLength) verify(next)
    }

    fun onBackspace() {
        input.update { it.copy(entered = it.entered.dropLast(1), error = null) }
    }

    fun onBiometricSuccess() = lockManager.unlock()

    private fun verify(pin: String) {
        input.update { it.copy(checking = true) }
        viewModelScope.launch {
            when (val result = pinStore.check(pin)) {
                PinCheck.Correct -> {
                    input.update { LockUiState() }
                    lockManager.unlock()
                }
                is PinCheck.Wrong -> input.update {
                    it.copy(entered = "", error = LockError.Wrong(result.attemptsLeft), checking = false, errorCount = it.errorCount + 1)
                }
                is PinCheck.LockedOut -> input.update {
                    it.copy(entered = "", error = LockError.LockedOut, checking = false, errorCount = it.errorCount + 1)
                }
            }
        }
    }
}
