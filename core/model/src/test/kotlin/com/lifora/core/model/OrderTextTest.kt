package com.lifora.core.model

import com.lifora.core.model.finance.OrderLine
import com.lifora.core.model.finance.OrderText
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderTextTest {
    @Test fun banglaOrder() {
        val d = OrderText.parse("আসসালামু আলাইকুম\nচাল ৫ কেজি\nডাল ২ কেজি ১২০ টাকা\n2 pcs shirt @ 450\nনাম: রহিম\n01712-345678\nঠিকানা: মিরপুর ১০")
        assertEquals(OrderLine("চাল", "5", "kg"), d.lines[0])
        assertEquals(OrderLine("ডাল", "2", "kg", "120"), d.lines[1])
        assertEquals(OrderLine("shirt", "2", "pcs", "450"), d.lines[2])
        assertEquals(3, d.lines.size)
        assertEquals("রহিম", d.customer)
        assertEquals("01712345678", d.phone)
        assertEquals("মিরপুর 10", d.address)
    }

    @Test fun shortForms() {
        assertEquals(OrderLine("Rice", "3"), OrderText.line("Rice x3"))
        assertEquals(OrderLine("ডিম", "2", "hali"), OrderText.line(OrderText.latin("ডিম ২ হালি")))
        assertEquals(null, OrderText.line("500"))
    }
}
