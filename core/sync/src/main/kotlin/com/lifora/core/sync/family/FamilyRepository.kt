package com.lifora.core.sync.family

import android.content.Context
import com.lifora.core.model.finance.Settle
import com.lifora.core.model.finance.SharedExpense
import com.lifora.core.model.finance.Transfer
import com.lifora.core.security.FileCipher
import com.lifora.core.sync.SyncRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A shared book this phone belongs to. The secret is kept only on the phone (encrypted). */
@Serializable
data class FamilyBook(val id: String, val name: String, val secret: String, val myName: String, val lastRev: Long = 0)

@Serializable
private data class EntryPlain(
    val paidBy: String, val amount: Long, val note: String, val at: Long, val among: List<String> = emptyList(), val shares: Map<String, Long> = emptyMap(),
    /** "" = an expense; "shop" = a shopping-list item (note = the item, paidBy = who added it). */
    val kind: String = "", val checked: Boolean = false,
)

@Serializable
private data class CachedEntry(val id: String, val paidBy: String, val amount: Long, val note: String, val at: Long, val among: List<String>, val updatedAt: Long, val deleted: Boolean, val pending: Boolean = false, val shares: Map<String, Long> = emptyMap(), val kind: String = "", val checked: Boolean = false)

@Serializable
private data class BookCache(val members: List<String> = emptyList(), val entries: List<CachedEntry> = emptyList())

/** What a book screen shows: members, expenses, each member's balance and the payments that settle it. */
data class BookState(val book: FamilyBook, val members: List<String>, val entries: List<SharedExpense>, val balances: Map<String, Long>, val transfers: List<Transfer>, val pending: Int, val shopping: List<ShopItem> = emptyList())

/** One thing on the book's shared shopping list. */
data class ShopItem(val id: String, val name: String, val addedBy: String, val checked: Boolean, val at: Long)

class FamilyException(val kind: Kind) : Exception(kind.name) {
    enum class Kind { SIGNED_OUT, BAD_INVITE, NOT_ALLOWED, NETWORK }
}

/**
 * Family books: an expense book shared by a few people through Lifora's sync account. Entries and member names are
 * encrypted on the phone with the book key from the invite; the server stores only ciphertext. Works offline:
 * changes wait on the phone and go up on the next refresh.
 */
@Singleton
class FamilyRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cipher: FileCipher,
    private val sync: SyncRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.filesDir, "family").apply { mkdirs() }
    private val lock = Mutex()
    private val _books = MutableStateFlow(loadBooks())
    val books: StateFlow<List<FamilyBook>> = _books.asStateFlow()
    private val states = HashMap<String, MutableStateFlow<BookState?>>()

    private fun read(name: String): String? = File(dir, name).takeIf { it.exists() }?.let { f -> runCatching { String(cipher.decrypt(f.readBytes(), "family:$name")) }.getOrNull() }
    private fun write(name: String, text: String) = File(dir, name).writeBytes(cipher.encrypt(text.toByteArray(), "family:$name"))

    private fun loadBooks(): List<FamilyBook> = read("books")?.let { runCatching { json.decodeFromString<List<FamilyBook>>(it) }.getOrNull() }.orEmpty()
    private fun saveBooks(l: List<FamilyBook>) { write("books", json.encodeToString(l)); _books.value = l }
    private fun cache(id: String): BookCache = read("book-$id")?.let { runCatching { json.decodeFromString<BookCache>(it) }.getOrNull() } ?: BookCache()
    private fun saveCache(id: String, c: BookCache) = write("book-$id", json.encodeToString(c))

    private fun secretOf(b: FamilyBook) = Base64.getUrlDecoder().decode(b.secret)
    private fun keyOf(b: FamilyBook) = FamilyCrypto.key(secretOf(b))

    fun state(bookId: String): StateFlow<BookState?> = states.getOrPut(bookId) { MutableStateFlow(null) }.also { publish(bookId) }

    private fun publish(bookId: String) {
        val b = _books.value.firstOrNull { it.id == bookId } ?: return
        val c = cache(bookId)
        val members = (c.members + b.myName).distinct()
        val live = c.entries.filter { !it.deleted }
        val entries = live.filter { it.kind != "shop" }.sortedByDescending { it.at }.map { SharedExpense(it.id, it.paidBy, it.amount, it.note, it.at, it.among, shares = it.shares) }
        val shop = live.filter { it.kind == "shop" }.sortedWith(compareBy<CachedEntry> { it.checked }.thenByDescending { it.at }).map { ShopItem(it.id, it.note, it.paidBy, it.checked, it.at) }
        val bal = Settle.balances(members, entries)
        states.getOrPut(bookId) { MutableStateFlow(null) }.value = BookState(b, members, entries, bal, Settle.transfers(bal), c.entries.count { it.pending }, shop)
    }

    /** Makes a new book; returns its invite (for the QR code). */
    suspend fun create(name: String, myName: String): String = lock.withLock {
        val secret = FamilyCrypto.newSecret()
        val id = UUID.randomUUID().toString()
        val key = FamilyCrypto.key(secret)
        sync.withSession { api, s -> api.createBook(s, id, FamilyCrypto.sha256Hex(FamilyCrypto.joinToken(secret)), FamilyCrypto.seal(key, myName)) }
            ?: throw FamilyException(FamilyException.Kind.SIGNED_OUT)
        saveBooks(_books.value + FamilyBook(id, name.trim(), Base64.getUrlEncoder().withoutPadding().encodeToString(secret), myName.trim()))
        FamilyCrypto.invite(id, secret, name.trim())
    }

    /** Joins a book from an invite (scanned or pasted). */
    suspend fun join(invite: String, myName: String): FamilyBook = lock.withLock {
        val inv = FamilyCrypto.parseInvite(invite) ?: throw FamilyException(FamilyException.Kind.BAD_INVITE)
        val ok = sync.withSession { api, s -> api.joinBook(s, inv.bookId, FamilyCrypto.joinToken(inv.secret), FamilyCrypto.seal(FamilyCrypto.key(inv.secret), myName.trim())) }
            ?: throw FamilyException(FamilyException.Kind.SIGNED_OUT)
        if (!ok) throw FamilyException(FamilyException.Kind.BAD_INVITE)
        val book = FamilyBook(inv.bookId, inv.name, Base64.getUrlEncoder().withoutPadding().encodeToString(inv.secret), myName.trim())
        saveBooks(_books.value.filter { it.id != book.id } + book)
        book
    }

    fun invite(bookId: String): String? = _books.value.firstOrNull { it.id == bookId }?.let { FamilyCrypto.invite(it.id, secretOf(it), it.name) }

    /** Adds (or changes) an expense on the phone and sends it when possible. */
    suspend fun save(bookId: String, e: SharedExpense) {
        lock.withLock {
            val c = cache(bookId)
            val now = System.currentTimeMillis()
            val ce = CachedEntry(e.id.ifEmpty { UUID.randomUUID().toString() }, e.paidBy, e.amountMinor, e.note, e.at, e.among, now, e.deleted, pending = true, shares = e.shares)
            saveCache(bookId, c.copy(entries = c.entries.filter { it.id != ce.id } + ce))
            publish(bookId)
        }
        runCatching { refresh(bookId) }
    }

    suspend fun delete(bookId: String, e: SharedExpense) = save(bookId, e.copy(deleted = true))

    /** Adds, ticks or removes an item on the shared shopping list (encrypted like expenses). */
    suspend fun saveShop(bookId: String, item: ShopItem, deleted: Boolean = false) {
        lock.withLock {
            val b = _books.value.firstOrNull { it.id == bookId } ?: return@withLock
            val c = cache(bookId)
            val ce = CachedEntry(
                item.id.ifEmpty { UUID.randomUUID().toString() }, item.addedBy.ifEmpty { b.myName }, 0, item.name.trim().take(120), item.at, emptyList(),
                System.currentTimeMillis(), deleted, pending = true, kind = "shop", checked = item.checked,
            )
            saveCache(bookId, c.copy(entries = c.entries.filter { it.id != ce.id } + ce))
            publish(bookId)
        }
        runCatching { refresh(bookId) }
    }

    /** Sends waiting changes, then fetches members and new entries. */
    suspend fun refresh(bookId: String): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val b = _books.value.firstOrNull { it.id == bookId } ?: return@withLock
            val key = keyOf(b)
            var c = cache(bookId)
            val pending = c.entries.filter { it.pending }
            val result = try {
                sync.withSession { api, s ->
                    if (pending.isNotEmpty()) {
                        api.pushBookEntries(s, bookId, pending.map { p ->
                            Triple(p.id, FamilyCrypto.seal(key, json.encodeToString(EntryPlain(p.paidBy, p.amount, p.note, p.at, p.among, p.shares, p.kind, p.checked))), p.updatedAt to p.deleted)
                        })
                    }
                    val members = api.bookMembers(s, bookId).mapNotNull { (_, enc) -> FamilyCrypto.open(key, enc) }
                    members to api.bookEntries(s, bookId, b.lastRev)
                }
            } catch (e: com.lifora.core.sync.SyncException) {
                throw FamilyException(if (e.kind == com.lifora.core.sync.SyncException.Kind.NETWORK) FamilyException.Kind.NETWORK else FamilyException.Kind.NOT_ALLOWED)
            } ?: throw FamilyException(FamilyException.Kind.SIGNED_OUT)
            val (members, rows) = result
            val sentIds = pending.map { it.id }.toSet()
            var entries = c.entries.map { if (it.id in sentIds) it.copy(pending = false) else it }
            rows.forEach { r ->
                val plain = (r.data?.get("payload") as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { FamilyCrypto.open(key, it) } ?: return@forEach
                val p = runCatching { json.decodeFromString<EntryPlain>(plain) }.getOrNull() ?: return@forEach
                val local = entries.firstOrNull { it.id == r.pk }
                if (local == null || (!local.pending && r.updatedAt >= local.updatedAt)) {
                    entries = entries.filter { it.id != r.pk } + CachedEntry(r.pk, p.paidBy, p.amount, p.note, p.at, p.among, r.updatedAt, r.deleted, shares = p.shares, kind = p.kind, checked = p.checked)
                }
            }
            c = BookCache(members.distinct(), entries)
            saveCache(bookId, c)
            val rev = rows.maxOfOrNull { it.rev } ?: b.lastRev
            if (rev != b.lastRev) saveBooks(_books.value.map { if (it.id == bookId) it.copy(lastRev = rev) else it })
            publish(bookId)
        }
    }

    /** Removes the book from this phone (others keep it). */
    suspend fun forget(bookId: String) = lock.withLock {
        saveBooks(_books.value.filter { it.id != bookId })
        File(dir, "book-$bookId").delete()
        states.remove(bookId)
    }
}
