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
}
