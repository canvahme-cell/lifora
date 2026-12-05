package com.lifora.core.data

import com.lifora.core.data.capture.MoneyCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyCaptureTest {
    @Test
    fun copiedBkashMessageIsRecognised() {
        val sms = "You have received Tk 1,500.00 from 01712345678. Fee Tk 0.00. Balance Tk 5,230.50. TrxID BK12AB34CD at 05/12/2026 18:20"
        assertEquals(Triple("BKASH", "INCOME", "1500.00"), MoneyCapture.read(sms))
    }

    @Test
    fun copiedNagadCashOutIsATransfer() {
        val sms = "Cash Out Tk 2000.00 successful. Charge Tk 25.00. TxnID: 7NAGAD99X. Balance Tk 300.00 - Nagad"
        assertEquals("TRANSFER", MoneyCapture.read(sms)?.second)
    }

    @Test
    fun otpIsIgnored() {
        assertNull(MoneyCapture.read("Your bKash verification code is 123456. Do not share your PIN or OTP."))
    }
}
