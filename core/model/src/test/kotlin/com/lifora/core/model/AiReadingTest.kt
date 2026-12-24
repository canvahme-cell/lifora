package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.SmartKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AiReadingTest {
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
        assertEquals("said in words", listOf("amount"), unsure("450", "সাড়ে চারশ টাকা"))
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
}
