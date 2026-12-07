package com.lifora.core.data.records

import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.SalesDao
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.database.entity.TxnLineEntity
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.Bazar
import com.lifora.core.model.records.BazarData
import com.lifora.core.model.records.BazarItem
import com.lifora.core.model.records.BazarSpend
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.ShoppingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shopping trips (বাজার). A trip takes things from the shopping list (medicines running low arrive there by
 * themselves), gets the real prices at the shop, is paid from one or more accounts with any rest on the shop's
 * credit, and when finished becomes: one expense per payment and category (with each thing as a line), a due to the
 * shop for the credit, prices in the Price Book, medicine stock topped up, and the shopping list cleared.
 */
@Singleton
class BazarRepository @Inject constructor(
    private val db: LiforaDatabase,
    private val records: RecordRepository,
    private val txns: TransactionRepository,
    private val ledger: LedgerRepository,
    private val finance: FinanceRepository,
    private val salesDao: SalesDao,
    private val priceBook: PriceBookRepository,
    private val log: DailyLogRepository,
    private val clock: Clock,
) {
    val trips: Flow<List<Record>> = records.observeKind(RecordKind.KIT).map { l -> l.filter { it.status == KitTool.SHOP_SPEND.name } }

    fun data(r: Record): BazarData = runCatching { r.typed<BazarData>() }.getOrDefault(BazarData())

    suspend fun save(r: Record, d: BazarData): String = records.save(r.withData(BazarData.serializer(), d).copy(amountMinor = if (d.stage == Bazar.DONE) r.amountMinor else Bazar.expected(d)))

    /** A new trip, with everything still on the shopping list already in it. */
    suspend fun newTrip(title: String, plannedAt: Long?): String {
        val items = fromShoppingList(emptyList())
        val r = Record("", RecordKind.KIT, status = KitTool.SHOP_SPEND.name, title = title.trim(), dueAt = plannedAt, currency = finance.catalog.first().baseCurrency)
        return save(r, BazarData(items = items))
    }

    /** Unticked shopping-list entries not yet in [have], as trip items with the last price paid as the guess. */
    suspend fun fromShoppingList(have: List<BazarItem>): List<BazarItem> {
        val list = records.observeKind(RecordKind.SHOPPING).first().filter { runCatching { !it.typed<ShoppingData>().checked }.getOrDefault(true) }
        val prices = records.observeKind(RecordKind.PRICE).first()
        val meds = records.observeKind(RecordKind.HEALTH).first()
        val now = clock.millis()
        return list.filter { s -> have.none { it.shoppingId == s.id || it.name.equals(s.title, true) } }.map { s ->
            val sd = runCatching { s.typed<ShoppingData>() }.getOrDefault(ShoppingData())
            val last = sd.productId?.let { pid -> prices.filter { it.parentId == pid }.maxByOrNull { it.startAt ?: it.createdAt } }
                ?: prices.filter { it.title.equals(s.title, true) }.maxByOrNull { it.startAt ?: it.createdAt }
            // A medicine on the list (added when it ran low) refills that medicine's stock.
            val med = meds.firstNotNullOfOrNull { h ->
                runCatching { h.typed<com.lifora.core.model.records.HealthData>() }.getOrNull()?.medicines
                    ?.firstOrNull { it.name.equals(s.title, true) || s.title.startsWith(it.name, true) }?.let { h.id to it.name }
            }
            val qtyText = sd.quantity.ifBlank { "1" }
            BazarItem(
                id = Ids.newId(now), name = s.title, quantity = qtyText.takeWhile { it.isDigit() || it == '.' || it == ',' }.ifBlank { "1" },
                unit = qtyText.dropWhile { it.isDigit() || it == '.' || it == ',' || it == ' ' },
                expectedMinor = last?.amountMinor ?: 0, productId = sd.productId ?: last?.parentId, shoppingId = s.id,
                categoryId = if (med != null) "cat_medicine" else null, medRecordId = med?.first, medName = med?.second,
            )
        }
    }

    /** Finishes a trip into expenses (and a due for any credit). [creditAccountId] records a full-credit trip. */
    suspend fun finish(tripId: String, creditAccountId: String? = null): Boolean = db.withTransaction {
        val r = records.get(tripId) ?: return@withTransaction false
        val d = data(r)
        if (d.stage == Bazar.DONE) return@withTransaction false
        val lots = Bazar.lots(d)
        val spent = lots.sumOf { it.amountMinor }
        if (spent <= 0 || Bazar.overpaid(d) > 0) return@withTransaction false
        val credit = Bazar.credit(d)
        if (credit > 0 && d.creditPersonId == null) return@withTransaction false
        val cat = finance.catalog.first()
        val fallbackAccount = creditAccountId ?: d.payments.firstOrNull()?.accountId ?: cat.accounts.firstOrNull { !it.account.archived }?.account?.id ?: return@withTransaction false
        val now = clock.millis()
        val title = r.title.ifBlank { d.shop }
        var dueId: String? = null
        if (credit > 0) {
            dueId = ledger.saveDue(
                Due(
                    id = "", personId = d.creditPersonId!!, businessUnitId = d.businessUnitId, direction = DueDirection.PAYABLE,
                    principalMinor = credit, currency = cat.accountById[fallbackAccount]?.currency ?: cat.baseCurrency, givenAt = now,
                    dueAt = d.creditDueAt, reason = "🛒 $title", note = lots.joinToString(", ") { it.name }.take(200),
                ),
                accountId = fallbackAccount,
            )
        }
        val ids = ArrayList<String>()
        val breakdown = ArrayList<BazarSpend>()
        Bazar.allocate(lots, d.payments, credit).forEach { c ->
            val account = c.accountId ?: fallbackAccount
            val currency = cat.accountById[account]?.currency ?: cat.baseCurrency
            val category = c.categoryId ?: "cat_groceries"
            val txnId = Ids.newId(clock.millis())
            txns.save(
                Transaction(
                    id = txnId, type = TxnType.EXPENSE, amountMinor = c.totalMinor, currency = currency, occurredAt = now,
                    accountId = account, businessUnitId = d.businessUnitId, categoryId = category, personId = d.creditPersonId.takeIf { c.credit },
                    description = "🛒 $title · " + c.pieces.joinToString(", ") { it.lot.name }.take(160),
                    refDueId = if (c.credit) dueId else null,
                ),
            )
            salesDao.upsertLines(
                c.pieces.mapIndexed { i, p ->
                    TxnLineEntity(Ids.newId(now), PERSONAL_SPACE_ID, txnId, null, p.lot.name.take(120), 1000, "", p.amountMinor, 0, i, createdAt = now, updatedAt = now)
                },
            )
            ids += txnId
            breakdown += BazarSpend(c.accountId, category, c.totalMinor, c.credit)
        }
        // Prices into the Price Book (things bought on their own; a group has no price per thing).
        runCatching {
            val single = d.items.filter { it.bought && it.groupId == null && (it.actualMinor ?: 0) > 0 }
            if (single.isNotEmpty()) {
                priceBook.recordReceipt(
                    d.shop.ifBlank { title }, now,
                    single.map { PriceBookRepository.ReceiptLine(it.name, it.quantity.ifBlank { "1" }, unitOf(it.unit), it.actualMinor ?: 0) },
                    cat.baseCurrency, ids.firstOrNull(),
                )
            }
        }
        // Medicines bought: their stock at home goes up.
        d.items.filter { it.bought && it.medRecordId != null && it.medName != null }.forEach { i ->
            runCatching { log.refill(i.medRecordId!!, i.medName!!, Bazar.quantityOf(i.quantity)) }
        }
        // Bought things leave the shopping list.
        d.items.filter { it.bought && it.shoppingId != null }.forEach { i -> runCatching { records.moveToTrash(i.shoppingId!!) } }
        records.save(
            r.copy(doneAt = now, amountMinor = spent).withData(BazarData.serializer(), d.copy(stage = Bazar.DONE, txnIds = ids, dueId = dueId, breakdown = breakdown)),
        )
        true
    }

    private fun unitOf(u: String): String = when (u.trim().lowercase()) {
        "kg", "কেজি" -> "KG"
        "g", "gm", "গ্রাম" -> "G"
        "l", "litre", "liter", "লিটার" -> "L"
        "ml" -> "ML"
        "dozen", "ডজন" -> "DOZEN"
        else -> "PIECE"
    }
}
