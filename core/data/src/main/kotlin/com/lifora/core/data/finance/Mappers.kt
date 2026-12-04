package com.lifora.core.data.finance

import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.BusinessUnitEntity
import com.lifora.core.database.entity.CategoryEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.FxRateEntity
import com.lifora.core.database.entity.PersonEntity
import com.lifora.core.database.entity.TxnEntity
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DuePayment
import com.lifora.core.model.finance.FxRate
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.Item
import com.lifora.core.model.finance.PersonRole
import com.lifora.core.model.finance.TxnLine
import com.lifora.core.database.entity.ItemEntity
import com.lifora.core.database.entity.TxnLineEntity

private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

internal fun BusinessUnitEntity.toModel() = BusinessUnit(id, name, systemKey, color, icon, archived, sort)
internal fun AccountEntity.toModel() = Account(
    id, name, systemKey, enumOr(type, AccountType.OTHER), currency, openingBalanceMinor, defaultBusinessUnitId, archived, sort, note,
)
internal fun CategoryEntity.toModel() = Category(id, name, systemKey, enumOr(kind, CategoryKind.EXPENSE), parentId, icon, color, archived, sort)
internal fun PersonEntity.toModel() = Person(
    id, name, phone, relationship, note, address, altPhone,
    roles.split('|').filter { it.isNotEmpty() }.mapNotNull { r -> PersonRole.entries.firstOrNull { it.name == r } }.toSet(),
)
internal fun Set<PersonRole>.encode(): String = if (isEmpty()) "" else joinToString("|", "|", "|") { it.name }
internal fun ItemEntity.toModel() = Item(id, businessUnitId, name, unit, salePriceMinor, costPriceMinor, archived)
internal fun TxnLineEntity.toModel() = TxnLine(id, txnId, itemId, name, quantityMilli, unit, unitPriceMinor, unitCostMinor)
internal fun FxRateEntity.toModel() = FxRate(currency, ratePerUnitMicros, updatedAt)
internal fun TxnEntity.toModel() = Transaction(
    id = id, type = enumOr(type, TxnType.EXPENSE), amountMinor = amountMinor, currency = currency, occurredAt = occurredAt,
    accountId = accountId, toAccountId = toAccountId, toAmountMinor = toAmountMinor, businessUnitId = businessUnitId,
    toBusinessUnitId = toBusinessUnitId, categoryId = categoryId, personId = personId, description = description,
    dueId = dueId, duePaymentId = duePaymentId, createdAt = createdAt, updatedAt = updatedAt,
    docKind = docKind?.let { k -> DocKind.entries.firstOrNull { it.name == k } }, refDueId = refDueId,
)
internal fun DueEntity.toModel() = Due(
    id, personId, businessUnitId, enumOr(direction, DueDirection.RECEIVABLE), principalMinor, currency, givenAt, dueAt,
    reason, note, accountId, originTxnId,
)
internal fun DuePaymentEntity.toModel() = DuePayment(id, dueId, amountMinor, paidAt, accountId, txnId, note)
