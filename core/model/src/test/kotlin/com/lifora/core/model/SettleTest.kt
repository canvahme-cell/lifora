package com.lifora.core.model

import com.lifora.core.model.finance.Settle
import com.lifora.core.model.finance.SharedExpense
import com.lifora.core.model.finance.Transfer
import org.junit.Assert.assertEquals
import org.junit.Test

class SettleTest {
    @Test
    fun splitsAndSettles() {
        val m = listOf("Ami", "Bhai", "Amma")
        val e = listOf(
            SharedExpense("1", "Ami", 300_00, "বাজার", 0),
            SharedExpense("2", "Bhai", 900_00, "বিদ্যুৎ", 0),
            SharedExpense("3", "Amma", 999_00, "deleted", 0, deleted = true),
        )
        val b = Settle.balances(m, e)
        assertEquals(0L, b.values.sum())
        assertEquals(mapOf("Ami" to -100_00L, "Bhai" to 500_00L, "Amma" to -400_00L), b)
        assertEquals(listOf(Transfer("Amma", "Bhai", 400_00), Transfer("Ami", "Bhai", 100_00)), Settle.transfers(b))
    }
}
