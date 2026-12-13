package com.lifora.core.data

import com.lifora.core.data.accessibility.A11yRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yRulesTest {
    @Test fun copyButtonsAreRecognised() {
        assertTrue(A11yRules.isCopy(listOf("Copy"), null))
        assertTrue(A11yRules.isCopy(listOf("কপি"), null))
        assertTrue(A11yRules.isCopy(listOf(null, "Copy link"), null))
        assertTrue(A11yRules.isCopy(listOf("Kopieren"), "Kopieren"))
        // Words that only contain "copy" are not a copy button.
        assertFalse(A11yRules.isCopy(listOf("Copyright 2026"), null))
        assertFalse(A11yRules.isCopy(listOf("Send"), "Copy"))
    }

    @Test fun copiedNoticesAreRecognised() {
        assertTrue(A11yRules.isCopiedNotice("Text copied"))
        assertTrue(A11yRules.isCopiedNotice("Link copied to clipboard"))
        assertTrue(A11yRules.isCopiedNotice("টেক্সট কপি করা হয়েছে"))
        assertFalse(A11yRules.isCopiedNotice("Lifora pasted from your clipboard"))
        assertFalse(A11yRules.isCopiedNotice(null))
    }

    @Test fun clipGoesInAtTheCursorOrOverTheSelection() {
        assertEquals("Hello world" to 11, A11yRules.insert("Hello ", 6, 6, "world"))
        assertEquals("I like tea" to 10, A11yRules.insert("I like coffee", 7, 13, "tea"))
        // No cursor: at the end.
        assertEquals("ab" to 2, A11yRules.insert("a", -1, -1, "b"))
        assertEquals("x" to 1, A11yRules.insert("", 0, 0, "x"))
    }

    @Test fun addressBarBecomesALink() {
        assertEquals("https://example.com/a?b=1", A11yRules.urlFromBar("example.com/a?b=1"))
        assertEquals("https://m.youtube.com/watch?v=x", A11yRules.urlFromBar("https://m.youtube.com/watch?v=x"))
        assertNull(A11yRules.urlFromBar("how to cook rice"))
        assertNull(A11yRules.urlFromBar(""))
    }

    @Test fun screenTextKeepsEachLineOnce() {
        assertEquals("Send Money\nTk 500", A11yRules.screenText(listOf("Send Money", null, " ", "Tk 500", "Send Money"), 100))
        assertEquals("abc", A11yRules.screenText(listOf("abcdef"), 3))
    }

    @Test fun successScreensAreRecognised() {
        assertTrue(A11yRules.isSuccess("Send Money Successful\nTk 500"))
        assertTrue(A11yRules.isSuccess("পেমেন্ট সফল হয়েছে"))
        assertFalse(A11yRules.isSuccess("Enter your PIN"))
    }

    @Test fun usernameIsTheFieldBeforeThePassword() {
        assertEquals(0, A11yRules.usernameIndex(listOf(false, true), 1))
        assertEquals(1, A11yRules.usernameIndex(listOf(false, false, true, true), 3))
        assertNull(A11yRules.usernameIndex(listOf(true), 0))
        assertNull(A11yRules.usernameIndex(listOf(false), 5))
    }
}
