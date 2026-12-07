package com.lifora.core.data.finance

import com.lifora.core.common.Ids
import com.lifora.core.database.dao.PlanningDao
import com.lifora.core.database.entity.BudgetEntity
import com.lifora.core.database.entity.RecurringEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.finance.Budget
import com.lifora.core.model.finance.FxHistory
import com.lifora.core.model.finance.Recurring
import com.lifora.core.model.finance.RepeatRule
import com.lifora.core.model.finance.Schedules
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

internal fun RecurringEntity.toModel() = Recurring(
    id, name, TxnType.entries.firstOrNull { it.name == type } ?: TxnType.EXPENSE, amountMinor, currency, accountId, businessUnitId,
    categoryId, personId, RepeatRule.entries.firstOrNull { it.name == rule } ?: RepeatRule.MONTHLY, intervalN, nextDueAt, endAt,
    remindDays, autoPost, paused, note,
)

/** Recurring bills / income and monthly budgets. */
@Singleton
class PlanningRepository @Inject constructor(
    private val dao: PlanningDao,
    private val txns: TransactionRepository,
    private val clock: Clock,
    /** Keeps each bill's history (paid, postponed, skipped) as activity records; null in some tests. */
    private val records: com.lifora.core.data.records.RecordRepository? = null,
) {
    val recurring: Flow<List<Recurring>> = dao.observeRecurring().map { l -> l.map { it.toModel() } }
    val budgets: Flow<List<Budget>> = dao.observeBudgets().map { l -> l.map { Budget(it.id, it.categoryId, it.businessUnitId, it.amountMinor, it.alertPct) } }
    val fxHistory: Flow<List<FxHistory>> = dao.observeFxHistory().map { l -> l.map { FxHistory(it.currency, it.ratePerUnitMicros, it.at) } }

    suspend fun saveRecurring(r: Recurring): String {
        val now = clock.millis()
        val id = r.id.ifEmpty { Ids.newId(now) }
        val old = dao.getRecurring(id)
        dao.upsertRecurring(
            RecurringEntity(
                id, PERSONAL_SPACE_ID, r.name.trim(), r.type.name, r.amountMinor, r.currency, r.accountId, r.businessUnitId, r.categoryId,
                r.personId, r.rule.name, r.intervalN, r.nextDueAt, r.endAt, r.remindDays, r.autoPost, r.paused, r.note.trim(),
                createdAt = old?.createdAt ?: now, updatedAt = now,
            ),
        )
        return id
    }

    suspend fun deleteRecurring(id: String) = dao.deleteRecurring(id, clock.millis())

    /**
     * Records this occurrence as a real transaction (with [amountMinor] if the bill differed this time)
     * and moves the bill to its next date. Returns the transaction id.
     */
    suspend fun markPaid(id: String, amountMinor: Long? = null, at: Long = clock.millis()): String? {
        val e = dao.getRecurring(id) ?: return null
        val r = e.toModel()
        val account = r.accountId ?: return null
        val txnId = txns.save(
            Transaction(
                id = "", type = r.type, amountMinor = amountMinor ?: r.amountMinor, currency = r.currency, occurredAt = at,
                accountId = account, businessUnitId = r.businessUnitId, categoryId = r.categoryId, personId = r.personId,
                description = listOf(r.name, r.note).filter { it.isNotBlank() }.joinToString(" · "),
            ),
        )
        val next = advance(e)
        logEvent(r, com.lifora.core.model.finance.BillEvents.PAID, amountMinor ?: r.amountMinor, e.nextDueAt, next, txnId, at)
        return txnId
    }

    /** Moves to the next date without recording anything (e.g. a month with no rent). */
    suspend fun skip(id: String) {
        dao.getRecurring(id)?.let { e ->
            val next = advance(e)
            logEvent(e.toModel(), com.lifora.core.model.finance.BillEvents.SKIPPED, 0, e.nextDueAt, next, null)
        }
    }

    /** Puts a bill off by [days] (or to the end of its month when null); the reminder follows the new date. */
    suspend fun postpone(id: String, days: Int?) {
        val e = dao.getRecurring(id) ?: return
        val to = com.lifora.core.model.finance.BillEvents.postpone(e.nextDueAt, days)
        if (to == e.nextDueAt) return
        dao.upsertRecurring(e.copy(nextDueAt = to, updatedAt = clock.millis(), dirty = true))
        logEvent(e.toModel(), com.lifora.core.model.finance.BillEvents.POSTPONED, 0, e.nextDueAt, to, null)
    }

    /** History of one bill (newest first): when it was paid, postponed or skipped. */
    fun history(id: String): Flow<List<Pair<Long, com.lifora.core.model.finance.BillEventData>>> =
        (records?.observeKind(com.lifora.core.model.records.RecordKind.ACTIVITY) ?: kotlinx.coroutines.flow.flowOf(emptyList())).map { l ->
            l.filter { com.lifora.core.model.finance.BillEvents.TAG in it.tags }
                .mapNotNull { r -> runCatching { r.typed<com.lifora.core.model.finance.BillEventData>() }.getOrNull()?.takeIf { it.recurringId == id }?.let { (r.startAt ?: r.createdAt) to it } }
                .sortedByDescending { it.first }
        }

    private suspend fun logEvent(r: Recurring, event: String, amountMinor: Long, fromAt: Long, toAt: Long, txnId: String?, at: Long = clock.millis()) {
        val repo = records ?: return
        val d = com.lifora.core.model.finance.BillEventData(r.id, event, amountMinor, r.currency, fromAt, toAt, txnId)
        runCatching {
            repo.save(
                com.lifora.core.model.records.Record("", com.lifora.core.model.records.RecordKind.ACTIVITY, title = "🧾 " + r.name, startAt = at, tags = listOf(com.lifora.core.model.finance.BillEvents.TAG))
                    .withData(com.lifora.core.model.finance.BillEventData.serializer(), d),
            )
        }
    }

    private suspend fun advance(e: RecurringEntity): Long {
        val next = Schedules.next(e.nextDueAt, RepeatRule.entries.firstOrNull { it.name == e.rule } ?: RepeatRule.MONTHLY, e.intervalN)
        val ended = next > (e.endAt ?: Long.MAX_VALUE)
        dao.upsertRecurring(e.copy(nextDueAt = next, paused = e.paused || ended, updatedAt = clock.millis(), dirty = true))
        return next
    }

    /** Posts bills marked "record automatically" whose date has come. Called by the daily worker. */
    suspend fun postDueAutomatic(now: Long = clock.millis()): Int {
        var count = 0
        dao.activeRecurring().filter { it.autoPost && it.accountId != null }.forEach { e ->
            var cur = e
            var guard = 0
            while (cur.nextDueAt <= now && !cur.paused && guard++ < 24) {
                markPaid(cur.id, at = cur.nextDueAt)
                count++
                cur = dao.getRecurring(cur.id) ?: break
            }
        }
        return count
    }

    suspend fun activeRecurring(): List<Recurring> = dao.activeRecurring().map { it.toModel() }

    suspend fun saveBudget(b: Budget): String {
        val now = clock.millis()
        val id = b.id.ifEmpty { Ids.newId(now) }
        dao.upsertBudget(BudgetEntity(id, PERSONAL_SPACE_ID, b.categoryId, b.businessUnitId, b.amountMinor, b.alertPct, createdAt = now, updatedAt = now))
        return id
    }

    suspend fun deleteBudget(id: String) = dao.deleteBudget(id, clock.millis())

    suspend fun budgetEntities(): List<BudgetEntity> = dao.allBudgets()

    suspend fun markBudgetAlerted(e: BudgetEntity, month: Int) = dao.upsertBudget(e.copy(alertedMonth = month, updatedAt = clock.millis()))

    suspend fun recordFx(currency: String, micros: Long) =
        dao.insertFxHistory(com.lifora.core.database.entity.FxHistoryEntity(Ids.newId(clock.millis()), currency, micros, clock.millis()))
}

/** Spending against a budget this month. */
data class BudgetUse(val budget: Budget, val spentMinor: Long) {
    val ratio: Float get() = if (budget.amountMinor <= 0) 0f else spentMinor.toFloat() / budget.amountMinor
}

object BudgetMath {
    fun spent(b: Budget, monthTxns: List<Transaction>, parentOf: (String) -> String?, toBase: (Transaction) -> Long): Long =
        monthTxns.filter { t ->
            t.type == TxnType.EXPENSE &&
                (b.businessUnitId == null || t.businessUnitId == b.businessUnitId) &&
                (b.categoryId == null || t.categoryId == b.categoryId || t.categoryId?.let(parentOf) == b.categoryId)
        }.sumOf(toBase)
}
