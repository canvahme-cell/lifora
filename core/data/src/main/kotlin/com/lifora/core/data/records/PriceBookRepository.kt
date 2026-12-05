package com.lifora.core.data.records

import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.finance.UnitPrice
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.LinkRef
import com.lifora.core.model.records.PriceData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import javax.inject.Singleton

data class PurchaseInput(
    val productId: String,
    val placeId: String?,
    val priceMinor: Long,
    val currency: String,
    val quantity: String,
    val unit: String,
    val at: Long,
    val purchased: Boolean,
    /** When set, an expense is recorded from this account at the same time. */
    val accountId: String?,
    val businessUnitId: String?,
    val categoryId: String?,
    val note: String,
)

/** Products, shops and the prices seen or paid there. A purchase also records the expense in one step. */
@Singleton
class PriceBookRepository @Inject constructor(
    private val records: RecordRepository,
    private val txns: TransactionRepository,
    private val links: LinkRepository,
) {
    suspend fun recordPrice(input: PurchaseInput): String {
        val unit = UnitPrice.Unit.entries.firstOrNull { it.name == input.unit } ?: UnitPrice.Unit.PIECE
        val qty = input.quantity.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE
        val perUnit = runCatching { UnitPrice.perBaseUnit(input.priceMinor, qty, unit) }.getOrNull()
        val product = records.get(input.productId)
        var txnId: String? = null
        if (input.purchased && input.accountId != null) {
            txnId = txns.save(
                Transaction(
                    id = "", type = TxnType.EXPENSE, amountMinor = input.priceMinor, currency = input.currency, occurredAt = input.at,
                    accountId = input.accountId, businessUnitId = input.businessUnitId, categoryId = input.categoryId,
                    description = listOfNotNull(product?.title, input.note.ifBlank { null }).joinToString(" · "),
                ),
            )
        }
        val data = PriceData(input.placeId, qty.toPlainString(), unit.name, perUnit, input.purchased, txnId)
        val id = records.save(
            Record(
                id = "", kind = RecordKind.PRICE, title = product?.title.orEmpty(), body = input.note, parentId = input.productId,
                startAt = input.at, amountMinor = input.priceMinor, currency = input.currency,
            ).withData(PriceData.serializer(), data),
        )
        if (txnId != null) links.link(LinkRef(EntityTypes.RECORD, id), LinkRef(EntityTypes.TXN, txnId))
        return id
    }

    /** One line of a scanned receipt. */
    data class ReceiptLine(val name: String, val quantity: String, val unit: String, val totalMinor: Long)

    /**
     * Adds what a scanned receipt shows to the Price Book (shop, products, prices), linked to the expense [txnId].
     * Products and the shop are matched by name and created when new.
     */
    suspend fun recordReceipt(shop: String, at: Long, lines: List<ReceiptLine>, currency: String, txnId: String?): Int {
        val places = records.observeKind(RecordKind.PLACE).first()
        val placeId = shop.trim().takeIf { it.isNotEmpty() }?.let { name ->
            places.firstOrNull { it.title.equals(name, ignoreCase = true) }?.id ?: records.save(Record(id = "", kind = RecordKind.PLACE, title = name))
        }
        val products = records.observeKind(RecordKind.PRODUCT).first().toMutableList()
        var n = 0
        lines.filter { it.name.isNotBlank() && it.totalMinor > 0 }.forEach { l ->
            val productId = products.firstOrNull { it.title.equals(l.name.trim(), ignoreCase = true) }?.id
                ?: records.save(Record(id = "", kind = RecordKind.PRODUCT, title = l.name.trim())).also { id -> products += Record(id = id, kind = RecordKind.PRODUCT, title = l.name.trim()) }
            val priceId = recordPrice(PurchaseInput(productId, placeId, l.totalMinor, currency, l.quantity, l.unit, at, true, null, null, null, ""))
            if (txnId != null) links.link(LinkRef(EntityTypes.RECORD, priceId), LinkRef(EntityTypes.TXN, txnId))
            n++
        }
        return n
    }
}
