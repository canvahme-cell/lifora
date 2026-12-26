package com.lifora.core.model

import com.lifora.core.model.smart.AiReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Slips the AI really made in its JSON: they are read all the same. Whatever was cut off is not. */
class JsonMendTest {
    private fun read(s: String) = AiReading.parse(s, talking = true)

    @Test
    fun slipsOfThePenAreRead() {
        val quote = read("""{"say":"ভল্টে 'Facebook' নামে একটা লগইন আছে।","show":{"title":"Facebook","facts":[{"label":"ধরন","value":"সোশ্যাল"}],"items":["r1"],next":["ভল্টে আর কী আছে","আরেকটা"]}}""")!!
        assertEquals(listOf("r1") to 2, quote.show!!.let { it.items to it.next.size })
        val brace = read("""{"say":"লাভ ৳৬৩,০০০।","show":{"title":"সারাংশ","facts":[{"label":"আয়","value":"৳১,৮৫,০০০"},{"label":"লাভ","value":"৳৬৩,০০০"}],"next":["গত মাস?"]}}}""")!!
        assertEquals("৳৬৩,০০০", brace.show!!.facts.last().value)
        val slash = read("""{"say":"কারেন্ট বিল বাকি \\, দুই দিন হলো\\nওষুধও","show":{"title":"আজ"}}""".replace("\\\\", "\\"))!!
        assertEquals("কারেন্ট বিল বাকি , দুই দিন হলো\nওষুধও", slash.say)
        assertEquals("সে বলল \"হ্যাঁ\", তারপর \"না\"", read("""{"say":"সে বলল "হ্যাঁ", তারপর "না"","chat":true}""")!!.say)
        assertEquals("closed too early", listOf("ক", "খ"), read("""{"say":"ok","show":{"title":"আজ","facts":[]}},"mayRemember":["ক","খ"]}""")!!.mayRemember)
        assertEquals("one bracket left out", "আজ", read("""{"say":"ok","show":{"title":"আজ","facts":[{"label":"কাজ","value":"0"}]}""")!!.show!!.title)
        assertEquals("the end of a list left out", listOf("r1", "r2"), read("""{"say":"ok","show":{"title":"আজ","items":["r1","r2"}}""")!!.show!!.items)
        assertEquals("a comma left out", "আজ", read("""{"say":"ok" "show":{"title":"আজ"}}""")!!.show!!.title)
        assertEquals("fenced", "আজ", read("```json\n{\"say\":\"ok\",show\":{\"title\":\"আজ\"}}\n```")!!.show!!.title)
        assertEquals(listOf(1250.0, 450.0), read("""{"actions":[{"kind":"EXPENSE","title":"চাল","amount":1,250},{"kind":"EXPENSE","title":"মাছ","amount":৪৫০}]}""")!!.actions.map { it.amount })
        assertEquals("what belongs in show", listOf("আজকের কাজ" to "০টা"), read("""{"title":"আজ","facts":[{"label":"আজকের কাজ","value":"০টা"}],"next":["তালিকা দেখাও"]}""")!!.show!!.facts.map { it.label to it.value })
    }

    @Test
    fun aReplyInTwoPartsIsOneUnlessItSaysTheSameTwice() {
        val r = read("{\"say\":\"লিখলাম।\"}\n{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"চা\",\"amount\":20}]}")!!
        assertEquals("লিখলাম।" to 20.0, r.say to r.actions.single().amount)
        assertNull(read("{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"চা\",\"amount\":20}]}\nWait:\n{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"চা\",\"amount\":30}]}"))
    }

    /** An entry that was lost would not be noticed, so a reply that stops anywhere is asked for again. */
    @Test
    fun whatWasCutOffIsNotTakenForAWhole() {
        val whole = """{"say":"দুটো লিখলাম।","actions":[{"kind":"EXPENSE","title":"চা","amount":20},{"kind":"SECRET","title":"Router","login":{"template":"WIFI","fields":[{"type":"PASSWORD","label":"পাসওয়ার্ড","value":"abcd1234"}]}}]}"""
        val want = read(whole)
        assertEquals(2, want!!.actions.size)
        for (n in 1 until whole.length) read(whole.take(n))?.let { assertEquals(whole.take(n), want, it) }
    }

    /** One sign left out or one too many, anywhere: read as it was meant, or not at all, and mostly read. */
    @Test
    fun aSlipNeverChangesAnAmount() {
        val whole = """{"say":"দুটো লিখলাম।","actions":[{"kind":"EXPENSE","title":"মাছ","amount":580},{"kind":"INCOME","title":"বিক্রি","amount":12500}],"next":["আজকের হিসাব"]}"""
        val signs = whole.indices.filter { whole[it] in "\"{}[]," }
        val slips = signs.map { whole.removeRange(it, it + 1) } + signs.map { whole.substring(0, it) + whole[it] + whole.substring(it) }
        val got = slips.map { it to read(it) }
        got.forEach { (s, r) -> if (r != null && r.actions.size == 2) assertEquals(s, listOf(580.0, 12500.0), r.actions.map { it.amount }) }
        val lost = got.filter { (_, r) -> r != null && r.actions.size != 2 }
        assertTrue("an entry went missing: ${lost.map { it.first }}", lost.isEmpty())
        val read = got.count { it.second != null }
        println("mended $read of ${got.size}")
        assertTrue("$read of ${got.size}", read >= got.size * 0.7)
    }
}
