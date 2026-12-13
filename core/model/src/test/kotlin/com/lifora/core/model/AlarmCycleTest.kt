package com.lifora.core.model

import com.lifora.core.model.records.AlarmCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmCycleTest {
    private val min = 60_000L
    private val t0 = 1_000_000_000L

    @Test fun newestRingingOneMakesSound() {
        var l = AlarmCycle.ring(emptyList(), 1, "task:a", "A", "", "", t0, 3 * min)
        l = AlarmCycle.ring(l, 2, "med:b", "B", "", "", t0 + min, 3 * min)
        assertEquals(2, AlarmCycle.sounding(l, t0 + min)?.id)
        assertEquals(2, l.size)
    }

    @Test fun answeringOneLeavesTheOtherRinging() {
        var l = AlarmCycle.ring(emptyList(), 1, "task:a", "A", "", "", t0, 3 * min)
        l = AlarmCycle.ring(l, 2, "med:b", "B", "", "", t0 + min, 3 * min)
        l = AlarmCycle.answer(l, 2)
        assertEquals(listOf(1), l.map { it.id })
        // The first one is still in its ringing round, so it sounds again.
        assertEquals(1, AlarmCycle.sounding(l, t0 + 2 * min)?.id)
        l = AlarmCycle.answer(l, 1)
        assertTrue(l.isEmpty())
    }

    @Test fun afterItsRingTimeItRestsAndRingsAgain() {
        var l = AlarmCycle.ring(emptyList(), 1, "azan:ISHA:2026-12-13", "Azan", "", "s", t0, 3 * min)
        assertEquals(t0 + 3 * min, AlarmCycle.nextQuiet(l, t0))
        // Quiet now, but not lost.
        assertNull(AlarmCycle.sounding(l, t0 + 3 * min))
        assertEquals(listOf(1), AlarmCycle.resting(l, t0 + 3 * min).map { it.id })
        val again = AlarmCycle.nextRingAt(l.single(), 5 * min, t0 + 3 * min)
        assertEquals(t0 + 8 * min, again)
        // The next round keeps the title and sound, and counts the round.
        l = AlarmCycle.ring(l, 1, "azan:ISHA:2026-12-13", "", "", "", again, 3 * min)
        assertEquals(2, l.single().cycle)
        assertEquals("Azan", l.single().title)
        assertEquals("s", l.single().sound)
        assertEquals(1, AlarmCycle.sounding(l, again + min)?.id)
    }

    @Test fun nextRoundIsNeverInThePast() {
        val l = AlarmCycle.ring(emptyList(), 1, "k", "T", "", "", t0, 3 * min)
        val late = t0 + 60 * min
        assertTrue(AlarmCycle.nextRingAt(l.single(), 5 * min, late) > late)
    }

    @Test fun afterARestartEveryWaitingAlarmRingsAgain() {
        var l = AlarmCycle.ring(emptyList(), 1, "a", "A", "", "", t0, 3 * min)
        l = AlarmCycle.ring(l, 2, "b", "B", "", "", t0 + 30 * min, 3 * min)
        val now = t0 + 31 * min
        val plan = AlarmCycle.afterRestart(l, now, 5 * min).associate { it.first.id to it.second }
        assertEquals(setOf(1, 2), plan.keys)
        assertTrue(plan.values.all { it > now })
        // The one that was mid-ring comes back at once.
        assertEquals(now + 30_000, plan[2])
    }
}
