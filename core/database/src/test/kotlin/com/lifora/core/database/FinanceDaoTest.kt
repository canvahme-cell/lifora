package com.lifora.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.TxnEntity
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FinanceDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LiforaDatabase::class.java)
        .allowMainThreadQueries().build()

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LiforaDatabase::class.java)

    @After
    fun close() = db.close()

    private fun acc(id: String, opening: Long) = AccountEntity(id, "s", id, null, "CASH", "BDT", opening, null, createdAt = 0, updatedAt = 0)

    private fun txn(id: String, type: TxnType, amount: Long, acc: String, to: String? = null, toAmount: Long? = null, deleted: Long? = null) =
        TxnEntity(id, "s", type.name, amount, "BDT", 1, acc, to, toAmount, null, null, null, null, "", null, null, createdAt = 0, updatedAt = 0, deletedAt = deleted)

    @Test
    fun balanceSqlMatchesFinanceMath() = runBlocking {
        val f = db.financeDao()
        val t = db.txnDao()
        f.upsertAccount(acc("cash", 1_000_00))
        f.upsertAccount(acc("bkash", 0))
        f.upsertAccount(acc("usd", 0))
        val rows = listOf(
            txn("1", TxnType.EXPENSE, 850_00, "cash"),
            txn("2", TxnType.INCOME, 2_000_00, "cash"),
            txn("3", TxnType.TRANSFER, 300_00, "cash", "bkash"),
            txn("4", TxnType.LOAN_GIVEN, 500_00, "cash"),
            txn("5", TxnType.REPAYMENT_RECEIVED, 200_00, "cash"),
            txn("6", TxnType.LOAN_TAKEN, 1_000_00, "bkash"),
            txn("7", TxnType.REPAYMENT_PAID, 400_00, "bkash"),
            txn("8", TxnType.BUSINESS_TRANSFER, 5_000_00, "cash", "cash"),
            txn("9", TxnType.TRANSFER, 10_00, "usd", "bkash", 1_225_00),
            txn("10", TxnType.EXPENSE, 99_999_00, "cash", deleted = 5), // in Trash: ignored
        )
        rows.forEach { t.upsert(it) }

        val sql = f.observeBalances().first().associate { it.accountId to it.balance }
        val model = rows.filter { it.deletedAt == null }.map {
            Transaction(it.id, TxnType.valueOf(it.type), it.amountMinor, it.currency, 1, it.accountId, it.toAccountId, it.toAmountMinor)
        }
        listOf("cash" to 1_000_00L, "bkash" to 0L, "usd" to 0L).forEach { (id, opening) ->
            val expected = FinanceMath.balance(Account(id, id, null, AccountType.CASH, "BDT", opening), model)
            assertEquals("balance of $id", expected, sql[id])
        }
        assertEquals(1_550_00L, sql["cash"])
        assertEquals(300_00L + 1_000_00 - 400_00 + 1_225_00, sql["bkash"])
    }

    @Test
    fun dueRemainingIgnoresTrashedPayments() = runBlocking {
        val d = db.dueDao()
        d.upsert(DueEntity("d", "s", "p", null, "RECEIVABLE", 5_000_00, "BDT", 0, null, "", "", null, null, 0, 0))
        d.upsertPayment(DuePaymentEntity("p1", "s", "d", 2_000_00, 1, null, null, "", 0, 0))
        d.upsertPayment(DuePaymentEntity("p2", "s", "d", 1_000_00, 2, null, null, "", 0, 0, deletedAt = 3))
        assertEquals(2_000_00L, d.observeAll().first().single().paid)
    }

    @Test
    fun upgradeFrom10KeepsTheOldChats() {
        migrations.createDatabase("mig10.db", 10).apply {
            execSQL("INSERT INTO chat_thread (id, title, created_at, updated_at, deleted_at) VALUES ('t','Old',1,2,NULL)")
            execSQL("INSERT INTO chat_message (id, thread_id, role, text, provider, model, tokens_in, tokens_out, error, at) VALUES ('m','t','user','hello','','',0,0,0,2)")
            close()
        }
        val upgraded = migrations.runMigrationsAndValidate("mig10.db", 11, true)
        upgraded.query("SELECT t.pinned, t.cards, m.text, m.data FROM chat_thread t JOIN chat_message m ON m.thread_id = t.id").use {
            it.moveToFirst()
            assertEquals(listOf("0", "", "hello", ""), (0..3).map { c -> it.getString(c) })
        }
        upgraded.query("SELECT (SELECT COUNT(*) FROM ai_memory) + (SELECT COUNT(*) FROM ai_skill) + (SELECT COUNT(*) FROM ai_skill_version)").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun upgradeFrom11KeepsTheUsage() {
        migrations.createDatabase("mig11.db", 11).apply {
            execSQL("INSERT INTO ai_usage (id, at, task, connection_id, connection_name, model, tokens_in, tokens_out, usd_micro, duration_ms, ok, error, attempt) VALUES ('u',1,'INBOX','c','C','m',900,20,5,100,1,'',1)")
            close()
        }
        migrations.runMigrationsAndValidate("mig11.db", 12, true).query("SELECT tokens_in, tokens_kept FROM ai_usage").use {
            it.moveToFirst()
            assertEquals(900 to 0, it.getInt(0) to it.getInt(1))
        }
    }

    @Test
    fun upgradeFrom12KeepsTheUsageAndCountsItAsBefore() = kotlinx.coroutines.runBlocking {
        migrations.createDatabase("mig12.db", 12).apply {
            execSQL("INSERT INTO ai_usage (id, at, task, connection_id, connection_name, model, tokens_in, tokens_out, usd_micro, duration_ms, ok, error, attempt, tokens_kept) VALUES ('u',1,'INBOX','c','C','m',900,20,5,100,1,'',1,300)")
            close()
        }
        migrations.runMigrationsAndValidate("mig12.db", 13, true).query("SELECT tokens_in, tokens_kept, turn, step, used_for FROM ai_usage").use {
            it.moveToFirst()
            assertEquals(listOf("900", "300", "", "", ""), (0..4).map { c -> it.getString(c) })
        }
    }

    @Test
    fun aTalkIsCountedAsTheAssistantWhicheverModelsDidIt() = kotlinx.coroutines.runBlocking {
        fun call(id: String, task: String, usedFor: String) = com.lifora.core.database.entity.AiUsageEntity(id, 1, task, "c", "C", "m", 100, 10, 0, 5, true, usedFor = usedFor)
        listOf(call("1", "INBOX", "ASSISTANT"), call("2", "ASSISTANT", "ASSISTANT"), call("3", "INBOX", "")).forEach { db.aiUsageDao().insert(it) }
        assertEquals(mapOf("ASSISTANT" to 2, "INBOX" to 1), db.aiUsageDao().observeTasksFor("c").first().associate { it.key to it.requests })
    }

    @Test
    fun upgradeFrom1AKeepsInboxData() {
        migrations.createDatabase("mig.db", 1).apply {
            execSQL("INSERT INTO space (id, name, is_personal, owner_id, created_at, updated_at, deleted_at, server_rev, dirty) VALUES ('s','Personal',1,NULL,0,0,NULL,0,1)")
            execSQL("INSERT INTO inbox_item (id, space_id, text, kind, created_at, updated_at, created_by, deleted_at, server_rev, dirty) VALUES ('i','s','keep me','text',0,0,NULL,NULL,0,1)")
            close()
        }
        val upgraded = migrations.runMigrationsAndValidate("mig.db", 2, true)
        upgraded.query("SELECT text FROM inbox_item").use {
            it.moveToFirst()
            assertEquals("keep me", it.getString(0))
        }
        upgraded.query("SELECT COUNT(*) FROM txn").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun upgradeFrom1BKeepsMoneyData() {
        migrations.createDatabase("mig2.db", 2).apply {
            execSQL("INSERT INTO person (id, space_id, name, phone, relationship, note, created_at, updated_at, deleted_at, server_rev, dirty) VALUES ('p','s','Rahim','','','',0,0,NULL,0,1)")
            close()
        }
        val upgraded = migrations.runMigrationsAndValidate("mig2.db", 3, true)
        upgraded.query("SELECT name, address FROM person").use {
            it.moveToFirst()
            assertEquals("Rahim", it.getString(0))
            assertEquals("", it.getString(1))
        }
        upgraded.query("SELECT COUNT(*) FROM record").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun upgradeFrom1DKeepsPeopleAndTransactions() {
        migrations.createDatabase("mig3.db", 3).apply {
            execSQL("INSERT INTO person (id, space_id, name, phone, relationship, note, address, created_at, updated_at, deleted_at, server_rev, dirty) VALUES ('p','s','Rahim','017','','','Khulna',0,0,NULL,0,1)")
            execSQL(
                "INSERT INTO txn (id, space_id, type, amount_minor, currency, occurred_at, account_id, description, created_at, updated_at, server_rev, dirty) " +
                    "VALUES ('t','s','INCOME',500,'BDT',1,'a','',0,0,0,1)",
            )
            close()
        }
        val upgraded = migrations.runMigrationsAndValidate("mig3.db", 4, true)
        upgraded.query("SELECT address, roles, alt_phone FROM person").use {
            it.moveToFirst()
            assertEquals("Khulna", it.getString(0))
            assertEquals("", it.getString(1))
            assertEquals("", it.getString(2))
        }
        upgraded.query("SELECT amount_minor, doc_kind FROM txn").use {
            it.moveToFirst()
            assertEquals(500, it.getInt(0))
            assertTrue(it.isNull(1))
        }
    }
}
