package com.lifora.core.data.records

import com.lifora.core.database.dao.HabitDao
import com.lifora.core.database.entity.HabitCheckEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Daily check-ins for habits (the habits themselves are HABIT records). */
@Singleton
class HabitRepository @Inject constructor(private val dao: HabitDao, private val clock: Clock) {
    fun today(zone: ZoneId = ZoneId.systemDefault()): Long = LocalDate.now(clock.withZone(zone)).toEpochDay()

    /** habitId → days done, for the last [days] days. */
    fun checks(days: Int = 400): Flow<Map<String, Set<Long>>> =
        dao.observeSince(today() - days).map { l -> l.groupBy { it.habitId }.mapValues { (_, v) -> v.map { it.day }.toSet() } }

    suspend fun toggle(habitId: String, day: Long = today()) {
        if (dao.isChecked(habitId, day) > 0) dao.uncheck(habitId, day) else dao.check(HabitCheckEntity(habitId, day, clock.millis()))
    }

    suspend fun isDone(habitId: String, day: Long = today()): Boolean = dao.isChecked(habitId, day) > 0
}
