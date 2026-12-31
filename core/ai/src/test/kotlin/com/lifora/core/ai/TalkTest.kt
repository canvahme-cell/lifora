package com.lifora.core.ai

import com.lifora.core.model.secrets.VaultOutline
import com.lifora.core.model.smart.PlaceFrom
import com.lifora.core.model.smart.SmartKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A talk that goes on: what the AI is given, and what happens to the cards. */
class TalkTest {
    private val lists = Understanding.Lists(
        accounts = mapOf("a1" to Understanding.Lists.Named("cash", "Cash"), "a2" to Understanding.Lists.Named("bk", "bKash")), businesses = mapOf("b1" to Understanding.Lists.Named("shop", "Shop")),
        categories = emptyMap(), people = emptyList(), projects = mapOf("p1" to Understanding.Lists.Named("prj", "Garden")),
    )
    private val today = LocalDate.of(2026, 12, 25)
    private val sent = ArrayList<String>()

    private fun hear(said: String, talk: Understanding.Talk, vararg replies: String, vault: VaultOutline? = null) = runBlocking {
        val r = replies.iterator()
        Understanding.hear(said, lists, today, talk, vault, talking = true) { prompt, _ -> sent += prompt; r.next() }
    }

    private fun Understanding.Heard.then(vararg lines: Pair<Boolean, String>) = Understanding.Talk(lines.map { (m, t) -> Understanding.Talk.Line(m, t) }, cards.mapIndexed { i, (_, p) -> i + 1 to p })

    @Test
    fun aCorrectionChangesOneCardAndKeepsWhatTheUserDid() {
        val first = hear("চা ২০ আর বাজার ৪৫০", Understanding.Talk(), """{"say":"দুটো খরচ","actions":[{"kind":"EXPENSE","title":"চা","amount":20},{"kind":"EXPENSE","title":"বাজার","amount":450}]}""")
        assertEquals("দুটো খরচ", first.say)
        val talk = first.then(true to "চা ২০ আর বাজার ৪৫০").let { t -> t.copy(cards = t.cards.map { (i, p) -> i to p.copy(accountId = "cash", accountFrom = PlaceFrom.PICKED) }) }
        val next = hear("বাজারটা বিকাশ থেকে", talk, """{"say":"ঠিক করলাম","actions":[{"card":2,"kind":"EXPENSE","title":"বাজার","amount":450,"account":"a2","said":["account"]}]}""")
        assertTrue(sent.last(), "\"account\":\"a1\"" in sent.last() && "They: চা ২০" in sent.last())
        assertEquals("asked once each time", 2, sent.size)
        val (id, p) = next.cards.single()
        assertEquals(Triple(2, "bk", PlaceFrom.SAID), Triple(id, p.accountId, p.accountFrom))
        val same = hear("ওটা কাল কিনেছি", talk, """{"actions":[{"card":1,"kind":"EXPENSE","title":"চা","amount":20,"date":"2026-12-24"}]}""").cards.single().second
        assertEquals("the user's own choice stays", "cash" to PlaceFrom.PICKED, same.accountId to same.accountFrom)
    }

    @Test
    fun aPasswordOnACardIsNeverSentAndNeverLost() {
        val login = """"login":{"template":"LOGIN","project":"Lifora","fields":[{"type":"PASSWORD","label":"password","value":"[[hiddenA]]"}]}"""
        val first = hear("lifora password abcd1234", Understanding.Talk(), """{"actions":[{"kind":"SECRET","title":"Lifora",$login}]}""")
        val talk = first.then(true to "lifora password •••")
        val next = hear("নাম দাও এডমিন", talk, """{"actions":[{"card":1,"kind":"SECRET","title":"এডমিন","login":{"template":"LOGIN","project":"Lifora","fields":[]}}]}""")
        assertTrue(sent.none { "abcd1234" in it } && "[[hiddenA]]" in sent.last())
        assertEquals("এডমিন" to "abcd1234", next.cards.single().second.let { it.title to it.secret!!.fields.single().value })
        val new = hear("পাসওয়ার্ড wxyz9876 হবে", talk, """{"actions":[{"card":1,"kind":"SECRET","title":"Lifora","login":{"template":"LOGIN","project":"Lifora","fields":[{"type":"PASSWORD","label":"password","value":"[[hiddenB]]"}]}}]}""")
        assertEquals(listOf("wxyz9876"), new.cards.single().second.secret!!.fields.map { it.value })
        assertTrue(sent.none { "wxyz9876" in it })
    }

    @Test
    fun itAsksOpensAndRemoves() {
        val q = hear("পাখি প্রজেক্টে একটা আইডিয়া, রং বদলানো", Understanding.Talk(), """{"say":"আইডিয়াটা রাখলাম","ask":[{"text":"পাখি নামে প্রজেক্ট নেই, খুলব?","options":["খোলো","Garden"]}],"actions":[{"kind":"IDEA","title":"রং বদলানো"}]}""")
        assertEquals(listOf("খোলো", "Garden"), q.ask.single().options)
        val talk = q.then(true to "পাখি প্রজেক্টে একটা আইডিয়া", false to "খুলব?")
        assertEquals("পাখি", hear("খোলো", talk, """{"actions":[{"card":1,"kind":"IDEA","title":"রং বদলানো","newProject":"পাখি"}]}""").cards.single().second.newProject)
        assertEquals("prj", hear("Garden", talk, """{"actions":[{"card":1,"kind":"IDEA","title":"রং বদলানো","project":"p1"}]}""").cards.single().second.projectId)
        assertEquals(setOf(1), hear("বাদ দাও", talk, """{"say":"বাদ দিলাম","actions":[],"remove":[1]}""").removed)
        assertTrue(hear("সেভ করো", talk, """{"actions":[],"save":true}""").save)
        assertFalse("not together with a change nobody has seen", hear("নাম বদলে সেভ করো", talk, """{"actions":[{"card":1,"kind":"IDEA","title":"নতুন রং"}],"save":true}""").save)
        assertFalse("not before there is a card", hear("চা ২০ টাকা সেভ করো", Understanding.Talk(), """{"actions":[{"kind":"EXPENSE","title":"চা","amount":20}],"save":true}""").save)
    }

    @Test
    fun aCarelessAnswerIsSentBack() {
        val action = """"actions":[{"kind":"SECRET","title":"Voice API (Gemini)","login":{"template":"API_KEY","service":"Gemini","fields":[]}}]"""
        val h = hear("জেমিনির নতুন একটা এপিআই কী নিয়েছি", Understanding.Talk(), """{"more":["login"]}""", """{"say":"কী সAVE-এর জন্য প্রস্তুত","ask":[{"text":"কোথায় রাখতে চান? লিঙ্ক আছে?","options":[]}],$action}""")
        assertEquals("beside a card a spoiled sentence is only left out", 2, sent.size)
        assertEquals("", h.say)
        assertEquals("Voice API (Gemini)", h.cards.single().second.secret!!.title)
        assertTrue("a question that leads nowhere is not shown", h.ask.isEmpty())
        assertEquals("ভালো থাকুন।", hear("ধন্যবাদ", Understanding.Talk(), """{"say":"ভালো থাকUN","chat":true}""", """{"say":"ভালো থাকুন।","chat":true}""").say)
        assertTrue("half Latin letters" in sent.last())
    }

    @Test
    fun aProjectOfTheVaultIsNotForgotten() {
        val vault = VaultOutline(listOf(VaultOutline.Entry("Lifora", "APP_PROJECT")))
        val h = hear(
            "লাইফোরার ভয়েসের জন্য জেমিনির আরেকটা এপিআই", Understanding.Talk(), """{"more":["login"]}""",
            """{"actions":[{"kind":"SECRET","title":"Gemini API (Lifora Voice)","login":{"template":"API_KEY","service":"Gemini","fields":[]}}]}""",
            """{"actions":[{"kind":"SECRET","title":"Voice API (Gemini)","login":{"template":"API_KEY","project":"Lifora","service":"Gemini","fields":[]}}]}""", vault = vault,
        )
        assertTrue("told what was wrong", "names \"Lifora\"" in sent.last())
        assertTrue("only once it is about a login", "The phone looked in the Vault" !in sent.first() && "The phone looked in the Vault. This is there: \"Lifora\"" in sent[1])
        assertEquals("Lifora", h.cards.single().second.secret!!.project)
        assertEquals(SmartKind.SECRET, h.cards.single().second.kind)
    }

    @Test
    fun aProjectIsNotTheVault() {
        val vault = VaultOutline(listOf(VaultOutline.Entry("Garden", "APP_PROJECT")))
        val h = hear("গার্ডেন প্রজেক্টে একটা কাজ, লোগো বানাতে হবে", Understanding.Talk(), """{"actions":[{"kind":"TASK","title":"লোগো বানানো","project":"p1"}]}""", vault = vault)
        assertEquals("prj", h.cards.single().second.projectId)
        assertTrue(sent.last(), sent.none { "Vault" in it } && "(In their Projects section: p1 = Garden)" in sent.last())
        val new = hear("পাখি নামে একটা প্রজেক্ট খোলো", Understanding.Talk(), """{"actions":[{"kind":"PROJECT","title":"পাখি"}]}""", vault = vault).cards.single().second
        assertEquals(SmartKind.PROJECT to "পাখি", new.kind to new.title)
        assertEquals(null, new.missing)
    }
}
