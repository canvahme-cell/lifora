package com.lifora.core.data.records

import android.content.Context
import androidx.room.withTransaction
import com.lifora.core.common.Ids
import com.lifora.core.data.finance.FinanceCatalog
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
import com.lifora.core.model.records.BazarCheckout
import com.lifora.core.model.records.BazarData
import com.lifora.core.model.records.BazarItem
import com.lifora.core.model.records.BazarList
import com.lifora.core.model.records.BazarPayment
import com.lifora.core.model.records.BazarSpend
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.PriceData
import com.lifora.core.model.records.ProductCatalog
import com.lifora.core.model.records.ProductData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.ShoppingData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** One line of the bazar list with its details read. */
data class ListEntry(val record: Record, val data: ShoppingData) {
    val id: String get() = record.id
    val name: String get() = record.title
}

/**
 * The bazar: the list of what is needed (one list for the whole app: typed in, medicines running low, things bought
 * regularly, the family's list), and shopping trips. A trip takes the things you choose from the list; at each shop
 * the things bought there are paid on a receipt (one or more accounts, the rest on the shop's credit), which records
 * one expense per account and category with each thing as a line, a due to the shop, prices in the Price Book and
 * medicine stock. The trip stays open for the next shop until you finish it.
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
    @ApplicationContext private val context: Context,
) {
    val trips: Flow<List<Record>> = records.observeKind(RecordKind.KIT).map { l -> l.filter { it.status == KitTool.SHOP_SPEND.name } }

    /** Everything on the list not yet bought (with the ones a trip has taken). */
    val list: Flow<List<ListEntry>> = records.observeKind(RecordKind.SHOPPING).map { l ->
        l.map { ListEntry(it, runCatching { it.typed<ShoppingData>() }.getOrDefault(ShoppingData())) }.filter { !it.data.checked }
    }

    val products: Flow<List<Record>> = records.observeKind(RecordKind.PRODUCT)

    fun data(r: Record): BazarData = runCatching { r.typed<BazarData>() }.getOrDefault(BazarData())

    suspend fun save(r: Record, d: BazarData): String =
        records.save(r.withData(BazarData.serializer(), d).copy(amountMinor = if (d.stage == Bazar.DONE) r.amountMinor else Bazar.expected(d)))

    // ---------------------------------------------------------------- Products

    /** Adds the everyday product list (Bangla names, shelves, units) to the Price Book once. */
    suspend fun seedProductsOnce() {
        val prefs = context.getSharedPreferences("bazar", Context.MODE_PRIVATE)
        if (prefs.getBoolean("products_seeded", false)) return
        val have = records.observeKind(RecordKind.PRODUCT).first().map { it.title.lowercase() }.toSet()
        ProductCatalog.all.filter { it.bn.lowercase() !in have }.forEach { e ->
            records.save(
                Record("", RecordKind.PRODUCT, title = e.bn).withData(
                    ProductData.serializer(),
                    ProductData(unit = priceUnit(e.unit), shelf = e.shelf.key, countUnit = e.unit, alias = e.en),
                ),
            )
        }
        prefs.edit().putBoolean("products_seeded", true).apply()
    }

    /** The product's shelf (from the Price Book), else guessed from the catalogue by name. */
    fun shelfOf(name: String, product: Record?): BazarList.Shelf {
        val pd = product?.let { runCatching { it.typed<ProductData>() }.getOrNull() }
        pd?.shelf?.takeIf { it.isNotBlank() }?.let { k -> BazarList.Shelf.entries.firstOrNull { it.key == k } }?.let { return it }
        return ProductCatalog.all.firstOrNull { it.bn.equals(name.trim(), true) || it.en.equals(name.trim(), true) }?.shelf ?: BazarList.Shelf.OTHER
    }

    /** The last price paid for a product (or a thing with this name), for the guess. */
    suspend fun lastPrice(name: String, productId: String?): Long? {
        val prices = records.observeKind(RecordKind.PRICE).first()
        val p = productId?.let { pid -> prices.filter { it.parentId == pid } }?.maxByOrNull { it.startAt ?: it.createdAt }
            ?: prices.filter { it.title.equals(name, true) }.maxByOrNull { it.startAt ?: it.createdAt }
        return p?.amountMinor
    }

    /** Things bought before, by name → the times bought (for "you usually buy this by now"). */
    suspend fun boughtTimes(): Map<String, List<Long>> =
        records.observeKind(RecordKind.PRICE).first().filter { runCatching { it.typed<PriceData>().purchased }.getOrDefault(true) }
            .groupBy { it.title }.mapValues { (_, l) -> l.map { it.startAt ?: it.createdAt } }

    // ---------------------------------------------------------------- The list

    /** Adds a thing to the list (or raises its quantity when it is already there). Returns false when it was there. */
    suspend fun addToList(name: String, quantity: String, unit: String, categoryKey: String?, productId: String?, source: String = "", urgent: Boolean = false): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val existing = list.first().firstOrNull { it.name.equals(n, true) && it.data.tripId == null }
        if (existing != null) {
            records.save(existing.record.withData(ShoppingData.serializer(), existing.data.copy(quantity = BazarList.addQuantity(existing.data.quantity, quantity), urgent = existing.data.urgent || urgent)))
            return false
        }
        val product = productId?.let { records.get(it) } ?: products.first().firstOrNull { it.title.equals(n, true) }
        val shelf = shelfOf(n, product)
        records.save(
            Record("", RecordKind.SHOPPING, title = n).withData(
                ShoppingData.serializer(),
                ShoppingData(
                    productId = product?.id, quantity = quantity.ifBlank { "1" }, unit = unit.ifBlank { product?.let { runCatching { it.typed<ProductData>().countUnit }.getOrNull() }.orEmpty() },
                    categoryId = categoryKey ?: "sys:" + shelf.categoryKey, source = source, urgent = urgent,
                    expectedMinor = lastPrice(n, product?.id) ?: 0,
                ),
            ),
        )
        return true
    }

    suspend fun updateEntry(e: ListEntry, d: ShoppingData) { records.save(e.record.withData(ShoppingData.serializer(), d)) }

    suspend fun removeFromList(id: String) = records.moveToTrash(id)

    // ---------------------------------------------------------------- Trips

    /** A new trip, empty: things are taken from the list by choice (never all at once). */
    suspend fun newTrip(title: String, plannedAt: Long?, kind: String = "DAILY"): String {
        val r = Record("", RecordKind.KIT, status = KitTool.SHOP_SPEND.name, title = title.trim(), dueAt = plannedAt, currency = finance.catalog.first().baseCurrency)
        return save(r, BazarData(kind = kind))
    }

    /** Takes the chosen list entries into a trip; while there they do not show for another trip. */
    suspend fun takeFromList(tripId: String, entryIds: Collection<String>) {
        val r = records.get(tripId) ?: return
        val d = data(r)
        val entries = list.first().filter { it.id in entryIds && it.data.tripId == null }
        val now = clock.millis()
        val products = products.first()
        val items = entries.map { e ->
            val product = e.data.productId?.let { pid -> products.firstOrNull { it.id == pid } }
            records.save(e.record.withData(ShoppingData.serializer(), e.data.copy(tripId = tripId)))
            BazarItem(
                id = Ids.newId(now), name = e.name, quantity = e.data.quantity.ifBlank { "1" }, unit = e.data.unit,
                expectedMinor = e.data.expectedMinor.takeIf { it > 0 } ?: lastPrice(e.name, e.data.productId) ?: 0,
                categoryId = e.data.categoryId, productId = e.data.productId, shoppingId = e.id,
                medRecordId = e.data.medRecordId, medName = e.data.medName, shelf = shelfOf(e.name, product).key,
            )
        }
        save(r, d.copy(items = d.items + items, stage = if (d.stage == Bazar.PLAN && items.isNotEmpty()) Bazar.PLAN else d.stage))
    }

    /** A thing typed straight into a trip (not from the list). */
    suspend fun addToTrip(tripId: String, name: String, quantity: String, unit: String, expectedMinor: Long?, categoryKey: String?, productId: String?) {
        val r = records.get(tripId) ?: return
        val d = data(r)
        val n = name.trim()
        if (n.isEmpty()) return
        val product = productId?.let { records.get(it) } ?: products.first().firstOrNull { it.title.equals(n, true) }
        val shelf = shelfOf(n, product)
        val item = BazarItem(
            id = Ids.newId(clock.millis()), name = n, quantity = quantity.ifBlank { "1" },
            unit = unit.ifBlank { product?.let { runCatching { it.typed<ProductData>().countUnit }.getOrNull() }.orEmpty() },
            expectedMinor = expectedMinor?.takeIf { it > 0 } ?: lastPrice(n, product?.id) ?: 0,
            categoryId = categoryKey ?: "sys:" + shelf.categoryKey, productId = product?.id, shelf = shelf.key,
        )
        save(r, d.copy(items = d.items + item))
    }

    /** Takes a thing out of a trip; one from the list goes back to the list. */
    suspend fun removeFromTrip(tripId: String, itemId: String) {
        val r = records.get(tripId) ?: return
        val d = data(r)
        val i = d.items.firstOrNull { it.id == itemId } ?: return
        if (i.checkoutId != null) return
        releaseToList(i)
        save(r, d.copy(items = d.items.filter { it.id != itemId }))
    }

    private suspend fun releaseToList(i: BazarItem) {
        val sid = i.shoppingId ?: return
        val e = records.get(sid) ?: return
        val sd = runCatching { e.typed<ShoppingData>() }.getOrDefault(ShoppingData())
        records.save(e.withData(ShoppingData.serializer(), sd.copy(tripId = null)))
    }

    /**
     * Pays the things [itemIds] bought at one shop: one receipt with its own number. Records one expense per account
     * and category (each thing as a line), a due to the shop for the credit, the prices in the Price Book, medicine
     * stock, and takes them off the list. The trip stays open for the rest. Returns the receipt, or null when it
     * cannot be paid (nothing priced, paid more than bought, or credit without the shop).
     */
    suspend fun checkout(
        tripId: String,
        itemIds: Set<String>,
        shop: String,
        payments: List<BazarPayment>,
        creditPersonId: String?,
        creditDueAt: Long?,
        creditAccountId: String?,
    ): BazarCheckout? = db.withTransaction {
        val r = records.get(tripId) ?: return@withTransaction null
        val d = data(r)
        val ids = Bazar.withGroups(d, itemIds)
        val items = d.items.filter { it.id in ids && it.bought && it.checkoutId == null }
        val lots = Bazar.lots(items)
        val total = lots.sumOf { it.amountMinor }
        val paid = payments.sumOf { it.amountMinor }
        if (total <= 0 || paid > total) return@withTransaction null
        val credit = total - paid
        if (credit > 0 && creditPersonId == null) return@withTransaction null
        val cat = finance.catalog.first()
        val fallbackAccount = creditAccountId ?: payments.firstOrNull()?.accountId ?: cat.accounts.firstOrNull { !it.account.archived }?.account?.id ?: return@withTransaction null
        val now = clock.millis()
        val number = (d.checkouts.maxOfOrNull { it.number } ?: 0) + 1
        val title = r.title.ifBlank { shop }
        val label = listOf(title, shop.ifBlank { null }, "#$number").filterNotNull().joinToString(" · ")
        var dueId: String? = null
        if (credit > 0) {
            dueId = ledger.saveDue(
                Due(
                    id = "", personId = creditPersonId!!, businessUnitId = d.businessUnitId, direction = DueDirection.PAYABLE,
                    principalMinor = credit, currency = cat.accountById[fallbackAccount]?.currency ?: cat.baseCurrency, givenAt = now,
                    dueAt = creditDueAt, reason = "🛒 $label", note = lots.joinToString(", ") { it.name }.take(200),
                ),
                accountId = fallbackAccount,
            )
        }
        val ids2 = ArrayList<String>()
        val breakdown = ArrayList<BazarSpend>()
        Bazar.allocate(lots, payments, credit).forEach { c ->
            val account = c.accountId ?: fallbackAccount
            val currency = cat.accountById[account]?.currency ?: cat.baseCurrency
            val category = resolve(cat, c.categoryId)
            val txnId = Ids.newId(clock.millis())
            txns.save(
                Transaction(
                    id = txnId, type = TxnType.EXPENSE, amountMinor = c.totalMinor, currency = currency, occurredAt = now,
                    accountId = account, businessUnitId = d.businessUnitId, categoryId = category, personId = creditPersonId.takeIf { c.credit },
                    description = "🛒 $label · " + c.pieces.joinToString(", ") { it.lot.name }.take(160),
                    refDueId = if (c.credit) dueId else null,
                ),
            )
            salesDao.upsertLines(
                c.pieces.mapIndexed { i, p ->
                    TxnLineEntity(Ids.newId(now), PERSONAL_SPACE_ID, txnId, null, p.lot.name.take(120), 1000, "", p.amountMinor, 0, i, createdAt = now, updatedAt = now)
                },
            )
            ids2 += txnId
            breakdown += BazarSpend(c.accountId, category, c.totalMinor, c.credit)
        }
        runCatching {
            val single = items.filter { it.groupId == null && (it.actualMinor ?: 0) > 0 }
            if (single.isNotEmpty()) {
                priceBook.recordReceipt(
                    shop.ifBlank { title }, now,
                    single.map { PriceBookRepository.ReceiptLine(it.name, it.quantity.ifBlank { "1" }, priceUnit(it.unit), it.actualMinor ?: 0) },
                    cat.baseCurrency, ids2.firstOrNull(),
                )
            }
        }
        items.filter { it.medRecordId != null && it.medName != null }.forEach { i -> runCatching { log.refill(i.medRecordId!!, i.medName!!, Bazar.quantityOf(i.quantity)) } }
        // Bought: ticked off the list (kept, not sent to the Trash).
        items.mapNotNull { it.shoppingId }.forEach { sid ->
            runCatching {
                records.get(sid)?.let { e -> records.save(e.copy(doneAt = now).withData(ShoppingData.serializer(), runCatching { e.typed<ShoppingData>() }.getOrDefault(ShoppingData()).copy(checked = true, tripId = null)), keepVersion = false) }
            }
        }
        val co = BazarCheckout(
            id = Ids.newId(now), number = number, shop = shop.trim(), at = now, itemIds = items.map { it.id }, payments = payments,
            creditPersonId = creditPersonId.takeIf { credit > 0 }, creditMinor = credit, creditDueAt = creditDueAt, totalMinor = total,
            txnIds = ids2, dueId = dueId, breakdown = breakdown,
        )
        save(r, d.copy(stage = Bazar.SHOP, checkouts = d.checkouts + co, items = d.items.map { if (it.id in co.itemIds) it.copy(checkoutId = co.id) else it }))
        co
    }

    /**
     * Ends the trip. Things not bought go back to the list ([returnRest]) or are dropped. The trip keeps its receipts
     * and what it cost in all.
     */
    suspend fun finishTrip(tripId: String, returnRest: Boolean = true): Boolean {
        val r = records.get(tripId) ?: return false
        val d = data(r)
        if (d.stage == Bazar.DONE) return false
        val rest = d.items.filter { it.checkoutId == null }
        rest.forEach { i ->
            if (returnRest) {
                if (i.shoppingId != null) releaseToList(i) else addToList(i.name, i.quantity, i.unit, i.categoryId, i.productId)
            } else {
                i.shoppingId?.let { runCatching { records.moveToTrash(it) } }
            }
        }
        val total = Bazar.paidTotal(d)
        records.save(
            r.copy(doneAt = clock.millis(), amountMinor = total).withData(
                BazarData.serializer(),
                d.copy(stage = Bazar.DONE, items = d.items.filter { it.checkoutId != null }, breakdown = d.checkouts.flatMap { it.breakdown }, txnIds = d.checkouts.flatMap { it.txnIds }),
            ),
        )
        return true
    }

    /** A new trip with the same things as an earlier one (last prices as the guess), for the usual weekly bazar. */
    suspend fun repeatTrip(fromId: String, title: String): String? {
        val r = records.get(fromId) ?: return null
        val d = data(r)
        val now = clock.millis()
        val items = d.items.filter { it.groupId == null || it.actualMinor != 0L }.mapIndexed { k, i ->
            BazarItem(
                id = Ids.newId(now + k), name = i.name, quantity = i.quantity, unit = i.unit,
                expectedMinor = i.actualMinor?.takeIf { it > 0 } ?: i.expectedMinor, categoryId = i.categoryId, productId = i.productId, shelf = i.shelf,
            )
        }.distinctBy { it.name.lowercase() }
        val nr = Record("", RecordKind.KIT, status = KitTool.SHOP_SPEND.name, title = title.trim(), currency = r.currency ?: finance.catalog.first().baseCurrency)
        return save(nr, BazarData(kind = d.kind, shop = d.shop, budgetMinor = d.budgetMinor, businessUnitId = d.businessUnitId, items = items))
    }

    /** Deletes a trip; its things from the list go back to the list (receipts already recorded stay in Finance). */
    suspend fun deleteTrip(tripId: String) {
        val r = records.get(tripId) ?: return
        data(r).items.filter { it.checkoutId == null }.forEach { releaseToList(it) }
        records.moveToTrash(tripId)
    }

    /** The real category id for an item's "sys:<key>" or id; groceries when none fits. */
    fun resolve(cat: FinanceCatalog, idOrKey: String?): String? =
        cat.resolveCategory(idOrKey) ?: cat.resolveCategory(BazarList.GROCERIES_KEY)

    /** Every bazar expense → (trip title, shop, receipt number), for showing them as one stacked card in Transactions. */
    val txnGroups: Flow<Map<String, TxnGroup>> = trips.map { l ->
        val out = HashMap<String, TxnGroup>()
        l.forEach { r ->
            val d = data(r)
            d.checkouts.forEach { c -> c.txnIds.forEach { t -> out[t] = TxnGroup(r.id, c.id, r.title, c.shop, c.number, c.totalMinor) } }
            // Trips finished before receipts existed: one group for the whole trip.
            if (d.checkouts.isEmpty()) d.txnIds.forEach { t -> out[t] = TxnGroup(r.id, r.id, r.title, d.shop, 1, r.amountMinor ?: 0) }
        }
        out
    }

    data class TxnGroup(val tripId: String, val groupId: String, val trip: String, val shop: String, val number: Int, val totalMinor: Long)

    private fun priceUnit(u: String): String = when (u.trim().lowercase()) {
        "kg", "কেজি" -> "KG"
        "g", "gm", "গ্রাম" -> "G"
        "l", "litre", "liter", "লিটার" -> "L"
        "ml", "মিলি" -> "ML"
        "dozen", "ডজন" -> "DOZEN"
        else -> "PIECE"
    }

    /** Kept for older callers: everything still on the list as trip items (no longer used by new trips). */
    @Suppress("unused")
    suspend fun fromShoppingList(have: List<BazarItem>): List<BazarItem> = emptyList()
}
