package com.lifora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One copied text in the clipboard history. Kept only on this phone (not synced); the database is encrypted. [hash]
 * is the SHA-256 of the trimmed text, so the same copy is one row that moves up.
 */
@Entity(tableName = "clip_item", indices = [Index("pinned", "created_at"), Index(value = ["hash"], unique = true), Index("last_used_at")])
data class ClipItemEntity(
    @PrimaryKey val id: String,
    val text: String,
    /** TEXT, LINK, PHONE, EMAIL, OTP, AMOUNT, CODE or ADDRESS. */
    @ColumnInfo(defaultValue = "TEXT") val kind: String = "TEXT",
    val hash: String,
    /** in_app, focus, tile, notif, share or select. */
    @ColumnInfo(defaultValue = "") val source: String = "",
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    /** A name for a pinned clip ("Home address"). */
    @ColumnInfo(defaultValue = "") val label: String = "",
    @ColumnInfo(name = "sort_order", defaultValue = "0") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_used_at") val lastUsedAt: Long,
    @ColumnInfo(name = "use_count", defaultValue = "1") val useCount: Int = 1,
    /** When it is removed by itself (OTPs); null = by the keep-for setting. */
    @ColumnInfo(name = "expires_at") val expiresAt: Long? = null,
)
