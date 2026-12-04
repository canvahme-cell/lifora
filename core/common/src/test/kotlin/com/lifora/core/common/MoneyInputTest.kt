package com.lifora.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyInputTest {
    @Test
    fun parsing() {
        assertEquals(85_000L, MoneyInput.toMinor("850"))
        assertEquals(85_050L, MoneyInput.toMinor("850.5"))
        assertEquals(1_250_75L, MoneyInput.toMinor("1,250.75"))
        assertEquals(42_000L, MoneyInput.toMinor("৪২০"))
        assertEquals(50L, MoneyInput.toMinor(".5"))
        assertEquals(12_34L, MoneyInput.toMinor("12.345")) // extra decimals dropped
        assertNull(MoneyInput.toMinor(""))
        assertNull(MoneyInput.toMinor("abc"))
        assertEquals(1_500L, MoneyInput.toMinor("1500", minorDigits = 0))
    }

    @Test
    fun formattingForEdit() {
        assertEquals("850", MoneyInput.fromMinor(85_000))
        assertEquals("850.5", MoneyInput.fromMinor(85_050))
        assertEquals("0.05", MoneyInput.fromMinor(5))
    }

    @Test
    fun sanitizeKeepsOneDot() {
        assertEquals("12.34", MoneyInput.sanitize("12.3.4"))
        assertEquals("0.", MoneyInput.sanitize("."))
    }
}
