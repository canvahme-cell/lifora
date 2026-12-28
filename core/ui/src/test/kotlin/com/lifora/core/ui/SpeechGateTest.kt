package com.lifora.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    @Test
    fun silenceAndASingleKnockAreNotSpeech() {
        val g = SpeechGate()
        repeat(200) { g.hear(120) }
        g.hear(20_000)
        assertFalse(g.spoke)
    }

    @Test
    fun quietWordsAreSpeechUntilReset() {
        val g = SpeechGate()
        listOf(100, 900, 1_400, 300, 800).forEach { g.hear(it) }
        assertTrue(g.spoke)
        g.reset()
        assertFalse(g.spoke)
    }

    @Test
    fun aFanInTheRoomIsNotTakenForSpeakingOn() {
        val g = SpeechGate()
        repeat(10) { g.goesOn(1_500) }
        repeat(30) { assertTrue(g.goesOn(6_000)) }
        assertFalse("the voice stopped, the fan did not", g.goesOn(1_500))
        assertTrue("a softer word still counts", g.goesOn(2_500))
    }
}
