package com.lifora.core.data.lock

import com.lifora.core.model.AutoLockTimeout
import java.time.Instant
import java.time.ZoneId

/** Pure decision logic for the app lock, kept separate so it can be unit-tested. */
object LockPolicy {
    /**
     * Whether coming back to the app (after it was left at [backgroundedAt]) needs the PIN / fingerprint again:
     * after [timeout] in the background; for [AutoLockTimeout.DAILY] also on a new calendar day since the last unlock
     * ([lastUnlockAt]). A clock set back to before the app was left always locks.
     */
    fun shouldLockOnReturn(
        lockActive: Boolean,
        backgroundedAt: Long?,
        now: Long,
        timeout: AutoLockTimeout,
        lastUnlockAt: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!lockActive) return false
        if (backgroundedAt == null) return false
        if (now < backgroundedAt) return true
        if (now - backgroundedAt >= timeout.millis) return true
        if (timeout == AutoLockTimeout.DAILY) {
            val since = lastUnlockAt ?: backgroundedAt
            if (now < since || day(since, zone) != day(now, zone)) return true
        }
        return false
    }

    /**
     * Whether Lifora starts locked (its process was started again, e.g. after Android closed it in the background).
     * It stays open only when it was last left in the background ([savedBackgroundedAt]) within the timeout; if it
     * was never left properly (crash, first start) it locks.
     */
    fun shouldLockAtStart(
        lockActive: Boolean,
        savedBackgroundedAt: Long?,
        now: Long,
        timeout: AutoLockTimeout,
        lastUnlockAt: Long?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!lockActive) return false
        if (savedBackgroundedAt == null || timeout == AutoLockTimeout.IMMEDIATELY) return true
        return shouldLockOnReturn(true, savedBackgroundedAt, now, timeout, lastUnlockAt, zone)
    }

    private fun day(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
