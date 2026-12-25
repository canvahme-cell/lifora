package com.lifora.core.ai

import com.lifora.core.model.smart.AiChange
import com.lifora.core.model.smart.AiLook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Questions about the user's own data: the AI must look first, and only what was found is shown. */
class AgentTalkTest {
    private val lists = Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), emptyList(), emptyMap())
    private val today = LocalDate.of(2026, 12, 25)
    private val sent = ArrayList<String>()
    private val looked = ArrayList<String>()

    private val hands = object : Understanding.Hands {
        override suspend fun look(l: AiLook): String {
            looked += l.tool
            return when (l.tool) {
                "list_tasks" -> "2 open tasks whose time has passed.\n[[record:t-1]] দোকান ভাড়া · due 2026-12-24 10:00 (time passed)\n[[record:t-2]] বিল দেওয়া · due 2026-12-24 12:00 (time passed)"
                else -> "Expense 4500.00 BDT\n[[txn:x-1]] বাজার · 450.00 BDT · EXPENSE"
            }
        }
        override suspend fun skill(code: String) = if (code == "s1") "Day\n1. Look up day_report." else null
        override suspend fun problem(f: Found, act: AiChange.Act) = if (f.type == "record") null else "no"
    }

    /** Which rules went with each call: A for adding, L for logins. */
    private val rules = ArrayList<String>()

    private fun hear(said: String, vararg replies: String, talk: Understanding.Talk = Understanding.Talk(), follow: String? = null, told: Understanding.Told = Understanding.Told.of(said, talk)) = runBlocking {
        val r = replies.iterator()
        rules.clear()
        Understanding.hear(said, lists, today, talk, null, talking = true, hands = hands, follow = follow, told = told) { p, _ -> sent += p; rules += (if (told.adding) "A" else "") + (if (told.adding && told.logins) "L" else ""); r.next() }.also { assertFalse("every reply was used", r.hasNext()) }
    }

    @Test
    fun itLooksBeforeItAnswersAndPointsAtWhatItFound() {
        val h = hear(
            "আজ কী বাকি?", """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""",
            """{"say":"আজকের কিছু নেই, তবে ২টা কাজের সময় পেরিয়ে গেছে।","show":{"title":"বাকি","facts":[{"label":"সময় পেরিয়েছে","value":"২টা"}],"items":["r2","[[r1]]"],"next":["প্রথমটা শেষ"]}}""",
        )
        assertEquals(listOf("list_tasks"), looked)
        assertTrue("long ids stay on the phone", "t-1" !in sent.last() && "[[r1]] দোকান ভাড়া" in sent.last())
        assertEquals(listOf(Found("record", "t-2", "বিল দেওয়া"), Found("record", "t-1", "দোকান ভাড়া")), h.shown!!.items)
        assertEquals("২টা", h.shown!!.facts.single().value)
        assertTrue(h.looked && h.cards.isEmpty())

        val next = hear("প্রথমটা শেষ, বাকিটা কাল", """{"say":"এটা করব?","change":[{"ref":"r1","act":"DONE"},{"ref":"r2","act":"MOVE","date":"2026-12-26"}]}""", talk = Understanding.Talk(seen = h.shown!!.items))
        assertTrue("[[r1]] বিল দেওয়া\n[[r2]] দোকান ভাড়া" in sent.last())
        assertEquals(listOf("t-2" to AiChange.Act.DONE, "t-1" to AiChange.Act.MOVE), next.changes.map { it.item.id to it.act })
        assertEquals("2026-12-26", next.changes[1].date)
    }

    @Test
    fun onlyTheRulesThatAreNeededGoAlong() {
        val look = """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}"""
        val tea = """{"say":"দুটো বাকি, চা-ও লিখলাম।","actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}"""
        hear("আজ কী বাকি?", look, """{"say":"দুটো কাজ বাকি।"}""")
        assertEquals("a question goes without the rules for adding", listOf("", ""), rules)
        hear("আজকের হিসাব দাও", look, """{"say":"দুটো কাজ বাকি।"}""")
        assertEquals("so does the answer to anything else", listOf("A", ""), rules)

        val both = hear("আজ কী বাকি? আর চা ২০ টাকা", look.dropLast(1) + ""","adds":true}""", tea)
        assertEquals("a number may be something to add", listOf("A", "A"), rules)
        assertEquals(1, both.cards.size)

        val ring = """{"say":"মনে করাব।","actions":[{"kind":"TASK","title":"বিল দেওয়া","date":"2026-12-25"}]}"""
        assertEquals(1, hear("বিল কি দেওয়া হয়েছে? না হলে কাল মনে করিও", look, """{"adds":true}""", ring).cards.size)
        assertEquals("noticed late: they come", listOf("", "", "A"), rules)
        assertEquals(1, hear("বিল কি দেওয়া হয়েছে? না হলে কাল মনে করিও", look, ring, ring).cards.size)
        assertEquals("a card made without the rules is made again with them", listOf("", "", "A"), rules)

        val card = Understanding.Talk(cards = listOf(1 to both.cards.single().second))
        hear("আজ কী বাকি?", look, """{"say":"দুটো কাজ বাকি।"}""", talk = card)
        assertEquals("a card on the screen may change", listOf("A", "A"), rules)

        val key = """{"say":"কার্ড তৈরি","actions":[{"kind":"SECRET","title":"Maps API","login":{"template":"API_KEY","service":"Google","fields":[{"type":"SECRET","label":"api_key","value":""}]}}]}"""
        val h = hear("গুগল ম্যাপের চাবিটা রেখে দাও", """{"actions":[{"kind":"SECRET","title":"Maps API"}]}""", key)
        assertEquals("a login that only the AI recognised", listOf("A", "AL"), rules)
        assertEquals("Google", h.cards.single().second.secret!!.service)
    }

    @Test
    fun aBrokenCorrectionDoesNotTakeTheAnswerAway() {
        val h = hear("আজ কী বাকি?", """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""", """{"say":"দুটো কাজ বাকি।","show":{"title":"বাকি","items":["r1","r9"]}}""", """{"say":"দুটো কা""")
        assertEquals("দুটো কাজ বাকি।", h.say)
        assertEquals("what is not there is left out", 1, h.shown!!.items.size)
    }

    @Test
    fun anAnswersInstructionsAreShortAndBeginTheSame() {
        fun brief(told: Understanding.Told) = Understanding.prompt(java.time.LocalDateTime.of(2026, 12, 25, 9, 0), lists, listOf("habit"), listOf("rule"), talking = true, tools = "- list_tasks()", told = told)
        val all = brief(Understanding.Told())
        val add = brief(Understanding.Told(logins = false))
        val answer = brief(Understanding.Told(adding = false))
        assertTrue("${answer.text.length} of ${all.text.length}", answer.text.length < all.text.length / 2)
        assertEquals("the kept beginning serves both", all.text.take(all.same[0]), answer.text.take(answer.same[0]))
        assertEquals(all.text.take(all.same[1]), add.text.take(add.same[1]))
        assertTrue("UPLOAD_KEY" in all.text && "UPLOAD_KEY" !in add.text && "SECRET" in add.text)
        assertTrue("The rules for actions are left out now" in answer.text && "EXPENSE money" !in answer.text && "- habit" !in answer.text && "- habit" in all.text && "- list_tasks()" in answer.text)
    }

    @Test
    fun aGuessIsSentBackOnce() {
        val h = hear("আজ কী বাকি?", """{"say":"সব শেষ হয়ে গেছে।"}""", """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""", """{"say":"দুটো কাজ বাকি।","show":{"items":["r1","r2"]}}""")
        assertEquals("দুটো কাজ বাকি।" to 2, h.say to h.shown!!.items.size)
        val hello = hear("ধন্যবাদ", """{"say":"স্বাগতম"}""", """{"say":"স্বাগতম"}""")
        assertEquals("স্বাগতম" to false, hello.say to hello.looked)
    }

    @Test
    fun figuresThatWereNotFoundAreNotShown() {
        val made = """{"say":"এই মাসে ৳9999 খরচ","show":{"facts":[{"label":"খরচ","value":"৳9999"},{"label":"বাজার","value":"৳450"}],"items":["r1","r9"]}}"""
        val h = hear("খরচ কত?", """{"look":[{"tool":"finance_overview"}]}""", made, made)
        assertTrue("told what is wrong", "9999" in sent.last() && "no item r9" in sent.last())
        assertEquals(listOf("৳450"), h.shown!!.facts.map { it.value })
        assertEquals(listOf("x-1"), h.shown!!.items.map { it.id })
        val change = """{"say":"মুছলাম","change":[{"ref":"r1","act":"DONE"}]}"""
        assertTrue("money is not changed here", hear("ওটা শেষ", change, change, talk = Understanding.Talk(seen = h.shown!!.items)).changes.isEmpty())
    }

    @Test
    fun itStopsLookingAfterAWhile() {
        val more = """{"look":[{"tool":"list_tasks"}]}"""
        val h = hear("সব দেখো", more, more, more, more, more, """{"say":"দুটো কাজ পেলাম"}""")
        assertEquals("দুটো কাজ পেলাম", h.say)
        assertTrue("cannot look up more" in sent.last())
    }

    @Test
    fun aSkillIsOpenedWhenItIsNeeded() {
        hear("দিনটা কেমন গেল", """{"skill":"s1","look":[{"tool":"list_tasks"}]}""", """{"say":"ভালো"}""")
        assertTrue("1. Look up day_report." in sent.last() && "1. Look up day_report." !in sent.first())
        sent.clear()
        hear("দিনের সারাংশ", """{"look":[{"tool":"list_tasks"}]}""", """{"say":"ভালো"}""", follow = "s1")
        assertTrue("given at once when the user runs it", "1. Look up day_report." in sent.first())
    }

    @Test
    fun aPasswordIsNeverRememberedOrTaught() {
        val login = """"actions":[{"kind":"SECRET","title":"Mail","login":{"template":"LOGIN","fields":[{"type":"PASSWORD","label":"password","value":"[[hiddenA]]"}]}}]"""
        val h = hear("mail password abcd1234 এটা মনে রেখো", """{"remember":["mail password [[hiddenA]]","দোকান শুক্রবার বন্ধ"],"newSkill":{"name":"x","when":"y","how":"use [[hiddenA]]"},$login}""")
        assertEquals(listOf("দোকান শুক্রবার বন্ধ"), h.remember)
        assertNull(h.skill)
        assertTrue(sent.none { "abcd1234" in it })
        assertTrue(AgentRepository.secret("mail password abcd1234") && !AgentRepository.secret("শুক্রবার দোকান বন্ধ"))
    }

    @Test
    fun aTeachingBecomesASkillToLookAt() {
        val h = hear("যখন বলব দোকান বন্ধ, দিনের হিসাব দেবে", """{"say":"দেখে নিন","newSkill":{"name":"দোকান বন্ধ","when":"দোকান বন্ধ বললে","how":"১. day_report দেখো।"}}""")
        assertEquals("দোকান বন্ধ" to "দোকান বন্ধ বললে", h.skill!!.let { it.name to it.whenTo })
        val saved = hear("ঠিক আছে রাখো", """{"save":true}""", talk = Understanding.Talk(waiting = listOf("newSkill: name দোকান বন্ধ")))
        assertTrue(saved.save)
    }

    @Test
    fun sameRequestsAreNoticed() {
        val before = listOf("আজকের দোকানের হিসাব দাও", "দোকানের হিসাব দাও আজকের", "চা ২০ টাকা", "রহিমকে ফোন দিতে হবে")
        assertEquals(2, Understanding.similar(before, "আজকের দোকানের হিসাব দেখাও").size)
        assertTrue(Understanding.similar(before, "চা ৩০").isEmpty())
    }

    @Test
    fun aMovedTaskKeepsWhatWasNotSaid() {
        val now = LocalDateTime.of(2026, 12, 25, 18, 0)
        val old = LocalDateTime.of(2026, 12, 24, 10, 30)
        assertEquals("the time stays", LocalDateTime.of(2026, 12, 26, 10, 30), FoundItems.moved(old, LocalDate.of(2026, 12, 26), null, now))
        assertEquals("tonight", LocalDateTime.of(2026, 12, 25, 20, 0), FoundItems.moved(old, null, LocalTime.of(20, 0), now))
        assertEquals("the hour has passed today", LocalDateTime.of(2026, 12, 26, 9, 0), FoundItems.moved(null, null, LocalTime.of(9, 0), now))
        assertEquals("another day keeps its day", LocalDateTime.of(2026, 12, 30, 8, 0), FoundItems.moved(LocalDateTime.of(2026, 12, 30, 10, 0), null, LocalTime.of(8, 0), now))
    }
}
