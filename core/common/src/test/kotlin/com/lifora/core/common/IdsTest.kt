package com.lifora.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdsTest {
    @Test
    fun `id is a well formed uuid v7`() {
        val id = Ids.newId()
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$").matches(id))
    }

    @Test
    fun `ids sort by creation time`() {
        val a = Ids.newId(1_000L)
        val b = Ids.newId(2_000L)
        assertTrue(a < b)
    }

    @Test
    fun `timestamp is encoded in the first 48 bits`() {
        val id = Ids.newId(0x0123456789ABL)
        assertEquals("01234567-89ab", id.substring(0, 13))
    }

    @Test
    fun `ids are unique`() {
        val ids = (1..10_000).map { Ids.newId(5L) }.toSet()
        assertEquals(10_000, ids.size)
        assertNotEquals(Ids.newId(), Ids.newId())
    }
}
