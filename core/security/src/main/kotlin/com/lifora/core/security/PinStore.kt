package com.lifora.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.securityStore: DataStore<Preferences> by preferencesDataStore(name = "security")

sealed interface PinCheck {
    data object Correct : PinCheck
    data class Wrong(val attemptsLeft: Int) : PinCheck
    data class LockedOut(val untilMillis: Long) : PinCheck
}

/** Stores the PIN hash and throttles wrong attempts (5 tries, then an increasing wait). */
@Singleton
class PinStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val hasher = PinHasher()
    private val store get() = context.securityStore

    val hasPin: Flow<Boolean> = store.data.map { it[PIN_HASH] != null }

    val lockoutUntil: Flow<Long> = store.data.map { it[LOCKOUT_UNTIL] ?: 0L }

    /** Length of the current PIN, so the lock screen can check it as soon as it is complete. */
    val pinLength: Flow<Int> = store.data.map { it[PIN_LENGTH] ?: 0 }

    suspend fun setPin(pin: String) {
        require(PinHasher.isValidPin(pin)) { "PIN must be 4-8 digits" }
        val hash = withContext(io) { hasher.hash(pin) }
        store.edit {
            it[PIN_HASH] = hash
            it[PIN_LENGTH] = pin.length
            it[FAILED] = 0
            it[LOCKOUT_UNTIL] = 0L
            it[LOCKOUT_ROUND] = 0
        }
    }

    suspend fun clearPin() {
        store.edit { it.clear() }
    }

    suspend fun check(pin: String, nowMillis: Long = System.currentTimeMillis()): PinCheck {
        val prefs = store.data.first()
        val until = prefs[LOCKOUT_UNTIL] ?: 0L
        if (until > nowMillis) return PinCheck.LockedOut(until)
        val stored = prefs[PIN_HASH] ?: return PinCheck.Wrong(0)
        val ok = withContext(io) { hasher.verify(pin, stored) }
        if (ok) {
            store.edit {
                it[FAILED] = 0
                it[LOCKOUT_ROUND] = 0
                it[LOCKOUT_UNTIL] = 0L
            }
            return PinCheck.Correct
        }
        var result: PinCheck = PinCheck.Wrong(0)
        store.edit {
            val failed = (it[FAILED] ?: 0) + 1
            if (failed >= MAX_ATTEMPTS) {
                val round = (it[LOCKOUT_ROUND] ?: 0) + 1
                val wait = lockoutMillis(round)
                it[FAILED] = 0
                it[LOCKOUT_ROUND] = round
                it[LOCKOUT_UNTIL] = nowMillis + wait
                result = PinCheck.LockedOut(nowMillis + wait)
            } else {
                it[FAILED] = failed
                result = PinCheck.Wrong(MAX_ATTEMPTS - failed)
            }
        }
        return result
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        private val PIN_HASH = stringPreferencesKey("pin_hash")
        private val PIN_LENGTH = intPreferencesKey("pin_length")
        private val FAILED = intPreferencesKey("failed_attempts")
        private val LOCKOUT_UNTIL = longPreferencesKey("lockout_until")
        private val LOCKOUT_ROUND = intPreferencesKey("lockout_round")

        /** 30 s, 1 min, 2 min, ... capped at 30 min. */
        fun lockoutMillis(round: Int): Long {
            val base = 30_000L shl (round - 1).coerceIn(0, 6)
            return base.coerceAtMost(30 * 60_000L)
        }
    }
}
