package com.lifora.core.data.smart

import android.content.Context
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.smart.SmartBrain
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.describe
import com.lifora.core.model.smart.with
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.security.FileCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

/** An item filed by a rule without asking; [created] = ("record" | "txn" | "due", id) for Undo. */
data class AutoFiled(val itemId: String, val text: String, val kind: SmartKind, val phrase: String, val created: Pair<String, String>?, val at: Long)

/** Something a saved card made: its type ("record", "txn", "due" or "inbox") and id; [before] is what was there, if it was only changed. */
class Made(val type: String, val id: String, val before: Record? = null)

/** A card that was saved. [kept]: it could not be filed and waits in the Inbox. */
class SavedCard(val p: SmartProposal, val made: List<Made>, val kept: Boolean = false)

/** What happened when the user accepted a proposal. */
enum class AcceptResult { SAVED, NEEDS_EDITOR, /** This very transaction is in Finance: nothing was added, and its Inbox line is gone. */ ALREADY }

/**
 * The Inbox's on-phone brain: reads each captured note, proposes where it belongs, and learns from what the user accepts
 * or corrects. Its memory is encrypted on this phone, kept in full backups, and never synced or sent anywhere.
 */
@Singleton
class SmartInboxRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val storage: BrainStorage,
    private val records: RecordRepository,
    private val txns: TransactionRepository,
    private val finance: FinanceRepository,
    private val inbox: InboxRepository,
    private val ledger: com.lifora.core.data.finance.LedgerRepository,
    private val reconciler: com.lifora.core.data.capture.MoneyReconciler,
    private val dailyLog: com.lifora.core.data.records.DailyLogRepository,
) {
    /** The phone's locks that are set, in words for the AI. */
    fun lockState(): String = com.lifora.core.data.lock.PhoneLock.load(context).describe(System.currentTimeMillis(), ZoneId.systemDefault())
    fun lockReady(): Boolean = com.lifora.core.data.lock.PhoneLock.ready(context)

    /**
     * True while an AI account is set up: the AI decides what a text is, and the phone's word rules no longer guess.
     * The user's own rules, a bank's message and a login (kept on the phone) are still recognised here. Set by the app.
     */
    val aiDecides = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** What the last accept created ("record" / "txn" / "due" and its id), so an auto-filed item can be undone. */
    private var lastCreated: Pair<String, String>? = null

    /** Items filed by the user's rules without asking (this session), newest first, each with Undo. */
    val autoFiled = kotlinx.coroutines.flow.MutableStateFlow<List<AutoFiled>>(emptyList())

    /** "Make it a rule?" after the same thing was filed the same way several times. */
    val ruleSuggestion = kotlinx.coroutines.flow.MutableStateFlow<com.lifora.core.model.smart.RuleSuggestion?>(null)

    /** Where money goes when the user does not say, as they set it. */
    val moneyDefaults = kotlinx.coroutines.flow.MutableStateFlow(com.lifora.core.model.smart.MoneyDefaults())

    /** "Always book this category there?" after the user moved it to the same place several times. */
    val placeOffer = kotlinx.coroutines.flow.MutableStateFlow<com.lifora.core.model.smart.PlaceOffer?>(null)

    val rules = kotlinx.coroutines.flow.MutableStateFlow<List<com.lifora.core.model.smart.SmartRule>>(emptyList())
    private val lock = Mutex()
    private var brain: SmartBrain? = null

    private suspend fun brain(): SmartBrain = lock.withLock {
        brain ?: withContext(Dispatchers.IO) {
            val loaded = storage.read()?.let { SmartBrain.decode(it) } ?: SmartBrain()
            if (!loaded.state.seeded) seed(loaded)
            show(loaded)
            loaded.also { brain = it }
        }
    }

    private fun show(b: SmartBrain) {
        rules.value = b.state.rules
        ruleSuggestion.value = b.suggestion()
        moneyDefaults.value = b.state.money
        placeOffer.value = b.placeOffer()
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
        if (aiDecides.value && p.rule == null && p.kind != SmartKind.SECRET && p.reasons.none { it.code == com.lifora.core.model.smart.ReasonCode.MONEY_SMS }) {
            return@withContext SmartProposal(SmartKind.NOTE, 0.0, text.trim().lineSequence().firstOrNull().orEmpty().take(80), "", undecided = true)
        }
        if (p.categoryId != null || p.categoryKey == null) return@withContext p
        val kind = if (p.kind == SmartKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        p.copy(categoryId = finance.catalog.first().categories.firstOrNull { it.systemKey == p.categoryKey && it.kind == kind && !it.archived }?.id)
    }

    /**
     * The proposal for a captured money item: built from the structured capture (so a bank transfer is typed Move Money,
     * a receipt becomes income, etc. without re-parsing the clean note). Any other item uses the text brain.
     */
    suspend fun analyzeItem(item: InboxItem, today: LocalDate = LocalDate.now()): SmartProposal =
        reconciler.lookup(item.id)?.let { r ->
            val p = proposalFromRecord(r, item)
            // What it was for, when the message tells: a phone, or what the shop's or biller's name says.
            val key = if (p.kind != SmartKind.EXPENSE) null else if (r.forPhone) "mobile_recharge" else r.payee.ifBlank { null }?.let { com.lifora.core.model.smart.SmartRules.categoryOf(it) }
            if (key == null) p else p.copy(categoryId = finance.catalog.first().categories.firstOrNull { it.systemKey == key && it.kind == CategoryKind.EXPENSE && !it.archived }?.id)
        } ?: analyze(item.text, today)

    private fun proposalFromRecord(r: com.lifora.core.model.finance.MoneyCaptureRecord, item: InboxItem): SmartProposal {
        val kind = when {
            r.transferTo != null -> SmartKind.TRANSFER
            r.incoming -> SmartKind.INCOME
            else -> SmartKind.EXPENSE
        }
        return SmartProposal(
            kind = kind,
            confidence = 0.97,
            title = item.text.lineSequence().firstOrNull()?.take(80).orEmpty(),
            body = "",
            amountMinor = r.amountMinor,
            accountType = r.provider.name.takeIf { r.provider != com.lifora.core.model.finance.AccountType.OTHER },
            incoming = r.incoming,
            reasons = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.MONEY_SMS, r.provider.name)),
        )
    }

    suspend fun learn(text: String, kind: SmartKind, categoryId: String? = null, corrected: Boolean = false) {
        val b = brain()
        lock.withLock {
            b.learn(text, kind, categoryId, corrected)
            ruleSuggestion.value = b.suggestion()
            withContext(Dispatchers.IO) { write(b) }
        }
    }

    private suspend fun change(block: (SmartBrain) -> Unit) {
        val b = brain()
        lock.withLock {
            block(b)
            show(b)
            withContext(Dispatchers.IO) { write(b) }
        }
    }

    suspend fun setMoneyDefaults(d: com.lifora.core.model.smart.MoneyDefaults) = change { it.state = it.state.copy(money = d) }
    suspend fun answerOffer(o: com.lifora.core.model.smart.PlaceOffer, yes: Boolean) = change { it.answerOffer(o, yes) }
    /** Names as heard → as the user writes them. */
    suspend fun nameFixes(): Map<String, String> = brain().state.names

    /** Remembers the names the user confirmed or corrected on the cards they saved. */
    private suspend fun learnNames(list: List<SmartProposal>) {
        val said = list.flatMap { it.namesSaid.entries }
        if (said.isNotEmpty()) change { b -> said.forEach { (heard, right) -> b.learnName(heard, right) } }
    }

    /**
     * The names the user lives with (their projects, people, accounts and businesses, and the ones they confirmed), so
     * that speech and the AI write them right. Nothing from the Vault is ever among them.
     */
    suspend fun knownNames(): List<String> {
        val cat = finance.catalog.first()
        val projects = records.observeKind(com.lifora.core.model.records.RecordKind.PROJECT).first().map { it.title }
        return (listOf("Lifora") + nameFixes().values.reversed() + projects + cat.people.map { it.name } + cat.businessUnits.filter { !it.archived }.mapNotNull { it.name } + cat.accounts.map { it.account }.filter { !it.archived }.mapNotNull { it.name })
            .map { it.trim() }.filter { it.length in 2..50 }.distinctBy { it.lowercase() }.take(120)
    }

    suspend fun corrections(): List<com.lifora.core.model.smart.Correction> = brain().state.corrections

    /** Fills in the account and business of a money entry, from the user's accounts, defaults and earlier entries. */
    suspend fun moneyPlace(): com.lifora.core.model.smart.MoneyPlace {
        brain()
        val cat = finance.catalog.first()
        return com.lifora.core.model.smart.MoneyPlace(cat.accounts.map { it.account }, cat.businessUnits, moneyDefaults.value, txns.allActive().takeLast(600))
    }

    private fun month(d: LocalDate = LocalDate.now()) = "%04d%02d".format(d.year, d.monthValue)

    /** This month's (or [d]'s month) Inbox items filed: sorted on the phone vs. with AI. */
    suspend fun filedReport(d: LocalDate = LocalDate.now()): Pair<Int, Int> = brain().filedIn(month(d))

    suspend fun saveRule(r: com.lifora.core.model.smart.SmartRule) = change { it.saveRule(r) }
    suspend fun deleteRule(id: String) = change { it.deleteRule(id) }
    suspend fun dismissSuggestion(phrase: String) = change { it.dismiss(phrase) }
    suspend fun loadRules() { brain() }

    /**
     * Watches the Inbox: an item matching one of the user's "add without asking" rules is filed straight away and
     * listed in [autoFiled] with Undo. Started once by the app.
     */
    fun start(scope: kotlinx.coroutines.CoroutineScope) {
        val seen = HashSet<String>()
        scope.launch {
            inbox.items.collect { items ->
                val b = brain()
                items.filter { it.id !in seen }.forEach { item ->
                    seen += item.id
                    val rule = b.state.rules.firstOrNull { it.autoAdd && it.matches(item.text) } ?: return@forEach
                    val p = analyzeItem(item)
                    if (p.kind == SmartKind.TRANSFER || (p.kind.isMoney && p.amountMinor == null)) return@forEach
                    if (accept(item, p, corrected = false) == AcceptResult.SAVED) {
                        autoFiled.value = (listOf(AutoFiled(item.id, item.text, p.kind, rule.phrase, lastCreated, System.currentTimeMillis())) + autoFiled.value).take(30)
                    }
                }
            }
        }
    }

    /** Undo an auto-filed item: the created entry goes to Trash and the note comes back to the Inbox. */
    suspend fun undo(a: AutoFiled) {
        when (a.created?.first) {
            "record" -> records.moveToTrash(a.created.second)
            "txn" -> txns.moveToTrash(a.created.second)
            "due" -> ledger.moveToTrash(a.created.second)
        }
        inbox.restore(a.itemId)
        autoFiled.value = autoFiled.value.filter { it.itemId != a.itemId }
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
    /** Where Lifora would put [text] (as [p]) from the user's habits, e.g. "Idea → LifOra project". */
    suspend fun suggestPlace(text: String, p: SmartProposal): com.lifora.core.model.smart.Destination? =
        if (p.rule != null) null else brain().placeFor(text, p.kind)

    /**
     * Files [item] where the user chose: a kind (as [accept]), straight into a project (as idea, task or note), the
     * medicine list or the price book. Lifora learns the choice and suggests it next time.
     */
    suspend fun fileTo(item: InboxItem, dest: com.lifora.core.model.smart.Destination, base: SmartProposal, medicinesTitle: String = "Medicines"): AcceptResult {
        if (dest.type == com.lifora.core.model.smart.Destination.Type.INBOX) return AcceptResult.NEEDS_EDITOR
        if (dest.type == com.lifora.core.model.smart.Destination.Type.KIND) return accept(item, base.copy(kind = dest.kind!!, undecided = false), corrected = dest.kind != base.kind)
        // What the AI made of it, when it did; else the words as captured.
        val text = if (base.fromAi) listOf(base.title, base.body).filter { it.isNotBlank() }.joinToString("\n") else item.text.trim()
        val first = text.lineSequence().first().trim().take(120)
        val rest = text.substringAfter(first, "").trim()
        when (dest.type) {
            com.lifora.core.model.smart.Destination.Type.PROJECT -> {
                val kind = dest.kind ?: SmartKind.IDEA
                val rk = when (kind) { SmartKind.TASK -> RecordKind.TASK; SmartKind.NOTE -> RecordKind.NOTE; else -> RecordKind.IDEA }
                val title = if (text.length > 100 && rk == RecordKind.IDEA) first.take(80).let { s -> s.substringBeforeLast(' ', s) } + "…" else first
                val body = if (title.endsWith("…")) text else rest
                lastCreated = "record" to records.save(
                    Record("", rk, title = title, body = body, projectId = dest.projectId, status = if (rk == RecordKind.TASK) "TODO" else ""),
                )
                learn(item.text, kind, null, corrected = kind != base.kind)
            }
            com.lifora.core.model.smart.Destination.Type.MEDICINE -> {
                // A medicine of its own (Health → Medicines), without reminders until set.
                val med = com.lifora.core.model.records.Medicine(first.take(60), dose = rest.take(60))
                val data = com.lifora.core.model.records.HealthData(type = com.lifora.core.model.records.HealthType.MEDICINE.name, medicines = listOf(med))
                val rec = Record("", RecordKind.HEALTH, title = med.name, startAt = System.currentTimeMillis()).withData(com.lifora.core.model.records.HealthData.serializer(), data)
                lastCreated = "record" to records.save(rec)
            }
            com.lifora.core.model.smart.Destination.Type.PRODUCT -> lastCreated = "record" to records.save(Record("", RecordKind.PRODUCT, title = first, body = rest))
            com.lifora.core.model.smart.Destination.Type.GUIDE -> {
                // A health tip in the medicine guide (Health → Guide), with the link it came from, if any.
                val source = Regex("""https?://\S+""").find(text)?.value.orEmpty()
                val lines = (if (source.isEmpty()) text else text.replace(source, "")).lines().map { it.trim() }.filter { it.isNotEmpty() }
                // The first line is the title (a long one is cut at a word, and then kept whole in the text).
                val head = lines.firstOrNull() ?: source
                val title = if (head.length > 90) head.take(80).substringBeforeLast(' ') + "…" else head
                val body = (if (title.endsWith("…")) lines else lines.drop(1)).joinToString("\n")
                val data = com.lifora.core.model.records.GuideEntryData(type = com.lifora.core.model.records.GuideEntryData.TIP, icon = "💡", source = source)
                lastCreated = "record" to records.save(Record("", RecordKind.GUIDE, title = title, body = body).withData(com.lifora.core.model.records.GuideEntryData.serializer(), data))
            }
            else -> Unit
        }
        change { it.learnPlace(item.text, base.kind, dest.key) }
        inbox.moveToTrash(item.id)
        return AcceptResult.SAVED
    }

    suspend fun accept(item: InboxItem, p: SmartProposal, corrected: Boolean, read: SmartProposal? = null): AcceptResult {
        // One after the other: the pop-up, its notification and the Inbox may all be asked at once.
        if (p.isMoney) return paying.withLock { if (inFinance(item, p)) AcceptResult.ALREADY.also { inbox.moveToTrash(item.id) } else save(item, p, corrected, read) }
        return save(item, p, corrected, read)
    }

    private val paying = Mutex()

    private suspend fun inFinance(item: InboxItem, p: SmartProposal): Boolean {
        if (inbox.items.first().none { it.id == item.id }) return true
        val id = reconciler.lookup(item.id)?.reference?.ifBlank { null } ?: com.lifora.core.model.smart.Batch.trxId(item.text) ?: return false
        return p.amountMinor?.let { txns.hasTrxId(id, it) } == true
    }

    private suspend fun save(item: InboxItem, p: SmartProposal, corrected: Boolean, read: SmartProposal?): AcceptResult {
        learnNames(listOf(p))
        val filed = file(p, item.text) ?: return AcceptResult.NEEDS_EDITOR
        learn(item.text, p.kind, filed.categoryId, corrected)
        change {
            it.countFiled(month(), p.fromAi)
            if (p.fromAi) it.learnCheck(read, p)
            it.learnPlace(item.text, p.kind, com.lifora.core.model.smart.Destination.DEFAULT)
        }
        inbox.moveToTrash(item.id)
        return AcceptResult.SAVED
    }

    /**
     * Saves everything the AI understood from one sentence, after the user looked at it. Whatever cannot be saved in one
     * step (a transfer needs two accounts) stays in the Inbox as one clean line. Returns how many were saved and how many
     * were kept. A login is never saved here: it goes to the Vault. [read] is what the AI had made of each before the user
     * looked, in the same order, to learn from the changes. [item] is the Inbox note it came from, if any.
     */
    suspend fun addAll(list: List<SmartProposal>, item: InboxItem? = null, read: List<SmartProposal?> = emptyList()): Pair<Int, Int> =
        saveAll(list, item, read).partition { !it.kept }.let { (saved, kept) -> saved.size to kept.size }

    /** [addAll], with what each card made, so that it can be undone or put right afterwards. */
    suspend fun saveAll(list: List<SmartProposal>, item: InboxItem? = null, read: List<SmartProposal?> = emptyList()): List<SavedCard> {
        learnNames(list)
        val out = list.mapIndexedNotNull { i, p -> if (p.kind == SmartKind.SECRET) null else saveOne(p, read.getOrNull(i)) }
        if (item != null && list.none { it.kind == SmartKind.SECRET }) inbox.moveToTrash(item.id)
        return out
    }

    private suspend fun saveOne(p: SmartProposal, read: SmartProposal?): SavedCard {
        val filed = file(p, p.title) ?: return SavedCard(p, listOfNotNull(inbox.capture(p.line())?.let { Made("inbox", it) }), kept = true)
        learn(p.title, p.kind, filed.categoryId)
        change {
            it.countFiled(month(), true)
            it.learnCheck(read, p)
        }
        return SavedCard(filed.p, filed.made)
    }

    /** Takes back what a card made: it goes to the Trash, and what was only changed is as it was. */
    suspend fun undo(card: SavedCard) = card.made.asReversed().forEach { m ->
        when {
            m.before != null -> records.save(m.before)
            m.type == "record" -> records.moveToTrash(m.id)
            m.type == "txn" -> txns.moveToTrash(m.id)
            m.type == "due" -> ledger.moveToTrash(m.id)
            m.type == "inbox" -> inbox.moveToTrash(m.id)
        }
    }

    /** Saves [p] in place of [card], and learns from the change. When [p] cannot be saved, [card] is there again as it was. */
    suspend fun replace(card: SavedCard, p: SmartProposal): SavedCard {
        if (p.missing != null || p.kind == SmartKind.SECRET) return card
        learnNames(listOf(p))
        // What is only added to a list that is there must be taken off it first.
        undo(card)
        val new = file(p, p.title)
        if (new == null) {
            return file(card.p, card.p.title)?.let { SavedCard(it.p, it.made) }
                ?: SavedCard(card.p, listOfNotNull(inbox.capture(card.p.line())?.let { Made("inbox", it) }), kept = true)
        }
        learn(p.title, p.kind, new.categoryId, corrected = true)
        change { it.learnCheck(card.p, p) }
        return SavedCard(new.p, new.made)
    }

    /** [p]: as it was saved, with the account and category that were filled in. */
    private class Filed(val categoryId: String?, val p: SmartProposal, val made: List<Made>)

    /** Opens the project, business and account the user wants for this entry; one of that name that is there is used. */
    private suspend fun opened(p: SmartProposal): SmartProposal {
        if (p.newProject == null && p.newAccount == null && p.newBusiness == null) return p
        // Nothing is opened for an entry that cannot be saved.
        if (p.missing != null) return p
        fun same(a: String, b: String?) = b != null && com.lifora.core.model.smart.Names.closeness(a, b) == 4
        val cat = finance.catalog.first()
        val project = p.newProject?.let { n ->
            records.observeKind(RecordKind.PROJECT).first().firstOrNull { same(n, it.title) }?.id ?: records.save(Record("", RecordKind.PROJECT, title = n, status = com.lifora.core.model.records.ProjectStatus.IDEA.name))
        } ?: p.projectId
        val business = p.newBusiness?.let { n ->
            cat.businessUnits.firstOrNull { !it.archived && same(n, it.name) }?.id ?: finance.saveBusinessUnit(null, n, 0xFF6366F1, "store", false)
        } ?: p.businessUnitId
        val account = p.newAccount?.let { n ->
            val type = com.lifora.core.model.finance.AccountType.entries.firstOrNull { it.name == p.newAccountType } ?: com.lifora.core.model.finance.AccountType.OTHER
            cat.accounts.map { it.account }.firstOrNull { !it.archived && same(n, it.name) }?.id
                ?: finance.saveAccount(com.lifora.core.model.finance.Account("", n, null, type, cat.baseCurrency, 0, defaultBusinessUnitId = business))
        }
        val second = p.kind == SmartKind.TRANSFER && p.accountId != null
        return p.copy(
            newProject = null, newAccount = null, newAccountType = null, newBusiness = null, projectId = project,
            businessUnitId = business, businessFrom = if (p.newBusiness != null) com.lifora.core.model.smart.PlaceFrom.PICKED else p.businessFrom,
            accountId = if (second) p.accountId else account ?: p.accountId, accountFrom = if (account != null && !second) com.lifora.core.model.smart.PlaceFrom.PICKED else p.accountFrom,
            toAccountId = if (second) account ?: p.toAccountId else p.toAccountId,
        )
    }

    /** Creates the entry for [p]; null when it needs the full editor. [said] is only a last resort for an empty title. */
    private suspend fun file(asked: SmartProposal, said: String): Filed? {
        val p = opened(asked).let { if (it.isMoney) moneyPlace().fill(it, mustHave = true) else it }
        val zone = ZoneId.systemDefault()
        var categoryId: String? = null
        val made = ArrayList<Made>()
        fun made(type: String, id: String) { lastCreated = type to id; made += Made(type, id) }
        when (p.kind) {
            SmartKind.TASK, SmartKind.NOTE, SmartKind.IDEA -> {
                val kind = when (p.kind) { SmartKind.TASK -> RecordKind.TASK; SmartKind.IDEA -> RecordKind.IDEA; else -> RecordKind.NOTE }
                val due = if (p.kind == SmartKind.TASK) dueOf(p, zone) else null
                var r = Record(id = "", kind = kind, title = p.title.take(120), body = p.body, status = if (kind == RecordKind.TASK) "TODO" else "", dueAt = due, projectId = p.projectId)
                if (kind == RecordKind.TASK && due != null) reminder(p)?.let { r = r.withData(TaskData.serializer(), it) }
                made("record", records.save(r))
            }
            SmartKind.PROJECT -> {
                val name = p.title.trim().take(120)
                val due = p.date?.let { dueOf(p, zone) }
                // One of that name may be there, also just opened with something in it: only what it lacks is filled in.
                val there = records.observeKind(RecordKind.PROJECT).first().firstOrNull { com.lifora.core.model.smart.Names.closeness(name, it.title) == 4 }
                if (there == null) made("record", records.save(Record("", RecordKind.PROJECT, title = name, body = p.body, status = com.lifora.core.model.records.ProjectStatus.IDEA.name, dueAt = due)))
                else {
                    val full = there.copy(body = there.body.ifBlank { p.body }, dueAt = there.dueAt ?: due)
                    if (full != there) { records.save(full); lastCreated = null; made += Made("record", there.id, there) }
                }
            }
            SmartKind.SHOPPING -> {
                val things = p.items.filter { it.name.isNotBlank() }
                if (things.isEmpty()) return null
                val before = records.observeKind(RecordKind.SHOPPING).first().associateBy { it.id }
                things.forEach { i ->
                    val source = if (i.medicine) com.lifora.core.model.records.ShoppingSource.MEDICINE else com.lifora.core.model.records.ShoppingSource.MANUAL
                    dailyLog.addToShopping(i.name.trim(), i.quantity.trim().ifEmpty { "1" }, source)
                }
                records.observeKind(RecordKind.SHOPPING).first().forEach { now ->
                    val old = before[now.id]
                    if (old == null) made += Made("record", now.id) else if (old.data != now.data) made += Made("record", now.id, old)
                }
                // When it should be bought, and the reminder, are a task that names the things.
                val due = dueOf(p, zone)
                if (due != null) {
                    val body = things.joinToString("\n") { ("• " + it.name + " " + it.quantity).trim() }
                    val r = Record(id = "", kind = RecordKind.TASK, title = p.title.take(120), body = body, status = "TODO", dueAt = due)
                    made("record", records.save(reminder(p)?.let { r.withData(TaskData.serializer(), it) } ?: r))
                }
            }
            SmartKind.EXPENSE, SmartKind.INCOME -> {
                val amount = p.amountMinor ?: return null
                val type = if (p.kind == SmartKind.INCOME) TxnType.INCOME else TxnType.EXPENSE
                val cat = finance.catalog.first()
                val last = txns.lastUsed(type)
                val active = cat.accounts.map { it.account }.filter { !it.archived }
                val account = active.firstOrNull { it.id == p.accountId } ?: return null
                val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                categoryId = p.categoryId?.takeIf { id -> cat.categoryById[id]?.kind == kind }
                    ?: last.categoryId?.takeIf { !p.fromAi && p.categoryKey == null && cat.categoryById[it]?.kind == kind }
                    ?: cat.categories.firstOrNull { it.systemKey == if (type == TxnType.INCOME) "other_income" else "other_expense" }?.id
                val at = p.date?.takeIf { !it.isAfter(LocalDate.now(zone)) }?.atTime(LocalTime.now(zone))?.atZone(zone)?.toInstant()?.toEpochMilli()
                    ?: System.currentTimeMillis()
                made("txn", txns.save(
                    Transaction(
                        id = "", type = type, amountMinor = amount, currency = account.currency, occurredAt = at, accountId = account.id,
                        businessUnitId = p.businessUnitId, categoryId = categoryId,
                        // Prefer the cleaned title (Optimize strips the amount from it) so the amount is not repeated in
                        // the note; fall back to the first captured line.
                        description = p.title.trim().take(180).ifBlank { said.lineSequence().firstOrNull()?.take(180).orEmpty().ifBlank { said.take(180) } },
                    ),
                ))
            }
            SmartKind.TRANSFER -> {
                val amount = p.amountMinor ?: return null
                val cat = finance.catalog.first()
                val from = cat.accountById[p.accountId ?: return null] ?: return null
                val to = cat.accountById[p.toAccountId ?: return null] ?: return null
                // Two currencies need two amounts, which only the editor asks for.
                if (from.id == to.id || from.currency != to.currency) return null
                val at = p.date?.takeIf { !it.isAfter(LocalDate.now(zone)) }?.atTime(LocalTime.now(zone))?.atZone(zone)?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis()
                made("txn", txns.save(
                    Transaction(
                        id = "", type = TxnType.TRANSFER, amountMinor = amount, currency = from.currency, occurredAt = at, accountId = from.id, toAccountId = to.id,
                        businessUnitId = from.defaultBusinessUnitId, toBusinessUnitId = to.defaultBusinessUnitId ?: from.defaultBusinessUnitId, description = p.title.trim().take(180),
                    ),
                ))
            }
            // A login / key is never saved as a plain record; it is staged for the Vault from the capture UI instead.
            SmartKind.SECRET -> return null
            SmartKind.PHONE_LOCK -> {
                val ask = p.lock?.takeIf { it.missing() == null } ?: return null
                val phone = com.lifora.core.data.lock.PhoneLock
                // Without the helper nothing could lock it; the lock's own page says what to turn on.
                if (!ask.off && !phone.ready(context)) return null
                lastCreated = null
                if (ask.minutes == 0 && !ask.off) phone.lock(context) {}
                else { val now = System.currentTimeMillis(); phone.change(context, now) { it.with(ask, now, zone, java.util.UUID.randomUUID().toString()) } }
            }
            SmartKind.LEND, SmartKind.BORROW -> {
                val amount = p.amountMinor ?: return null
                val name = p.person?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                val cat = finance.catalog.first()
                val lend = p.kind == SmartKind.LEND
                // Find the person by name (or start them in People).
                val person = cat.people.firstOrNull { it.name.equals(name, true) }
                    ?: cat.people.firstOrNull { com.lifora.core.model.smart.Names.same(it.name, name) }
                val personId = person?.id ?: finance.savePerson(com.lifora.core.model.finance.Person("", name))
                val account = p.accountId?.let { cat.accountById[it] }
                val dueAt = p.date?.takeIf { it.isAfter(LocalDate.now(zone)) }?.atTime(9, 0)?.atZone(zone)?.toInstant()?.toEpochMilli()
                made("due", ledger.saveDue(
                    com.lifora.core.model.finance.Due(
                        id = "", personId = personId, businessUnitId = p.businessUnitId,
                        direction = if (lend) com.lifora.core.model.finance.DueDirection.RECEIVABLE else com.lifora.core.model.finance.DueDirection.PAYABLE,
                        principalMinor = amount, currency = account?.currency ?: cat.baseCurrency, givenAt = System.currentTimeMillis(), dueAt = dueAt,
                        reason = (if (p.fromAi) p.title else said).lines().joinToString(" ").take(120),
                    ),
                    accountId = account?.id,
                ))
            }
        }
        return Filed(categoryId, p.copy(categoryId = categoryId ?: p.categoryId), made)
    }

    /** The moment it is due. A time without a day is the next time the clock shows it. */
    private fun dueOf(p: SmartProposal, zone: ZoneId): Long? {
        val now = java.time.LocalDateTime.now(zone)
        val day = p.date ?: when {
            p.time != null -> if (now.toLocalDate().atTime(p.time).isAfter(now)) now.toLocalDate() else now.toLocalDate().plusDays(1)
            p.remind -> if (now.toLocalTime().isBefore(LocalTime.of(9, 0))) now.toLocalDate() else now.toLocalDate().plusDays(1)
            else -> return null
        }
        return day.atTime(p.time ?: LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()
    }

    private fun reminder(p: SmartProposal): TaskData? {
        val repeat = com.lifora.core.model.records.Repeat.entries.firstOrNull { it.name == p.repeat } ?: com.lifora.core.model.records.Repeat.NONE
        val rings = p.time != null || p.remind
        if (!rings && repeat == com.lifora.core.model.records.Repeat.NONE) return null
        return TaskData(repeat = repeat, remindAtTime = rings, insist = p.keepReminding, alert = if (p.alarm) com.lifora.core.model.records.AlertStyle.ALARM else null)
    }
}
