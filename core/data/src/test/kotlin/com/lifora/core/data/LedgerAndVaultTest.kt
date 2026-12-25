package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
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
class LedgerAndVaultTest {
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

    @After
    fun close() = db.close()

    private suspend fun cash(): Long = finance.catalog.first().accounts.first { it.account.systemKey == "cash" }.balanceMinor

    @Test
    fun lendCollectPartlyAndTrash() = runBlocking {
        finance.ensureSeeded()
        finance.ensureSeeded() // idempotent
        val cat = finance.catalog.first()
        assertEquals(1, cat.businessUnits.size)
        assertTrue(cat.categories.size > 40)
        val cashId = cat.accounts.single().account.id

        txns.save(Transaction("", TxnType.INCOME, 10_000_00, "BDT", 1, cashId, businessUnitId = cat.businessUnits[0].id))
        val rahim = finance.savePerson(Person("", "Rahim"))
        // "Gave Rahim 5000 tk, he will return on the 15th"
        val dueId = ledger.saveDue(Due("", rahim, null, DueDirection.RECEIVABLE, 5_000_00, "BDT", 2, dueAt = 1_000), cashId)
        assertEquals(5_000_00, cash())

        ledger.addPayment(dueId, 2_000_00, 3, cashId, "first part")
        assertEquals(7_000_00, cash())
        val state = ledger.dues.first().single()
        assertEquals(3_000_00, state.remainingMinor)
        assertTrue(state.overdue(now = 2_000))

        // Income/expense reports must not see loans or repayments.
        val all = txns.observeRange(0, Long.MAX_VALUE).first()
        assertEquals(10_000_00, all.filter { it.type.affectsProfit }.sumOf { it.amountMinor })

        // Editing the amount keeps the loan transaction in step.
        ledger.saveDue(Due(dueId, rahim, null, DueDirection.RECEIVABLE, 6_000_00, "BDT", 2, dueAt = 1_000), cashId)
        assertEquals(6_000_00, cash())

        ledger.moveToTrash(dueId)
        assertEquals(10_000_00, cash())
        assertTrue(ledger.dues.first().isEmpty())
        ledger.restore(dueId)
        assertEquals(6_000_00, cash())
        assertEquals(4_000_00, ledger.dues.first().single().remainingMinor)
    }

    @Test
    fun vaultSetupUnlockRecover() = runBlocking {
        val vault = SecretsRepository(context, db.secretDao(), BiometricVaultKey(), clock, Dispatchers.IO, scope, com.lifora.core.security.FileCipher(context, com.lifora.core.security.KeystoreCipher()))
        if (vault.state.value != VaultState.NOT_SET_UP) vault.resetVault()
        val code = vault.setUp("master pass 1".toCharArray())
        assertEquals(VaultState.UNLOCKED, vault.state.first { it == VaultState.UNLOCKED })
        val id = vault.save(SecretItem("", template = "LOGIN", title = "Gmail", fields = listOf(SecretField("f", "password", type = FieldType.PASSWORD, value = "s3cret"))))
        assertEquals("s3cret", vault.items.first().single { it.id == id }.fields.single().value)

        // Nothing readable is stored.
        val raw = db.secretDao().all().single().ciphertext
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("s3cret"))
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("Gmail"))

        vault.lock()
        assertTrue(vault.items.first().isEmpty())
        assertTrue(vault.unlock("wrong".toCharArray()) is UnlockResult.Wrong)
        assertEquals(UnlockResult.Success, vault.unlock("master pass 1".toCharArray()))
        assertEquals("Gmail", vault.items.first().single().title)

        vault.lock()
        assertFalse(vault.recover("AAAAA-BBBBB", "x".toCharArray()))
        assertTrue(vault.recover(code.lowercase(), "new pass 2".toCharArray()))
        vault.lock()
        assertTrue(vault.unlock("master pass 1".toCharArray()) is UnlockResult.Wrong)
        assertEquals(UnlockResult.Success, vault.unlock("new pass 2".toCharArray()))
        assertTrue(vault.changePassword("new pass 2".toCharArray(), "third 3".toCharArray()))
        vault.lock()
        assertEquals(UnlockResult.Success, vault.unlock("third 3".toCharArray()))
        assertEquals(1, vault.items.first().size)
    }

    @Test
    fun encryptedBackupMovesToANewPhone() = runBlocking {
        val vault = SecretsRepository(context, db.secretDao(), BiometricVaultKey(), clock, Dispatchers.IO, scope, com.lifora.core.security.FileCipher(context, com.lifora.core.security.KeystoreCipher()))
        if (vault.state.value != VaultState.NOT_SET_UP) vault.resetVault()
        vault.setUp("master pass 1".toCharArray())
        vault.save(SecretItem(id = "", title = "GitHub", fields = listOf(SecretField("p", type = FieldType.PASSWORD, value = "s3cret"))))
        val pkg = vault.exportPackage()
        assertFalse("secrets must stay encrypted in the file", pkg.contains("s3cret"))

        // A second phone: its own database, no vault yet.
        val db2 = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
        val phone2 = SecretsRepository(context, db2.secretDao(), BiometricVaultKey(), clock, Dispatchers.IO, scope, com.lifora.core.security.FileCipher(context, com.lifora.core.security.KeystoreCipher()))
        phone2.resetVault()
        assertEquals(null, phone2.importPackage(pkg, "wrong password".toCharArray()))
        val r = phone2.importPackage(pkg, "master pass 1".toCharArray())!!
        assertEquals(1, r.added)
        assertEquals("s3cret", phone2.items.first().single().fields.single().value)

        // Importing again changes nothing; a newer edit on phone 1 wins.
        assertEquals(1, phone2.importPackage(pkg, "master pass 1".toCharArray())!!.unchanged)
        db2.close()
    }

    @Test
    fun googlePasswordsImportWithoutDuplicates() = runBlocking {
        val vault = SecretsRepository(context, db.secretDao(), BiometricVaultKey(), clock, Dispatchers.IO, scope, com.lifora.core.security.FileCipher(context, com.lifora.core.security.KeystoreCipher()))
        if (vault.state.value != VaultState.NOT_SET_UP) vault.resetVault()
        vault.setUp("master pass 1".toCharArray())
        val csv = "name,url,username,password,note\ngithub.com,https://github.com/login,me,pw1,\nbKash,android://x@com.bkash.customerapp/,017,1234,\n"
        val entries = com.lifora.core.model.secrets.PasswordImport.entries(csv)!!
        val first = vault.importLogins(entries)
        assertEquals(2, first.added)
        // The same file again adds nothing; a changed password updates the login.
        assertEquals(2, vault.importLogins(entries).skipped)
        val changed = com.lifora.core.model.secrets.PasswordImport.entries(csv.replace("pw1", "pw2"))!!
        val r = vault.importLogins(changed)
        assertEquals(1, r.updated)
        assertEquals(2, vault.items.first().size)
        assertEquals("pw2", com.lifora.core.model.secrets.AutofillMatch.password(vault.items.first().first { it.title == "github.com" }))
        assertTrue(vault.autofillMatches("com.bkash.customerapp", null).isNotEmpty())
    }
}
