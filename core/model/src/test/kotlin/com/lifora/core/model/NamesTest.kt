package com.lifora.core.model

import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartBrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NamesTest {
    private fun p(t: String) = com.lifora.core.model.smart.SmartRules.person(t)

    @Test
    fun findsNamesInRealSentences() {
        assertEquals("আঃ হাকিম", p("আঃ হাকিম কে ১২০ টাকা ধার দিয়েছি"))
        assertEquals("রহিম", p("রহিমকে ৫০০০ টাকা ধার দিলাম"))
        assertEquals("রহিম", p("আজ রহিমকে ৫০০ টাকা দিলাম"))
        assertEquals("মোঃ করিম", p("মোঃ করিম কে ৩০০ টাকা ধার দিলাম"))
        assertEquals("করিম", p("করিমের কাছ থেকে ১০০০০ টাকা ধার নিলাম"))
        assertEquals("জাফর", p("জাফর এর কাছে ২০০ টাকা ধার নিলাম"))
        assertEquals("রহিম ভাই", p("রহিম ভাইকে ২০০ টাকা দিলাম"))
        assertEquals("Md Hakim", p("Lent Md Hakim 500 tk"))
        assertNull(p("বিকাশ থেকে ৫০০ টাকা তুললাম"))
        assertNull(p("ব্যাংকে ৫০০ টাকা জমা"))
    }

    @Test
    fun loanSentenceBecomesLendWithPerson() {
        val r = SmartBrain().analyze("আঃ হাকিম কে ১২০ টাকা ধার দিয়েছি", LocalDate.of(2026, 12, 6))
        assertEquals(SmartKind.LEND, r.kind)
        assertEquals("আঃ হাকিম", r.person)
        assertEquals(12000L, r.amountMinor)
    }

    @Test
    fun matchesSpellings() {
        assertTrue(Names.same("আঃ হাকিম", "হাকিম"))
        assertTrue(Names.same("হাকিম", "Hakim"))
        assertTrue(Names.same("করিম", "Karim"))
        assertFalse(Names.same("রহিম", "করিম"))
    }
}

class DestinationTest {
    @Test
    fun keysRoundTripAndHabitsAreLearned() {
        val d = com.lifora.core.model.smart.Destination.project("p1", SmartKind.IDEA)
        assertEquals(d, com.lifora.core.model.smart.Destination.parse(d.key))
        val b = SmartBrain()
        b.learnPlace("app idea: dark mode", SmartKind.IDEA, d.key)
        b.learnPlace("app idea: widget", SmartKind.IDEA, d.key)
        b.learnPlace("সিনেমা দেখার আইডিয়া", SmartKind.IDEA, com.lifora.core.model.smart.Destination.DEFAULT)
        assertEquals(d, b.placeFor("app idea: share sheet", SmartKind.IDEA))
        assertNull(b.placeFor("বাজার ৫০০ টাকা", SmartKind.EXPENSE))
    }
}
