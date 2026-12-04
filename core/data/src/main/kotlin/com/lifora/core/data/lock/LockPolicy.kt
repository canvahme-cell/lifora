package com.lifora.core.data.lock

import com.lifora.core.model.AutoLockTimeout

/** Pure decision logic for the app lock, kept separate so it can be unit-tested. */
object LockPolicy {
    fun shouldLockOnReturn(
        lockActive: Boolean,
        backgroundedAt: Long?,
        now: Long,
        timeout: AutoLockTimeout,
    ): Boolean {
        if (!lockActive) return false
        if (backgroundedAt == null) return false
        return now - backgroundedAt >= timeout.millis
    }
}
