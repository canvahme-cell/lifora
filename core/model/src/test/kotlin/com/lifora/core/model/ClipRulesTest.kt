package com.lifora.core.model

import com.lifora.core.model.clip.Clip
import com.lifora.core.model.clip.ClipKind
import com.lifora.core.model.clip.ClipRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipRulesTest {
    @Test fun detectsKinds() {
        assertEquals(ClipKind.LINK, ClipRules.detect("https://youtu.be/abc123"))
        assertEquals(ClipKind.LINK, ClipRules.detect("www.example.com/page"))
        assertEquals(ClipKind.EMAIL, ClipRules.detect("rahim@example.com"))
        assertEquals(ClipKind.PHONE, ClipRules.detect("01712-345678"))
        assertEquals(ClipKind.PHONE, ClipRules.detect("+8801712345678"))
        assertEquals(ClipKind.OTP, ClipRules.detect("482913"))
        assertEquals(ClipKind.OTP, ClipRules.detect("Your bKash verification code is 482913. Do not share it."))
        assertEquals(ClipKind.OTP, ClipRules.detect("আপনার কোড 5521"))
        assertEquals(ClipKind.AMOUNT, ClipRules.detect("৳1,250"))
        assertEquals(ClipKind.AMOUNT, ClipRules.detect("Paid 500 Tk for lunch"))
        assertEquals(ClipKind.CODE, ClipRules.detect("fun main() {\n    println(\"hi\");\n}"))
        assertEquals(ClipKind.ADDRESS, ClipRules.detect("House 12, Road 5, Dhanmondi, Dhaka"))
        assertEquals(ClipKind.TEXT, ClipRules.detect("Buy rice and lentils on the way home"))
    }

    @Test fun otpCodeIsFound() {
        assertEquals("482913", ClipRules.otp("Your code is 482913"))
        assertNull(ClipRules.otp("Meeting at 1430 in room 5"))
    }

    @Test fun passwordsAndSensitiveAreNotKept() {
        assertTrue(ClipRules.looksLikePassword("Tr0ub4dor&3x"))
        assertFalse(ClipRules.looksLikePassword("hello world"))
        assertFalse(ClipRules.looksLikePassword("12345678"))
        assertFalse(ClipRules.looksLikePassword("https://Example.com/A1"))
        assertFalse(ClipRules.keep("Tr0ub4dor&3x", sensitive = false, skipPasswords = true))
        assertTrue(ClipRules.keep("Tr0ub4dor&3x", sensitive = false, skipPasswords = false))
        assertFalse(ClipRules.keep("anything", sensitive = true, skipPasswords = false))
        assertFalse(ClipRules.keep("   ", sensitive = false, skipPasswords = false))
    }

    @Test fun otpExpires() {
        assertEquals(1_000L + 10 * 60_000L, ClipRules.expiresAt(ClipKind.OTP, 1_000L, 10))
        assertNull(ClipRules.expiresAt(ClipKind.TEXT, 1_000L, 10))
    }

    private fun clip(id: String, used: Long, pinned: Boolean = false, expires: Long? = null, order: Int = 0) =
        Clip(id, id, ClipKind.TEXT, id, "focus", pinned = pinned, sortOrder = order, createdAt = used, lastUsedAt = used, expiresAt = expires)

    @Test fun purgeKeepsPinnedAndRemovesOldExpiredAndOverflow() {
        val day = 86_400_000L
        val now = 100 * day
        val items = listOf(
            clip("old", now - 31 * day),
            clip("pinnedOld", now - 400 * day, pinned = true),
            clip("otp", now - 60_000, expires = now - 1),
            clip("a", now - 3), clip("b", now - 2), clip("c", now - 1),
        )
        val gone = ClipRules.purge(items, now, keepDays = 30, max = 3)
        // Old and expired go; pinned stays even past 30 days; with one pinned, only the two newest others fit.
        assertEquals(setOf("old", "otp", "a"), gone)
        // Keep forever: only expired and overflow.
        assertEquals(setOf("otp"), ClipRules.purge(items, now, keepDays = 0, max = 500))
    }

    @Test fun pinnedComeFirstInTheirOrder() {
        val l = ClipRules.ordered(listOf(clip("x", 5), clip("p2", 1, pinned = true, order = 2), clip("p1", 2, pinned = true, order = 1), clip("y", 9)))
        assertEquals(listOf("p1", "p2", "y", "x"), l.map { it.id })
    }
}
