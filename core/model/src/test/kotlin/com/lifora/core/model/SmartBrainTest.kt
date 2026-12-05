package com.lifora.core.model

import com.lifora.core.model.smart.SmartBrain
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SmartBrainTest {
    private val today = LocalDate.of(2026, 12, 5) // a Saturday
    private val brain = SmartBrain().apply { seedStarter() }

    private fun kind(t: String) = brain.analyze(t, today).kind

    @Test
    fun rulesReadAmountsDatesAndTimes() {
        assertEquals(85000L, SmartRules.amount("করিম স্টোরে বাজার ৮৫০ টাকা"))
        assertEquals(125050L, SmartRules.amount("paid Tk 1,250.50"))
        assertEquals(today.plusDays(1), SmartRules.date("কাল ব্যাংকে যেতে হবে", today, past = false))
        assertEquals(today.minusDays(1), SmartRules.date("কাল বাজার করলাম", today, past = true))
        assertEquals(LocalDate.of(2026, 12, 11), SmartRules.date("শুক্রবার মিটিং", today, past = false))
        assertEquals(LocalDate.of(2026, 12, 15), SmartRules.date("১৫ তারিখে ফি দিতে হবে", today, past = false))
        assertEquals(LocalTime.of(17, 0), SmartRules.time("বিকাল ৫টায় মিটিং"))
        assertEquals(LocalTime.of(15, 30), SmartRules.time("meeting 3:30 pm"))
    }

    @Test
    fun knowsTheCommonCasesFromDayOne() {
        assertEquals(SmartKind.EXPENSE, kind("করিম স্টোরে বাজার ৮৫০ টাকা"))
        assertEquals(SmartKind.EXPENSE, kind("rickshaw 60 tk"))
        assertEquals(SmartKind.EXPENSE, kind("Gave Rahim 5000 tk, he will return on the 15th"))
        assertEquals(LocalDate.of(2026, 12, 15), SmartRules.date("return on the 15th", today, past = false))
        assertEquals(SmartKind.INCOME, kind("বেতন পেলাম ৪০০০০ টাকা"))
        assertEquals(SmartKind.TASK, kind("কাল বিদ্যুৎ বিল দিতে হবে"))
        assertEquals(SmartKind.TASK, kind("call the bank tomorrow 11am"))
        assertEquals(SmartKind.IDEA, kind("আইডিয়া: ছাদে মাশরুম চাষ"))
        val p = brain.analyze("কাল বিকাল ৫টায় ডাক্তারের কাছে যেতে হবে", today)
        assertEquals(SmartKind.TASK, p.kind)
        assertEquals(today.plusDays(1), p.date)
        assertEquals(LocalTime.of(17, 0), p.time)
    }

    @Test
    fun moneySmsIsCertain() {
        val p = brain.analyze("You have received Tk 1,500.00 from 01712345678. TrxID BK12AB34CD", today)
        assertEquals(SmartKind.INCOME, p.kind)
        assertEquals("BKASH", p.accountType)
        assertTrue(p.confident)
    }

    @Test
    fun learnsFromCorrections() {
        val text = "সোহেলকে ২০০০ টাকা ধার"
        // Teach that loans to Sohel are notes for this user (e.g. kept in the ledger by hand).
        repeat(4) { brain.learn("সোহেলকে ${it + 1}000 টাকা ধার", SmartKind.NOTE, corrected = true) }
        repeat(30) { brain.learn("random note $it", SmartKind.NOTE) }
        assertEquals(SmartKind.NOTE, kind(text))
    }

    @Test
    fun learnsCategoriesAndSurvivesSaving() {
        repeat(6) { brain.learn("করিম স্টোর ${it + 3}00 টাকা", SmartKind.EXPENSE, categoryId = "cat_groceries") }
        val restored = SmartBrain.decode(brain.encode())
        assertEquals("cat_groceries", restored.analyze("করিম স্টোর ৭৫০ টাকা", today).categoryId)
    }
}
