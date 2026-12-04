package com.lifora.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberFormatTest {
    private val sa = NumberStyle(southAsianGrouping = true)
    private val intl = NumberStyle(southAsianGrouping = false)

    @Test
    fun `south asian grouping`() {
        assertEquals("0", NumberFormat.formatInteger(0, sa))
        assertEquals("999", NumberFormat.formatInteger(999, sa))
        assertEquals("1,000", NumberFormat.formatInteger(1_000, sa))
        assertEquals("12,34,567", NumberFormat.formatInteger(1_234_567, sa))
        assertEquals("1,00,00,000", NumberFormat.formatInteger(10_000_000, sa))
        assertEquals("-12,34,567", NumberFormat.formatInteger(-1_234_567, sa))
    }

    @Test
    fun `international grouping`() {
        assertEquals("1,234,567", NumberFormat.formatInteger(1_234_567, intl))
        assertEquals("10,000,000", NumberFormat.formatInteger(10_000_000, intl))
    }

    @Test
    fun `bangla digits`() {
        assertEquals("১২,৩৪,৫৬৭", NumberFormat.formatInteger(1_234_567, NumberStyle(banglaDigits = true)))
        assertEquals("০১২৩৪৫৬৭৮৯", Digits.toBangla("0123456789"))
        assertEquals("0123456789", Digits.toLatin("০১২৩৪৫৬৭৮৯"))
        assertEquals("৳ 50", "৳ " + Digits.toLatin("৫০"))
    }

    @Test
    fun `minor units`() {
        assertEquals("850", NumberFormat.formatMinor(85_000, 2, sa))
        assertEquals("850.50", NumberFormat.formatMinor(85_050, 2, sa))
        assertEquals("850.05", NumberFormat.formatMinor(85_005, 2, sa))
        assertEquals("850.00", NumberFormat.formatMinor(85_000, 2, sa, alwaysShowDecimals = true))
        assertEquals("1,20,000.75", NumberFormat.formatMinor(12_000_075, 2, sa))
        assertEquals("-0.50", NumberFormat.formatMinor(-50, 2, sa))
        assertEquals("1,500", NumberFormat.formatMinor(1_500, 0, sa))
        assertEquals("৪২০.৫০", NumberFormat.formatMinor(42_050, 2, NumberStyle(banglaDigits = true)))
    }
}
