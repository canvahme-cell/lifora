package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.data.smart.AcceptResult
import com.lifora.core.data.smart.BrainStorage
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.smart.SmartKind
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SmartInboxTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val clock = Clock.systemUTC()
    private val settings = SettingsRepository(context)
    private val indexer = com.lifora.core.data.records.SearchIndexer(db.searchDao())
    private val recordRepo = com.lifora.core.data.records.RecordRepository(db, db.recordDao(), indexer, clock)
    private val searchRepo = com.lifora.core.data.records.SearchRepository(db.searchDao(), indexer, recordRepo, db.recordDao(), db.financeDao(), db.txnDao(), db.dueDao(), db.inboxDao())
    private val searchProvider = javax.inject.Provider { searchRepo }
    private val finance = FinanceRepository(db.financeDao(), settings, clock, searchProvider)
    private val txns = TransactionRepository(db, db.txnDao(), db.dueDao(), context, clock, searchProvider)
    private val inbox = InboxRepository(db.inboxDao(), clock, searchProvider)
    private var saved: String? = null
    private val storage = object : BrainStorage {
        override fun read() = saved
        override fun write(text: String) { saved = text }
    }
    private val ledger = com.lifora.core.data.finance.LedgerRepository(db, db.dueDao(), db.txnDao(), clock, searchProvider)
    private val reconciler = com.lifora.core.data.capture.MoneyReconciler(inbox, txns, clock, context)
    private val smart = SmartInboxRepository(androidx.test.core.app.ApplicationProvider.getApplicationContext(), storage, recordRepo, txns, finance, inbox, ledger, reconciler, com.lifora.core.data.records.DailyLogRepository(recordRepo))

    @After
    fun close() = db.close()

    @Test
    fun oneTapFilesExpensesAndTasksAndLearns() = runBlocking {
        finance.ensureSeeded()
        val id = inbox.capture("করিম স্টোরে বাজার ৮৫০ টাকা")!!
        val item = inbox.items.first().first { it.id == id }
        val p = smart.analyze(item.text)
        assertEquals(SmartKind.EXPENSE, p.kind)
        assertNotNull("groceries category found by word", p.categoryId)
        assertEquals(AcceptResult.SAVED, smart.accept(item, p, corrected = false))
        val t = txns.allActive().single()
        assertEquals(85000L, t.amountMinor)
        assertEquals(p.categoryId, t.categoryId)
        assertTrue(inbox.items.first().none { it.id == id })

        val taskId = inbox.capture("কাল বিকাল ৫টায় ব্যাংকে যেতে হবে")!!
        val task = inbox.items.first().first { it.id == taskId }
        val tp = smart.analyze(task.text)
        assertEquals(SmartKind.TASK, tp.kind)
        smart.accept(task, tp, corrected = false)
        val r = recordRepo.observeKind(RecordKind.TASK).first().single()
        assertNotNull(r.dueAt)
        assertNotNull("memory saved", saved)
    }

    @Test
    fun loanWithNameBecomesDueAndPersonIsCreated() = runBlocking {
        finance.ensureSeeded()
        val id = inbox.capture("রহিমকে ৫০০০ টাকা ধার দিলাম")!!
        val item = inbox.items.first().first { it.id == id }
        val p = smart.analyze(item.text)
        assertEquals(SmartKind.LEND, p.kind)
        assertEquals(AcceptResult.SAVED, smart.accept(item, p, corrected = false))
        val due = ledger.dues.first().single()
        assertEquals(500000L, due.due.principalMinor)
        assertEquals(com.lifora.core.model.finance.DueDirection.RECEIVABLE, due.due.direction)
        assertTrue(finance.people.first().any { it.name == p.person })
    }

    @Test
    fun loanWithoutNameGoesToEditor() = runBlocking {
        finance.ensureSeeded()
        val id = inbox.capture("৫০০ টাকা ধার নিলাম")!!
        val item = inbox.items.first().first { it.id == id }
        val p = smart.analyze(item.text)
        assertEquals(SmartKind.BORROW, p.kind)
        assertEquals(AcceptResult.NEEDS_EDITOR, smart.accept(item, p, corrected = false))
        assertTrue(inbox.items.first().any { it.id == id })
    }

    @Test
    fun autoAddRuleFilesAndUndoBringsItBack() = runBlocking {
        finance.ensureSeeded()
        smart.saveRule(com.lifora.core.model.smart.SmartRule("r1", "রিকশা", SmartKind.EXPENSE, null, null, autoAdd = true))
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        smart.start(scope)
        val id = inbox.capture("রিকশা ৬০")!!
        val a = kotlinx.coroutines.withTimeout(5_000) { smart.autoFiled.first { it.isNotEmpty() } }.single()
        assertEquals(id, a.itemId)
        assertEquals(6000L, txns.allActive().single().amountMinor)
        smart.undo(a)
        assertTrue(txns.allActive().isEmpty())
        assertTrue(inbox.items.first().any { it.id == id })
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        Unit
    }

    @Test
    fun pastedMessagesSplitAndRepeatsAreSkipped() = runBlocking {
        val sms = "Cash In Tk 500.00 from 017. TrxID AAA111BBB at 01/12\nPayment Tk 250.00 to Daraz. TrxID AAA111CCC at 02/12"
        val first = inbox.captureMany(sms)
        assertEquals(2, first.ids.size)
        val again = inbox.captureMany(sms)
        assertEquals(0, again.ids.size)
        assertEquals(2, again.skipped)
    }

    @Test
    fun fileStraightIntoAProjectOrTheMedicineListAndLearnIt() = runBlocking {
        val project = recordRepo.save(com.lifora.core.model.records.Record("", RecordKind.PROJECT, title = "LifOra"))
        val dest = com.lifora.core.model.smart.Destination.project(project, SmartKind.IDEA)
        repeat(2) { i ->
            val id = inbox.capture("app idea: feature number $i")!!
            val item = inbox.items.first().first { it.id == id }
            assertEquals(AcceptResult.SAVED, smart.fileTo(item, dest, smart.analyze(item.text)))
        }
        assertEquals(2, recordRepo.observeProject(project).first().count { it.kind == RecordKind.IDEA })
        val next = smart.analyze("app idea: dark mode")
        assertEquals(dest, smart.suggestPlace("app idea: dark mode", next.copy(kind = SmartKind.IDEA)))

        val med = inbox.capture("Napa Extra\n1 tab")!!
        smart.fileTo(inbox.items.first().first { it.id == med }, com.lifora.core.model.smart.Destination.MEDICINE, smart.analyze("Napa Extra"), "My medicines")
        val holder = recordRepo.observeKind(RecordKind.HEALTH).first().single { it.title == "Napa Extra" }
        assertEquals(com.lifora.core.model.records.HealthType.MEDICINE, com.lifora.core.model.records.HealthTypes.of(holder))
        assertEquals("Napa Extra", holder.typed<com.lifora.core.model.records.HealthData>().medicines.single().name)

        // A health tip shared from another app goes to the medicine guide, with its link kept apart.
        val tip = inbox.capture("রোজ ৮ গ্লাস পানি পান করুন\nকিডনি ও ত্বক ভালো থাকে https://example.com/water")!!
        smart.fileTo(inbox.items.first().first { it.id == tip }, com.lifora.core.model.smart.Destination.GUIDE, smart.analyze("tip"))
        val kept = recordRepo.observeKind(RecordKind.GUIDE).first().single()
        assertEquals("রোজ ৮ গ্লাস পানি পান করুন", kept.title)
        assertEquals("কিডনি ও ত্বক ভালো থাকে", kept.body)
        assertEquals("https://example.com/water", kept.typed<com.lifora.core.model.records.GuideEntryData>().source)
    }

    @Test
    fun whatTheAiUnderstoodIsSavedAsIs() = runBlocking {
        finance.ensureSeeded()
        val ai = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.AI))
        fun p(kind: SmartKind, title: String) = com.lifora.core.model.smart.SmartProposal(kind, 0.95, title, "", reasons = ai)
        val before = inbox.items.first().size
        val r = smart.addAll(
            listOf(
                p(SmartKind.EXPENSE, "চিংড়ি মাছ").copy(amountMinor = 45000),
                p(SmartKind.SHOPPING, "ওষুধ কেনা").copy(
                    items = listOf(com.lifora.core.model.smart.BuyItem("নাপা", "২ পাতা", true), com.lifora.core.model.smart.BuyItem("চাল", "৫ কেজি")),
                    time = java.time.LocalTime.of(20, 0), remind = true, keepReminding = true, alarm = true,
                ),
                p(SmartKind.TRANSFER, "বিকাশে").copy(amountMinor = 100000),
                p(SmartKind.SECRET, "Wi-Fi"),
            ),
        )
        assertEquals(2 to 1, r)
        val t = txns.allActive().single()
        assertEquals("চিংড়ি মাছ", t.description)
        assertEquals(45000L, t.amountMinor)
        assertEquals(setOf("নাপা", "চাল"), recordRepo.observeKind(RecordKind.SHOPPING).first().map { it.title }.toSet())
        val task = recordRepo.observeKind(RecordKind.TASK).first().single()
        assertEquals("ওষুধ কেনা", task.title)
        assertTrue(task.dueAt!! > System.currentTimeMillis() && "নাপা" in task.body)
        val d = task.typed<com.lifora.core.model.records.TaskData>()
        assertTrue(d.remindAtTime && d.insist && d.alert == com.lifora.core.model.records.AlertStyle.ALARM)
        // The transfer waits in the Inbox as one clean line; the login is nowhere outside the Vault.
        assertEquals(before + 1, inbox.items.first().size)
        assertTrue(inbox.items.first().none { "Wi-Fi" in it.text })
    }

    @Test
    fun aTransferIsSavedInOneStepAndDefaultsAreRemembered() = runBlocking {
        finance.ensureSeeded()
        val cash = finance.catalog.first().accounts.map { it.account }.first { it.type == com.lifora.core.model.finance.AccountType.CASH }
        val bank = finance.saveAccount(cash.copy(id = "", name = "Shop bank", systemKey = null, type = com.lifora.core.model.finance.AccountType.BANK))
        val ai = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.AI))
        fun p(kind: SmartKind) = com.lifora.core.model.smart.SmartProposal(kind, 0.95, "x", "", amountMinor = 50000, reasons = ai)
        assertEquals(1 to 0, smart.addAll(listOf(p(SmartKind.TRANSFER).copy(accountId = cash.id, toAccountId = bank))))
        txns.allActive().single().let { assertEquals(listOf(cash.id, bank), listOf(it.accountId, it.toAccountId)) }
        val main = smart.moneyPlace().mainBusiness!!
        smart.setMoneyDefaults(com.lifora.core.model.smart.MoneyDefaults(pays = mapOf(main to bank)))
        smart.addAll(listOf(p(SmartKind.EXPENSE)))
        txns.allActive().first { it.type == com.lifora.core.model.finance.TxnType.EXPENSE }.let { assertEquals(listOf(bank, main), listOf(it.accountId, it.businessUnitId)) }
        assertTrue("kept with the rest of what was learnt", bank in saved!!)
    }

    @Test
    fun withAnAiThePhoneDoesNotGuess() = runBlocking {
        finance.ensureSeeded()
        val said = "আজকের সকালে চিংড়ি মাছ বাবদ 450 টাকা উঠাও"
        assertTrue(!smart.analyze(said).undecided)
        smart.aiDecides.value = true
        val p = smart.analyze(said)
        assertTrue(p.undecided && !p.confident && p.amountMinor == null)
        assertEquals("a login is still kept away from plain notes", SmartKind.SECRET, smart.analyze("gmail password abcd1234").kind)
    }

    @Test
    fun whatWasSavedCanBeTakenBackOrPutRight() = runBlocking {
        finance.ensureSeeded()
        recordRepo.save(com.lifora.core.model.records.Record("", RecordKind.TASK, title = "আগের কাজ", status = "TODO"))
        val shop = com.lifora.core.model.smart.SmartProposal(SmartKind.SHOPPING, 1.0, "চাল", "", items = listOf(com.lifora.core.model.smart.BuyItem("চাল", "2")))
        smart.saveAll(listOf(shop))
        val first = recordRepo.observeKind(RecordKind.SHOPPING).first().single()
        val spent = com.lifora.core.model.smart.SmartProposal(SmartKind.EXPENSE, 1.0, "চা", "", amountMinor = 6000)
        val task = com.lifora.core.model.smart.SmartProposal(SmartKind.TASK, 1.0, "রহিমকে কল", "")
        val lend = com.lifora.core.model.smart.SmartProposal(SmartKind.LEND, 1.0, "ধার", "", amountMinor = 50000, person = "রহিম")
        val cards = smart.saveAll(listOf(spent, task, lend, shop.copy(items = listOf(com.lifora.core.model.smart.BuyItem("চাল", "3"), com.lifora.core.model.smart.BuyItem("ডাল", "1")))))
        assertEquals(4, cards.size)
        assertTrue(cards.all { it.made.isNotEmpty() && !it.kept })
        assertNotNull("saved with the account that was filled in", cards[0].p.accountId)

        // Put right: the new amount, once.
        val right = smart.replace(cards[0], cards[0].p.copy(amountMinor = 7000))
        assertEquals(7000L, txns.allActive().single { it.type == com.lifora.core.model.finance.TxnType.EXPENSE }.amountMinor)
        // It was a note after all.
        val note = smart.replace(cards[1], cards[1].p.copy(kind = SmartKind.NOTE))
        assertEquals(listOf("আগের কাজ"), recordRepo.observeKind(RecordKind.TASK).first().map { it.title })
        // Without an amount it cannot be saved: the old one stays.
        assertEquals(right, smart.replace(right, right.p.copy(amountMinor = null)))

        listOf(right, note, cards[2], cards[3]).forEach { smart.undo(it) }
        assertTrue(txns.allActive().isEmpty())
        assertTrue(ledger.dues.first().isEmpty())
        assertTrue(recordRepo.observeKind(RecordKind.NOTE).first().isEmpty())
        assertEquals("the list is as it was", listOf(first.title to first.data), recordRepo.observeKind(RecordKind.SHOPPING).first().map { it.title to it.data })
    }

    private val received = "Money Received. Amount: Tk 500.00 Sender: 01912345678 TxnID: 7A8B9C0D Balance: Tk 900.00"
    private suspend fun came(text: String, by: com.lifora.core.model.finance.MoneySource = com.lifora.core.model.finance.MoneySource.SMS, r: com.lifora.core.data.capture.MoneyReconciler = reconciler) =
        r.ingest(com.lifora.core.model.finance.MoneyMessages.parse("com.konasl.nagad", text)!!, text, by)

    @Test
    fun oneTransactionComesOnceHoweverOftenItIsSeen() = runBlocking {
        finance.ensureSeeded()
        // The SMS, the app and the screen at the same moment.
        val all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.lifora.core.model.finance.MoneySource.entries.map { by -> async { came(received, by) } }.map { it.await() }
        }
        assertEquals(1, all.count { !it.merged })
        val item = inbox.items.first().single()
        val p = smart.analyzeItem(item)
        assertEquals(SmartKind.INCOME, p.kind)
        val nagad = finance.saveAccount(finance.catalog.first().accounts.first().account.copy(id = "", name = "N", systemKey = null, type = com.lifora.core.model.finance.AccountType.NAGAD))
        assertEquals(AcceptResult.SAVED, smart.accept(item, p.copy(accountId = nagad), corrected = false))
        assertEquals("a second tap adds nothing", AcceptResult.ALREADY, smart.accept(item, p.copy(accountId = nagad), corrected = false))
        assertEquals(1, txns.allActive().size)

        assertTrue("after it was saved", came(received).merged)
        // Weeks later, when its details are long gone.
        val later = com.lifora.core.data.capture.MoneyReconciler(inbox, txns, Clock.offset(clock, java.time.Duration.ofDays(40)), context)
        assertTrue(came(received, r = later).merged)
        assertTrue(inbox.items.first().isEmpty())
        val other = came(received.replace("7A8B9C0D", "7A8B9C0E"))
        assertTrue("another id is another transaction", !other.merged && !other.flagged)
    }

    @Test
    fun aTransactionAddedByHandIsKnownToo() = runBlocking {
        finance.ensureSeeded()
        val cash = finance.catalog.first().accounts.first().account.id
        val t = com.lifora.core.model.finance.Transaction(id = "", type = com.lifora.core.model.finance.TxnType.INCOME, amountMinor = 50_000, currency = "BDT", occurredAt = 1, accountId = cash, description = "রহিম, TrxID 7A8B9C0D")
        val id = txns.save(t)
        assertTrue(came(received).merged)
        // Two notes of one message in the Inbox: only one gets into Finance.
        val note = inbox.items.first { l -> l.none() }.let { inbox.capture(received)!! }
        val item = inbox.items.first().first { it.id == note }
        assertEquals(AcceptResult.ALREADY, smart.accept(item, smart.analyze(item.text), corrected = false))
        assertEquals(listOf(id), txns.allActive().map { it.id })
    }

    @Test
    fun theSecondHalfOfAMoveIsNotLostWhenTheFirstIsFiled() = runBlocking {
        finance.ensureSeeded()
        val out = "Your A/C 1234 has been debited BDT 500.00. Balance BDT 10.00"
        val first = reconciler.ingest(com.lifora.core.model.finance.MoneyMessages.parse("", out)!!, out)
        inbox.moveToTrash(first.inboxId!!)
        assertTrue(!came(received).merged)
    }

    @Test
    fun aProjectIsOpenedByItselfAndOnlyOnce() = runBlocking {
        fun p(kind: SmartKind, title: String) = com.lifora.core.model.smart.SmartProposal(kind, 0.95, title, "")
        val saved = smart.saveAll(listOf(p(SmartKind.TASK, "লোগো আঁকা").copy(newProject = "পাখি"), p(SmartKind.PROJECT, "পাখি").copy(body = "পাখির অ্যাপ")))
        val project = recordRepo.observeKind(RecordKind.PROJECT).first().single()
        assertEquals("পাখি" to "পাখির অ্যাপ", project.title to project.body)
        assertEquals(project.id, recordRepo.observeKind(RecordKind.TASK).first().single().projectId)
        smart.undo(saved[1])
        assertEquals("only what this card added is taken back", listOf("পাখি" to ""), recordRepo.observeKind(RecordKind.PROJECT).first().map { it.title to it.body })
    }
}
