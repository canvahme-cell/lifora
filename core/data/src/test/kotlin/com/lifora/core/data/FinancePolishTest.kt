package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.finance.SalesRepository
import com.lifora.core.data.finance.PlanningRepository
import com.lifora.core.data.finance.BudgetMath
import com.lifora.core.model.finance.Recurring
import com.lifora.core.model.finance.RepeatRule
import com.lifora.core.model.finance.Schedules
import com.lifora.core.model.finance.Budget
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
class FinancePolishTest {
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

    private val planning = PlanningRepository(db.planningDao(), txns, clock)

    @After
    fun close() = db.close()

    private suspend fun balance(id: String): Long = finance.catalog.first().accounts.first { it.account.id == id }.balanceMinor

    @Test
    fun monthlyBillKeepsMonthEnd() {
        val zone = java.time.ZoneOffset.UTC
        val jan31 = java.time.LocalDate.of(2026, 1, 31).atStartOfDay(zone).toInstant().toEpochMilli()
        val next = Schedules.next(jan31, RepeatRule.MONTHLY, 1, zone)
        assertEquals(java.time.LocalDate.of(2026, 2, 28), java.time.Instant.ofEpochMilli(next).atZone(zone).toLocalDate())
    }

    @Test
    fun markPaidRecordsAndAdvances() = runBlocking {
        finance.ensureSeeded()
        val start = clock.millis() - 40L * 86_400_000
        val id = planning.saveRecurring(
            Recurring("", "Rent", TxnType.EXPENSE, 8_000_00, "BDT", "acc_cash", "bu_personal", "cat_rent", rule = RepeatRule.MONTHLY, nextDueAt = start),
        )
        planning.markPaid(id, 7_500_00)
        assertEquals(-7_500_00L, balance("acc_cash"))
        val r = planning.recurring.first().single()
        assertTrue(r.nextDueAt > start)
        planning.skip(id)
        assertEquals(1, txns.allActive().size)

        // Automatic bills catch up on every missed date.
        val auto = planning.saveRecurring(
            Recurring("", "Salary", TxnType.INCOME, 30_000_00, "BDT", "acc_cash", rule = RepeatRule.MONTHLY, nextDueAt = start, autoPost = true),
        )
        val posted = planning.postDueAutomatic()
        assertTrue(posted >= 2)
        assertTrue(planning.recurring.first().first { it.id == auto }.nextDueAt > clock.millis())
    }

    @Test
    fun budgetCountsChildCategoriesAndPaymentsCanBeEdited() = runBlocking {
        finance.ensureSeeded()
        txns.save(Transaction("", TxnType.EXPENSE, 500_00, "BDT", clock.millis(), "acc_cash", categoryId = "cat_groceries", businessUnitId = "bu_personal"))
        txns.save(Transaction("", TxnType.EXPENSE, 200_00, "BDT", clock.millis(), "acc_cash", categoryId = "cat_rickshaw", businessUnitId = "bu_personal"))
        val cat = finance.catalog.first()
        val food = Budget("b", "cat_food", null, 1_000_00)
        assertEquals(500_00L, BudgetMath.spent(food, txns.allActive(), { cat.topCategoryOf(it) }) { it.amountMinor })

        val person = finance.savePerson(Person("", "Rahim"))
        val dueId = ledger.saveDue(Due("", person, null, DueDirection.RECEIVABLE, 1_000_00, "BDT", clock.millis(), null), "acc_cash")
        val pay = ledger.addPayment(dueId, 300_00, clock.millis(), "acc_cash", "")
        ledger.updatePayment(pay, 400_00, clock.millis(), "acc_cash", "fixed")
        assertEquals(600_00L, ledger.dues.first().single().remainingMinor)
        assertEquals(-700_00L - 1_000_00 + 400_00, balance("acc_cash"))
        ledger.updatePayment(pay, 400_00, clock.millis(), null, "cash not tracked")
        assertEquals(-700_00L - 1_000_00, balance("acc_cash"))
    }
}
