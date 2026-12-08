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
 * Decides when the app must show the lock screen: at start-up and when it returns from the background after the
 * auto-lock timeout (from right away up to once a day). The lock is active only when it is enabled and a PIN exists.
 *
 * When and where the app was last left and unlocked is kept on the phone, so a long timeout also holds after Android
 * closed Lifora in the background; a start after a crash, or the first start, always asks. The Secrets vault,
 * the Documents vault and locked notes ask every time on their own, whatever this timeout is.
 */
@Singleton
class AppLockManager @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val pinStore: PinStore,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
    @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
) {
    private val prefs = context.getSharedPreferences("app_lock", android.content.Context.MODE_PRIVATE)
    private fun saved(key: String): Long? = prefs.getLong(key, 0L).takeIf { it > 0L }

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
            val (active, timeout) = combine(settingsRepository.settings, pinStore.hasPin) { s, hasPin ->
                (s.appLockEnabled && hasPin) to s.autoLockTimeout
            }.first()
            val lock = LockPolicy.shouldLockAtStart(active, saved(KEY_AWAY), clock.millis(), timeout, saved(KEY_UNLOCKED))
            _state.update { current ->
                if (current != LockState.LOADING) current
                else if (lock) LockState.LOCKED else LockState.UNLOCKED
            }
        }
    }

    fun onAppBackgrounded() {
        val now = clock.millis()
        backgroundedAt = now
        // Only while unlocked: a start from here may skip the lock within the timeout.
        if (_state.value == LockState.UNLOCKED) prefs.edit().putLong(KEY_AWAY, now).apply() else prefs.edit().remove(KEY_AWAY).apply()
    }

    fun onAppForegrounded() {
        val now = clock.millis()
        val wentAt = backgroundedAt
        backgroundedAt = null
        if (now < suppressUntil) return
        scope.launch {
            val timeout = settingsRepository.settings.first().autoLockTimeout
            if (LockPolicy.shouldLockOnReturn(lockActive.value, wentAt, now, timeout, saved(KEY_UNLOCKED))) {
                _state.value = LockState.LOCKED
            }
            // Back in the app: a start from now on (after a crash) must ask again.
            prefs.edit().remove(KEY_AWAY).apply()
        }
    }

    /** Call before opening the camera, file picker or similar, so returning does not lock the app. */
    fun suppressLockFor(millis: Long = 60_000L) {
        suppressUntil = clock.millis() + millis
    }

    fun unlock() {
        _state.value = LockState.UNLOCKED
        prefs.edit().putLong(KEY_UNLOCKED, clock.millis()).apply()
    }

    fun lockNow() {
        if (lockActive.value) {
            _state.value = LockState.LOCKED
            prefs.edit().remove(KEY_AWAY).apply()
        }
    }

    private companion object {
        const val KEY_AWAY = "away_at"
        const val KEY_UNLOCKED = "unlocked_at"
    }
}
