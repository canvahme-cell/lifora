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
}
