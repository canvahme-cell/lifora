package com.lifora.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelTest {
    @Test
    fun `money arithmetic stays exact`() {
        val a = Money(85_050, "BDT")
        val b = Money(42_000, "BDT")
        assertEquals(Money(127_050, "BDT"), a + b)
        assertEquals(Money(43_050, "BDT"), a - b)
        assertEquals(Money(-85_050, "BDT"), -a)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `money refuses mixed currencies`() {
        Money(1, "BDT") + Money(1, "USD")
    }

    @Test(expected = ArithmeticException::class)
    fun `money overflow is an error not a wrap`() {
        Money(Long.MAX_VALUE, "BDT") + Money(1, "BDT")
    }

    @Test
    fun `dashboard order keeps user order and appends new cards`() {
        val stored = listOf(DashboardCard.DUES, DashboardCard.TODAY, DashboardCard.DUES)
        val result = normalizeDashboardOrder(stored)
        assertEquals(DashboardCard.DUES, result[0])
        assertEquals(DashboardCard.TODAY, result[1])
        assertEquals(DashboardCard.entries.size, result.size)
    }

    @Test
    fun `trash days left`() {
        val day = 86_400_000L
        assertEquals(30, TrashPolicy.daysLeft(0, 0))
        assertEquals(29, TrashPolicy.daysLeft(0, day))
        assertEquals(1, TrashPolicy.daysLeft(0, 29 * day + 1))
        assertEquals(0, TrashPolicy.daysLeft(0, 30 * day))
        assertEquals(-TrashPolicy.RETENTION_MILLIS, TrashPolicy.purgeCutoff(0))
    }
}
