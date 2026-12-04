package com.lifora.feature.lock

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.security.PinCheck
import com.lifora.core.security.PinHasher
import com.lifora.core.security.PinStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PinSetupMode { CREATE, CHANGE, DISABLE }

enum class PinStep { CURRENT, NEW, CONFIRM }

data class PinSetupUiState(
    val mode: PinSetupMode = PinSetupMode.CREATE,
    val step: PinStep = PinStep.NEW,
    val entered: String = "",
    val currentLength: Int = 4,
    val newPin: String = "",
    val error: PinSetupError? = null,
    val finished: Boolean = false,
    val busy: Boolean = false,
    val errorCount: Int = 0,
)

enum class PinSetupError { WRONG_CURRENT, MISMATCH, LOCKED_OUT }

@HiltViewModel
class PinSetupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pinStore: PinStore,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val mode = savedStateHandle.toRoute<PinSetupRoute>().pinMode
    private val _state = MutableStateFlow(
        PinSetupUiState(mode = mode, step = if (mode == PinSetupMode.CREATE) PinStep.NEW else PinStep.CURRENT),
    )
    val state: StateFlow<PinSetupUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val length = pinStore.pinLength.first().coerceAtLeast(4)
            _state.update { it.copy(currentLength = length) }
        }
    }

    fun onDigit(d: Char) {
        val s = _state.value
        if (s.busy || s.finished) return
        val max = if (s.step == PinStep.CURRENT) s.currentLength else MAX_LENGTH
        if (s.entered.length >= max) return
        val next = s.entered + d
        _state.update { it.copy(entered = next, error = null) }
        when (s.step) {
            PinStep.CURRENT -> if (next.length == s.currentLength) verifyCurrent(next)
            PinStep.CONFIRM -> if (next.length == s.newPin.length) confirm(next)
            PinStep.NEW -> Unit // user taps Next; PINs can be 4-8 digits
        }
    }

    fun onBackspace() = _state.update { it.copy(entered = it.entered.dropLast(1), error = null) }

    /** Accept the new PIN and ask for it again. */
    fun onNext() {
        val s = _state.value
        if (s.step == PinStep.NEW && PinHasher.isValidPin(s.entered)) {
            _state.update { it.copy(step = PinStep.CONFIRM, newPin = s.entered, entered = "") }
        }
    }

    private fun verifyCurrent(pin: String) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (pinStore.check(pin)) {
                PinCheck.Correct -> {
                    if (mode == PinSetupMode.DISABLE) {
                        settingsRepository.setAppLockEnabled(false)
                        pinStore.clearPin()
                        _state.update { it.copy(busy = false, finished = true) }
                    } else {
                        _state.update { it.copy(busy = false, step = PinStep.NEW, entered = "") }
                    }
                }
                is PinCheck.Wrong -> _state.update {
                    it.copy(busy = false, entered = "", error = PinSetupError.WRONG_CURRENT, errorCount = it.errorCount + 1)
                }
                is PinCheck.LockedOut -> _state.update {
                    it.copy(busy = false, entered = "", error = PinSetupError.LOCKED_OUT, errorCount = it.errorCount + 1)
                }
            }
        }
    }

    private fun confirm(pin: String) {
        val s = _state.value
        if (pin != s.newPin) {
            _state.update { it.copy(step = PinStep.NEW, entered = "", newPin = "", error = PinSetupError.MISMATCH, errorCount = it.errorCount + 1) }
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            pinStore.setPin(pin)
            settingsRepository.setAppLockEnabled(true)
            _state.update { it.copy(busy = false, finished = true) }
        }
    }

    private companion object {
        const val MAX_LENGTH = 8
    }
}
