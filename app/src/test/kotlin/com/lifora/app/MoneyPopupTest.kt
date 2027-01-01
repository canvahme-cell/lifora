package com.lifora.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.app.money.MoneyPopupActivity
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import javax.inject.Inject

/** The pop-up for money read from a message or a screen: everything is chosen and saved in it. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w380dp-h800dp-xxhdpi")
class MoneyPopupTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createEmptyComposeRule()
    @Inject lateinit var reconciler: com.lifora.core.data.capture.MoneyReconciler
    @Inject lateinit var finance: com.lifora.core.data.finance.FinanceRepository
    @Inject lateinit var txns: com.lifora.core.data.finance.TransactionRepository
    @Inject lateinit var inbox: com.lifora.core.data.inbox.InboxRepository
    private lateinit var cash: String
    private lateinit var bkash: String

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        hilt.inject()
        runBlocking {
            finance.ensureSeeded()
            val a = finance.catalog.first().accounts.map { it.account }.first { it.type == AccountType.CASH }
            cash = a.id
            fun new(name: String, type: AccountType) = a.copy(id = "", name = name, systemKey = null, type = type)
            bkash = finance.saveAccount(new("My bKash", AccountType.BKASH))
            finance.saveAccount(new("City Bank", AccountType.BANK))
            finance.saveAccount(new("Dutch Bank", AccountType.BANK))
        }
    }

    private fun catch(type: AccountType, incoming: Boolean, minor: Long, kind: String, ref: String) =
        runBlocking { reconciler.ingest(MoneyMessage(type, incoming, minor, counterparty = "01700000000", reference = ref, kind = kind), "x").inboxId!! }
    private fun intent(id: String) = Intent(ApplicationProvider.getApplicationContext(), MoneyPopupActivity::class.java).putExtra("inboxId", id)
    private fun see(t: String) = compose.waitUntilAtLeastOneExists(hasText(t), 10_000)
    private fun tap(t: String) { see(t); compose.onAllNodes(hasText(t).and(hasClickAction())).onLast().performScrollTo().performClick() }
    private fun shot(n: String) { compose.waitForIdle(); compose.onAllNodes(isRoot()).onLast().captureRoboImage("build/screens/money_$n.png") }
    private fun saved(n: Int) = runBlocking { compose.waitUntil(10_000) { runBlocking { txns.allActive().size == n } }; txns.allActive() }

    @Test
    fun anExpenseIsSavedWithTheCategoryChosenInIt() {
        val id = catch(AccountType.BKASH, false, 50000, "payment", "AAA1")
        ActivityScenario.launch<MoneyPopupActivity>(intent(id)).use {
            see("My bKash"); shot("1_expense")
            tap("Other")
            shot("2_category")
            val food = runBlocking { finance.catalog.first().categories.first { c -> c.systemKey == "food" }.id }
            tap("Food"); tap("Add expense")
            val t = saved(1).single()
            assertEquals(listOf(TxnType.EXPENSE, bkash, food, 50000L), listOf(t.type, t.accountId, t.categoryId, t.amountMinor))
            assertEquals("Payment • 01700000000 • TrxID AAA1", t.description)
            see("Added to Finance"); shot("3_saved")
        }
    }

    @Test
    fun whatIsShownIsWhatIsSaved() {
        val cat = runBlocking { finance.catalog.first().categories }
        fun key(k: String) = cat.first { it.systemKey == k }.id
        runBlocking { txns.save(com.lifora.core.model.finance.Transaction(id = "", type = TxnType.EXPENSE, amountMinor = 100, currency = "BDT", occurredAt = 1, accountId = cash, categoryId = key("food"))) }
        ActivityScenario.launch<MoneyPopupActivity>(intent(catch(AccountType.BKASH, false, 5000, "payment", "DDD1"))).use {
            see("Other"); tap("Add expense")
            assertEquals("not the category used last", key("other_expense"), saved(2).last().categoryId)
        }
    }

    @Test
    fun aTransferIsChosenAndSavedInItAndTheNextOneFollows() {
        val id = catch(AccountType.BKASH, false, 120000, "send money", "BBB1")
        val second = catch(AccountType.BKASH, false, 30000, "cash out", "BBB2")
        ActivityScenario.launch<MoneyPopupActivity>(intent(id)).use { s ->
            see("My bKash")
            s.onActivity { a -> a.startActivity(intent(second)); androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(a, intent(second)) }
            see("1 more waiting")
            tap("Transfer")
            see("Choose the account first"); shot("4_transfer")
            tap("City Bank"); shot("5_ready")
            tap("Save transfer")
            val t = saved(1).single()
            val bank = runBlocking { finance.catalog.first().accounts.first { it.account.name == "City Bank" }.account.id }
            assertEquals(listOf(TxnType.TRANSFER, bkash, bank), listOf(t.type, t.accountId, t.toAccountId))
            compose.waitUntil(10_000) { compose.onAllNodes(hasText("1 more waiting")).fetchSemanticsNodes().isEmpty() && compose.onAllNodes(hasText("Save transfer")).fetchSemanticsNodes().isNotEmpty() }
            tap("Save transfer")
            assertTrue("cash out goes to cash", saved(2).any { it.accountId == bkash && it.toAccountId == cash && it.amountMinor == 30000L })
        }
        // The pop-up is closed right after the money was saved: the Inbox lines still go.
        assertTrue(runBlocking { kotlinx.coroutines.withTimeoutOrNull(10_000) { inbox.items.first { it.isEmpty() } } != null })
    }

    @Test
    fun withTwoBanksItAsksWhichAndASecondMessageMakesItATransfer() {
        val id = catch(AccountType.BANK, true, 70000, "credited", "")
        ActivityScenario.launch<MoneyPopupActivity>(intent(id)).use {
            see("Choose the account first"); see("Dutch Bank"); shot("6_which_bank")
            tap("City Bank"); see("Add income")
            catch(AccountType.BKASH, false, 70000, "send money", "CCC1")
            see("Choose the account first"); see("Tap to choose"); shot("7_became_transfer")
            tap("Dutch Bank"); tap("Save transfer")
            val t = saved(1).single()
            assertEquals(listOf(TxnType.TRANSFER, bkash), listOf(t.type, t.accountId))
        }
    }

    @Test
    fun itOpensOnceAndAPerhapsIsOnlyToldQuietly() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val posted = org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.NotificationManager::class.java))
        fun came(ref: String, text: String) {
            val m = MoneyMessage(AccountType.NAGAD, true, 50000, reference = ref, kind = "received")
            com.lifora.app.money.MoneyPopup.announce(app, m, runBlocking { reconciler.ingest(m, text, com.lifora.core.model.finance.MoneySource.NOTIFICATION) })
        }
        fun opened() = org.robolectric.Shadows.shadowOf(app).nextStartedActivity?.component?.className
        came("NAG12345", "one"); assertEquals(MoneyPopupActivity::class.java.name, opened())
        came("NAG12345", "two"); assertEquals("the same one", null, opened())
        assertEquals(0, posted.size())
        came("", "three"); assertEquals("perhaps the same one", null, opened())
        assertEquals(1, posted.size())
    }

    @Test
    fun aPackFromThePhoneCompanysAppAndItsBkashMessageAreOneExpense() {
        fun came(source: String, text: String) = runBlocking {
            reconciler.ingest(com.lifora.core.model.finance.MoneyMessages.parse(source, text)!!, text, com.lifora.core.model.finance.MoneySource.NOTIFICATION)
        }
        val first = came("com.portonics.mygp", "Payment successful. 1 GB 7 Days pack ৳49")
        ActivityScenario.launch<MoneyPopupActivity>(intent(first.inboxId!!)).use {
            see("Choose the account first"); shot("8_sim")
            val second = came("bKash", "Payment Tk 49.00 to Grameenphone Ltd-RM123 successful. Balance Tk 451.00. TrxID DLA1BCDEFJ at 01/01/2027 10:00")
            assertEquals(first.inboxId to true, second.inboxId to second.merged)
            see("Add expense"); shot("9_sim_paid")
            tap("Add expense")
            val t = saved(1).single()
            val recharge = runBlocking { finance.catalog.first().categories.first { it.systemKey == "mobile_recharge" }.id }
            assertEquals(listOf(TxnType.EXPENSE, bkash, recharge, 4900L), listOf(t.type, t.accountId, t.categoryId, t.amountMinor))
            assertEquals("Mobile pack • Grameenphone • TrxID DLA1BCDEFJ", t.description)
        }
    }

    @Test
    fun aPackBoughtWithTheSimsOwnBalanceIsLeftOut() {
        val text = "You have successfully purchased 1GB 3 days pack at Tk 38"
        val id = runBlocking { reconciler.ingest(com.lifora.core.model.finance.MoneyMessages.parse("Banglalink", text)!!, text, com.lifora.core.model.finance.MoneySource.SMS).inboxId!! }
        ActivityScenario.launch<MoneyPopupActivity>(intent(id)).use { tap("From SIM balance, do not count") }
        assertTrue(runBlocking { kotlinx.coroutines.withTimeoutOrNull(10_000) { inbox.items.first { it.isEmpty() } } != null })
        assertTrue(runBlocking { txns.allActive().isEmpty() })
    }

    @Test
    fun receivedMoneyIsIncomeAlsoWhenPaidInAtAnAgent() {
        ActivityScenario.launch<MoneyPopupActivity>(intent(catch(AccountType.BKASH, true, 50000, "cash in", "EEE1"))).use {
            see("My bKash"); tap("Add income")
            assertEquals(TxnType.INCOME, saved(1).single().type)
        }
    }

    @Inject lateinit var tools: com.lifora.core.ai.AssistantTools
    @Inject lateinit var records: com.lifora.core.data.records.RecordRepository

    @Test
    fun theAssistantSeesAProjectWithAllInIt() = runBlocking {
        fun r(kind: com.lifora.core.model.records.RecordKind, title: String, project: String? = null) = com.lifora.core.model.records.Record("", kind, title = title, projectId = project)
        val id = records.save(r(com.lifora.core.model.records.RecordKind.PROJECT, "Garden"))
        records.save(r(com.lifora.core.model.records.RecordKind.PROJECT, "Shop"))
        records.save(r(com.lifora.core.model.records.RecordKind.TASK, "Buy seeds", id))
        records.save(r(com.lifora.core.model.records.RecordKind.IDEA, "Roof plants", id))
        val one = tools.run("project", """{"name":"গার্ডেন"}""")
        assertTrue(one, "Garden" in one && "Buy seeds" in one && "Roof plants" in one && "Shop" !in one)
        val all = tools.run("project", "{}")
        assertTrue(all, "2 projects" in all && "Garden" in all && "Shop" in all)
        assertTrue("Garden" in tools.run("project", """{"name":"zzzz"}"""))
    }
}
