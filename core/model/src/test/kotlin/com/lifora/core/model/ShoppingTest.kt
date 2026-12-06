package com.lifora.core.model

import com.lifora.core.model.records.PricePoint
import com.lifora.core.model.records.Shopping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShoppingTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    @Test
    fun trendAndCheapestShop() {
        val pts = listOf(
            PricePoint("rice", "shopA", 7000, now - 20 * day),
            PricePoint("rice", "shopB", 6800, now - 10 * day),
            PricePoint("rice", "shopA", 7600, now - 1 * day),
        )
        val t = Shopping.trend("rice", pts, now)!!
        assertEquals(11, t.changePercent)
        assertTrue(t.alert)
        assertEquals("shopB", t.cheapestPlace)
    }

    @Test
    fun suggestsWhatIsDueAgain() {
        val pts = listOf(PricePoint("oil", null, 1, now - 60 * day), PricePoint("oil", null, 1, now - 30 * day), PricePoint("salt", null, 1, now - 2 * day))
        assertEquals(listOf("oil"), Shopping.dueAgain(pts, emptySet(), now))
        assertTrue(Shopping.dueAgain(pts, setOf("oil"), now).isEmpty())
    }

    @Test
    fun readsExpiryDates() {
        assertEquals(LocalDate.of(2031, 3, 14), Shopping.expiryDate("PASSPORT\nDate of Expiry 14 MAR 2031\nAuthority DIP/DHAKA"))
        assertEquals(LocalDate.of(2027, 1, 5), Shopping.expiryDate("Valid until: 05/01/2027"))
        assertNull(Shopping.expiryDate("Date of Birth 01 Jan 1990"))
    }
}
