package com.lifora.core.data.smart

import android.content.Context
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.smart.SmartBrain
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.security.FileCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Where the brain's memory lives. */
interface BrainStorage {
    fun read(): String?
    fun write(text: String)
}

/** Encrypted with the phone's file key, inside the app's private files (kept in full backups, never synced). */
@Singleton
class EncryptedBrainStorage @Inject constructor(@ApplicationContext private val context: Context, private val cipher: FileCipher) : BrainStorage {
    private val file get() = File(context.filesDir, "smart/brain.bin")
    override fun read(): String? = runCatching { String(cipher.decrypt(file.readBytes(), "smart_brain")) }.getOrNull()
    override fun write(text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "brain.tmp")
        tmp.writeBytes(cipher.encrypt(text.toByteArray(), "smart_brain"))
        tmp.renameTo(file)
    }
}

@dagger.Module
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
abstract class SmartModule {
    @dagger.Binds
    abstract fun storage(impl: EncryptedBrainStorage): BrainStorage
}

/** What happened when the user accepted a proposal. */
enum class AcceptResult { SAVED, NEEDS_EDITOR }

/**
 * The Inbox's on-phone brain: reads each captured note, proposes where it belongs, and learns from what the user accepts
 * or corrects. Its memory is encrypted on this phone, kept in full backups, and never synced or sent anywhere.
 */
@Singleton
class SmartInboxRepository @Inject constructor(
    private val storage: BrainStorage,
    private val records: RecordRepository,
    private val txns: TransactionRepository,
    private val finance: FinanceRepository,
    private val inbox: InboxRepository,
) {
    private val lock = Mutex()
    private var brain: SmartBrain? = null

    private suspend fun brain(): SmartBrain = lock.withLock {
        brain ?: withContext(Dispatchers.IO) {
            val loaded = storage.read()?.let { SmartBrain.decode(it) } ?: SmartBrain()
            if (!loaded.state.seeded) seed(loaded)
            loaded.also { brain = it }
        }
    }

    /** First run: the built-in examples plus what the user already filed in Lifora. */
    private suspend fun seed(b: SmartBrain) {
        b.seedStarter()
        runCatching {
            listOf(RecordKind.TASK to SmartKind.TASK, RecordKind.NOTE to SmartKind.NOTE, RecordKind.IDEA to SmartKind.IDEA).forEach { (rk, sk) ->
                records.observeKind(rk).first().takeLast(300).forEach { r -> if (r.title.isNotBlank()) b.learn(r.title, sk) }
            }
            txns.allActive().takeLast(800).forEach { t ->
                val k = when (t.type) { TxnType.EXPENSE -> SmartKind.EXPENSE; TxnType.INCOME -> SmartKind.INCOME; else -> null }
                if (k != null && t.description.isNotBlank()) b.learn(t.description, k, t.categoryId)
            }
        }
        b.state = b.state.copy(seeded = true)
        write(b)
    }

    private fun write(b: SmartBrain) = runCatching { storage.write(b.encode()) }

    suspend fun analyze(text: String, today: LocalDate = LocalDate.now()): SmartProposal = withContext(Dispatchers.Default) {
        val p = brain().analyze(text, today)
        if (p.categoryId != null || p.categoryKey == null) return@withContext p
        val kind = if (p.kind == SmartKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        p.copy(categoryId = finance.catalog.first().categories.firstOrNull { it.systemKey == p.categoryKey && it.kind == kind && !it.archived }?.id)
    }

    suspend fun learn(text: String, kind: SmartKind, categoryId: String? = null, corrected: Boolean = false) {
        val b = brain()
        lock.withLock {
            b.learn(text, kind, categoryId, corrected)
            withContext(Dispatchers.IO) { write(b) }
        }
    }

    /**
     * The user saved the editor that was opened from Inbox item [inboxId] as [kind]: learn from it, and only now take
     * the item out of the Inbox (to Trash). Leaving the editor without saving keeps the item.
     */
    suspend fun filed(inboxId: String, kind: SmartKind, categoryId: String? = null) {
        val item = inbox.items.first().firstOrNull { it.id == inboxId } ?: return
        learn(item.text, kind, categoryId, corrected = true)
        inbox.moveToTrash(inboxId)
    }

    /**
     * Files [item] as [p] in one step: a task / note / idea, or an expense / income with the usual account. Transfers
     * (cash in / out) need two accounts, so they go to the editor. The captured note moves to Trash (undo there).
     */
    suspend fun accept(item: InboxItem, p: SmartProposal, corrected: Boolean): AcceptResult {
        val zone = ZoneId.systemDefault()
        var categoryId: String? = null
        when (p.kind) {
            SmartKind.TASK, SmartKind.NOTE, SmartKind.IDEA -> {
                val kind = when (p.kind) { SmartKind.TASK -> RecordKind.TASK; SmartKind.IDEA -> RecordKind.IDEA; else -> RecordKind.NOTE }
                val due = if (p.kind == SmartKind.TASK) p.date?.let { d -> d.atTime(p.time ?: LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli() } else null
                var r = Record(id = "", kind = kind, title = p.title.take(120), body = p.body, status = if (kind == RecordKind.TASK) "TODO" else "", dueAt = due)
                if (kind == RecordKind.TASK && p.time != null && due != null) r = r.withData(TaskData.serializer(), TaskData(remindAtTime = true))
                records.save(r)
            }
            SmartKind.EXPENSE, SmartKind.INCOME -> {
                val amount = p.amountMinor ?: return AcceptResult.NEEDS_EDITOR
                val type = if (p.kind == SmartKind.INCOME) TxnType.INCOME else TxnType.EXPENSE
                val cat = finance.catalog.first()
                val last = txns.lastUsed(type)
                val active = cat.accounts.map { it.account }.filter { !it.archived }
                val account = p.accountType?.let { t -> active.firstOrNull { it.type.name == t } }
                    ?: last.accountId?.let { id -> active.firstOrNull { it.id == id } }
                    ?: active.firstOrNull { it.type == AccountType.CASH }
                    ?: active.firstOrNull()
                    ?: return AcceptResult.NEEDS_EDITOR
                val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                categoryId = p.categoryId?.takeIf { id -> cat.categoryById[id]?.kind == kind }
                    ?: last.categoryId?.takeIf { p.categoryKey == null && cat.categoryById[it]?.kind == kind }
                    ?: cat.categories.firstOrNull { it.systemKey == if (type == TxnType.INCOME) "other_income" else "other_expense" }?.id
                val at = p.date?.takeIf { !it.isAfter(LocalDate.now(zone)) }?.atTime(LocalTime.now(zone))?.atZone(zone)?.toInstant()?.toEpochMilli()
                    ?: System.currentTimeMillis()
                txns.save(
                    Transaction(
                        id = "", type = type, amountMinor = amount, currency = account.currency, occurredAt = at, accountId = account.id,
                        businessUnitId = account.defaultBusinessUnitId ?: last.businessUnitId, categoryId = categoryId,
                        description = item.text.lines().joinToString(" ").take(180),
                    ),
                )
            }
            SmartKind.TRANSFER -> return AcceptResult.NEEDS_EDITOR
        }
        learn(item.text, p.kind, categoryId, corrected)
        inbox.moveToTrash(item.id)
        return AcceptResult.SAVED
    }
}
