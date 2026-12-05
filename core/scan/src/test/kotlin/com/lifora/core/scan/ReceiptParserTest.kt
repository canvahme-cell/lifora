package com.lifora.core.scan

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReceiptParserTest {
    @Test
    fun readsATypicalShopReceipt() {
        val text = """
            Shwapno
            Gulshan 1, Dhaka
            Date: 04/12/2026
            Milk 1L        90.00
            Rice 5kg       450.00
            Eggs 12        150
            Subtotal       690.00
            VAT 5%          34.50
            Grand Total    724.50
            Cash           1000
        """.trimIndent()
        val r = ReceiptParser.parse(text)
        assertEquals("Shwapno", r.shop)
        assertEquals(LocalDate.of(2026, 12, 4), r.date)
        assertEquals(72450L, r.totalMinor)
        assertEquals(listOf("Milk 1L", "Rice 5kg", "Eggs 12"), r.items.map { it.name })
        assertEquals(45000L, r.items[1].totalMinor)
    }

    @Test
    fun banglaDigitsAndWords() {
        val r = ReceiptParser.parse("মুদি দোকান\nচাল ৫ কেজি ৪৫০\nমোট ১,২৫০.৫০")
        assertEquals(125050L, r.totalMinor)
        assertEquals("চাল ৫ কেজি", r.items.first().name)
    }
}
