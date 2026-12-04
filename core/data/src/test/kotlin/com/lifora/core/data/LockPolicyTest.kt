package com.lifora.core.data

import com.lifora.core.data.lock.LockPolicy
import com.lifora.core.model.AutoLockTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {
    @Test
    fun `never locks when lock is not active`() {
        assertFalse(LockPolicy.shouldLockOnReturn(false, 0, 10_000_000, AutoLockTimeout.IMMEDIATELY))
    }

    @Test
    fun `immediate timeout locks on any return`() {
        assertTrue(LockPolicy.shouldLockOnReturn(true, 1_000, 1_000, AutoLockTimeout.IMMEDIATELY))
    }

    @Test
    fun `locks only after the timeout`() {
        assertFalse(LockPolicy.shouldLockOnReturn(true, 0, 29_999, AutoLockTimeout.SECONDS_30))
        assertTrue(LockPolicy.shouldLockOnReturn(true, 0, 30_000, AutoLockTimeout.SECONDS_30))
    }

    @Test
    fun `no background timestamp means no lock`() {
        assertFalse(LockPolicy.shouldLockOnReturn(true, null, 99_999_999, AutoLockTimeout.IMMEDIATELY))
    }
}
