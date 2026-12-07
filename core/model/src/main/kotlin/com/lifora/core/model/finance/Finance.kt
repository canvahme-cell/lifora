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

    /** Balance correction upwards (counted cash was more than the app showed). Never income. */
    ADJUST_IN,

    /** Balance correction downwards. Never an expense. */
    ADJUST_OUT,
    ;

    val affectsProfit: Boolean get() = this == INCOME || this == EXPENSE
    val isTransfer: Boolean get() = this == TRANSFER || this == BUSINESS_TRANSFER
    val isLedger: Boolean get() = this == LOAN_GIVEN || this == LOAN_TAKEN || this == REPAYMENT_RECEIVED || this == REPAYMENT_PAID

    /** Money comes into [Transaction.accountId] for these types. */
    val isInflow: Boolean get() = this == INCOME || this == LOAN_TAKEN || this == REPAYMENT_RECEIVED || this == ADJUST_IN
    val isAdjustment: Boolean get() = this == ADJUST_IN || this == ADJUST_OUT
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

/** What a person is to you; a person can have several roles. */
enum class PersonRole { CUSTOMER, SUPPLIER, FAMILY, FRIEND, STAFF, DOCTOR, SHOP, OTHER }

data class Person(
    val id: String,
    val name: String,
    val phone: String = "",
    val relationship: String = "",
    val note: String = "",
    val address: String = "",
    val altPhone: String = "",
    val roles: Set<PersonRole> = emptySet(),
)

/** Sale or purchase document behind an income / expense transaction. */
enum class DocKind { SALE, PURCHASE }

/** Something a business sells or buys, with its usual prices. No stock is tracked. */
data class Item(
    val id: String,
    val businessUnitId: String?,
    val name: String,
    val unit: String = "",
    val salePriceMinor: Long = 0,
    val costPriceMinor: Long = 0,
    val archived: Boolean = false,
)

/** One line of a sale or purchase. Quantity is in thousandths (1.5 kg = 1500). */
data class TxnLine(
    val id: String,
    val txnId: String,
    val itemId: String?,
    val name: String,
    val quantityMilli: Long,
    val unit: String,
    val unitPriceMinor: Long,
    val unitCostMinor: Long = 0,
) {
    val totalMinor: Long get() = Math.multiplyExact(unitPriceMinor, quantityMilli) / 1000
    val costMinor: Long get() = Math.multiplyExact(unitCostMinor, quantityMilli) / 1000
}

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
    /** Set when this income / expense is a sale or purchase with item lines. */
    val docKind: DocKind? = null,
    /** For a sale / purchase partly on credit: the due holding the unpaid part. */
    val refDueId: String? = null,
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

enum class RepeatRule { DAILY, WEEKLY, MONTHLY, YEARLY }

/** A bill or income that repeats. [type] is EXPENSE or INCOME. */
data class Recurring(
    val id: String,
    val name: String,
    val type: TxnType = TxnType.EXPENSE,
    val amountMinor: Long,
    val currency: String,
    val accountId: String? = null,
    val businessUnitId: String? = null,
    val categoryId: String? = null,
    val personId: String? = null,
    val rule: RepeatRule = RepeatRule.MONTHLY,
    val intervalN: Int = 1,
    val nextDueAt: Long,
    val endAt: Long? = null,
    val remindDays: Int = 1,
    val autoPost: Boolean = false,
    val paused: Boolean = false,
    val note: String = "",
)

data class Budget(
    val id: String,
    val categoryId: String?,
    val businessUnitId: String?,
    val amountMinor: Long,
    val alertPct: Int = 80,
)

data class FxHistory(val currency: String, val ratePerUnitMicros: Long, val at: Long)

object Schedules {
    /** The next date after [fromMillis] for a rule, keeping the day of month where possible (31st → last day). */
    fun next(fromMillis: Long, rule: RepeatRule, interval: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
        val n = interval.coerceAtLeast(1).toLong()
        val dt = java.time.Instant.ofEpochMilli(fromMillis).atZone(zone)
        val next = when (rule) {
            RepeatRule.DAILY -> dt.plusDays(n)
            RepeatRule.WEEKLY -> dt.plusWeeks(n)
            RepeatRule.MONTHLY -> dt.plusMonths(n)
            RepeatRule.YEARLY -> dt.plusYears(n)
        }
        return next.toInstant().toEpochMilli()
    }
}

/** Money lent, borrowed or paid back: it belongs to Dues, not to everyday income and spending. */
val TxnType.isDueMove: Boolean
    get() = this == TxnType.LOAN_GIVEN || this == TxnType.LOAN_TAKEN || this == TxnType.REPAYMENT_RECEIVED || this == TxnType.REPAYMENT_PAID

/** One thing that happened to a recurring bill, kept as an ACTIVITY record tagged [BillEvents.TAG]. */
@kotlinx.serialization.Serializable
data class BillEventData(
    val recurringId: String = "",
    /** PAID, POSTPONED or SKIPPED. */
    val event: String = "",
    val amountMinor: Long = 0,
    val currency: String = "",
    /** The bill's date before and after (postponed / moved on). */
    val fromAt: Long = 0,
    val toAt: Long = 0,
    val txnId: String? = null,
)

object BillEvents {
    const val TAG = "bill"
    const val PAID = "PAID"
    const val POSTPONED = "POSTPONED"
    const val SKIPPED = "SKIPPED"

    /** The new date when a bill is put off by [days], or to the last day of its month when [days] is null. */
    fun postpone(fromAt: Long, days: Int?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
        val d = java.time.Instant.ofEpochMilli(fromAt).atZone(zone)
        val n = if (days != null) d.plusDays(days.toLong()) else d.with(java.time.temporal.TemporalAdjusters.lastDayOfMonth())
        return n.toInstant().toEpochMilli()
    }
}
