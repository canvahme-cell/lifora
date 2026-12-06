package com.lifora.feature.life

import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdeaTextTest {
    @Test
    fun shortIdeasKeepTitleAndDetails() {
        assertEquals("Shop idea" to "sell online", IdeaText.split("Shop idea\nsell online"))
    }

    @Test
    fun longIdeasGetAShortTitleAndKeepAllText() {
        val long = "আমাদের প্রযেক্ট সেকশন এ আইডিয়া এর ভিতরে যখন কোনো আইডিয়া লেখা হয় তখন সেটা আইডিয়া সেকশনে পুরো লেখা আইটেম লিস্টে চলে আসে"
        val (t, b) = IdeaText.split(long)
        assertTrue(t.length <= 82 && t.endsWith("…"))
        assertEquals(long, b)
        assertEquals(long, IdeaText.full(Record("1", RecordKind.IDEA, title = t, body = b)))
    }
}
