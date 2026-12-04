package com.lifora.core.data.records

import com.lifora.core.database.entity.RecordEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind

internal fun encodeTags(tags: List<String>): String =
    tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().let { if (it.isEmpty()) "" else it.joinToString("|", "|", "|") }

internal fun decodeTags(s: String): List<String> = s.split('|').filter { it.isNotEmpty() }

internal fun RecordEntity.toModel() = Record(
    id = id, kind = RecordKind.entries.firstOrNull { it.name == kind } ?: RecordKind.NOTE, title = title, body = body,
    status = status, priority = priority, parentId = parentId, projectId = projectId, collectionId = collectionId,
    personId = personId, startAt = startAt, dueAt = dueAt, doneAt = doneAt, amountMinor = amountMinor, currency = currency,
    color = color, pinned = pinned, tags = decodeTags(tags), data = data, createdAt = createdAt, updatedAt = updatedAt,
)

internal fun Record.toEntity(now: Long, createdAt: Long) = RecordEntity(
    id = id, spaceId = PERSONAL_SPACE_ID, kind = kind.name, title = title.trim(), body = body, status = status,
    priority = priority, parentId = parentId, projectId = projectId, collectionId = collectionId, personId = personId,
    startAt = startAt, dueAt = dueAt, doneAt = doneAt, amountMinor = amountMinor, currency = currency, color = color,
    pinned = pinned, tags = encodeTags(tags), data = data, createdAt = createdAt, updatedAt = now,
)
