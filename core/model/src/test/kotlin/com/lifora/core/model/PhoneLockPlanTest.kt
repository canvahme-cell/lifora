package com.lifora.core.model

import com.lifora.core.model.smart.LockTime
import com.lifora.core.model.smart.PhoneLockPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PhoneLockPlanTest {
    private val zone = ZoneId.of("Asia/Dhaka")

    /** 2026-12-24 is a Thursday. */
    private fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private val night = LockTime("n", "23:00")
    private fun PhoneLockPlan.at(now: Long) = next(now, zone)?.at

    @Test
    fun theTimerAndTheSetTimesWhicheverComesFirst() {
        val p = PhoneLockPlan().withTimes(listOf(night), at(24, 12, 0))
        assertEquals(at(24, 23, 0), p.at(at(24, 12, 0)))
        assertEquals(PhoneLockPlan.Next(at(24, 12, 30), true), p.start(at(24, 12, 0), 30).next(at(24, 12, 0), zone))
        assertNull(PhoneLockPlan().at(at(24, 12, 0)))
    }

    @Test
    fun daysAndSwitchesAreKept() {
        val friday = PhoneLockPlan().withTimes(listOf(night.copy(days = setOf(5))), at(24, 12, 0))
        assertEquals(at(25, 23, 0), friday.at(at(24, 12, 0)))
        assertEquals("the week after", at(25, 23, 0) + 7 * 24 * 3_600_000L, friday.done(friday.next(at(25, 23, 0), zone)!!).at(at(25, 23, 1)))
        assertNull(PhoneLockPlan(times = listOf(night.copy(on = false))).at(at(24, 12, 0)))
    }

    @Test
    fun eachTimeLocksOnce() {
        val p = PhoneLockPlan().withTimes(listOf(night), at(24, 12, 0))
        val n = p.next(at(24, 23, 0), zone)!!
        assertEquals(at(24, 23, 0), n.at)
        assertEquals(at(25, 23, 0), p.done(n).at(at(24, 23, 0)))
        assertEquals("ten minutes later, tomorrow as usual", at(24, 23, 9), p.later(n, at(24, 22, 59), 9).at(at(24, 22, 59)))
        val moved = p.later(n, at(24, 22, 59), 10)
        assertEquals(at(25, 23, 0), moved.done(moved.next(at(24, 23, 10), zone)!!).at(at(24, 23, 10)))
    }

    @Test
    fun aLockMissedLongAgoDoesNotCome() {
        val p = PhoneLockPlan().withTimes(listOf(night), at(24, 12, 0))
        assertEquals("a little late still counts", at(24, 23, 0), p.at(at(24, 23, 4)))
        assertEquals(at(25, 23, 0), p.at(at(24, 23, 6)))
        assertNull(PhoneLockPlan().start(at(24, 12, 0), 30).at(at(24, 13, 0)))
        assertEquals("a time just past, added now, is for tomorrow", at(25, 23, 0), PhoneLockPlan().withTimes(listOf(night), at(24, 23, 2)).at(at(24, 23, 2)))
    }
}
