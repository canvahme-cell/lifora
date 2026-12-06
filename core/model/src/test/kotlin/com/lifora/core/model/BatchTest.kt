package com.lifora.core.model

import com.lifora.core.model.smart.Batch
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchTest {
    @Test
    fun splitsPastedSmsAndKeepsNotesWhole() {
        val sms = """
            You have received Tk 500.00 from 01711111111. Fee Tk 0.00. Balance Tk 1,200.00. TrxID 9F1A2B3C4D at 01/12/2026 10:00
            Cash Out Tk 1,000.00 to 01822222222 successful. Fee Tk 18.50. Balance Tk 181.50. TrxID 9F1A2B3C4E at 02/12/2026 11:00
            Payment Tk 250.00 to Daraz successful. TrxID 9F1A2B3C4F at 03/12/2026
        """.trimIndent()
        val parts = Batch.split(sms)
        assertEquals(3, parts.size)
        assertEquals("9F1A2B3C4E", Batch.trxId(parts[1]))
        assertEquals(1, Batch.split("কাল বাজার করতে হবে, ডিম আর চাল\nআর ওষুধ").size)
        assertEquals(1, Batch.split("Cash In Tk 500 TrxID ABC12345").size)
    }

    @Test
    fun splitsParagraphs() {
        assertEquals(2, Batch.split("বাজার ৫০০ টাকা\n\nরিকশা ৬০ টাকা").size)
        assertEquals(1, Batch.split("মিটিং নোট\n\nপরের সপ্তাহে আবার").size)
    }
}
