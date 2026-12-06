package com.lifora.core.model.finance

import org.junit.Assert.assertEquals
import org.junit.Test

class DueItemsTest {
    @Test
    fun roundTrip() {
        val items = listOf(DueItem("চাল", "5", "70"), DueItem("Oil", "2", "185.5"), DueItem("", "1", "9"))
        val note = DueItems.compose(items, "Pays on Friday")
        assertEquals("• চাল × 5 @ 70 = 350\n• Oil × 2 @ 185.5 = 371\nPays on Friday", note)
        val (back, rest) = DueItems.parse(note)
        assertEquals(listOf(DueItem("চাল", "5", "70"), DueItem("Oil", "2", "185.5")), back)
        assertEquals("Pays on Friday", rest)
        assertEquals("721", DueItems.sum(back))
    }

    @Test
    fun plainNotesStayAsTheyAre() {
        val (items, rest) = DueItems.parse("• just a bullet\nline two")
        assertEquals(emptyList<DueItem>(), items)
        assertEquals("• just a bullet\nline two", rest)
        assertEquals("", DueItems.sum(emptyList()))
    }
}
