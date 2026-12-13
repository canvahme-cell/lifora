package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.AccountDeleteMode
import com.lifora.core.data.finance.FinanceToolsRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.SpaceEntity.Companion.PERSONAL_SPACE_ID
import com.lifora.core.database.entity.TxnEntity
import com.lifora.core.model.finance.Reconcile
import com.lifora.core.model.finance.ReconcileMode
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
class FinanceToolsRepoTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val tools = FinanceToolsRepository(db, db.financeDao(), db.txnDao(), db.dueDao(), Clock.systemUTC())

    @After fun close() = db.close()

    private suspend fun account(id: String, type: String = "CASH", opening: Long = 1_000_00) =
        db.financeDao().upsertAccount(AccountEntity(id, PERSONAL_SPACE_ID, id, null, type, "BDT", opening, null, createdAt = 1, updatedAt = 1))

    private suspend fun txn(id: String, type: String, amount: Long, acc: String, at: Long = 1_000, to: String? = null, refDue: String? = null, due: String? = null, pay: String? = null) =
        db.txnDao().upsert(TxnEntity(id, PERSONAL_SPACE_ID, type, amount, "BDT", at, acc, to, null, null, null, null, null, "", due, pay, null, refDue, 1, 1))

    private suspend fun balances(): Map<String, Long> = db.financeDao().observeBalances().first().associate { it.accountId to it.balance }

    @Test fun matchAllThreeWaysThenUndo() = runBlocking {
        account("cash"); account("bank", "BANK", 5_000_00); account("bkash", "BKASH", 0)
        txn("e", "EXPENSE", 200_00, "cash")
        val before = balances()
        val accounts = db.financeDao().allAccounts().map { com.lifora.core.model.finance.Account(it.id, it.name, null, com.lifora.core.model.finance.AccountType.valueOf(it.type), it.currency, it.openingBalanceMinor) }
        val real = mapOf("cash" to 700_00L, "bank" to 5_200_00L, "bkash" to 50_00L)
        val modes = mapOf("bank" to ReconcileMode.OPENING, "bkash" to ReconcileMode.FORGOTTEN)
        val undo = tools.reconcile(Reconcile.plan(accounts, before, real, modes), "adj", "forgot")
        assertEquals(real, balances())
        tools.undo(undo)
        assertEquals(before, balances())
    }

    @Test fun removeFromHistoryKeepsTheBalance() = runBlocking {
        account("cash"); account("bank", "BANK", 0)
        txn("e", "EXPENSE", 30_00, "cash"); txn("t", "TRANSFER", 100_00, "cash", to = "bank")
        val before = balances()
        tools.delete(listOf("e", "t"), keepBalance = true, note = "kept")
        assertEquals(before, balances())
        assertTrue(db.txnDao().get("e")!!.deletedAt != null)
    }

    @Test fun deleteASaleWithItsDueAndPaymentsThenUndo() = runBlocking {
        account("cash")
        db.dueDao().upsert(DueEntity("d1", PERSONAL_SPACE_ID, "pp", null, "RECEIVABLE", 50_00, "BDT", 0, null, accountId = null, originTxnId = null, createdAt = 1, updatedAt = 1))
        txn("sale", "INCOME", 50_00, "cash", refDue = "d1")
        txn("paid", "REPAYMENT_RECEIVED", 20_00, "cash", due = "d1", pay = "p1")
        db.dueDao().upsertPayment(DuePaymentEntity("p1", PERSONAL_SPACE_ID, "d1", 20_00, 0, "cash", "paid", createdAt = 1, updatedAt = 1))
        val before = balances()
        val undo = tools.delete(listOf("sale"), keepBalance = false, note = "")
        assertTrue(db.dueDao().get("d1")!!.deletedAt != null)
        assertTrue(db.txnDao().get("paid")!!.deletedAt != null)
        assertTrue(db.dueDao().getPayment("p1")!!.deletedAt != null)
        tools.undo(undo)
        assertEquals(before, balances())
        assertEquals(null, db.dueDao().get("d1")!!.deletedAt)
    }

    @Test fun closingTheBooksKeepsTodaysBalance() = runBlocking {
        account("cash"); account("bank", "BANK", 0)
        txn("old", "EXPENSE", 30_00, "cash", at = 1_000); txn("oldT", "TRANSFER", 100_00, "cash", at = 2_000, to = "bank")
        txn("new", "INCOME", 70_00, "cash", at = 9_000)
        val before = balances()
        val (plan, undo) = tools.closeBefore(5_000)
        assertEquals(setOf("old", "oldT"), plan.txnIds)
        assertEquals(before, balances())
        tools.undo(undo)
        assertEquals(before, balances())
    }

    @Test fun auditThenSafeFixLeavesNoSafeIssues() = runBlocking {
        account("cash")
        txn("self", "TRANSFER", 30_00, "cash", to = "cash")
        db.dueDao().upsert(DueEntity("d1", PERSONAL_SPACE_ID, "pp", null, "RECEIVABLE", 50_00, "BDT", 0, null, accountId = null, originTxnId = null, createdAt = 1, updatedAt = 1, deletedAt = 5))
        txn("stray", "INCOME", 50_00, "cash", refDue = "d1")
        val issues = tools.audit("BDT", emptySet())
        assertEquals(2, issues.count { it.safe })
        tools.fixSafe(issues)
        assertTrue(tools.audit("BDT", emptySet()).none { it.safe })
    }

    @Test fun removingAnAccountKeepsTheOtherBalanceOrMovesItsMoney() = runBlocking {
        account("cash"); account("bank", "BANK", 0); account("wallet", "CASH", 300_00)
        txn("t", "TRANSFER", 100_00, "cash", to = "bank")
        txn("w", "EXPENSE", 20_00, "wallet")
        val bankBefore = balances().getValue("bank")
        assertNotNull(tools.deleteAccount("cash", AccountDeleteMode.TRASH_WITH_TXNS, null, "kept"))
        assertEquals(bankBefore, balances().getValue("bank"))
        // Moving: the target ends with both balances.
        val sum = balances().getValue("wallet") + balances().getValue("bank")
        assertNotNull(tools.deleteAccount("wallet", AccountDeleteMode.MOVE_TXNS, "bank", "moved"))
        assertEquals(sum, balances().getValue("bank"))
        // Bring the cash account back from Trash: its transactions return and the correction made for it goes.
        val bankNow = balances().getValue("bank")
        tools.restore("cash")
        assertTrue(balances().containsKey("cash"))
        assertEquals(bankNow, balances().getValue("bank"))
    }

    @Test fun removeIntoOpeningBalanceKeepsTheBalanceWithoutNewEntries() = runBlocking {
        account("cash"); account("bank", "BANK", 0)
        txn("e", "EXPENSE", 30_00, "cash"); txn("t", "TRANSFER", 100_00, "cash", to = "bank")
        val before = balances()
        val countBefore = db.txnDao().allActive().size
        val undo = tools.delete(listOf("e", "t"), keepBalance = true, note = "", intoOpening = true)
        assertEquals(before, balances())
        assertEquals(countBefore - 2, db.txnDao().allActive().size)
        tools.undo(undo)
        assertEquals(before, balances())
        assertEquals(countBefore, db.txnDao().allActive().size)
    }
}
