package com.lifora.core.model

import com.lifora.core.model.records.DuaLibrary
import com.lifora.core.model.records.HabitData
import com.lifora.core.model.records.HabitDay
import com.lifora.core.model.records.HabitMath
import com.lifora.core.model.records.HabitSchedule
import java.time.LocalDate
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

    @Test
    fun skippedDaysAndRestDaysKeepTheStreak() {
        val data = HabitData().withDay(15, HabitDay(skipped = true))
        val days = setOf(12L, 13, 14, 16, 17)
        assertEquals(5, HabitMath.streak(days, 17, data))
        assertEquals(5, HabitMath.best(days, data))
        // Only on Fridays: other days don't break it.
        val friday = LocalDate.of(2026, 12, 4).toEpochDay()
        val fridays = HabitData(schedule = HabitSchedule.DAYS, days = listOf(5))
        assertEquals(3, HabitMath.streak(setOf(friday, friday - 7, friday - 14), friday + 3, fridays))
        assertEquals(1f, HabitMath.score(setOf(friday, friday - 7, friday - 14, friday - 21), friday, fridays), 0.001f)
    }

    @Test
    fun newHabitScoresFromItsFirstDay() {
        assertEquals(1f, HabitMath.score(setOf(100L), 100, HabitData(), since = 100), 0.001f)
        assertEquals(0.5f, HabitMath.score(setOf(100L), 101, HabitData(), since = 100), 0.001f)
    }

    @Test
    fun weeklyTargetsCountWeeks() {
        val sat = LocalDate.of(2026, 12, 5).toEpochDay() // a Saturday: weeks start here
        val data = HabitData(schedule = HabitSchedule.WEEKLY, perWeek = 2)
        assertEquals(2, HabitMath.streak(setOf(sat, sat + 1, sat - 7, sat - 6), sat + 2, data))
        assertEquals(listOf(0, 2, 2), HabitMath.perWeek(setOf(sat, sat + 1, sat - 7, sat - 6), sat + 2, weeks = 3))
    }

    @Test
    fun duaStepsAndLibrary() {
        val tasbih = DuaLibrary.byId("tasbih_after_salah")!!
        assertEquals(100, tasbih.total)
        assertEquals("সুবহানাল্লাহ", tasbih.stepAt(0).first.say)
        assertEquals("আলহামদুলিল্লাহ", tasbih.stepAt(33).first.say)
        assertEquals(1 to 0, tasbih.stepAt(34).second.let { 1 to (it - 1) })
        assertEquals(DuaLibrary.all.size, DuaLibrary.all.map { it.id }.toSet().size)
        assert(DuaLibrary.all.all { it.source.isNotBlank() && it.steps.all { s -> s.arabic.isNotBlank() && s.say.isNotBlank() } })
    }

    @Test
    fun dayLogKeepsOnlyRecentNonEmptyDays() {
        val d = HabitData().withDay(500, HabitDay(count = 3)).withDay(10, HabitDay(note = "old")).withDay(501, HabitDay())
        assertEquals(setOf("500"), d.log.keys)
        assertEquals(3, d.dayLog(500).count)
    }
}
