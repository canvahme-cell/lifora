package com.lifora.core.model

import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.finance.MoneyReconcile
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
}
