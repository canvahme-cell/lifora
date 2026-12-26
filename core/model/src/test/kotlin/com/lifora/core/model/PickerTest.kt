package com.lifora.core.model

import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.Picker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerTest {
    private val names = """রহিম মিয়া,Karim Uddin,সুমন,জাহাঙ্গীর আলম,নাসরিন আক্তার,Rakib Hasan,তানভীর,মিজান সাহেব,শফিক ভাই,রুবেল,Shamim,ফারজানা,মোস্তফা,আনোয়ার হোসেন,Lifora,নীলকুঠি,মদিনা স্টোর,আল আমিন ট্রেডার্স,Green Valley,দারাজ,চালডাল,Foodpanda,Pathao,রকমারি,ওয়ালটন,সেকলো,নাপা,Napa Extra,ফেক্সো,সার্জেল,মন্টিন,Ace Plus,ইসলামী ব্যাংক,ডাচ বাংলা,ব্র্যাক,Grameenphone,রবি,তিতাস,ডেসকো,ওয়াসা,Hostinger,Namecheap,GitHub,Supabase,Canva,OpenRouter,Gemini,Claude,ফিগমা,নোশন,সালমা,জরিনা,হাবিব,ইকবাল,Mahmud,নুরুল,কামাল,জসিম,বেলাল,হারুন,লতিফ,মনির,সেলিম,আরিফ,Sohel,পারভেজ,রাশেদ,তুহিন,শাহীন,বাবুল,মজিদ,ফরিদ,গফুর,Nayeem,ইমরান,সাব্বির,রিফাত,আশিক,মামুন,Jewel,লিটন,রতন,স্বপন,খোকন,মিলন,শিমুল,পলাশ,বকুল,চামেলি,শিউলি,রোজিনা,শাবানা,ববিতা,কবরী,মৌসুমী,পূর্ণিমা,নাজমা,হাসিনা বেগম,রেহানা,সুলতানা,আছিয়া,ফাতেমা,আয়েশা,খাদিজা,মরিয়ম,জুলেখা,সাথী,মুক্তা,হীরা,পান্না,রুপা,সোনিয়া,তানিয়া,মুন্নি,চুমকি,ঝুমা,লাকি,ডলি,পলি,মলি""".split(",")

    @Test
    fun aNameIsFoundHoweverItIsWritten() {
        val said = listOf(
            "রহিম মিয়ারে ৫০০ টাকা দিলাম" to "রহিম মিয়া", "করিম উদ্দিনের কাছে দুই হাজার পাই" to "Karim Uddin", "সুমনকে কাল ফোন দিতে হবে" to "সুমন", "জাহাংগীর আলমের বিলটা" to "জাহাঙ্গীর আলম", "রাকিব হাসান টাকা দিছে" to "Rakib Hasan",
            "শামীমের থেকে নিলাম" to "Shamim", "লাইপোরা অ্যাপের কাজ" to "Lifora", "নীল কুঠির দেয়াল রং করতে হবে" to "নীলকুঠি", "মদিনা স্টোরে বাকি" to "মদিনা স্টোর", "গ্রিন ভ্যালিতে মাল পাঠাইছি" to "Green Valley", "ফুডপান্ডা থেকে খাইলাম ৩২০" to "Foodpanda", "পাঠাও ভাড়া ৮০" to "Pathao",
            "নাপা আর সেকলো লাগবে" to "সেকলো", "হোস্টিংগারের বিল" to "Hostinger", "সুপাবেজের পাসওয়ার্ড" to "Supabase", "ক্যানভা সাবস্ক্রিপশন" to "Canva", "গিটহাবে লগইন" to "GitHub", "মাহমুদ সাহেব আসবে" to "Mahmud", "সোহেলরে মনে করায় দিও" to "Sohel", "নাইম ভাইয়ের বিয়ে" to "Nayeem",
            "তানভিরের কাজ শেষ" to "তানভীর", "মিজান সাহেবকে টাকা দিতে হবে" to "মিজান সাহেব", "আনোয়ারের দোকান" to "আনোয়ার হোসেন", "ওপেন রাউটারের কি" to "OpenRouter", "জেমিনাই কি বদলাতে হবে" to "Gemini",
            // Said in English letters, saved in Bangla ones; and shorter than it is saved.
            "nilkuthi er kaj" to "নীলকুঠি", "tanvir ke phone dibo" to "তানভীর", "nasrin er bill" to "নাসরিন আক্তার", "ডেস্কোর বিল" to "ডেসকো", "ফিগমার সাবস্ক্রিপশন" to "ফিগমা",
        )
        val picked = said.map { (t, n) -> t to (n to Picker.named(names, t, 12) { it }) }
        val missed = picked.filter { (_, p) -> p.first !in p.second }
        assertTrue("missed: ${missed.map { it.first }}", missed.isEmpty())
        val each = picked.map { it.second.second.size }.average()
        assertTrue("only a few go along, not $each", each <= 4)
    }

    @Test
    fun anOrdinarySentenceBringsHardlyAnyNames() {
        val said = listOf("আজকে সকালে নাস্তা ৩০ টাকা আর মাছ ৫৮০ টাকা", "কালকের কি কি কাজ ছিল?", "এই মাসে কত টাকা খরচ হলো", "রাত আটটায় গরম পানি খেতে হবে মনে করায় দিও", "বিশ মিনিট পর ফোন লক করে দাও", "what did I spend last week")
        val counts = said.map { Picker.named(names, it, 12) { n -> n }.size }
        assertTrue("$counts", counts.average() <= 2.5)
        assertTrue(Picker.named(names, "", 12) { it }.isEmpty())
    }

    @Test
    fun aShortNameNeedsItsVowels() {
        assertTrue(Names.sounds("নাম").intersect(Names.sounds("Nayeem")).isEmpty())
        assertEquals(Names.sounds("রবি"), Names.sounds("Robi"))
        assertTrue(Names.spelledOtherwise("নাইম", "Nayeem") && Names.spelledOtherwise("Canva", "ক্যানভা"))
        assertTrue(listOf("মিনা" to "Amin", "নাম" to "Nayeem", "করিম" to "Rahim", "রহিম" to "রাহিম").none { (a, b) -> Names.spelledOtherwise(a, b) })
    }

    @Test
    fun entriesAboutTheSameThingComeFirst() {
        val past = listOf("মাছের দাম", "রিকশায় অফিস", "ওয়াইফাই বিল", "মায়ের ওষুধ")
        assertEquals("মাছের দাম", Picker.closest(past, "মাছ কিনলাম", 2, 1) { it }.single())
        assertEquals("a word that means the same", "ওয়াইফাই বিল", Picker.alike(past, "ইন্টারনেটের টাকা দিলাম", 1) { it }.single())
        assertEquals("the newest fill up", listOf("রিকশায় অফিস", "মাছের দাম"), Picker.closest(past, "রিকশা ৫০", 2, 2) { it })
        assertTrue(Picker.alike(past, "হুম", 3) { it }.isEmpty())
    }
}
