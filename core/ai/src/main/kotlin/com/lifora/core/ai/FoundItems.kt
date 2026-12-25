package com.lifora.core.ai

import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.smart.AiChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The user's own things that an answer points to: how they are now, and the changes the user agreed to. */
@Singleton
class FoundItems @Inject constructor(private val records: RecordRepository, private val habits: HabitRepository) {
    private val zone get() = ZoneId.systemDefault()

    /** A found record as it is now, and whether it is done (today, for a habit). */
    data class Now(val record: Record, val done: Boolean)

    fun observe(f: Found): Flow<Now?> = if (f.type != EntityTypes.RECORD) flowOf(null) else combine(records.observe(f.id), habits.checks(2)) { r, checks ->
        r?.let { Now(it, if (it.kind == RecordKind.HABIT) habits.today() in checks[it.id].orEmpty() else it.doneAt != null || it.status == "DONE") }
    }

    suspend fun kindOf(f: Found): RecordKind? = if (f.type == EntityTypes.RECORD) records.get(f.id)?.kind else null

    /** Why [act] cannot be done to [f], for the AI; null when it can. */
    suspend fun problem(f: Found, act: AiChange.Act): String? {
        val kind = kindOf(f)
        return when {
            kind == RecordKind.TASK -> null
            kind == RecordKind.HABIT && (act == AiChange.Act.DONE || act == AiChange.Act.REOPEN) -> null
            else -> "Only a task can be changed (a habit can be ticked for today). Tell them where in the app to change it instead."
        }
    }

    /** Makes the change; false when the thing is gone. */
    suspend fun apply(c: Change): Boolean {
        val r = if (c.item.type == EntityTypes.RECORD) records.get(c.item.id) ?: return false else return false
        val done = c.act == AiChange.Act.DONE
        when {
            r.kind == RecordKind.HABIT -> { if (habits.isDone(r.id) != done) habits.toggle(r.id) }
            r.kind != RecordKind.TASK -> return false
            done || c.act == AiChange.Act.REOPEN -> records.setTaskDone(r.id, done)
            else -> {
                val due = moved(r.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }, c.date?.let { LocalDate.parse(it) }, c.time?.let { LocalTime.parse(it) }, LocalDateTime.now(zone))
                val moved = r.copy(dueAt = due.atZone(zone).toInstant().toEpochMilli())
                val data = runCatching { r.typed<TaskData>() }.getOrDefault(TaskData())
                records.save(if (c.act == AiChange.Act.REMIND || c.time != null) moved.withData(TaskData.serializer(), data.copy(remindAtTime = true)) else moved)
            }
        }
        return true
    }

    companion object {
        /** The new moment: what was not said stays as it was; a time alone is the next time the clock shows it. */
        internal fun moved(old: LocalDateTime?, day: LocalDate?, time: LocalTime?, now: LocalDateTime): LocalDateTime {
            val t = time ?: old?.toLocalTime() ?: LocalTime.of(9, 0)
            val d = day ?: old?.toLocalDate()?.takeIf { !it.isBefore(now.toLocalDate()) } ?: now.toLocalDate()
            return d.atTime(t).let { if (day == null && !it.isAfter(now)) now.toLocalDate().atTime(t).let { x -> if (x.isAfter(now)) x else x.plusDays(1) } else it }
        }
    }
}
