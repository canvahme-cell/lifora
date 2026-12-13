package com.lifora.core.model

import com.lifora.core.model.records.DuaLibrary
import com.lifora.core.model.records.DuaRefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuaRefsTest {
    @Test
    fun hadithAndQuranLinks() {
        assertEquals(listOf("https://sunnah.com/bukhari:6306"), DuaRefs.parse("সহীহ বুখারী ৬৩০৬").map { it.url })
        assertEquals(
            listOf("https://quran.com/43/13-14", "https://sunnah.com/muslim:1342"),
            DuaRefs.parse("আল-কুরআন ৪৩:১৩-১৪; সহীহ মুসলিম ১৩৪২").map { it.url },
        )
        assertEquals(
            listOf("https://sunnah.com/bukhari:3705", "https://sunnah.com/bukhari:6318", "https://sunnah.com/muslim:2727"),
            DuaRefs.parse("সহীহ বুখারী ৩৭০৫, ৬৩১৮; সহীহ মুসলিম ২৭২৭").map { it.url },
        )
        assertEquals("সহীহ বুখারী ৬৩১৮", DuaRefs.parse("সহীহ বুখারী ৩৭০৫, ৬৩১৮").last().label)
        // Notes in brackets are not numbers; al-Kubra is not linked.
        assertEquals(listOf("https://sunnah.com/muslim:408"), DuaRefs.parse("সহীহ মুসলিম ৪০৮ (সকাল-সন্ধ্যা ১০ বার: তাবারানী, সনদ নিয়ে মতভেদ আছে)").map { it.url })
        assertEquals(listOf("https://quran.com/2/255"), DuaRefs.parse("আল-কুরআন ২:২৫৫; সুনানে নাসাঈ আল-কুবরা ৯৯২৮").map { it.url })
        assertEquals(listOf("https://sunnah.com/abudawud:5088", "https://sunnah.com/tirmidhi:3388"), DuaRefs.parse("সুনানে আবু দাউদ ৫০৮৮; জামে তিরমিযী ৩৩৮৮").map { it.url })
    }

    @Test
    fun searchUsesPlainArabic() {
        val u = DuaRefs.searchUrl("اللَّهُمَّ افْتَحْ لِي أَبْوَابَ رَحْمَتِكَ")
        assertTrue(u, u.startsWith("https://sunnah.com/search?q="))
        assertTrue(u, java.net.URLDecoder.decode(u.substringAfter("q="), "UTF-8") == "اللهم افتح لي أبواب رحمتك")
    }

    @Test
    fun everyDuaHasAWayToCheckIt() {
        val ids = DuaLibrary.all.map { it.id }
        assertEquals("ids must be unique", ids.size, ids.toSet().size)
        DuaLibrary.all.forEach { d ->
            assertTrue("${d.id}: no source", d.source.isNotBlank())
            // A direct link where the collection is numbered online; always the search by its Arabic words.
            assertTrue("${d.id}: nothing to check it with", DuaRefs.parse(d.source).isNotEmpty() || DuaRefs.searchUrl(d.steps.first().arabic).length > 30)
            assertTrue("${d.id}: no group", d.group in com.lifora.core.model.records.DuaGroups.all)
            assertTrue("${d.id}: no steps", d.steps.isNotEmpty() && d.steps.all { it.arabic.isNotBlank() && it.say.isNotBlank() })
            assertTrue("${d.id}: no meaning", d.meaningBn.isNotBlank() && d.meaningEn.isNotBlank())
        }
    }
}
