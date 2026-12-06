package com.lifora.core.model

import com.lifora.core.model.records.Insist
import com.lifora.core.model.records.InsistState
import org.junit.Assert.assertEquals
import org.junit.Test

class InsistTest {
    private val start = 1_000_000_000L

    @Test
    fun repeatsEveryFewMinutesThenStops() {
        val s = InsistState("med:x", "Napa", "", start)
        assertEquals(Insist.Next.RemindAt(start + 5 * 60_000L), Insist.next(s, start, everyMin = 5, forMin = 60))
        assertEquals(Insist.Next.RemindAt(start + 60 * 60_000L), Insist.next(s, start + 55 * 60_000L, 5, 60))
        assertEquals(Insist.Next.Missed, Insist.next(s, start + 56 * 60_000L, 5, 60))
    }

    @Test
    fun laterRestartsTheWindow() {
        val s = InsistState("task:1", "Call", "", start, count = 7)
        val later = start + 20 * 60_000L
        val n = Insist.snoozed(s, later)
        assertEquals(later, n.startedAt)
        assertEquals(Insist.Next.RemindAt(later + 5 * 60_000L), Insist.next(n, later, 5, 60))
    }
}
