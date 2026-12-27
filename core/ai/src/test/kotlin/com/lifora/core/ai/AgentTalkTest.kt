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
    private val asked = ArrayList<String>()

    private val hands = object : Understanding.Hands {
        override suspend fun look(l: AiLook): String {
            looked += l.tool
            asked += l.args.toString()
            return when (l.tool) {
                "list_tasks" -> "2 open tasks whose time has passed.\n[[record:t-1]] দোকান ভাড়া · due 2026-12-24 10:00 (time passed)\n[[record:t-2]] বিল দেওয়া · due 2026-12-24 12:00 (time passed)"
                else -> "Expense 4500.00 BDT\n[[txn:x-1]] বাজার · 450.00 BDT · EXPENSE"
            }
        }
        override suspend fun skill(code: String) = if (code == "s1") "Day\n1. Look up day_report." else null
        override suspend fun problem(f: Found, act: AiChange.Act) = if (f.type == "record") null else "no"
    }

    /** Which rules went with each call, and what it was for. */
    private val rules = ArrayList<String>()
    private val steps = ArrayList<AiStep>()

    private fun hear(said: String, vararg replies: String, talk: Understanding.Talk = Understanding.Talk(), follow: String? = null, told: Told = Told()) = runBlocking {
        val r = replies.iterator()
        rules.clear()
        steps.clear()
        Understanding.hear(said, lists, today, talk, null, talking = true, hands = hands, follow = follow, told = told) { p, _ -> sent += p; rules += told.toString(); steps += told.step; r.next() }.also { assertFalse("every reply was used", r.hasNext()) }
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

    /** "আজকের কি কি কাজ ছিল?" took four calls and 19,735 tokens on a phone. */
    @Test
    fun aSlipInAnAnswerDoesNotBringTheRulesForEntriesBack() {
        val look = """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}"""
        val h = hear("আজকের কি কি কাজ ছিল?", look, """{"say":"২টা কাজ বাকি।","show":{"title":"আজ","facts":[{"label":"বাকি","value":"২টা"}],"items":["r1","r2"],next":["কাল কী আছে?"]}}""")
        assertEquals("mended on the phone, without another call", listOf(AiStep.UNDERSTAND, AiStep.ANSWER), steps)
        assertEquals("২টা" to 2, h.shown!!.let { it.facts.single().value to it.items.size })
        val again = hear("আজকের কি কি কাজ ছিল?", look, """{"say":"২টা কাজ বা""", """{"say":"২টা কাজ বাকি।"}""")
        assertEquals("cut off: asked again, with the rules for answers only", listOf("EVERYDAY", "ANSWER", "ANSWER"), rules)
        assertEquals("২টা কাজ বাকি।", again.say)
    }

    @Test
    fun theShortRulesAnswerAQuestionAboutTodayInOneCall() {
        val glance = "Today 2026-12-25: 1 tasks open, 0 finished; spent 530.00 BDT, received 0.00 BDT\nToday, open: 1\n[[record:t-7]] দোকান ভাড়া · 12-25 10:00"
        fun say(vararg r: String): Understanding.Heard = runBlocking {
            val i = r.iterator(); rules.clear(); sent.clear()
            Understanding.hear("আজ কী কাজ?", lists, today, talking = true, hands = hands, told = Told(brief = true).also { t -> told = t }, glance = glance) { p, _ -> sent += p; rules += told.toString(); i.next() }.also { assertFalse(i.hasNext()) }
        }
        val h = say("""{"say":"১টা কাজ বাকি।","now":true,"show":{"title":"আজ","facts":[{"label":"বাকি","value":"১টা"},{"label":"খরচ","value":"৳530"}],"items":["r1"]}}""")
        assertEquals(listOf("BRIEF"), rules)
        assertEquals(2 to "t-7", h.shown!!.let { it.facts.size to it.items.single().id })
        assertTrue("t-7" !in sent.single())
        say("""{"say":"৯টা কাজ বাকি।","now":true}""", """{"say":"১টা কাজ বাকি।","now":true}""")
        assertEquals("a figure that is not there is not believed", 2, rules.size)
        say("""{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""", """{"say":"২টা বাকি।"}""")
        assertEquals("a look keeps to the short rules", listOf("BRIEF", "BRIEF"), rules)
        say("""{"more":["all"]}""", """{"actions":[{"kind":"TASK","title":"দোকান"}]}""")
        assertEquals(listOf("BRIEF", "EVERYDAY+ALL"), rules)
    }

    @Test
    fun itSortsFirstAndThenGetsOnlyTheRulesForThat() {
        val first = { Told(sortFirst = true) }
        val glance = "Today 2026-12-25: 0 tasks open"
        fun say(said: String, vararg r: String): Understanding.Heard = runBlocking {
            val i = r.iterator(); rules.clear(); sent.clear(); steps.clear()
            val t = first()
            Understanding.hear(said, lists, today, talking = true, hands = hands, told = t, glance = glance) { p, _ -> sent += p; rules += t.toString(); steps += t.step; i.next() }.also { assertFalse(i.hasNext()) }
        }
        val task = """{"actions":[{"kind":"TASK","title":"বিল দেওয়া","date":"2026-12-26","time":"08:30","alarm":true}]}"""
        assertEquals(1, say("কাল সাড়ে আটটায় বিলের অ্যালার্ম", """{"sort":["TASK"]}""", task).cards.size)
        assertEquals(listOf("SORT", "TASK"), rules)
        assertEquals(listOf(AiStep.SORT, AiStep.UNDERSTAND), steps)
        assertTrue("today's tasks go along only with a question", sent.none { glance in it })
        say("আজ কী বাকি?", """{"sort":["ASK"]}""", """{"say":"কিছু বাকি নেই।","now":true}""")
        assertEquals(listOf("SORT", "KNOW"), rules)
        assertTrue(glance in sent.last() && glance !in sent.first())
        say("হ্যালো", """{"sort":["TALK"]}""", """{"say":"হ্যালো!"}""")
        assertEquals("small talk needs no second look", listOf("SORT", "KEEP"), rules)

        say("বিল আর চা ২০", """{"sort":["TASK"]}""", """{"more":["all"]}""", task)
        assertEquals("it can still have them all", listOf("SORT", "TASK", "EVERYDAY+ALL"), rules)
        say("চা ২০", """{"sort":["NOTE"]}""", """{"actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}""", """{"actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}""")
        assertEquals("sorted wrongly: the rest goes along", listOf("SORT", "NOTE", "EVERYDAY"), rules)
        listOf("""{"sort":["OTHER"]}""", """{"sort":["TASK","SOMETHING"]}""", "I think", "").forEach { r ->
            say("কাল বিল", r, task)
            assertEquals("unsure or unreadable: all of them", listOf("SORT", "EVERYDAY"), rules)
        }
    }

    @Test
    fun aSortedMessageTakesALotLess() {
        fun size(t: Told) = Understanding.prompt(LocalDateTime.of(2026, 12, 27, 9, 0), lists, emptyList(), emptyList(), talking = true, tools = Understanding.TOOLS, told = t, about = "চা").text
        val all = size(Told())
        val sorting = size(Told().also { it.sorting = true })
        Sort.entries.filter { it.entry }.forEach { s ->
            val t = size(Told().also { it.sorts = setOf(s) })
            assertTrue("$s ${sorting.length} + ${t.length} of ${all.length}", sorting.length + t.length < all.length * 0.8)
            assertEquals("categories only for money", s == Sort.MONEY, "Categories for EXPENSE" in t)
        }
    }
    private lateinit var told: Told

    @Test
    fun theShortRulesStayShort() {
        fun size(t: Told) = Understanding.prompt(LocalDateTime.of(2026, 12, 27, 9, 0), lists, emptyList(), emptyList(), talking = true, tools = Understanding.TOOLS, told = t, about = "চা").text.length
        println("SIZE brief ${size(Told(brief = true))} full ${size(Told())}")
        assertTrue("${size(Told(brief = true))}", size(Told(brief = true)) < 7_000)
    }

    @Test
    fun pastMidnightTodayIsTheDayThatJustEnded() {
        fun at(h: Int) = Understanding.prompt(LocalDateTime.of(2026, 12, 27, h, 28), lists, emptyList(), emptyList(), talking = true, tools = Understanding.TOOLS)
        assertTrue("the day that just ended, 2026-12-26" in at(0).text)
        assertTrue("it changes with the hour, so it is not in the cached part", "the day that just ended" !in at(0).text.take(at(0).same.last()))
        assertTrue("past midnight" !in at(9).text && "past midnight" !in at(23).text)
    }

    @Test
    fun theAiSaysWhichRulesItNeeds() {
        val look = """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}"""
        val tea = """{"say":"দুটো বাকি, চা-ও লিখলাম।","actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}"""
        hear("চা ২০ টাকা", tea)
        assertEquals("an everyday entry takes one call", listOf("EVERYDAY"), rules)
        assertEquals(listOf(AiStep.UNDERSTAND), steps)
        hear("আজ কী বাকি?", look, """{"say":"দুটো কাজ বাকি।"}""")
        assertEquals("the answer to a question goes without the rules for entries", listOf("EVERYDAY", "ANSWER"), rules)
        assertEquals(listOf(AiStep.UNDERSTAND, AiStep.ANSWER), steps)

        val both = hear("আজ কী বাকি? আর চা ২০ টাকা", look.dropLast(1) + ""","adds":true}""", tea)
        assertEquals("both at once", listOf("EVERYDAY", "EVERYDAY+ANSWER"), rules)
        assertEquals(1, both.cards.size)

        val ring = """{"say":"মনে করাব।","actions":[{"kind":"TASK","title":"বিল দেওয়া","date":"2026-12-25"}]}"""
        assertEquals(1, hear("বিল কি দেওয়া হয়েছে? না হলে কাল মনে করিও", look, """{"adds":true}""", ring).cards.size)
        assertEquals("noticed late: they come back", listOf("EVERYDAY", "ANSWER", "EVERYDAY+ANSWER"), rules)
        assertEquals(1, hear("বিল কি দেওয়া হয়েছে? না হলে কাল মনে করিও", look, ring, ring).cards.size)
        assertEquals("a card made without its rules is made again with them", listOf("EVERYDAY", "ANSWER", "EVERYDAY+ANSWER"), rules)

        val card = Understanding.Talk(cards = listOf(1 to both.cards.single().second))
        hear("আজ কী বাকি?", look, """{"say":"দুটো কাজ বাকি।"}""", talk = card)
        assertEquals("a card on the screen may change", listOf("EVERYDAY+CARDS", "EVERYDAY+ANSWER+CARDS"), rules)
    }

    @Test
    fun aPartWithRulesOfItsOwnComesWhenItIsAskedFor() {
        val key = """{"say":"কার্ড তৈরি","actions":[{"kind":"SECRET","title":"Maps API","login":{"template":"API_KEY","service":"Google","fields":[{"type":"SECRET","label":"api_key","value":""}]}}]}"""
        assertEquals("Google", hear("গুগল ম্যাপের চাবিটা রেখে দাও", """{"more":["login"]}""", key).cards.single().second.secret!!.service)
        assertEquals("nothing but what a login needs", listOf("EVERYDAY", "LOGIN"), rules)
        hear("গুগল ম্যাপের চাবিটা রেখে দাও", """{"actions":[{"kind":"SECRET","title":"Maps API"}]}""", key)
        assertEquals("the same when it forgot to ask", listOf("EVERYDAY", "LOGIN"), rules)

        val lock = """{"say":"লক হবে","actions":[{"kind":"PHONE_LOCK","minutes":20}]}"""
        assertEquals(20, hear("২০ মিনিট পর ফোন লক", """{"more":"phone_lock"}""", lock).cards.single().second.lock!!.minutes)
        assertEquals(listOf("EVERYDAY", "PHONE_LOCK"), rules)
        val two = hear("চা ২০ টাকা, ২০ মিনিট পর ফোন লক", """{"more":["phone_lock"],"adds":true}""", """{"actions":[{"kind":"PHONE_LOCK","minutes":20},{"kind":"EXPENSE","title":"চা","amount":20}]}""")
        assertEquals(listOf("EVERYDAY", "EVERYDAY+PHONE_LOCK"), rules)
        assertEquals(2, two.cards.size)

        hear("mail password abcd1234", """{"actions":[{"kind":"SECRET","title":"Mail","login":{"template":"LOGIN","fields":[{"type":"PASSWORD","label":"password","value":"[[hiddenA]]"}]}}]}""")
        assertEquals("a password can only be a login: no call is lost on asking", listOf("EVERYDAY+LOGIN"), rules)
    }

    @Test
    fun whatIsToldBeforeALookIsNotLost() {
        val h = hear("মনে রেখো দোকান শুক্রবার বন্ধ, আর আজ কী বাকি?", """{"remember":["দোকান শুক্রবার বন্ধ"],"look":[{"tool":"list_tasks"}]}""", """{"say":"দুটো কাজ বাকি।"}""")
        assertEquals(listOf("দোকান শুক্রবার বন্ধ"), h.remember)
    }

    @Test
    fun smallSlipsOfTheAiAreUnderstood() {
        val h = hear("কাল ১০টায় ডাক্তার মনে করিও", """{"say":"তৈরি","actions":[{"kind":"TASK","title":"ডাক্তার","date":"2026-12-26","remind":"10:00"}]}""")
        assertEquals(LocalTime.of(10, 0) to true, h.cards.single().second.let { it.time to it.remind })
        val plain = hear("আজ কী বাকি?", """{"look":[{"tool":"list_tasks"}]}""", "দুটো কাজ বাকি।")
        assertEquals("words without a form are the answer", "দুটো কাজ বাকি।", plain.say)
        hear("২০ মিনিট পর ফোন লক", """{"phone_lock":{"after":20}}""", """{"actions":[{"kind":"PHONE_LOCK","minutes":20}]}""")
        assertEquals(listOf("EVERYDAY", "PHONE_LOCK"), rules)
        hear("প্রথমটা দেখাও", """{"look":[{"tool":"list_tasks"}]}""", """{"look":[{"tool":"get_item","args":{"ref":"r1"}}]}""", """{"say":"দোকান ভাড়া।"}""")
        assertEquals("""{"type":"record","id":"t-1"}""", asked.last())
    }

    @Test
    fun aLockInAFieldOfItsOwnMakingIsNotLost() {
        val right = """{"say":"৩০ মিনিট পর ফোন লক।","actions":[{"kind":"PHONE_LOCK","minutes":30}]}"""
        val h = hear("আধা ঘণ্টা পর ফোন লক", """{"more":["phone_lock"]}""", """{"say":"ফোন লক হবে।","phone_locks":[{"minutes":30}]}""", right)
        assertEquals(30, h.cards.single().second.lock!!.minutes)
        assertTrue("\"phone_locks\"" in sent.last())
        assertEquals(30, hear("আধা ঘণ্টা পর ফোন লক", """{"more":["phone_lock"]}""", """{"say":"ফোন লক হবে।"}""", right).cards.single().second.lock!!.minutes)
        assertTrue("give no such action" in sent.last())
    }

    @Test
    fun aSkillIsGivenRatherThanAskedAbout() {
        val skill = """{"say":"দেখে নিন।","newSkill":{"name":"দোকান বন্ধ","when":"দোকান বন্ধ বললে","how":"১. day_report দেখো"}}"""
        val h = hear("যখন বলব দোকান বন্ধ, হিসাব দিবা", """{"more":["teach"]}""", """{"say":"বুঝেছি","ask":[{"text":"রাখব?","options":["হ্যাঁ","না"]}]}""", skill)
        assertEquals("দোকান বন্ধ", h.skill!!.name)
        assertTrue("give it as newSkill" in sent.last())
        assertEquals("দোকান বন্ধ", hear("যখন বলব দোকান বন্ধ, হিসাব দিবা", """{"more":["teach"]}""", """{"more":["teach"]}""", skill).skill!!.name)
        assertTrue("already" in sent.last())
    }

    @Test
    fun moneySpentDoesNotEndUpOnTheShoppingList() {
        val h = hear("খাতা কিনছি ১২০ টাকার", """{"actions":[{"kind":"SHOPPING","title":"খাতা","amount":120,"items":[{"name":"খাতা"}]}]}""", """{"actions":[{"kind":"EXPENSE","title":"খাতা","amount":120}]}""")
        assertEquals(com.lifora.core.model.smart.SmartKind.EXPENSE to 12000L, h.cards.single().second.let { it.kind to it.amountMinor })
        assertTrue("bought it already" in sent.last())
        val note = """{"actions":[{"kind":"SHOPPING","title":"খাতা","note":"১২০ টাকা","items":[{"name":"খাতা"}]}]}"""
        assertEquals("not bought yet: it stays, asked once", 1, hear("১২০ টাকার খাতা লাগবে", note, note).cards.single().second.items.size)
    }

    @Test
    fun harmlessExtrasCostNoSecondCall() {
        val h = hear("চা ২০ টাকা", """{"say":"চায়ের খরচ","show":{"title":"খরচ","facts":[{"label":"চা","value":"৳20"}],"items":["r1"]},"ask":[{"text":"আর কিছু?","options":[]}],"actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}""")
        assertEquals(1, rules.size)
        assertTrue(h.shown?.facts.isNullOrEmpty() && h.shown?.items.isNullOrEmpty() && h.ask.isEmpty())
        assertEquals(1, h.cards.size)
    }

    @Test
    fun anAmountThatWasMissedIsAskedAbout() {
        val one = """{"actions":[{"kind":"EXPENSE","title":"নাস্তা","amount":30}]}"""
        val all = """{"actions":[{"kind":"EXPENSE","title":"নাস্তা","amount":30},{"kind":"EXPENSE","title":"মাছ","amount":580}]}"""
        assertEquals(2, hear("নাস্তা ৩০ টাকা আর মাছ ৫৮০ টাকা", one, all).cards.size)
        assertTrue("the amount 580" in sent.last())
        assertEquals("in a total they said themselves nothing is missed", 1, hear("আলু ৮০ টাকা পেঁয়াজ ১২০ টাকা, মোট ২০০ টাকা", """{"actions":[{"kind":"EXPENSE","title":"সবজি","amount":200}]}""").cards.size)
        assertEquals("nor what a plan leaves out", 1, hear("ফ্রিজ বদলাবো, ৪০ হাজার টাকা লাগবে", """{"actions":[{"kind":"IDEA","title":"ফ্রিজ বদলানো"}]}""").cards.size)
    }

    @Test
    fun aBrokenCorrectionDoesNotTakeTheAnswerAway() {
        val h = hear("আজ কী বাকি?", """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""", """{"say":"দুটো কাজ বাকি।","show":{"title":"বাকি","facts":[{"label":"বাকি","value":"৭৭টা"}],"items":["r1","r9"]}}""", """{"say":"দুটো কা""")
        assertEquals("দুটো কাজ বাকি।", h.say)
        assertEquals("what is not there is left out", 1 to 0, h.shown!!.items.size to h.shown!!.facts.size)
    }

    @Test
    fun eachPartIsSentOnlyWhereItBelongs() {
        fun brief(told: Told) = Understanding.prompt(LocalDateTime.of(2026, 12, 25, 9, 0), lists, listOf("habit"), listOf("rule"), locks = "at 23:00", names = listOf("Garden"), talking = true, tools = Understanding.TOOLS, told = told)
        val all = brief(Told(open = Rule.entries))
        val first = brief(Told())
        val answer = brief(Told(everyday = false, open = listOf(Rule.ANSWER)))
        val login = brief(Told(everyday = false, open = listOf(Rule.LOGIN)))
        val lock = brief(Told(everyday = false, open = listOf(Rule.PHONE_LOCK)))
        assertTrue("${first.text.length} of ${all.text.length}", first.text.length < all.text.length * 0.65)
        assertTrue("${answer.text.length} of ${all.text.length}", answer.text.length < all.text.length / 2)
        assertEquals("the kept beginning is the same whatever is added", all.text.take(all.same[0]), first.text.take(first.same[0]))
        assertTrue("everything it can do is always named", (Rule.entries - Rule.ALL).mapNotNull { it.code }.all { "\"$it\"" in first.text } && "list_tasks(" in first.text && "past_talk(" in first.text && "list_vault(" in first.text)
        assertTrue("UPLOAD_KEY" !in first.text && "at 23:00" !in first.text && "EXPENSE money" in first.text && "- habit" in first.text)
        assertTrue("UPLOAD_KEY" in login.text && "Garden" in login.text && "names: a speech" in login.text && "EXPENSE money" !in login.text && "- habit" !in login.text)
        assertTrue("at 23:00" in lock.text && "UPLOAD_KEY" !in lock.text)
        assertTrue("facts: up to four" in answer.text && "list_tasks(" in answer.text && "EXPENSE money" !in answer.text)
        listOf(answer, login, lock).forEach { assertTrue("the way back", "{\"adds\":true}" in it.text) }
    }

    @Test
    fun ofLongListsOnlyWhatIsMeantGoesAlong() {
        fun named(n: Int) = "প্রজেক্ট$n"
        val projects = ((1..30).map(::named) + "Supabase Blog").mapIndexed { i, n -> "p${i + 1}" to Understanding.Lists.Named("id$i", n) }.toMap()
        val people = (1..40).map { "লোক$it" } + "Nayeem"
        val long = Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), people, projects)
        val skills = (1..20).associate { "s$it" to "নিয়ম$it: যখন বলে $it" } + ("s21" to "দোকান বন্ধ: দিনের শেষে বিক্রির হিসাব")
        fun brief(said: String?, l: Understanding.Lists = long, talking: Boolean = true) = Understanding.prompt(
            LocalDateTime.of(2026, 12, 25, 9, 0), l, emptyList(), emptyList(), names = (1..50).map { "নাম$it" } + "Canva", talking = talking, tools = Understanding.TOOLS.takeIf { talking }, skills = if (talking) skills else emptyMap(), about = said,
        )
        val t = brief("সুপাবেজ ব্লগের কাজে নাইমকে দোকানের হিসাব দিতে হবে").text
        assertTrue("Projects (1 of 31): p31 = Supabase Blog" in t && "People (1 of 41): Nayeem" in t && "Names (0 of 51): -" in t)
        assertTrue("the skills used most, and those that seem to fit", "s1 = " in t && "s21 = দোকান বন্ধ" in t && "s15 = " !in t && "All 21 skills: {\"look\":[{\"tool\":\"list_skills\"}]}" in t)
        assertTrue("the way to the rest", "\"tool\":\"find_name\"" in t && named(7) !in t)
        assertTrue(t.length < brief(null).text.length - 1000)
        assertEquals("what is kept for the next time does not hang on these words", brief("চা ২০").let { it.text.take(it.same.last()) }, brief("নাইম আসবে").let { it.text.take(it.same.last()) })

        val clinic = Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), emptyList(), projects + ("p32" to Understanding.Lists.Named("c", "মায়ের চিকিৎসা")))
        assertTrue("meant without its name", "Projects (1 of 32): p32 = " in brief("কাল ডাক্তারের সিরিয়াল নিতে হবে", clinic).text)
        val short = brief("চা ২০", Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), listOf("রহিম"), mapOf("p1" to Understanding.Lists.Named("x", "বাগান")))).text
        assertTrue("a short list goes along whole", "People: রহিম" in short && "Projects: p1 = বাগান" in short)
        assertTrue("the Inbox cannot look: the name does", brief("চা ২০", talking = false).text.let { "write its name instead of a code" in it && "find_name" !in it })
        assertTrue("only what the call is about", Understanding.prompt(LocalDateTime.of(2026, 12, 25, 9, 0), long, emptyList(), emptyList(), names = listOf("Canva"), talking = true, tools = Understanding.TOOLS, skills = skills, told = Told(everyday = false, open = listOf(Rule.ANSWER)), about = "নাইম").text.let { "People" !in it && "list_skills" !in it && "s1 = " !in it })
    }

    @Test
    fun theAiCanLookForANameThatDidNotGoAlong() {
        val h = hear("আমাদের ব্লগের কাজটা কাল করব", """{"look":[{"tool":"find_name","args":{"name":"Supabase Blog"}}]}""", """{"say":"কালকের কাজ।","actions":[{"kind":"TASK","title":"ব্লগের কাজ","date":"2026-12-26"}]}""")
        assertEquals("it goes on with the same rules", listOf("EVERYDAY", "EVERYDAY"), rules)
        assertEquals(listOf(AiStep.UNDERSTAND, AiStep.RULES), steps)
        assertEquals(1, h.cards.size)
        assertFalse("nothing of theirs was looked up", h.looked)

        val l = Understanding.Lists(emptyMap(), emptyMap(), emptyMap(), listOf("Nayeem"), mapOf("p1" to Understanding.Lists.Named("x", "Supabase Blog"), "p2" to Understanding.Lists.Named("y", "নীলকুঠি")))
        fun find(name: String, tool: String = "find_name") = l.find(AiLook(tool, kotlinx.serialization.json.buildJsonObject { put("name", kotlinx.serialization.json.JsonPrimitive(name)) }), listOf("Nayeem", "Supabase Blog", "Canva"), mapOf("s1" to "Day: ends"))
        assertEquals("p1 = Supabase Blog (project)", find("সুপাবেজ"))
        assertEquals("Nayeem (person)", find("নাইম"))
        assertEquals("Canva", find("ক্যানভা"))
        assertTrue("it may be called by something else", find("বাড়ি").let { "p2 = নীলকুঠি" in it && "Nothing" in it })
        assertEquals("s1 = Day: ends", find("", "list_skills"))
        fun project(said: String) = l.resolve(com.lifora.core.model.smart.SmartProposal(com.lifora.core.model.smart.SmartKind.TASK, 0.9, "x", "", projectId = said))
        assertEquals("a name in place of a code", listOf("y", "y", "x"), listOf("p2", "Nilkuthi", "supabase blog").map { project(it).projectId })
        assertEquals(listOf("project"), project("অন্য কিছু").unsure)
        fun who(said: String) = l.resolve(com.lifora.core.model.smart.SmartProposal(com.lifora.core.model.smart.SmartKind.LEND, 0.9, "x", "", person = said)).person
        assertEquals("the one they have, not a second one", listOf("Nayeem", "নাসির"), listOf("নাইম", "নাসির").map(::who))
    }

    @Test
    fun onlyNamesThatWereMisheardHereGoAlong() {
        val fixes = mapOf("লাইপোরা" to "Lifora", "জহুর" to "জহির")
        assertEquals(setOf("লাইপোরা"), Understanding.near(fixes, "লাইপোরার জন্য আইডিয়া").keys)
        assertTrue(Understanding.near(fixes, "চা ২০ টাকা").isEmpty())
    }

    @Test
    fun aGuessIsSentBackOnce() {
        val h = hear("আজ কী বাকি?", """{"say":"সব শেষ হয়ে গেছে।"}""", """{"look":[{"tool":"list_tasks","args":{"filter":"overdue"}}]}""", """{"say":"দুটো কাজ বাকি।","show":{"items":["r1","r2"]}}""")
        assertEquals("দুটো কাজ বাকি।" to 2, h.say to h.shown!!.items.size)
        val hello = hear("ধন্যবাদ", """{"say":"স্বাগতম","chat":true}""")
        assertEquals("স্বাগতম" to false, hello.say to hello.looked)
    }

    @Test
    fun figuresThatWereNotFoundAreNotShown() {
        val made = """{"say":"এই মাসে ৳9999 খরচ","show":{"facts":[{"label":"খরচ","value":"৳9999"},{"label":"বাজার","value":"৳450"}],"items":["r1","r9"]}}"""
        val h = hear("খরচ কত?", """{"look":[{"tool":"finance_overview"}]}""", made, made)
        assertTrue("told what is wrong", "9999" in sent.last())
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
