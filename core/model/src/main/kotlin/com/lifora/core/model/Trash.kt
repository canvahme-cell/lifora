package com.lifora.core.model

/** A soft-deleted record shown in Trash. */
data class TrashedItem(
    val entityType: String,
    val id: String,
    val title: String,
    val deletedAt: Long,
)

object TrashPolicy {
    const val RETENTION_DAYS = 30
    const val RETENTION_MILLIS: Long = RETENTION_DAYS * 24L * 60 * 60 * 1000

    fun purgeCutoff(nowMillis: Long): Long = nowMillis - RETENTION_MILLIS

    fun daysLeft(deletedAt: Long, nowMillis: Long): Int {
        val remaining = deletedAt + RETENTION_MILLIS - nowMillis
        if (remaining <= 0) return 0
        return ((remaining + 86_399_999L) / 86_400_000L).toInt()
    }
}
