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

    /**
     * "Taken" from a reminder: the stock of that medicine goes down by the dose for [time]. Returns the medicine
     * when it is now running low (three days or less), so the caller can warn and add it to the shopping list.
     */
    suspend fun useStock(recordId: String, name: String, time: String): com.lifora.core.model.records.Medicine? {
        val r = records.get(recordId) ?: return null
        val h = runCatching { r.typed<com.lifora.core.model.records.HealthData>() }.getOrNull() ?: return null
        val m = h.medicines.firstOrNull { it.name == name } ?: return null
        val stock = m.stock ?: return null
        val left = (stock - com.lifora.core.model.records.MedStock.amountAt(m, time)).coerceAtLeast(0.0)
        val nm = m.copy(stock = left)
        records.save(r.withData(com.lifora.core.model.records.HealthData.serializer(), h.copy(medicines = h.medicines.map { if (it.name == name) nm else it })))
        if (!com.lifora.core.model.records.MedStock.low(nm)) return null
        // On the Price Book shopping list once.
        val list = records.observeKind(RecordKind.SHOPPING).first()
        if (list.none { it.title.equals(name, true) && runCatching { !it.typed<com.lifora.core.model.records.ShoppingData>().checked }.getOrDefault(true) }) {
            records.save(Record("", RecordKind.SHOPPING, title = name).withData(com.lifora.core.model.records.ShoppingData.serializer(), com.lifora.core.model.records.ShoppingData()))
        }
        return nm
    }

    suspend fun focused(minutes: Int, what: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = "🎯 $minutes min" + if (what.isBlank()) "" else " · $what", startAt = at, tags = listOf(DailyLog.FOCUS)))
    }
}
