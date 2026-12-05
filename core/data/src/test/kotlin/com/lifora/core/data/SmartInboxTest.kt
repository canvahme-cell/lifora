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
    private val txns = TransactionRepository(db.txnDao(), db.dueDao(), context, clock, searchProvider)
    private val inbox = InboxRepository(db.inboxDao(), clock, searchProvider)
    private var saved: String? = null
    private val storage = object : BrainStorage {
        override fun read() = saved
        override fun write(text: String) { saved = text }
    }
    private val smart = SmartInboxRepository(storage, recordRepo, txns, finance, inbox)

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
}
