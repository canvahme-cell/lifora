package com.lifora.core.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Counts the times Lifora came back after being away for a while, so private screens (the Documents vault, locked
 * notes) hide again and ask for the fingerprint / screen lock, whatever the app lock's own timeout is. Leaving only
 * to answer that fingerprint or screen-lock prompt does not count.
 */
object AppAway {
    private val _returns = MutableStateFlow(0)
    val returns: StateFlow<Int> = _returns

    /** Away for at least this long counts. */
    private const val AWAY_MS = 30_000L
    private var awayAt = 0L
    @Volatile private var promptUntil = 0L

    /** The app went to the background (called by the app). */
    fun left() { awayAt = SystemClock.elapsedRealtime() }

    /** The app is in front again (called by the app). */
    fun back() {
        val now = SystemClock.elapsedRealtime()
        if (awayAt > 0 && now - awayAt >= AWAY_MS && now > promptUntil) _returns.value++
        awayAt = 0
    }

    /** A fingerprint / screen-lock prompt is open (the phone's own PIN screen may take the app to the background). */
    fun promptStarted() { promptUntil = SystemClock.elapsedRealtime() + 3 * 60_000L }
    fun promptEnded() { promptUntil = 0L }
}

/** Calls [onRelock] when the app comes back after being away (also after Android restarted it). */
@Composable
fun RelockAfterAway(onRelock: () -> Unit) {
    val away by AppAway.returns.collectAsState()
    var seen by rememberSaveable { mutableIntStateOf(away) }
    LaunchedEffect(away) {
        if (away != seen) {
            seen = away
            onRelock()
        }
    }
}
