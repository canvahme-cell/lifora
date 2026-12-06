package com.lifora.core.data.records

import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.RecordDao
import com.lifora.core.database.dao.SearchDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.SearchHit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class Described(
    val type: String,
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String?,
    val amountMinor: Long?,
    val currency: String?,
)

/** One search over everything: records, transactions, dues, people and the Inbox. */
@Singleton
class SearchRepository @Inject constructor(
    private val dao: SearchDao,
    private val indexer: SearchIndexer,
    private val records: RecordRepository,
    private val recordDao: RecordDao,
    private val financeDao: FinanceDao,
    private val txnDao: TxnDao,
    private val dueDao: DueDao,
    private val inboxDao: InboxDao,
    private val attachmentDao: com.lifora.core.database.dao.AttachmentDao? = null,
) {
    private val lock = Mutex()

    /**
     * Every word must appear somewhere (in any order). Deleted things are left out. Exact matches come first, then
     * matches by meaning (same word in Bangla / English / Banglish, e.g. ডাক্তার → hospital, ওষুধ), then small
     * spelling slips. All on the phone.
     */
    suspend fun search(query: String, limit: Int = 200): List<SearchHit> {
        val words = indexer.normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val exact = find(words.map { listOf(it) }, limit)
        if (exact.size >= limit) return exact
        val related = find(words.map { com.lifora.core.model.records.Concepts.expand(it) }, limit)
        var all = (exact + related).distinctBy { it.entityType to it.entityId }
        if (all.isEmpty()) all = find(words.map { listOf(it) + com.lifora.core.model.records.Concepts.loose(it) }, limit)
        return all.take(limit)
    }

    /** [options]: for each query word, the words that may stand for it. */
    private suspend fun find(options: List<List<String>>, limit: Int): List<SearchHit> {
        val anchor = options.maxBy { o -> o.first().length }
        val rows = anchor.flatMap { dao.search(it, limit * 2) }.distinctBy { it.entityType to it.entityId }
            .filter { e -> options.all { o -> o.any { e.text.contains(it) } } }
        val first = anchor.first()
        // Text read from photos is stored as "ownerId#attachmentId": a hit opens the item the photo belongs to.
        return rows.filter { isActive(it.entityType, it.entityId.substringBefore('#')) }.map {
            val hit = anchor.firstOrNull { w -> it.text.contains(w) } ?: first
            val idx = it.text.indexOf(hit).coerceAtLeast(0)
            val snippet = it.text.substring((idx - 30).coerceAtLeast(0), (idx + 70).coerceAtMost(it.text.length)).replace("\u0001", "·")
            SearchHit(it.entityType, it.entityId.substringBefore('#'), it.kind, it.title, snippet, it.updatedAt)
        }.distinctBy { it.entityType to it.entityId }.take(limit)
    }

    private suspend fun isActive(type: String, id: String): Boolean = when (type) {
        EntityTypes.RECORD -> recordDao.get(id)?.deletedAt == null && recordDao.get(id) != null
        EntityTypes.TXN -> txnDao.get(id)?.let { it.deletedAt == null } ?: false
        EntityTypes.PERSON -> financeDao.getPerson(id)?.let { it.deletedAt == null } ?: false
        EntityTypes.DUE -> dueDao.get(id)?.let { it.deletedAt == null } ?: false
        EntityTypes.INBOX -> inboxDao.get(id)?.let { it.deletedAt == null } ?: false
        else -> true
    }

    /** Title and details for showing a linked item, or null when it no longer exists. */
    suspend fun describe(type: String, id: String): Described? = when (type) {
        EntityTypes.RECORD -> recordDao.get(id)?.takeIf { it.deletedAt == null }?.let { Described(type, id, it.kind, it.title, null, it.amountMinor, it.currency) }
        EntityTypes.TXN -> txnDao.get(id)?.takeIf { it.deletedAt == null }?.let { t ->
            val cat = t.categoryId?.let { cid -> financeDao.allCategories().firstOrNull { it.id == cid } }
            Described(type, id, t.type, t.description.ifBlank { cat?.name ?: cat?.systemKey ?: t.type }, null, t.amountMinor, t.currency)
        }
        EntityTypes.PERSON -> financeDao.getPerson(id)?.takeIf { it.deletedAt == null }?.let { Described(type, id, "PERSON", it.name, it.phone.ifBlank { null }, null, null) }
        EntityTypes.DUE -> dueDao.get(id)?.takeIf { it.deletedAt == null }?.let { d ->
            Described(type, id, d.direction, financeDao.getPerson(d.personId)?.name ?: "?", d.reason.ifBlank { null }, d.principalMinor, d.currency)
        }
        EntityTypes.INBOX -> inboxDao.get(id)?.takeIf { it.deletedAt == null }?.let { Described(type, id, "INBOX", it.text.take(80), null, null, null) }
        else -> null
    }

    /** Builds the index once for data saved before search existed (and after a restore). */
    suspend fun rebuildIfEmpty() = lock.withLock {
        if (dao.count() > 0) return@withLock
        rebuild()
    }

    /** Makes the text found in a photo searchable under the item it is attached to. */
    suspend fun indexAttachment(a: com.lifora.core.database.entity.AttachmentEntity) {
        if (a.ocrText.isBlank() || a.deletedAt != null) return
        val owner = describe(a.ownerType, a.ownerId)
        indexer.put(a.ownerType, "${a.ownerId}#${a.id}", owner?.kind ?: a.ownerType, owner?.title ?: a.name, a.name, a.ocrText, updatedAt = a.createdAt)
    }

    suspend fun rebuild() {
        dao.clear()
        attachmentDao?.withText()?.forEach { runCatching { indexAttachment(it) } }
        records.reindexAll()
        val people = financeDao.allPeople().associateBy { it.id }
        val cats = financeDao.allCategories().associateBy { it.id }
        people.values.forEach { indexPerson(it.id, it.name, it.phone + " " + it.altPhone, it.relationship, it.note, it.address, it.updatedAt) }
        txnDao.allActive().forEach { t ->
            val c = t.categoryId?.let { cats[it] }
            indexTxn(t.id, t.type, t.amountMinor, t.description, t.personId?.let { people[it]?.name }, c?.name ?: c?.systemKey, t.updatedAt)
        }
        dueDao.allActive().forEach { d -> indexDue(d.id, d.direction, d.principalMinor, d.reason, d.note, people[d.personId]?.name, d.updatedAt) }
        inboxDao.allActive().forEach { indexer.put(EntityTypes.INBOX, it.id, "INBOX", it.text.take(80), it.text, updatedAt = it.updatedAt) }
    }

    /** Re-indexes one finance or Inbox item after it was saved. */
    suspend fun refresh(type: String, id: String) {
        when (type) {
            EntityTypes.PERSON -> financeDao.getPerson(id)?.let { indexPerson(it.id, it.name, it.phone + " " + it.altPhone, it.relationship, it.note, it.address, it.updatedAt) }
            EntityTypes.TXN -> txnDao.get(id)?.let { t ->
                val person = t.personId?.let { financeDao.getPerson(it)?.name }
                val cat = t.categoryId?.let { cid -> financeDao.allCategories().firstOrNull { it.id == cid } }
                indexTxn(t.id, t.type, t.amountMinor, t.description, person, cat?.name ?: cat?.systemKey, t.updatedAt)
            }
            EntityTypes.DUE -> dueDao.get(id)?.let { d -> indexDue(d.id, d.direction, d.principalMinor, d.reason, d.note, financeDao.getPerson(d.personId)?.name, d.updatedAt) }
            EntityTypes.INBOX -> inboxDao.get(id)?.let { indexInbox(it.id, it.text, it.updatedAt) }
        }
    }

    suspend fun indexPerson(id: String, name: String, phone: String, relation: String, note: String, address: String, at: Long) =
        indexer.put(EntityTypes.PERSON, id, "PERSON", name, phone, relation, note, address, updatedAt = at)

    suspend fun indexTxn(id: String, type: String, amountMinor: Long, description: String, person: String?, category: String?, at: Long) =
        indexer.put(EntityTypes.TXN, id, type, description.ifBlank { category ?: type }, description, person, category, (amountMinor / 100).toString(), updatedAt = at)

    suspend fun indexDue(id: String, direction: String, amountMinor: Long, reason: String, note: String, person: String?, at: Long) =
        indexer.put(EntityTypes.DUE, id, direction, listOfNotNull(person, reason.ifBlank { null }).joinToString(" · "), reason, note, person, (amountMinor / 100).toString(), updatedAt = at)

    suspend fun indexInbox(id: String, text: String, at: Long) = indexer.put(EntityTypes.INBOX, id, "INBOX", text.take(80), text, updatedAt = at)
}
