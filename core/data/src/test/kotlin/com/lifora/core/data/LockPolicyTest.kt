package com.lifora.core.data

import com.lifora.core.data.lock.LockPolicy
import com.lifora.core.model.AutoLockTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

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

    private val zone = ZoneId.of("Asia/Dhaka")
    private fun at(h: Int, day: Int = 8) = LocalDateTime.of(2026, 12, day, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `long timeouts keep the app open for hours`() {
        assertFalse(LockPolicy.shouldLockOnReturn(true, at(9), at(9) + 59 * 60_000, AutoLockTimeout.HOUR_1, zone = zone))
        assertTrue(LockPolicy.shouldLockOnReturn(true, at(9), at(10), AutoLockTimeout.HOUR_1, zone = zone))
        assertFalse(LockPolicy.shouldLockOnReturn(true, at(9), at(12), AutoLockTimeout.HOURS_4, zone = zone))
    }

    @Test
    fun `daily locks once on a new day`() {
        // Unlocked at 8 am, away from 9 am to 11 pm: still open the same day.
        assertFalse(LockPolicy.shouldLockOnReturn(true, at(9), at(23), AutoLockTimeout.DAILY, lastUnlockAt = at(8), zone = zone))
        // Next morning: locked, even though less than 24 hours passed.
        assertTrue(LockPolicy.shouldLockOnReturn(true, at(23), at(7, day = 9), AutoLockTimeout.DAILY, lastUnlockAt = at(8), zone = zone))
    }

    @Test
    fun `a clock set back always locks`() {
        assertTrue(LockPolicy.shouldLockOnReturn(true, at(9), at(8), AutoLockTimeout.DAILY, lastUnlockAt = at(7), zone = zone))
    }

    @Test
    fun `start after Android closed the app follows the timeout`() {
        assertFalse(LockPolicy.shouldLockAtStart(true, at(9), at(11), AutoLockTimeout.HOURS_4, at(8), zone))
        assertTrue(LockPolicy.shouldLockAtStart(true, at(9), at(14), AutoLockTimeout.HOURS_4, at(8), zone))
        // Never left properly (crash, first start) or "immediately": locked.
        assertTrue(LockPolicy.shouldLockAtStart(true, null, at(9), AutoLockTimeout.DAILY, at(8), zone))
        assertTrue(LockPolicy.shouldLockAtStart(true, at(9), at(9), AutoLockTimeout.IMMEDIATELY, at(8), zone))
        assertFalse(LockPolicy.shouldLockAtStart(false, null, at(9), AutoLockTimeout.IMMEDIATELY, null, zone))
    }
}
