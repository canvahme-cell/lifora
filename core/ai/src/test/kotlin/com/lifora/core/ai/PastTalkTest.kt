package com.lifora.core.ai

import com.lifora.core.ai.Understanding.Talk.Line
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Only the last lines go with a message; the rest is looked for on the phone. */
class PastTalkTest {
    private fun at(day: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, 10, 0).plusMinutes(minute.toLong()).toInstant(ZoneOffset.UTC).toEpochMilli()
    private var askedOlder = 0
    private fun find(here: List<Line>, words: String = "", from: Int? = null, to: Int? = null, older: List<List<Line>> = emptyList()) = runBlocking {
        PastTalk.find(here, words, from?.let { LocalDate.of(2026, 12, it) }, to?.let { LocalDate.of(2026, 12, it) }, ZoneOffset.UTC) { askedOlder++; older }
    }

    private val here = listOf(Line(true, "দোকানের রং নীল হবে", at(25)), Line(false, "ঠিক আছে, নীল", at(25, 1))) + (1..20).map { Line(it % 2 == 1, "কথা $it", at(25, 1 + it)) }
    private val old = listOf(
        listOf(Line(true, "দোকানের নাম কী রাখব?", at(10)), Line(false, "পাখি রাখা যায়", at(10, 1)), Line(true, "আর কিছু না", at(10, 2))),
        listOf(Line(true, "ফ্রিজ কেনার কথা", at(18)), Line(false, "৪০ হাজার লাগবে", at(18, 1))),
    )

    @Test
    fun whatIsInThisTalkIsFoundWithoutTheOlderOnes() {
        val r = find(here, "দোকান রং", older = old)
        assertEquals("Earlier in this talk:\nThey: দোকানের রং নীল হবে\nYou: ঠিক আছে, নীল", r)
        assertEquals(0, askedOlder)
    }

    @Test
    fun otherwiseTheOlderTalksAreLookedThrough() {
        val r = find(here, "ফ্রিজ", older = old)
        assertEquals("In an older talk, 2026-12-18:\nThey: ফ্রিজ কেনার কথা\nYou: ৪০ হাজার লাগবে", r)
        val both = find(here, "দোকান নাম", older = old)
        assertTrue(both, "নাম কী রাখব" in both && "পাখি" in both && "আর কিছু না" !in both)
    }

    @Test
    fun aDayAndNoWordsAtAllWorkToo() {
        val day = find(here, from = 10, to = 12, older = old)
        assertTrue(day, "2026-12-10" in day && "ফ্রিজ" !in day && "কথা" !in day)
        val before = find(here)
        assertTrue("the last four are already there", "কথা 16" in before && "কথা 17" !in before)
        assertFalse("no more than sixteen", "নীল" in before)
        assertTrue("nothing fits: what came just before", "কথা 16" in find(here, "হেলিকপ্টার", older = old))
        assertTrue("Nothing like that" in find(here, "হেলিকপ্টার", from = 1, to = 2, older = old))
    }

    @Test
    fun onlyTheLastFourLinesGoAlong() = runBlocking {
        var sent = ""
        val lists = Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), emptyList())
        Understanding.hear("আর চা ২০ টাকা", lists, LocalDate.of(2026, 12, 25), Understanding.Talk(here), talking = true) { p, _ -> sent = p; """{"say":"চা","actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}""" }
        assertTrue(sent, "(18 earlier ones are not here)" in sent && "কথা 17" in sent && "কথা 16" !in sent)
    }

    @Test
    fun theLongPartOfTheInstructionsNeverChanges() {
        fun brief(minute: Int, shop: String, said: String) = Understanding.prompt(
            LocalDateTime.of(2026, 12, 25, 9, minute), Understanding.Lists(emptyMap(), mapOf("b1" to Understanding.Lists.Named("x", shop)), emptyMap(), listOf("রহিম")), listOf("$said habit"), emptyList(),
            corrections = listOf("$said fix"), locks = said, talking = true, memories = mapOf("m1" to "$said memory"), skills = mapOf("s1" to "সকাল"), tools = "- list_tasks()", alike = listOf(said),
        )
        val a = brief(1, "দোকান", "এক")
        val b = brief(2, "দোকান", "দুই")
        val other = brief(1, "কারখানা", "এক")
        assertEquals("the same user, another moment and other words", a.text.take(a.same.last()), b.text.take(b.same.last()))
        assertEquals("another user", a.text.take(a.same[0]), other.text.take(other.same[0]))
        assertTrue("most of it", a.same[0] > a.text.length * 3 / 4)
        assertTrue("রহিম" in a.text.substring(a.same[0], a.same[1]) && "2026-12-25 09:01" in a.text.substring(a.same[1]))
        listOf("- list_tasks()", "s1 = সকাল", "m1 = এক memory", "এক fix", "এক habit").forEach { assertTrue(it, it in a.text) }
    }
}
