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
    companion object { const val TARAWIH = "tarawih" }
    private val zone = ZoneId.systemDefault()

    val entries: Flow<List<Record>> = records.observeKind(RecordKind.ACTIVITY).map { l ->
        l.filter { it.tags.any { t -> t == DailyLog.PRAYER || t == DailyLog.MEDICINE || t == DailyLog.FOCUS || t == DailyLog.QAZA } }
    }

    /** Prayer name → logged today. */
    fun prayersOn(day: LocalDate): Flow<Map<String, Record>> = entries.map { l ->
        l.filter { DailyLog.PRAYER in it.tags && DailyLog.day(it.startAt ?: it.createdAt, zone) == day }
            .associateBy { r -> r.tags.firstOrNull { it != DailyLog.PRAYER }.orEmpty() }
    }

    /** How many prayers were ticked on each day (for the dots on the week strip). */
    val prayedPerDay: Flow<Map<LocalDate, Int>> = entries.map { l ->
        l.filter { DailyLog.PRAYER in it.tags }.groupBy { DailyLog.day(it.startAt ?: it.createdAt, zone) }.mapValues { (_, v) -> v.size }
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

    /** Prayers ticked on each day (prayer names), for the qaza count and the month's figures. */
    val prayerTicks: Flow<Map<LocalDate, Set<String>>> = entries.map { l ->
        l.filter { DailyLog.PRAYER in it.tags }.groupBy { DailyLog.day(it.startAt ?: it.createdAt, zone) }
            .mapValues { (_, v) -> v.mapNotNull { r -> r.tags.firstOrNull { it != DailyLog.PRAYER } }.toSet() }
    }

    /** Make-up (qaza) prayers logged, by prayer name. */
    val qazaDone: Flow<Map<String, Int>> = entries.map { l ->
        l.filter { DailyLog.QAZA in it.tags }.mapNotNull { r -> r.tags.firstOrNull { it != DailyLog.QAZA } }.groupingBy { it }.eachCount()
    }

    /** One missed prayer made up now. */
    suspend fun qaza(prayer: String, title: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = title, startAt = at, tags = listOf(DailyLog.QAZA, prayer)))
    }

    suspend fun took(medicine: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = "💊 $medicine", startAt = at, tags = listOf(DailyLog.MEDICINE)))
    }

    /**
     * A dose answered: taken (or [skipped]) for the medicine [medicine] of health record [recordId] at reminder time
     * [slot]. Kept with its details so the medicine page can count taken, skipped and missed doses.
     */
    suspend fun dose(recordId: String, medicine: String, slot: String, amount: Double, skipped: Boolean = false, scheduledAt: Long? = null, at: Long = System.currentTimeMillis()) {
        val d = com.lifora.core.model.records.DoseLogData(recordId, medicine, slot, amount, skipped, scheduledAt)
        records.save(
            Record("", RecordKind.ACTIVITY, title = (if (skipped) "⏭ " else "💊 ") + medicine, startAt = at, tags = listOf(DailyLog.MEDICINE))
                .withData(com.lifora.core.model.records.DoseLogData.serializer(), d),
        )
    }

    /** Every dose answer (time, details); older entries without details give only the medicine's name. */
    val doseLogs: Flow<List<Pair<Long, com.lifora.core.model.records.DoseLogData>>> = entries.map { l ->
        l.filter { DailyLog.MEDICINE in it.tags }.map { r ->
            val d = runCatching { r.typed<com.lifora.core.model.records.DoseLogData>() }.getOrNull()?.takeIf { it.medicine.isNotBlank() }
                ?: com.lifora.core.model.records.DoseLogData(medicine = r.title.removePrefix("💊 ").removePrefix("⏭ ").trim())
            (r.startAt ?: r.createdAt) to d
        }.sortedByDescending { it.first }
    }

    /** Sets the counted stock of a medicine (also the base for "how many should be left"). */
    suspend fun setStock(recordId: String, name: String, count: Double, at: Long = System.currentTimeMillis()) {
        val r = records.get(recordId) ?: return
        val h = runCatching { r.typed<com.lifora.core.model.records.HealthData>() }.getOrNull() ?: return
        records.save(r.withData(com.lifora.core.model.records.HealthData.serializer(), h.copy(medicines = h.medicines.map {
            if (it.name == name) it.copy(stock = count, stockCounted = count, stockCountedAt = at) else it
        })))
    }

    /** Bought more of a medicine: its stock goes up by [add] (counted now). */
    suspend fun refill(recordId: String, name: String, add: Double, at: Long = System.currentTimeMillis()) {
        val r = records.get(recordId) ?: return
        val h = runCatching { r.typed<com.lifora.core.model.records.HealthData>() }.getOrNull() ?: return
        records.save(r.withData(com.lifora.core.model.records.HealthData.serializer(), h.copy(medicines = h.medicines.map {
            if (it.name == name) { val n = (it.stock ?: 0.0) + add; it.copy(stock = n, stockCounted = n, stockCountedAt = at) } else it
        })))
    }

    /**
     * Puts [name] on the bazar list. When it is already there (not yet bought), the quantity is added to it instead
     * of a second line, and false is returned. A medicine goes under the medicine category and refills that medicine.
     */
    suspend fun addToShopping(
        name: String,
        quantity: String = "1",
        source: String = com.lifora.core.model.records.ShoppingSource.MANUAL,
        medRecordId: String? = null,
        medName: String? = null,
    ): Boolean {
        val list = records.observeKind(RecordKind.SHOPPING).first()
        val (qty, unit) = com.lifora.core.model.records.BazarList.splitQuantity(quantity)
        val isMed = source == com.lifora.core.model.records.ShoppingSource.MEDICINE
        val existing = list.firstOrNull { it.title.equals(name, true) && runCatching { !it.typed<com.lifora.core.model.records.ShoppingData>().checked }.getOrDefault(true) }
        if (existing != null) {
            val d = runCatching { existing.typed<com.lifora.core.model.records.ShoppingData>() }.getOrDefault(com.lifora.core.model.records.ShoppingData())
            records.save(existing.withData(com.lifora.core.model.records.ShoppingData.serializer(), d.copy(quantity = com.lifora.core.model.records.BazarList.addQuantity(d.quantity, qty), unit = d.unit.ifBlank { unit })))
            return false
        }
        records.save(
            Record("", RecordKind.SHOPPING, title = name).withData(
                com.lifora.core.model.records.ShoppingData.serializer(),
                com.lifora.core.model.records.ShoppingData(
                    quantity = qty, unit = unit, source = source, categoryId = if (isMed) com.lifora.core.model.records.BazarList.MEDICINE_KEY else null,
                    medRecordId = medRecordId, medName = medName ?: if (isMed) name else null,
                ),
            ),
        )
        return true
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
        // On the bazar list once (with what a week needs), as a medicine.
        addToShopping(name, com.lifora.core.model.records.Dose.amount(nm.perDay.takeIf { it > 0 }?.let { it * 7 } ?: 10.0).replace("½", ".5"),
            com.lifora.core.model.records.ShoppingSource.MEDICINE, recordId, name)
        return nm
    }

    /** Nights tarawih was prayed (kept as activity records tagged "tarawih"). */
    val tarawih: Flow<Map<LocalDate, String>> = records.observeKind(RecordKind.ACTIVITY).map { l ->
        l.filter { TARAWIH in it.tags }.associate { DailyLog.day(it.startAt ?: it.createdAt, zone) to it.id }
    }

    /** Ticks or unticks tarawih for [day]. */
    suspend fun toggleTarawih(day: LocalDate, title: String) {
        val had = tarawih.first()[day]
        if (had != null) records.moveToTrash(had)
        else records.save(Record("", RecordKind.ACTIVITY, title = title, startAt = day.atTime(21, 0).atZone(zone).toInstant().toEpochMilli(), tags = listOf(TARAWIH)))
    }

    /** Focus sessions kept so far (newest first). */
    val focusSessions: Flow<List<Record>> = entries.map { l -> l.filter { DailyLog.FOCUS in it.tags }.sortedByDescending { it.startAt ?: it.createdAt } }

    suspend fun focused(minutes: Int, what: String, at: Long = System.currentTimeMillis()) {
        records.save(Record("", RecordKind.ACTIVITY, title = "🎯 $minutes min" + if (what.isBlank()) "" else " · $what", startAt = at, tags = listOf(DailyLog.FOCUS)))
    }
}
