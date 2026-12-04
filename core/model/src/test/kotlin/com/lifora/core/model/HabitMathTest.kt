package com.lifora.core.model

import com.lifora.core.model.records.HabitMath
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitMathTest {
    @Test
    fun streaks() {
        val days = setOf(10L, 11, 12, 14, 15, 16, 17)
        assertEquals(4, HabitMath.currentStreak(days, 17))
        assertEquals(4, HabitMath.currentStreak(days, 18)) // today not done yet keeps yesterday's streak
        assertEquals(0, HabitMath.currentStreak(days, 19))
        assertEquals(4, HabitMath.bestStreak(days))
        assertEquals(0.25f, HabitMath.score(setOf(17L, 16, 15, 14, 13, 12, 11), 17, 7, weeks = 4), 0.001f)
    }
}
