package com.lifora.core.model.finance

/** Kinds of money movement. Only INCOME and EXPENSE count towards profit. */
enum class TxnType {
    INCOME,
    EXPENSE,

    /** Between two of your accounts (e.g. bKash → bank). */
    TRANSFER,

    /** Between business units, e.g. owner taking money from the Fish business for personal use. */
    BUSINESS_TRANSFER,

    /** You lent money (creates a receivable). */
    LOAN_GIVEN,

    /** You borrowed money (creates a payable). */
    LOAN_TAKEN,

    /** Someone paid back what they owed you. */
    REPAYMENT_RECEIVED,

    /** You paid back what you owed. */
    REPAYMENT_PAID,
    ;

    val affectsProfit: Boolean get() = this == INCOME || this == EXPENSE
    val isTransfer: Boolean get() = this == TRANSFER || this == BUSINESS_TRANSFER
    val isLedger: Boolean get() = this == LOAN_GIVEN || this == LOAN_TAKEN || this == REPAYMENT_RECEIVED || this == REPAYMENT_PAID

    /** Money comes into [Transaction.accountId] for these types. */
    val isInflow: Boolean get() = this == INCOME || this == LOAN_TAKEN || this == REPAYMENT_RECEIVED
}

enum class AccountType { CASH, BKASH, NAGAD, ROCKET, BANK, CARD, OTHER }

enum class CategoryKind { INCOME, EXPENSE }

enum class DueDirection {
    /** They owe me. */
    RECEIVABLE,

    /** I owe them. */
    PAYABLE,
}

data class BusinessUnit(
    val id: String,
    /** User-chosen name; null for the built-in Personal unit until renamed. */
    val name: String?,
    val systemKey: String?,
    val color: Long,
    val icon: String,
    val archived: Boolean = false,
    val sort: Int = 0,
)

data class Account(
    val id: String,
    val name: String?,
    val systemKey: String?,
    val type: AccountType,
    val currency: String,
    val openingBalanceMinor: Long,
    val defaultBusinessUnitId: String? = null,
    val archived: Boolean = false,
    val sort: Int = 0,
    val note: String = "",
)

data class Category(
    val id: String,
    val name: String?,
    val systemKey: String?,
    val kind: CategoryKind,
    val parentId: String?,
    val icon: String,
    val color: Long,
    val archived: Boolean = false,
    val sort: Int = 0,
)

data class Person(
    val id: String,
    val name: String,
    val phone: String = "",
    val relationship: String = "",
    val note: String = "",
    val address: String = "",
)

data class Transaction(
    val id: String,
    val type: TxnType,
    /** In the currency of [accountId]. Always positive. */
    val amountMinor: Long,
    val currency: String,
    val occurredAt: Long,
    val accountId: String,
    /** Destination for transfers. For BUSINESS_TRANSFER it may equal [accountId]. */
    val toAccountId: String? = null,
    /** Amount arriving in [toAccountId] when its currency differs; null means same as [amountMinor]. */
    val toAmountMinor: Long? = null,
    val businessUnitId: String? = null,
    val toBusinessUnitId: String? = null,
    val categoryId: String? = null,
    val personId: String? = null,
    val description: String = "",
    val dueId: String? = null,
    val duePaymentId: String? = null,
    val createdAt: Long = occurredAt,
    val updatedAt: Long = occurredAt,
)

data class Due(
    val id: String,
    val personId: String,
    val businessUnitId: String?,
    val direction: DueDirection,
    val principalMinor: Long,
    val currency: String,
    val givenAt: Long,
    val dueAt: Long?,
    val reason: String = "",
    val note: String = "",
    val accountId: String? = null,
    val originTxnId: String? = null,
)

data class DuePayment(
    val id: String,
    val dueId: String,
    val amountMinor: Long,
    val paidAt: Long,
    val accountId: String?,
    val txnId: String?,
    val note: String = "",
)

/** Exchange rate entered by the user: how many base-currency units one unit of [currency] is worth, ×1,000,000. */
data class FxRate(val currency: String, val ratePerUnitMicros: Long, val updatedAt: Long)
