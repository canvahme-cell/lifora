package com.lifora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Quick-capture item waiting to be filed.
 *
 * Columns shared by every syncable table: id, space_id, created_at, updated_at, created_by,
 * deleted_at (trash), server_rev (sync cursor) and dirty (waiting to be pushed).
 */
@Entity(
    tableName = "inbox_item",
    indices = [Index("space_id"), Index("deleted_at"), Index("created_at")],
)
data class InboxItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "space_id") val spaceId: String,
    val text: String,
    val kind: String = KIND_TEXT,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_by") val createdBy: String? = null,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
) {
    companion object {
        const val KIND_TEXT = "text"
    }
}
