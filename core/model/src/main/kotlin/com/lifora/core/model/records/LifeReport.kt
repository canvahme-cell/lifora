package com.lifora.core.model.records

import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** A month of life in numbers, for the report card. */
data class LifeReport(
    val month: YearMonth,
    val spent: Long,
    val earned: Long,
    val topCategoryId: String?,
    val tasksDone: Int,
    val tasksOpen: Int,
    val habitDays: Int,
    val habitPossible: Int,
    val journalDays: Int,
    val avgMood: Double?,
    val notes: Int,
) {
    val saved: Long get() = earned - spent
    val taskRate: Int get() = if (tasksDone + tasksOpen == 0) 0 else tasksDone * 100 / (tasksDone + tasksOpen)
    val habitRate: Int get() = if (habitPossible == 0) 0 else habitDays * 100 / habitPossible
}

object LifeReports {
    /**
     * [toBase] converts a transaction to the base currency; [habitChecks] is habit id → done days (epoch days);
     * [topOf] maps a category to its top category.
     */
    fun build(
        month: YearMonth, records: List<Record>, txns: List<Transaction>, habitChecks: Map<String, Set<Long>>,
        zone: ZoneId, toBase: (Transaction) -> Long, topOf: (String) -> String? = { it },
    ): LifeReport {
        fun inMonth(ms: Long?) = ms != null && YearMonth.from(Instant.ofEpochMilli(ms).atZone(zone)) == month
        val mt = txns.filter { inMonth(it.occurredAt) }
        val spent = mt.filter { it.type == TxnType.EXPENSE }
        val top = spent.filter { it.categoryId != null }.groupBy { topOf(it.categoryId!!) ?: it.categoryId }.maxByOrNull { (_, l) -> l.sumOf(toBase) }?.key
        val tasks = records.filter { it.kind == RecordKind.TASK }
        val done = tasks.count { inMonth(it.doneAt) }
        val open = tasks.count { it.doneAt == null && inMonth(it.dueAt) }
        val first = month.atDay(1).toEpochDay()
        val last = month.atEndOfMonth().toEpochDay()
        val habits = records.filter { it.kind == RecordKind.HABIT }
        val habitDays = habits.sumOf { h -> habitChecks[h.id].orEmpty().count { it in first..last } }
        val journal = records.filter { it.kind == RecordKind.JOURNAL && inMonth(it.startAt ?: it.createdAt) }
        val moods = journal.mapNotNull { j -> runCatching { j.typed<JournalData>().mood }.getOrNull()?.takeIf { it in 1..5 } }
        return LifeReport(
            month, spent.sumOf(toBase), mt.filter { it.type == TxnType.INCOME }.sumOf(toBase), top, done, open,
            habitDays, habits.size * month.lengthOfMonth(), journal.size, moods.takeIf { it.isNotEmpty() }?.average(),
            records.count { (it.kind == RecordKind.NOTE || it.kind == RecordKind.IDEA) && inMonth(it.createdAt) },
        )
    }
}
