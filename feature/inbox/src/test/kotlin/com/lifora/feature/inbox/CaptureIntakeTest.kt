package com.lifora.feature.inbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureIntakeTest {
    @Test fun aResultOfAnEarlierCaptureIsNotShownAfterReset() {
        val gate = CaptureGate()
        val first = gate.current
        // New text shared while the first save is still running.
        gate.next()
        assertFalse(gate.owns(first))
        assertTrue(gate.owns(gate.current))
    }

    @Test fun sharedTextIsTakenFromEachWayIn() {
        assertEquals("selected words", SharedText.from(SharedText.PROCESS_TEXT, "  selected words ", null, null))
        assertEquals("Title\nhttps://a.com", SharedText.from(SharedText.SEND, null, "Title", "https://a.com"))
        // Apps that send the same text as subject and text: once.
        assertEquals("same", SharedText.from(SharedText.SEND, null, "same", "same"))
        assertEquals("", SharedText.from("android.intent.action.MAIN", null, null, null))
        assertEquals(5000, SharedText.from(SharedText.SEND, null, null, "x".repeat(6000)).length)
    }
}
