package com.lifora.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A space owns records and is the unit of sharing and permissions.
 * Every install starts with one personal space (see [PERSONAL_SPACE_ID]).
 */
@Entity(tableName = "space")
data class SpaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "is_personal") val isPersonal: Boolean,
    @ColumnInfo(name = "owner_id") val ownerId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "server_rev") val serverRev: Long = 0,
    val dirty: Boolean = true,
) {
    companion object {
        /** Fixed id of the local personal space; replaced by the server id when the user signs in. */
        const val PERSONAL_SPACE_ID = "00000000-0000-7000-8000-000000000001"
    }
}
