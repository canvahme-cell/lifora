package com.lifora.core.model

/** Something captured quickly, waiting to be filed into the right section. */
data class InboxItem(
    val id: String,
    val text: String,
    val createdAt: Long,
    val updatedAt: Long,
)
