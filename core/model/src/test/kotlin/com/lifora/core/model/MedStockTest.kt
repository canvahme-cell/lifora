package com.lifora.core.model

import com.lifora.core.model.records.MedStock
import com.lifora.core.model.records.Medicine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MedStockTest {
    @Test fun stock() {
        val m = Medicine("Napa", amounts = listOf(1.0, 0.0, 0.5), times = listOf("08:00", "21:00"), stock = 6.0)
        assertEquals(0.5, MedStock.amountAt(m, "21:00"), 0.0)
        assertEquals(1.0, MedStock.amountAt(m, "08:00"), 0.0)
        assertEquals(4, m.daysLeft())
        assertTrue(!MedStock.low(m))
        assertTrue(MedStock.low(m.copy(stock = 4.0)))
    }
}
