package com.lifora.core.data.records

import com.lifora.core.model.records.DailyLog
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Prayers prayed, medicines taken and focus sessions, kept as activity records (so they sync, back up and show in the
 * Timeline). Tags: "prayer" + the prayer's name, "medicine", "focus".
 */
@Singleton
class DailyLogRepository @Inject constructor(private val records: RecordRepository) {
    private val zone = ZoneId.systemDefault()

    val entries: Flow<List<Record>> = records.observeKind(RecordKind.ACTIVITY).map { l ->
        l.filter { it.tags.any { t -> t == DailyLog.PRAYER || t == DailyLog.MEDICINE || t == DailyLog.FOCUS } }
    }

    /** Prayer name → logged today. */
    fun prayersOn(day: LocalDate): Flow<Map<String, Record>> = entries.map { l ->
        l.filter { DailyLog.PRAYER in it.tags && DailyLog.day(it.startAt ?: it.createdAt, zone) == day }
            .associateBy { r -> r.tags.firstOrNull { it != DailyLog.PRAYER }.orEmpty() }
    }

    /** Days in a row with all five prayers ticked. */
    val prayerStreak: Flow<Int> = entries.map { l ->
        val byDay = l.filter { DailyLog.PRAYER in it.tags }.groupBy { DailyLog.day(it.startAt ?: it.createdAt, zone) }.mapValues { (_, v) -> v.map { it.tags }.distinct().size }
        DailyLog.streak(byDay, 5, LocalDate.now(zone))
    }

    suspend fun prayed(prayer: String, title: String, at: Long = System.currentTimeMillis()) {
        val day = DailyLog.day(at, zone)
        val already = entries.first().any { DailyLog.PRAYER in it.tags && prayer in it.tags && DailyLog.day(it.startAt ?: it.createdAt, zone) == day }
        if (!already) records.save(Record("", RecordKind.ACTIVITY, title = title, startAt = at, tags = listOf(DailyLog.PRAYER, prayer)))
    }

    suspend fun unlog(id: String) = records.moveToTrash(id)

    suspend fun took(medicine: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = "💊 $medicine", startAt = at, tags = listOf(DailyLog.MEDICINE)))
    }

    suspend fun focused(minutes: Int, what: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = "🎯 $minutes min" + if (what.isBlank()) "" else " · $what", startAt = at, tags = listOf(DailyLog.FOCUS)))
    }
}
