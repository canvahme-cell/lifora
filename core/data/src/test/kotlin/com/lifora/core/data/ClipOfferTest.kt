package com.lifora.core.data

import com.lifora.core.data.capture.ClipOffer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipOfferTest {
    private val now = 1_000_000_000L

    @Test
    fun offersANewCopyFromAnotherAppOnce() {
        assertTrue(ClipOffer.shouldOffer(clipAt = now - 5_000, lastOffered = 0, leftAt = now - 60_000, now = now, isText = true, sensitive = false))
        // Already offered.
        assertFalse(ClipOffer.shouldOffer(now - 5_000, lastOffered = now - 5_000, leftAt = now - 60_000, now = now, isText = true, sensitive = false))
    }

    @Test
    fun neverOffersSensitiveOldOwnOrNonText() {
        assertFalse(ClipOffer.shouldOffer(now - 5_000, 0, now - 60_000, now, isText = true, sensitive = true))
        assertFalse(ClipOffer.shouldOffer(now - 2 * 3_600_000, 0, now - 3 * 3_600_000, now, isText = true, sensitive = false))
        // Copied inside Lifora before it went to the background.
        assertFalse(ClipOffer.shouldOffer(now - 120_000, 0, leftAt = now - 60_000, now = now, isText = true, sensitive = false))
        assertFalse(ClipOffer.shouldOffer(now - 5_000, 0, now - 60_000, now, isText = false, sensitive = false))
    }

    @Test
    fun sheetFillsOnlyAFreshCopyOnce() {
        assertTrue(ClipOffer.shouldFill(now - 60_000, lastUsed = 0, leftAt = now - 120_000, now = now, isText = true, sensitive = false))
        // Older than five minutes.
        assertFalse(ClipOffer.shouldFill(now - 6 * 60_000, 0, now - 7 * 60_000, now, isText = true, sensitive = false))
        // Already used or offered.
        assertFalse(ClipOffer.shouldFill(now - 60_000, lastUsed = now - 60_000, leftAt = 0, now = now, isText = true, sensitive = false))
        assertFalse(ClipOffer.shouldFill(now - 60_000, 0, 0, now, isText = true, sensitive = true))
    }

    @Test
    fun neverOffersLiforasOwnCopy() {
        // Copied by Lifora (e.g. a link's Copy button) just after it went to the background.
        assertFalse(ClipOffer.shouldOffer(now - 5_000, 0, leftAt = now - 6_000, now = now, isText = true, sensitive = false, ownAt = now - 5_300))
        assertTrue(ClipOffer.shouldOffer(now - 5_000, 0, leftAt = now - 6_000, now = now, isText = true, sensitive = false, ownAt = now - 60_000))
    }

    @Test
    fun copyWithoutATimeIsRecognisedByItsFingerprint() {
        val a = ClipOffer.hash("hello")
        assertTrue(ClipOffer.shouldOfferByPrint(a, lastOffered = null, own = null, isText = true, sensitive = false))
        // Offered before, Lifora's own, sensitive or not text: not offered.
        assertFalse(ClipOffer.shouldOfferByPrint(a, lastOffered = a, own = null, isText = true, sensitive = false))
        assertFalse(ClipOffer.shouldOfferByPrint(a, lastOffered = null, own = a, isText = true, sensitive = false))
        assertFalse(ClipOffer.shouldOfferByPrint(a, null, null, isText = true, sensitive = true))
        assertFalse(ClipOffer.shouldOfferByPrint("", null, null, isText = true, sensitive = false))
        // The same text with other spacing is the same copy.
        assertTrue(ClipOffer.hash(" hello\n") == a)
    }
}
