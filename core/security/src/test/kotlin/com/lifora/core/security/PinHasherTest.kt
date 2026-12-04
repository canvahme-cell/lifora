package com.lifora.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {
    private val hasher = PinHasher(iterations = 1_000)

    @Test
    fun `correct pin verifies and wrong pin does not`() {
        val stored = hasher.hash("2580")
        assertTrue(hasher.verify("2580", stored))
        assertFalse(hasher.verify("2581", stored))
        assertFalse(hasher.verify("", stored))
    }

    @Test
    fun `same pin gives different hashes because of salt`() {
        assertNotEquals(hasher.hash("1234"), hasher.hash("1234"))
    }

    @Test
    fun `malformed stored value never verifies`() {
        assertFalse(hasher.verify("1234", "garbage"))
        assertFalse(hasher.verify("1234", "v1:x:y:z"))
    }

    @Test
    fun `pin validation`() {
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("12345678"))
        assertFalse(PinHasher.isValidPin("123"))
        assertFalse(PinHasher.isValidPin("123456789"))
        assertFalse(PinHasher.isValidPin("12a4"))
    }

    @Test
    fun `lockout grows and is capped`() {
        assertEquals(30_000L, PinStore.lockoutMillis(1))
        assertEquals(60_000L, PinStore.lockoutMillis(2))
        assertEquals(30 * 60_000L, PinStore.lockoutMillis(20))
    }
}
