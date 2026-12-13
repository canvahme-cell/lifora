package com.lifora.core.data

import com.lifora.core.data.accessibility.AppDay
import com.lifora.core.data.accessibility.AppTimeRules
import com.lifora.core.data.accessibility.HabitApp
import org.junit.Assert.assertEquals
import org.junit.Test

class AppTimeRulesTest {
    private val min = 60_000L

    @Test fun timeAddsUpPerAppAndStartsAgainEachDay() {
        var d = AppDay(100)
        d = AppTimeRules.add(d, 100, "quran", 4 * min)
        d = AppTimeRules.add(d, 100, "quran", 3 * min)
        d = AppTimeRules.add(d, 100, "chat", 1 * min)
        assertEquals(7 * min, d.ms["quran"])
        // A new day.
        d = AppTimeRules.add(d, 101, "quran", 2 * min)
        assertEquals(AppDay(101, mapOf("quran" to 2 * min)), d)
        // One stretch counts at most an hour.
        assertEquals(AppTimeRules.MAX_SPAN, AppTimeRules.add(AppDay(1), 1, "x", 5 * 60 * min).ms["x"])
    }

    @Test fun aHabitIsDueWhenItsMinutesAreReached() {
        val links = mapOf("h1" to HabitApp("quran", 10), "h2" to HabitApp("walk", 30))
        val d = AppDay(5, mapOf("quran" to 10 * min, "walk" to 29 * min))
        assertEquals(listOf("h1"), AppTimeRules.due(links, d, 5, emptySet()))
        assertEquals(emptyList<String>(), AppTimeRules.due(links, d, 5, setOf("h1")))
        // Yesterday's time does not count today.
        assertEquals(emptyList<String>(), AppTimeRules.due(links, d, 6, emptySet()))
    }
}
