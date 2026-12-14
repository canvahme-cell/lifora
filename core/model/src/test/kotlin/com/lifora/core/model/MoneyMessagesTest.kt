package com.lifora.core.model

import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyMessagesTest {
    @Test
    fun bkashReceivedAndCashOut() {
        val r = MoneyMessages.parse("com.bKash.customerapp", "You have received Tk 1,500.00 from 01712345678. Ref 123. Fee Tk 0.00. Balance Tk 3,250.50. TrxID BL45ABC123 at 05/12/2026 10:15")!!
        assertEquals(AccountType.BKASH, r.provider)
        assertTrue(r.incoming)
        assertEquals(150000L, r.amountMinor)
        assertEquals("01712345678", r.counterparty)
        assertEquals("BL45ABC123", r.reference)
        val c = MoneyMessages.parse("bKash", "Cash Out Tk 1,000.00 to 01812345678 successful. Fee Tk 18.50. Balance Tk 2,231.50. TrxID BL46XYZ789")!!
        assertFalse(c.incoming)
        assertEquals(100000L, c.amountMinor)
        assertEquals(1850L, c.feeMinor)
    }

    @Test
    fun nagadBankAndNoise() {
        val n = MoneyMessages.parse("com.konasl.nagad", "Money Received. Amount: Tk 500.00 Sender: 01912345678 TxnID: 7A8B9C0D Balance: Tk 900.00")!!
        assertEquals(AccountType.NAGAD, n.provider)
        assertEquals(50000L, n.amountMinor)
        val b = MoneyMessages.parse("DBBL", "Your A/C XXXX1234 has been debited with BDT 5,000.00 on 05-12-2026. Avl Bal BDT 20,000.00")!!
        assertEquals(AccountType.BANK, b.provider)
        assertFalse(b.incoming)
        assertEquals(500000L, b.amountMinor)
        assertNull(MoneyMessages.parse("com.bKash.customerapp", "Your bKash verification code is 123456"))
        assertNull(MoneyMessages.parse("com.whatsapp", "Rahim: sent you a photo"))
    }

    // A bank P2P SMS names both sides; "debited from your a/c" must win over "credited to <recipient>" (was read as income).
    @Test
    fun bankP2pDirectionFollowsYourAccount() {
        val out = MoneyMessages.parse("", "BDT 10000 has been debited from your a/c ***514 and credited to ACME TRADERS on 08-DEC-26 through PI Banking.A/C Bal:5581.87")!!
        assertEquals(AccountType.BANK, out.provider)
        assertFalse(out.incoming)
        assertEquals(1_000_000L, out.amountMinor)
        val inc = MoneyMessages.parse("", "BDT 3000 has been credited to your a/c ***514 from JOHN DOE on 29-NOV-26 through PI Banking.A/C Bal:15581.87")!!
        assertTrue(inc.incoming)
        assertEquals(300_000L, inc.amountMinor)
    }

    // CellFin states the amount with no "Tk" word: the labelled-amount fallback must still catch it.
    @Test
    fun labelledAmountWithoutCurrencyWord() {
        val m = MoneyMessages.parse("", "CellFin\nSend Money bKash Successful.\nFrom: 20500000000000000\nbKash Wallet: 01700000002\nAmount: 6000.00")!!
        assertEquals(AccountType.BKASH, m.provider)
        assertFalse(m.incoming)
        assertEquals(600_000L, m.amountMinor)
    }

    // A few more real SMS shapes: merchant payment (out), P2P receive (in), cash-in (in) — amounts and direction.
    @Test
    fun commonBkashShapes() {
        val pay = MoneyMessages.parse("", "Payment of Tk 790.00 to examplemerchantbd is successful. Balance Tk 123.55. TrxID DLE5STFTGX at 14/12/2026 08:39")!!
        assertFalse(pay.incoming); assertEquals(79_000L, pay.amountMinor)
        val recv = MoneyMessages.parse("", "You have received Tk 2,000.00 from 01700000000. Fee Tk 0.00. Balance Tk 2,014.05. TrxID DKI5NCCFD5 at 18/11/2026 21:17")!!
        assertTrue(recv.incoming); assertEquals(200_000L, recv.amountMinor)
        val cashIn = MoneyMessages.parse("", "Cash In Tk 1,000.00 from 01700000001 successful. Fee Tk 0.00. Balance Tk 9,947.77. TrxID DKH8LXH0OI at 17/11/2026 21:43")!!
        assertTrue(cashIn.incoming); assertEquals(100_000L, cashIn.amountMinor)
    }
}
