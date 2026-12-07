package com.lifora.core.model

import com.lifora.core.model.records.Repeat
import com.lifora.core.model.smart.SmartRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class TaskWordsTest {
    private val today = LocalDate.of(2026, 12, 7) // a Monday

    @Test
    fun banglaDayTimeAndRepeat() {
        val a = SmartRules.task("কাল সকাল ১০টায় ব্যাংকে যেতে হবে", today, LocalTime.of(9, 0))
        assertEquals(today.plusDays(1), a.date)
        assertEquals(LocalTime.of(10, 0), a.time)
        assertNull(a.repeat)
        val b = SmartRules.task("বিকেল সাড়ে ৪টায় মিটিং", today, LocalTime.of(9, 0))
        assertEquals(today, b.date)
        assertEquals(LocalTime.of(16, 30), b.time)
        val c = SmartRules.task("রাত ৯টায় ঔষধ", today, LocalTime.of(22, 0))
        assertEquals(today.plusDays(1), c.date) // already past today
        assertEquals(Repeat.WEEKLY, SmartRules.task("প্রতি শুক্রবার বাজার", today).repeat)
        assertEquals(Repeat.MONTHLY, SmartRules.task("প্রতি মাসের ১ তারিখ বাসা ভাড়া", today).repeat)
        assertEquals(Repeat.DAILY, SmartRules.task("প্রতিদিন হাঁটা", today).repeat)
        assertNull(SmartRules.task("চিঠি লিখতে হবে", today).date)
    }
}
