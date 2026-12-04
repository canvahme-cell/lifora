package com.lifora.core.data.lock

import com.lifora.core.common.ApplicationScope
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.security.PinStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

enum class LockState { LOADING, LOCKED, UNLOCKED }

/**
 * Decides when the app must show the lock screen: at start-up and when it returns from the
 * background after the auto-lock timeout. The lock is active only when it is enabled and a PIN exists.
 */
@Singleton
class AppLockManager @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val pinStore: PinStore,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(LockState.LOADING)
    val state: StateFlow<LockState> = _state.asStateFlow()

    /** True when the lock is enabled and a PIN is set. */
    val lockActive: StateFlow<Boolean> = combine(settingsRepository.settings, pinStore.hasPin) { s, hasPin ->
        s.appLockEnabled && hasPin
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private var backgroundedAt: Long? = null
    private var suppressUntil: Long = 0L

    init {
        scope.launch {
            val active = combine(settingsRepository.settings, pinStore.hasPin) { s, hasPin ->
                s.appLockEnabled && hasPin
            }.first()
            _state.update { current ->
                if (current != LockState.LOADING) current
                else if (active) LockState.LOCKED else LockState.UNLOCKED
            }
        }
    }

    fun onAppBackgrounded() {
        backgroundedAt = clock.millis()
    }

    fun onAppForegrounded() {
        val now = clock.millis()
        val wentAt = backgroundedAt
        backgroundedAt = null
        if (now < suppressUntil) return
        scope.launch {
            val timeout = settingsRepository.settings.first().autoLockTimeout
            if (LockPolicy.shouldLockOnReturn(lockActive.value, wentAt, now, timeout)) {
                _state.value = LockState.LOCKED
            }
        }
    }

    /** Call before opening the camera, file picker or similar, so returning does not lock the app. */
    fun suppressLockFor(millis: Long = 60_000L) {
        suppressUntil = clock.millis() + millis
    }

    fun unlock() {
        _state.value = LockState.UNLOCKED
    }

    fun lockNow() {
        if (lockActive.value) _state.value = LockState.LOCKED
    }
}
