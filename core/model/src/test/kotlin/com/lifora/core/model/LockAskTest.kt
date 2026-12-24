package com.lifora.core.model

import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.LockAsk
import com.lifora.core.model.smart.LockTime
import com.lifora.core.model.smart.PhoneLockPlan
import com.lifora.core.model.smart.SmartBrain
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.describe
import com.lifora.core.model.smart.with
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** An order to the phone's lock, from the AI's answer to the plan. */
class LockAskTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private val noon = at(24, 12)
    private fun read(json: String) = AiReading.parse("{\"actions\":[{\"kind\":\"PHONE_LOCK\",$json}]}")!!
    private fun ask(json: String) = read(json).actions.single().toProposal().lock!!
    private fun PhoneLockPlan.with(a: LockAsk, now: Long = noon) = with(a, now, zone, "new")
    private val night = PhoneLockPlan().withTimes(listOf(LockTime("n", "23:00"), LockTime("d", "14:00")), noon)

    @Test
    fun afterAWhileOrAtATime() {
        assertEquals(at(24, 12, 30), PhoneLockPlan().with(ask("\"minutes\":30")).timerAt)
        assertEquals("the next 10 o'clock", at(25, 10), PhoneLockPlan().with(ask("\"time\":\"10:00\"")).timerAt)
        assertEquals(at(26, 22), PhoneLockPlan().with(ask("\"time\":\"22:00\",\"date\":\"2026-12-26\"")).timerAt)
        assertNull("a moment that is past", PhoneLockPlan().with(ask("\"time\":\"22:00\",\"date\":\"2026-12-20\"")).timerAt)
        assertEquals("time", ask("\"unsure\":[\"time\"]").missing(noon, zone))
        assertEquals("time", LockAsk(minutes = -1).missing(noon, zone))
        assertNull(LockAsk(minutes = 0).missing(noon, zone))
    }

    @Test
    fun aLockThatComesBack() {
        assertEquals(listOf(LockTime("new", "23:30")), PhoneLockPlan().with(ask("\"time\":\"23:30\",\"repeat\":\"DAILY\"")).times)
        assertEquals(setOf(5, 6), ask("\"time\":\"23:30\",\"repeat\":\"WEEKLY\",\"days\":[\"FRIDAY\",\"sat\"]").days)
        assertEquals("the day of its date", setOf(5), ask("\"time\":\"23:30\",\"repeat\":\"WEEKLY\",\"date\":\"2026-12-25\"").days)
        val off = night.copy(times = night.times.map { it.copy(on = false) })
        val on = off.with(LockAsk(time = LocalTime.of(23, 0), regular = true))
        assertEquals("switched on again, not added twice", listOf(false, true), on.times.sortedBy { it.at }.map { it.on })
    }

    @Test
    fun aLockIsCalledOff() {
        val timer = night.start(noon, 30)
        assertNull("the running one first", timer.with(ask("\"stop\":true")).timerAt)
        assertEquals(at(24, 23), night.with(LockAsk(off = true)).next(noon, zone)!!.at)
        assertEquals("the one that was named", at(24, 14), timer.with(LockAsk(off = true, time = LocalTime.of(12, 30))).next(noon, zone)!!.at)
        val skipped = timer.with(LockAsk(off = true, time = LocalTime.of(14, 0)))
        assertEquals("the timer stays", at(24, 12, 30) to at(24, 23), skipped.timerAt to skipped.copy(timerAt = null).next(noon, zone)!!.at)
        assertEquals(listOf("23:00"), night.with(LockAsk(off = true, regular = true, time = LocalTime.of(14, 0))).times.filter { it.on }.map { it.at })
        assertNull(timer.with(ask("\"stop\":true,\"repeat\":\"DAILY\"")).next(noon, zone))
        assertSame("nothing to call off", night, night.with(LockAsk(off = true, time = LocalTime.of(9, 0))))
        assertEquals(PhoneLockPlan(), PhoneLockPlan().with(LockAsk(off = true)))
    }

    @Test
    fun aBadAnswerIsSentBack() {
        assertTrue(read("\"minutes\":30").problems("আধা ঘণ্টা পর ফোন লক করো").isEmpty())
        assertTrue(read("\"unsure\":[\"time\"]").problems("ফোন লক করো").isEmpty())
        listOf("\"title\":\"x\"", "\"minutes\":-5", "\"time\":\"10:00\",\"repeat\":\"MONTHLY\"", "\"time\":\"10:00\",\"repeat\":\"WEEKLY\"", "\"time\":\"10:00\",\"repeat\":\"WEEKLY\",\"days\":[\"শুক্রবার\"]")
            .forEach { assertTrue(it, read(it).problems("ফোন লক করো", LocalDate.of(2026, 12, 24)).isNotEmpty()) }
    }

    @Test
    fun theAiIsToldWhatIsSetAndTheWordsAreNotLearned() {
        assertEquals("none", PhoneLockPlan().describe(noon, zone))
        assertEquals("one-time lock at 2026-12-24 12:30; 14:00 every day; 23:00 every day", night.start(noon, 30).describe(noon, zone))
        val b = SmartBrain()
        b.learn("ফোন লক করো", SmartKind.PHONE_LOCK)
        assertEquals(0, b.state.kinds.examples)
        assertTrue("never added together with others", !read("\"minutes\":10").actions.single().toProposal().confident)
    }
}
