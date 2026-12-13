package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.finance.SalesRepository
import com.lifora.core.data.finance.DocInput
import com.lifora.core.model.finance.DocKind
import com.lifora.core.model.finance.TxnLine
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.PersonRole
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.secrets.UnlockResult
import com.lifora.core.data.secrets.VaultState
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.security.vault.BiometricVaultKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FinanceV2Test {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val clock = Clock.systemUTC()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = SettingsRepository(context)
    private val indexer = com.lifora.core.data.records.SearchIndexer(db.searchDao())
    private val recordRepo = com.lifora.core.data.records.RecordRepository(db, db.recordDao(), indexer, clock)
    private val searchRepo = com.lifora.core.data.records.SearchRepository(db.searchDao(), indexer, recordRepo, db.recordDao(), db.financeDao(), db.txnDao(), db.dueDao(), db.inboxDao())
    private val searchProvider = javax.inject.Provider { searchRepo }
    private val finance = FinanceRepository(db.financeDao(), settings, clock, searchProvider)
    private val txns = TransactionRepository(db, db.txnDao(), db.dueDao(), context, clock, searchProvider)
    private val ledger = LedgerRepository(db, db.dueDao(), db.txnDao(), clock, searchProvider)

    private val sales = SalesRepository(db, db.salesDao(), txns, ledger, clock)

    @After
    fun close() = db.close()

    private suspend fun balance(id: String): Long = finance.catalog.first().accounts.first { it.account.id == id }.balanceMinor

    @Test
    fun creditSaleCountsFullProfitButOnlyPaidCash() = runBlocking {
        finance.ensureSeeded()
        val fish = finance.saveBusinessUnit(null, "Fish", 0xFF10B981, "store", false)
        val bkash = finance.saveAccount(Account("", "bKash Fish", null, AccountType.BKASH, "BDT", 0, fish))
        val rahim = finance.savePerson(Person("", "Rahim", roles = setOf(PersonRole.CUSTOMER)))
        assertEquals(setOf(PersonRole.CUSTOMER), finance.catalog.first().personById[rahim]!!.roles)

        // 20 kg at 250 = 5,000; cost 180/kg; 3,000 paid now, 2,000 on credit.
        val id = sales.save(
            DocInput(
                DocKind.SALE, fish, bkash, "BDT", rahim, clock.millis(),
                listOf(TxnLine("", "", null, "Rui fish", 20_000, "kg", 250_00, 180_00)),
                paidMinor = 3_000_00,
            ),
        )
        assertEquals(3_000_00L, balance(bkash))
        val all = txns.allActive()
        assertEquals(5_000_00L, Reports.summary(all, fish).incomeMinor)
        val due = ledger.dues.first().single()
        assertEquals(2_000_00L, due.remainingMinor)
        assertEquals(DueDirection.RECEIVABLE, due.due.direction)
        val doc = sales.docs.first().single()
        assertEquals(5_000_00L - 3_600_00L, doc.marginMinor)
        // The item is remembered with its prices.
        val item = sales.items.first().single()
        assertEquals(250_00L, item.salePriceMinor)
        assertEquals(180_00L, item.costPriceMinor)

        // Collect 2,000 later: cash catches up, profit does not change.
        ledger.addPayment(due.due.id, 2_000_00, clock.millis(), bkash, "")
        assertEquals(5_000_00L, balance(bkash))
        assertEquals(5_000_00L, Reports.summary(txns.allActive(), fish).incomeMinor)

        // Deleting the sale takes its due along; restoring brings both back.
        txns.moveToTrash(id)
        assertTrue(ledger.dues.first().isEmpty())
        txns.restore(id)
        assertEquals(1, ledger.dues.first().size)
    }

    @Test
    fun ownerDrawAndAdjustmentNeverChangeProfit() = runBlocking {
        finance.ensureSeeded()
        val fish = finance.saveBusinessUnit(null, "Fish", 0xFF10B981, "store", false)
        val fishCash = finance.saveAccount(Account("", "Fish cash", null, AccountType.CASH, "BDT", 10_000_00, fish))
        val personalCash = "acc_cash"
        val personal = "bu_personal"
        txns.save(Transaction("", TxnType.BUSINESS_TRANSFER, 4_000_00, "BDT", clock.millis(), fishCash, toAccountId = personalCash, businessUnitId = fish, toBusinessUnitId = personal))
        assertEquals(6_000_00L, balance(fishCash))
        assertEquals(4_000_00L, balance(personalCash))
        val s = Reports.summary(txns.allActive(), fish)
        assertEquals(0L, s.profitMinor)
        assertEquals(4_000_00L, s.transferOutMinor)

        // Counted cash is 5,900: a correction of −100 that is not an expense.
        txns.adjustBalance(fishCash, "BDT", balance(fishCash), 5_900_00, clock.millis(), "counted")
        assertEquals(5_900_00L, balance(fishCash))
        assertEquals(0L, Reports.summary(txns.allActive(), fish).expenseMinor)
        assertEquals(null, txns.adjustBalance(fishCash, "BDT", 5_900_00, 5_900_00, clock.millis(), ""))
    }

    @Test
    fun purchaseOnCreditCreatesPayable() = runBlocking {
        finance.ensureSeeded()
        val supplier = finance.savePerson(Person("", "Karim"))
        sales.save(
            DocInput(
                DocKind.PURCHASE, "bu_personal", "acc_cash", "BDT", supplier, clock.millis(),
                listOf(TxnLine("", "", null, "Feed", 2_000, "bag", 1_500_00)), discountMinor = 100_00, paidMinor = 1_000_00,
            ),
        )
        assertEquals(-1_000_00L, balance("acc_cash"))
        val due = ledger.dues.first().single()
        assertEquals(DueDirection.PAYABLE, due.due.direction)
        assertEquals(1_900_00L, due.remainingMinor)
        assertEquals(2_900_00L, Reports.summary(txns.allActive(), "bu_personal").expenseMinor)
        assertEquals(1_500_00L, sales.items.first().single().costPriceMinor)
    }
}
