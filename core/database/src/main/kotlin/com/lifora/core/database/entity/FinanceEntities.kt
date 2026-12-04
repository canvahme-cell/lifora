package com.lifora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Every syncable table carries: id, space_id, created_at, updated_at, deleted_at (Trash), server_rev, dirty.

@Entity(tableName = "business_unit", indices = [Index("space_id")])
data class BusinessUnitEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val name: String?,
    @ColumnInfo(name = "system_key") val systemKey: String?,
    val color: Long,
    val icon: String,
    val archived: Boolean = false,
    val sort: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "account", indices = [Index("space_id")])
data class AccountEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val name: String?,
    @ColumnInfo(name = "system_key") val systemKey: String?,
    val type: String,
    val currency: String,
    @ColumnInfo(name = "opening_balance_minor") val openingBalanceMinor: Long,
    @ColumnInfo(name = "default_business_unit_id") val defaultBusinessUnitId: String?,
    val archived: Boolean = false,
    val sort: Int = 0,
    val note: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "category", indices = [Index("space_id"), Index("parent_id")])
data class CategoryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val name: String?,
    @ColumnInfo(name = "system_key") val systemKey: String?,
    val kind: String,
    @ColumnInfo(name = "parent_id") val parentId: String?,
    val icon: String,
    val color: Long,
    val archived: Boolean = false,
    val sort: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "person", indices = [Index("space_id"), Index("name")])
data class PersonEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val name: String,
    val phone: String = "",
    val relationship: String = "",
    val note: String = "",
    @ColumnInfo(defaultValue = "") val address: String = "",
    @ColumnInfo(name = "alt_phone", defaultValue = "") val altPhone: String = "",
    /** Roles as "|CUSTOMER|SUPPLIER|". */
    @ColumnInfo(defaultValue = "") val roles: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(
    tableName = "txn",
    indices = [
        Index("space_id"), Index("occurred_at"), Index("account_id"), Index("to_account_id"),
        Index("business_unit_id"), Index("category_id"), Index("person_id"), Index("due_id"), Index("deleted_at"),
    ],
)
data class TxnEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val type: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "to_account_id") val toAccountId: String?,
    @ColumnInfo(name = "to_amount_minor") val toAmountMinor: Long?,
    @ColumnInfo(name = "business_unit_id") val businessUnitId: String?,
    @ColumnInfo(name = "to_business_unit_id") val toBusinessUnitId: String?,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "person_id") val personId: String?,
    val description: String = "",
    @ColumnInfo(name = "due_id") val dueId: String?,
    @ColumnInfo(name = "due_payment_id") val duePaymentId: String?,
    @ColumnInfo(name = "doc_kind") val docKind: String? = null,
    @ColumnInfo(name = "ref_due_id") val refDueId: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "due", indices = [Index("space_id"), Index("person_id"), Index("business_unit_id"), Index("due_at")])
data class DueEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "person_id") val personId: String,
    @ColumnInfo(name = "business_unit_id") val businessUnitId: String?,
    val direction: String,
    @ColumnInfo(name = "principal_minor") val principalMinor: Long,
    val currency: String,
    @ColumnInfo(name = "given_at") val givenAt: Long,
    @ColumnInfo(name = "due_at") val dueAt: Long?,
    val reason: String = "",
    val note: String = "",
    @ColumnInfo(name = "account_id") val accountId: String?,
    @ColumnInfo(name = "origin_txn_id") val originTxnId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "due_payment", indices = [Index("space_id"), Index("due_id")])
data class DuePaymentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "due_id") val dueId: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "paid_at") val paidAt: Long,
    @ColumnInfo(name = "account_id") val accountId: String?,
    @ColumnInfo(name = "txn_id") val txnId: String?,
    val note: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "item", indices = [Index("space_id"), Index("business_unit_id")])
data class ItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "business_unit_id") val businessUnitId: String?,
    val name: String,
    val unit: String = "",
    @ColumnInfo(name = "sale_price_minor") val salePriceMinor: Long = 0,
    @ColumnInfo(name = "cost_price_minor") val costPriceMinor: Long = 0,
    val archived: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "txn_line", indices = [Index("space_id"), Index("txn_id"), Index("item_id")])
data class TxnLineEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "txn_id") val txnId: String,
    @ColumnInfo(name = "item_id") val itemId: String?,
    val name: String,
    @ColumnInfo(name = "quantity_milli") val quantityMilli: Long,
    val unit: String = "",
    @ColumnInfo(name = "unit_price_minor") val unitPriceMinor: Long,
    @ColumnInfo(name = "unit_cost_minor") val unitCostMinor: Long = 0,
    val sort: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

@Entity(tableName = "fx_rate", primaryKeys = ["space_id", "currency"])
data class FxRateEntity(
    @ColumnInfo(name = "space_id") val spaceId: String,
    val currency: String,
    @ColumnInfo(name = "rate_per_unit_micros") val ratePerUnitMicros: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** One encrypted vault item. Everything except the id and timestamps is inside [ciphertext]. */
@Entity(tableName = "secret_item", indices = [Index("space_id")])
data class SecretItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val ciphertext: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
) {
    override fun equals(other: Any?): Boolean = other is SecretItemEntity && other.id == id && other.updatedAt == updatedAt
    override fun hashCode(): Int = id.hashCode() * 31 + updatedAt.hashCode()
}

/** Vault activity: what happened to which item, never any secret content. */
@Entity(tableName = "secret_log", indices = [Index("at")])
data class SecretLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String?,
    val action: String,
    val at: Long,
)

/** A bill or income that comes back on a schedule (rent, salary, internet…). Marking it paid creates the transaction. */
@Entity(tableName = "recurring", indices = [Index("space_id"), Index("next_due_at")])
data class RecurringEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val name: String,
    val type: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    val currency: String,
    @ColumnInfo(name = "account_id") val accountId: String?,
    @ColumnInfo(name = "business_unit_id") val businessUnitId: String?,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "person_id") val personId: String?,
    val rule: String,
    @ColumnInfo(name = "interval_n") val intervalN: Int = 1,
    @ColumnInfo(name = "next_due_at") val nextDueAt: Long,
    @ColumnInfo(name = "end_at") val endAt: Long? = null,
    @ColumnInfo(name = "remind_days") val remindDays: Int = 1,
    @ColumnInfo(name = "auto_post") val autoPost: Boolean = false,
    val paused: Boolean = false,
    val note: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** Monthly spending limit for a category and/or business. */
@Entity(tableName = "budget", indices = [Index("space_id")])
data class BudgetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "business_unit_id") val businessUnitId: String?,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "alert_pct") val alertPct: Int = 80,
    /** yyyymm of the last alert, so each month warns once. */
    @ColumnInfo(name = "alerted_month") val alertedMonth: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
)

/** Every exchange rate you entered, so old reports can be understood. */
@Entity(tableName = "fx_history", indices = [Index("currency")])
data class FxHistoryEntity(
    @PrimaryKey val id: String,
    val currency: String,
    @ColumnInfo(name = "rate_per_unit_micros") val ratePerUnitMicros: Long,
    val at: Long,
)
