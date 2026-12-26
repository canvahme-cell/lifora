package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.withName
import com.lifora.core.model.smart.SmartKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AiReadingTest {
    @Test
    fun aLookUpInAnotherFormIsUnderstood() {
        fun look(s: String) = AiReading.parse(s)!!.look.single().let { it.tool to it.args.toString() }
        assertEquals("finance_overview" to """{"period":"this_month"}""", look("<tool_call>\n<function=finance_overview>\n<parameter=period>\nthis_month\n</parameter>\n</function>\n</tool_call>"))
        assertEquals("finance_overview" to """{"period":"this_month"}""", look("<tool_call>\n<function=finance_overview>\n<args>{\"period\":\"this_month\"}</args>\n</function>"))
        assertEquals("list_bills" to "{}", look("<function=list_bills>\n</function>"))
    }

    @Test
    fun actionsWithoutTheirListAreRead() {
        assertEquals("ok" to 0, AiReading.parse("""{"actions":{},"say":"ok"}""")!!.let { it.say to it.actions.size })
        assertEquals("ok" to 0, AiReading.parse("""{"actions":null,"say":"ok"}""")!!.let { it.say to it.actions.size })
        assertEquals("tea", AiReading.parse("""{"actions":{"kind":"EXPENSE","title":"tea"}}""")!!.actions.single().title)
    }

    @Test
    fun foreignLettersAreSentBack() {
        fun bad(s: String) = AiReading(say = s).problems("x", talking = true).any { "half Bangla" in it }
        assertTrue(bad("আজ\u8FD8\u6709 ২টা কাজ") && bad("ত(th)ামার বিল") && bad("একইCMYK"))
        assertTrue(!bad("বিকাশ (bKash) থেকে Karim Uddinকে ৳৫০০"))
    }

    private val said = "আচ্ছা আজকের সকালে চিংড়ি মাছ বাবদ ৪৫০ টাকা উঠাও আর রাতে নাপা কিনতে হবে"

    @Test fun severalActionsAreReadWithTheirFields() {
        val r = AiReading.parse(
            """Sure:
            {"actions":[
              {"kind":"expense","title":"চিংড়ি মাছ","amount":450,"category":"c3","account":null},
              {"kind":"SHOPPING","title":"ওষুধ কেনা","time":"20:00","date":"2026-12-24","keepReminding":true,"items":[{"name":"নাপা","quantity":"১ পাতা","medicine":true}]}
            ]}""",
        )!!
        assertTrue(r.problems(said).toString(), r.problems(said).isEmpty())
        val (a, b) = r.checked(said).actions.map { it.toProposal() }
        assertEquals(SmartKind.EXPENSE, a.kind)
        assertEquals(45000L, a.amountMinor)
        assertTrue(a.confident && a.missing == null && a.fromAi)
        assertEquals(LocalTime.of(20, 0), b.time)
        assertEquals(LocalDate.of(2026, 12, 24), b.date)
        assertTrue(b.remind && b.keepReminding && b.items.single().medicine)
    }

    @Test fun theWholeSentenceIsNeverATitle() {
        val r = AiReading.parse("""{"actions":[{"kind":"EXPENSE","title":"$said","amount":450}]}""")!!
        assertEquals(1, r.problems(said).size)
        // A few words that are all there is to say are fine.
        assertTrue(AiReading.parse("""{"actions":[{"kind":"NOTE","title":"দুধ চাল"}]}""")!!.problems("দুধ চাল").isEmpty())
    }

    @Test fun badFormIsReported() {
        assertNull(AiReading.parse("no json"))
        val r = AiReading.parse("""{"actions":[{"kind":"BUY","title":"x","date":"tomorrow","time":"8pm"}]}""")!!
        assertEquals(3, r.problems("x").size)
        assertEquals(1, AiReading.parse("""{"actions":[]}""")!!.problems("x").size)
    }

    @Test fun anAmountThatWasNotSaidIsMarked() {
        fun unsure(amount: String, words: String) = AiReading.parse("""{"actions":[{"kind":"EXPENSE","title":"x","amount":$amount}]}""")!!.checked(words).actions.single().unsure
        assertTrue(unsure("1450.5", "রিকশা ১,৪৫০.৫০ টাকা").isEmpty())
        assertEquals(listOf("amount"), unsure("540", "চিংড়ি 450 টাকা"))
        assertTrue("said in words", unsure("450", "সাড়ে চারশ টাকা").isEmpty())
        assertTrue("a sum", unsure("240", "আলু ৮০ পেঁয়াজ ১২০ মরিচ ৪০").isEmpty())
        assertTrue("price times how many", unsure("180", "তিন কেজি আলু ৬০ টাকা করে").isEmpty())
    }

    @Test fun aWrongAmountIsSentBackToTheAi() {
        val r = AiReading.parse("""{"actions":[{"kind":"EXPENSE","title":"স্কুলের বেতন","amount":2000}]}""")!!
        assertTrue("2200" in r.problems("স্কুলের বেতন বাইশশো টাকা দিলাম").single())
    }

    @Test fun aReminderIsNeverInThePastAndAnUnpaidBillIsNoExpense() {
        val today = LocalDate.of(2026, 12, 24)
        val r = AiReading.parse("""{"actions":[{"kind":"TASK","title":"ডাক্তার","date":"2026-12-23"},{"kind":"EXPENSE","title":"ভাড়া","remind":true}]}""")!!
        assertEquals(2, r.problems("x", today).size)
    }

    @Test fun contradictionsAreSentBack() {
        fun n(json: String, said: String) = AiReading.parse("""{"actions":[$json]}""")!!.problems(said).size
        assertEquals("amount was said", 1, n("""{"kind":"BORROW","title":"ধার","person":"Karim"}""", "দুই হাজার টাকা ধার নিলাম"))
        assertEquals("a note does not ring", 1, n("""{"kind":"NOTE","title":"ভাড়া","remind":true}""", "x"))
        assertEquals("a login is typed", 1, n("""{"kind":"SECRET","title":"Wi-Fi","login":{"fields":[{"type":"PASSWORD","value":"রহিম123"}]}}""", "x"))
        assertEquals("one thing, one kind", 1, n("""{"kind":"IDEA","title":"ল্যাপটপ"},{"kind":"NOTE","title":"ল্যাপটপ"}""", "x"))
    }

    @Test fun aRepeatNeedsItsFirstDay() {
        val r = AiReading.parse("""{"actions":[{"kind":"TASK","title":"বাড়ি ভাড়া","repeat":"MONTHLY"}]}""")!!
        assertEquals(1, r.problems("প্রতি মাসের এক তারিখে").size)
    }

    @Test fun whatIsMissingKeepsItFromBeingSaved() {
        fun missing(json: String) = AiReading.parse("""{"actions":[$json]}""")!!.actions.single().toProposal().missing
        assertEquals("amount", missing("""{"kind":"EXPENSE","title":"x"}"""))
        assertEquals("person", missing("""{"kind":"LEND","title":"x","amount":5}"""))
        assertEquals("items", missing("""{"kind":"SHOPPING","title":"x"}"""))
        assertEquals("login", missing("""{"kind":"SECRET","title":"x"}"""))
    }

    @Test fun aLoginStaysOutOfEveryPlainLine() {
        val p = AiReading.parse("""{"actions":[{"kind":"SECRET","title":"Router","login":{"template":"WIFI","fields":[{"type":"PASSWORD","value":"abcd1234"}]}}]}""")!!.actions.single().toProposal()
        assertEquals("abcd1234", p.secret!!.fields.single { it.type == FieldType.PASSWORD }.value)
        assertTrue("abcd1234" !in p.line() && "abcd1234" !in p.title && "abcd1234" !in p.body)
    }

    @Test fun factsAboutALoginAreEnoughAndAnUnsaidKeyWaits() {
        val p = AiReading.parse("""{"actions":[{"kind":"SECRET","title":"Voice API (Gemini)","login":{"template":"API_KEY","project":"Lifora","service":"Gemini","section":"API_KEYS","fields":[{"type":"TEXT","label":"Google account","value":"এমডি ইয়াফিস"},{"type":"SECRET","label":"api_key","value":""}]},"names":["এমডি ইয়াফিস"]}]}""")!!
        assertTrue("a name in Bangla is fine", p.problems("x").isEmpty())
        val q = p.actions.single().toProposal()
        assertEquals(null, q.missing)
        assertEquals(listOf("Google account" to "এমডি ইয়াফিস", "api_key" to ""), q.secret!!.fields.map { it.label to it.value })
        val r = q.withName("এমডি ইয়াফিস", "Md Yafis")
        assertEquals("Md Yafis", r.secret!!.fields.first().value)
        assertTrue(r.names.isEmpty() && r.namesSaid.size == 1)
    }

    @Test fun aNameIsRememberedButNothingThatCouldBeALogin() {
        val b = com.lifora.core.model.smart.SmartBrain()
        b.learnName("লাইপোরা", "Lifora")
        b.learnName("abc", "abc123")
        b.learnName("x", "a@b.com")
        assertEquals(mapOf("লাইপোরা" to "Lifora"), b.state.names)
        val was = AiReading.parse("""{"actions":[{"kind":"TASK","title":"কারিম স্টোর যাওয়া"}]}""")!!.actions.single().toProposal()
        b.learnCheck(was, was.copy(title = "করিম স্টোর যাওয়া"))
        assertEquals("করিম", b.state.names["কারিম"])
    }

    @Test fun aRightAnswerInASlightlyWrongFormIsStillRead() {
        fun one(a: String) = AiReading.parse("""{"actions":[$a]}""")!!.actions.single().toProposal()
        val login = one("""{"kind":"ADD_LOGIN","title":"Maps API (Google)","template":"API_KEY","service":"Google","fields":[{"type":"SECRET","label":"api_key","value":""}]}""")
        assertEquals(SmartKind.SECRET to "Google", login.kind to login.secret!!.service)
        val ring = one("""{"kind":"ALARM","date":"2026-12-25","time":"05:00"}""")
        assertEquals(listOf(SmartKind.TASK, true, true), listOf(ring.kind, ring.alarm, ring.remind))
        assertEquals(java.time.LocalTime.of(10, 0), one("""{"kind":"TASK","title":"x","remind":"2026-12-25 10:00"}""").time)
        assertTrue("nothing is made of what is not known", AiReading.parse("""{"actions":[{"kind":"DANCE","title":"x"}]}""")!!.problems("x").single().contains("unknown kind"))
        val done = AiReading.parse("""{"say":"শেষ।","actions":[{"kind":"TASK","act":"DONE","ref":"r1"}]}""")!!
        assertEquals("a change among the things to add is a change", 0 to "r1", done.actions.size to done.change.single().ref)
        assertTrue(AiReading.parse("""{"actions":[{"kind":"EXPENSE","title":"চা","amount":20,"card":1,"save":true}]}""")!!.problems("সেভ করো", talking = true).any { "beside say" in it })
        assertEquals("চা", one("""{"kind":"EXPENSE","title":"চা",,"amount":20}""").title)
        assertEquals("1. খরচ দেখো\n২. বিক্রি দেখো", AiReading.parse("""{"newSkill":{"name":"দোকান","when":"বন্ধ","how":["খরচ দেখো","২. বিক্রি দেখো"]}}""")!!.newSkill!!.how)
        assertTrue(AiReading.parse("""{"actions":[{"kind":"SECRET","title":"Server","login":{"template":"SERVER","fields":[{"type":"USERNAME","label":"username","value":"ab rahim"}]}}]}""")!!.problems("x").single().contains("joined"))
        assertTrue("silence asks for words, not for an entry", AiReading.parse("""{"chat":true}""")!!.problems("ধন্যবাদ", talking = true).single().contains("make nothing up"))
    }

    @Test
    fun aSumSaidWithoutTakaIsNotLostEither() {
        fun missed(said: String, vararg amounts: Int) = AiReading.missed(said, AiReading.parse("{\"actions\":[" + amounts.joinToString(",") { "{\"kind\":\"INCOME\",\"title\":\"x\",\"amount\":$it}" } + "]}")!!.actions)
        assertEquals(listOf("7000"), missed("গতকাল দোকানে বিক্রি নয় হাজার আর আজকে সাত হাজার", 9000))
        assertEquals(emptyList<String>(), missed("গতকাল দোকানে বিক্রি নয় হাজার আর আজকে সাত হাজার", 9000, 7000))
        assertEquals(listOf("50"), missed("চা ২০ টাকা আর বিস্কুট ৫০ টাকা", 20))
        listOf("২৫০ গ্রাম চা পাতা ১৪০ টাকা", "১০০টা ডিম ১৪০ টাকা", "২০২৬ সালের ক্যালেন্ডার ১৪০ টাকা", "২০৩০ ব্যাচের চাঁদা ১৪০ টাকা", "০১৭১২৩৪৫৬৭০ নম্বরে ১৪০ টাকা রিচার্জ", "সকাল ১০:৩০ এ রিকশা ১৪০ টাকা", "৩০০ মিটার তার ১৪০ টাকা", "পাঁচশ টাকা থেকে ৩৬০ ফেরত, দাম ১৪০")
            .forEach { assertEquals(it, emptyList<String>(), missed(it, 140)) }
    }
}
