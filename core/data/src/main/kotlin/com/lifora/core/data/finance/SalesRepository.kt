package com.lifora.core.data.finance

import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.SalesDao
import com.lifora.core.database.entity.ItemEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.database.entity.TxnLineEntity
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Item
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnLine
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** A sale or purchase as typed in the form. */
data class DocInput(
    val kind: DocKind,
    val businessUnitId: String?,
    val accountId: String,
    val currency: String,
    val personId: String?,
    val occurredAt: Long,
    val lines: List<TxnLine>,
    val discountMinor: Long = 0,
    /** Paid now into / out of [accountId]. The rest is on credit and becomes a due. */
    val paidMinor: Long,
    val creditDueAt: Long? = null,
    val note: String = "",
    /** Lines without an item are added to the business's item list when true. */
    val rememberItems: Boolean = true,
)

/** A saved sale / purchase with its lines. */
data class Doc(val txn: Transaction, val lines: List<TxnLine>) {
    val kind: DocKind get() = txn.docKind ?: DocKind.SALE
    val totalMinor: Long get() = txn.amountMinor
    val costMinor: Long get() = lines.sumOf { it.costMinor }

    /** Estimated margin of a sale: what it sold for minus what the items cost. Zero when no cost price is known. */
    val marginMinor: Long get() = if (kind == DocKind.SALE && lines.any { it.unitCostMinor > 0 }) totalMinor - costMinor else 0
}

/**
 * Sales and purchases with item lines. A sale is an INCOME transaction of the full amount, a purchase an EXPENSE.
 * When part is on credit, a due for that part is created with "money moved" from the same account, so the account
 * only shows what was really paid, profit counts the whole sale, and the person's balance shows what is still owed.
 */
@Singleton
class SalesRepository @Inject constructor(
    private val db: LiforaDatabase,
    private val dao: SalesDao,
    private val txns: TransactionRepository,
    private val ledger: LedgerRepository,
    private val clock: Clock,
) {
    val items: Flow<List<Item>> = dao.observeItems().map { l -> l.map { it.toModel() } }

    val docs: Flow<List<Doc>> = combine(txns.observeDocs(), dao.observeActiveLines()) { t, lines ->
        val byTxn = lines.groupBy { it.txnId }
        t.map { txn -> Doc(txn, byTxn[txn.id].orEmpty().map { it.toModel() }) }
    }

    fun observeLines(txnId: String): Flow<List<TxnLine>> = dao.observeLines(txnId).map { l -> l.map { it.toModel() } }

    suspend fun saveItem(item: Item): String {
        val now = clock.millis()
        val id = item.id.ifEmpty { Ids.newId(now) }
        val old = dao.getItem(id)
        dao.upsertItem(
            ItemEntity(
                id, PERSONAL_SPACE_ID, item.businessUnitId, item.name.trim(), item.unit.trim(), item.salePriceMinor, item.costPriceMinor,
                item.archived, createdAt = old?.createdAt ?: now, updatedAt = now,
            ),
        )
        return id
    }

    suspend fun deleteItem(id: String) = dao.setItemDeleted(id, clock.millis(), clock.millis())

    /** Saves a new sale / purchase. Returns the transaction id. */
    suspend fun save(input: DocInput): String = db.withTransaction {
        require(input.lines.isNotEmpty()) { "A sale needs at least one line" }
        val gross = input.lines.sumOf { it.totalMinor }
        val total = gross - input.discountMinor
        require(total > 0) { "Total must be positive" }
        val paid = input.paidMinor.coerceIn(0, total)
        val credit = total - paid
        require(credit == 0L || input.personId != null) { "Credit needs a person" }
        val now = clock.millis()
        val txnId = Ids.newId(now)
        val sale = input.kind == DocKind.SALE

        // Remember new items (and update prices of known ones) for next time.
        val lines = input.lines.mapIndexed { i, l ->
            var itemId = l.itemId
            if (itemId == null && input.rememberItems && l.name.isNotBlank()) {
                itemId = saveItem(
                    Item("", input.businessUnitId, l.name, l.unit, if (sale) l.unitPriceMinor else 0, if (sale) l.unitCostMinor else l.unitPriceMinor),
                )
            } else if (itemId != null) {
                dao.getItem(itemId)?.let { e ->
                    dao.upsertItem(
                        if (sale) e.copy(salePriceMinor = l.unitPriceMinor, updatedAt = now, dirty = true)
                        else e.copy(costPriceMinor = l.unitPriceMinor, updatedAt = now, dirty = true),
                    )
                }
            }
            TxnLineEntity(
                Ids.newId(now), PERSONAL_SPACE_ID, txnId, itemId, l.name.trim(), l.quantityMilli, l.unit, l.unitPriceMinor,
                l.unitCostMinor, i, createdAt = now, updatedAt = now,
            )
        }

        val summary = input.lines.joinToString(", ") { it.name }.take(120)
        var dueId: String? = null
        if (credit > 0) {
            dueId = ledger.saveDue(
                Due(
                    id = "", personId = input.personId!!, businessUnitId = input.businessUnitId,
                    direction = if (sale) DueDirection.RECEIVABLE else DueDirection.PAYABLE,
                    principalMinor = credit, currency = input.currency, givenAt = input.occurredAt, dueAt = input.creditDueAt,
                    reason = summary, note = input.note,
                ),
                accountId = input.accountId,
            )
        }
        txns.save(
            Transaction(
                id = txnId,
                type = if (sale) TxnType.INCOME else TxnType.EXPENSE,
                amountMinor = total,
                currency = input.currency,
                occurredAt = input.occurredAt,
                accountId = input.accountId,
                businessUnitId = input.businessUnitId,
                categoryId = if (sale) "cat_sales" else "cat_stock_purchase",
                personId = input.personId,
                description = input.note.ifBlank { summary },
                docKind = input.kind,
                refDueId = dueId,
            ),
        )
        dao.upsertLines(lines)
        txnId
    }
}
