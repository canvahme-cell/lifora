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

    // Bank-app success screens (text as the Accessibility reader concatenates it): CellFin NPSB and PI Banking.
    @Test
    fun bankReceiptScreens() {
        val npsb = MoneyMessages.parse(
            "com.ibbl.cellfin",
            "NPSB Transfer Tr Id 9600000000000001 Date 14/12/2026 12:23 PM From 20500000000000000 Title AL EXAMPLE " +
                "To Account 1210000000000000 Title Jahid Example Amount 16,050.00 Fee 8.70 Vat 1.30 Total 16,060.00 Bank Example Bank PLC",
        )!!
        assertEquals(AccountType.BANK, npsb.provider)
        assertFalse(npsb.incoming)
        assertEquals(1_605_000L, npsb.amountMinor) // the Amount, not the Total
        assertEquals("9600000000000001", npsb.reference)
        assertEquals("", npsb.counterparty) // a long account number is not mistaken for a phone

        val pi = MoneyMessages.parse(
            "",
            "Fund Transfer Successful Sender 436*******514 Receiver 4360000000000 Transaction ID 2026120808-2-1181810 " +
                "Date & Time 08-DEC-2026 08:04 PM Amount BDT 10,000.00 Bank CH.(incl. VAT) BDT 0.00 receipt from PI Banking.",
        )!!
        assertEquals(AccountType.BANK, pi.provider)
        assertFalse(pi.incoming)
        assertEquals(1_000_000L, pi.amountMinor)
    }

    // A bank-account debit that names a bKash wallet as the destination is still a BANK movement, not a bKash one.
    @Test
    fun bankDebitToWalletIsBank() {
        val out = MoneyMessages.parse("", "BDT 500 has been debited from your A/C ***514 and credited to bKash wallet 01700000000 on 14-DEC-26 through PI Banking. A/C Bal:3681.87")!!
        assertEquals(AccountType.BANK, out.provider)
        assertFalse(out.incoming)
        assertEquals(50_000L, out.amountMinor)
        // The matching wallet-side SMS is the bKash receipt of the same money.
        val inc = MoneyMessages.parse("", "You have received deposit from iBanking of Tk 500.00 from Example Bank. Fee Tk 0.00. Balance Tk 633.55. TrxID DLE6TDVQSE at 14/12/2026 15:21")!!
        assertEquals(AccountType.BKASH, inc.provider)
        assertTrue(inc.incoming)
        assertEquals(50_000L, inc.amountMinor)
    }

    // A notification too terse for text to classify falls back to the app's package.
    @Test
    fun terseNotificationUsesPackage() {
        val m = MoneyMessages.parse("com.dbbl.nexus.pay", "You sent BDT 1,200.00 successfully")!!
        assertEquals(AccountType.BANK, m.provider)
        assertEquals(120_000L, m.amountMinor)
    }

    // The counterparty must come from a real standalone phone, never a 10-digit run inside a Tr Id / account number.
    @Test
    fun phoneIsNotTakenFromALongNumber() {
        val m = MoneyMessages.parse("", "Payment of Tk 50.00 to shopbd is successful. Balance Tk 10.00. TrxID 9626121400045425 at 14/12/2026")!!
        assertEquals("", m.counterparty)
        val r = MoneyMessages.parse("", "You have received Tk 50.00 from 01712345678. Balance Tk 60.00. TrxID DKI5NCCFD5")!!
        assertEquals("01712345678", r.counterparty)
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

    @Test
    fun whatIdentifiesATransaction() {
        fun ref(source: String, t: String) = MoneyMessages.parse(source, t)!!.reference
        assertEquals("the whole number, not only its day", "2026120808-2-1181810", ref("", "Fund Transfer Successful Transaction ID 2026120808-2-1181810 Amount BDT 10,000.00 PI Banking."))
        assertEquals("", ref("bKash", "You have received Tk 500.00 from 01712345678. Ref RENT2026. Balance Tk 900.00"))
        assertEquals("what the sender typed is no id", "BL45ABC123", ref("bKash", "You have received Tk 500.00 from 01712345678. Ref RENT2026. Balance Tk 900.00. TrxID BL45ABC123"))
        assertEquals("REF998877", ref("DBBL", "Your A/C 1234 has been debited BDT 500.00. Ref No: REF998877"))
        assertTrue(com.lifora.core.model.smart.Batch.holds("Received • TrxID BL45ABC123", "bl45abc123"))
        assertFalse(com.lifora.core.model.smart.Batch.holds("TrxID 2026120808-2-1181810", "2026120808"))
    }

    @Test
    fun receivedMoneyIsIncome() {
        val money = com.lifora.core.model.smart.CaughtMoney(emptyList(), com.lifora.core.model.smart.MoneyPlace(emptyList(), emptyList(), com.lifora.core.model.smart.MoneyDefaults(), emptyList()), emptyList())
        fun kind(source: String, t: String) = MoneyMessages.parse(source, t)!!.let { m ->
            money.kindOf(com.lifora.core.model.finance.MoneyCaptureRecord("", 0, m.provider, m.amountMinor, m.incoming, m.counterparty, m.reference, kind = m.kind))
        }
        val income = com.lifora.core.model.smart.SmartKind.INCOME
        assertEquals(income, kind("com.konasl.nagad", "Money Received. Amount: Tk 500.00 Sender: 01912345678 TxnID: 7A8B9C0D Balance: Tk 900.00"))
        assertEquals(income, kind("com.konasl.nagad", "Cash In Received. Amount: Tk 500.00 Uddokta: 01912345678 TxnID: 7A8B9C0D"))
        assertEquals("an advert in it changes nothing", income, kind("com.konasl.nagad", "Money Received Tk 500.00 from 01912345678. Add Money for free from any card!"))
        assertEquals(com.lifora.core.model.smart.SmartKind.TRANSFER, kind("com.konasl.nagad", "Add Money from Card successful. Amount: Tk 500.00 TxnID: 7A8B9C0E"))
        assertEquals(com.lifora.core.model.smart.SmartKind.TRANSFER, kind("com.konasl.nagad", "Cash Out Tk 500.00 successful. TxnID: 7A8B9C0F"))
    }
}
