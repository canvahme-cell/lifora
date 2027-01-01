package com.lifora.core.model

import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.finance.MoneyReconcile
import com.lifora.core.model.finance.MoneySource
import com.lifora.core.model.finance.MoneyText
import com.lifora.core.model.finance.MoneyReconcile.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyReconcileTest {
    private val t0 = 1_000_000_000_000L
    private fun rec(
        id: String, at: Long = t0, provider: AccountType = AccountType.BKASH, amount: Long = 200_000,
        incoming: Boolean = false, cp: String = "", ref: String = "",
    ) = MoneyCaptureRecord(id, at, provider, amount, incoming, cp, ref)

    @Test
    fun noneRecentIsCreate() {
        assertEquals(Decision.Create, MoneyReconcile.decide(emptyList(), rec("x")))
    }

    @Test
    fun sharedTrxIdIsDuplicate() {
        val existing = rec("a", ref = "DKI5NCCFD5")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 60_000, ref = "dki5nccfd5", cp = "01700000000"))
        assertEquals(Decision.Duplicate(existing), d)
    }

    @Test
    fun sameAmountDifferentPhoneIsCreate() {
        // The case to protect: same ৳2,000, same minute, two different recipients → two transactions.
        val existing = rec("a", cp = "01711111111")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 30_000, cp = "01822222222"))
        assertEquals(Decision.Create, d)
    }

    @Test
    fun samePhoneWithinWindowIsDuplicate() {
        val existing = rec("a", cp = "01712345678")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 120_000, cp = "8801712345678"))
        assertEquals(Decision.Duplicate(existing), d)
    }

    @Test
    fun oneSideMissingPartyEnrichesAsDuplicate() {
        // Cross-source: one source printed the phone, the other did not.
        val existing = rec("a", cp = "")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 5_000, cp = "01712345678"))
        assertEquals(Decision.Duplicate(existing), d)
    }

    @Test
    fun bothMissingPartyIsPossible() {
        val existing = rec("a", cp = "")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 5_000, cp = ""))
        assertTrue(d is Decision.Possible)
    }

    @Test
    fun outsideWindowIsCreate() {
        val existing = rec("a", cp = "01712345678")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 20 * 60_000, cp = "01712345678"))
        assertEquals(Decision.Create, d)
    }

    @Test
    fun differentDirectionSameProviderIsCreate() {
        // Same provider, opposite direction → not a self-transfer (a transfer moves between two different accounts).
        val existing = rec("a", incoming = true, cp = "01712345678")
        val d = MoneyReconcile.decide(listOf(existing), rec("b", at = t0 + 5_000, incoming = false, cp = "01712345678"))
        assertEquals(Decision.Create, d)
    }

    @Test
    fun oppositeLegDifferentProviderIsTransfer() {
        // A bank debit of 500 and a bKash credit of 500 within the window → the two legs of one self-transfer.
        val bankOut = rec("a", provider = AccountType.BANK, incoming = false, amount = 50_000)
        val d = MoneyReconcile.decide(listOf(bankOut), rec("b", at = t0 + 90_000, provider = AccountType.BKASH, incoming = true, amount = 50_000))
        assertEquals(Decision.PossibleTransfer(bankOut), d)
    }

    private val min = 60_000L
    private fun seen(id: String, at: Long, by: MoneySource, text: String, cp: String = "", ref: String = "") =
        rec(id, at, AccountType.NAGAD, 50_000, true, cp, ref).copy(sources = setOf(by), texts = setOf(MoneyText.key(text)))

    @Test
    fun twoIdsOfAWalletAreTwoTransactions() {
        val a = rec("a", cp = "01712345678", ref = "AAAA1111")
        assertEquals("the same person sent the same amount twice", Decision.Create, MoneyReconcile.decide(listOf(a), rec("b", at = t0 + min, cp = "01712345678", ref = "BBBB2222")))
    }

    @Test
    fun theSmsAndTheAppTellOfOneTransaction() {
        val app = seen("a", t0, MoneySource.NOTIFICATION, "Received Tk 500")
        assertEquals(Decision.Duplicate(app), MoneyReconcile.decide(listOf(app), seen("b", t0 + min, MoneySource.SMS, "Money Received Tk 500 TxnID 7A8B9C0D", ref = "7A8B9C0D")))
        assertTrue("a late SMS is only marked", MoneyReconcile.decide(listOf(app), seen("b", t0 + 60 * min, MoneySource.SMS, "Money Received Tk 500 TxnID 7A8B9C0D", ref = "7A8B9C0D")) is Decision.Possible)
        assertEquals("the app tells of a second one", Decision.Create, MoneyReconcile.decide(listOf(app), seen("b", t0 + 60 * min, MoneySource.NOTIFICATION, "Received Tk 500 again")))
        val named = seen("a", t0, MoneySource.NOTIFICATION, "x", cp = "01711111111")
        assertEquals("someone else sent it", Decision.Create, MoneyReconcile.decide(listOf(named), seen("b", t0 + 60 * min, MoneySource.SMS, "y", cp = "01822222222")))
    }

    @Test
    fun theSameWordsAgain() {
        val plain = seen("a", t0, MoneySource.NOTIFICATION, "Received Tk 500")
        assertEquals("shown again at once", Decision.Duplicate(plain), MoneyReconcile.decide(listOf(plain), seen("b", t0 + min, MoneySource.NOTIFICATION, "Received Tk 500")))
        assertTrue("later it may be another one", MoneyReconcile.decide(listOf(plain), seen("b", t0 + 60 * min, MoneySource.NOTIFICATION, "Received Tk 500")) is Decision.Possible)
        val once = seen("a", t0, MoneySource.NOTIFICATION, "Received Tk 500. Balance Tk 900")
        assertEquals("the balance cannot be the same twice", Decision.Duplicate(once), MoneyReconcile.decide(listOf(once), seen("b", t0 + 300 * min, MoneySource.NOTIFICATION, "Received Tk 500.  Balance Tk 900")))
    }

    @Test
    fun thePhoneCompanyAndTheWalletTellOfOnePurchase() {
        val told = rec("a", provider = AccountType.OTHER, amount = 4_900).copy(kind = "mobile pack", payee = "Grameenphone", sources = setOf(MoneySource.NOTIFICATION))
        val paid = rec("b", at = t0 + 20_000, amount = 4_900, ref = "DLA1BCDEFJ").copy(kind = "payment", sources = setOf(MoneySource.NOTIFICATION))
        assertEquals(Decision.Duplicate(told), MoneyReconcile.decide(listOf(told), paid))
        assertEquals("either first", Decision.Duplicate(paid), MoneyReconcile.decide(listOf(paid), told))
        assertEquals("money sent to someone is another thing", Decision.Create, MoneyReconcile.decide(listOf(paid.copy(kind = "send money")), told))
        assertEquals("another phone", Decision.Create, MoneyReconcile.decide(listOf(paid.copy(kind = "recharge", counterparty = "01711111111")), told.copy(counterparty = "01822222222")))
        assertEquals("money that came in is no half of it", Decision.Create, MoneyReconcile.decide(listOf(rec("c", amount = 4_900, incoming = true)), told))
        assertEquals("nor for the wallet's word", Decision.Create, MoneyReconcile.decide(listOf(rec("c", amount = 4_900, incoming = true, provider = AccountType.NAGAD)), paid.copy(kind = "recharge")))
    }
}
