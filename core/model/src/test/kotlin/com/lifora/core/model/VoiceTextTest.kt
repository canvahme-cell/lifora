package com.lifora.core.model

import com.lifora.core.model.smart.SpokenNumbers
import com.lifora.core.model.smart.VoiceLearning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class VoiceTextTest {
    private fun n(s: String) = SpokenNumbers.normalize(s)
    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

    @Test
    fun hundredsThousandsAndFractions() {
        assertEquals("৩৫০ টাকা রিকশা", n("সাড়ে তিনশো টাকা রিকশা"))
        assertEquals("২৫০০ টাকা বাজার", n("দুই হাজার পাঁচশো টাকা বাজার"))
        assertEquals("১৫০০ টাকা", n("দেড় হাজার টাকা"))
        assertEquals("২৫০ গ্রাম", n("আড়াইশো গ্রাম"))
        assertEquals("১২০০০০ টাকা ধার", n("এক লাখ বিশ হাজার টাকা ধার"))
        assertEquals("৫৫০", n("পাঁচশো পঞ্চাশ"))
        assertEquals("১২০০", n("বারোশো"))
        assertEquals("৩৫০০", n("সাড়ে তিন হাজার"))
        assertEquals("150", SpokenNumbers.normalize("দেড়শো", banglaDigits = false))
    }

    @Test
    fun smallNumbersOnlyBeforeAUnit() {
        assertEquals("২ কেজি আলু", n("দুই কেজি আলু"))
        assertEquals("এক বন্ধু বলল", n("এক বন্ধু বলল"))
        assertEquals("একটা কথা", n("একটা কথা"))
        assertEquals("এটা ঠিক নয়", n("এটা ঠিক নয়"))
        assertEquals("৫০ টাকা", n("পঞ্চাশ টাকা"))
        // A fraction with no hundred/thousand after it stays a word.
        assertEquals("সাড়ে ৪ কেজি", n("সাড়ে চার কেজি"))
    }

    @Test
    fun clockTimes() {
        assertEquals("কাল সকাল ৯টায় ডাক্তার", n("কাল সকাল নয়টায় ডাক্তার"))
        assertEquals("সাড়ে ৪টা", n("সাড়ে চারটা"))
        assertEquals("বিকেল ৫টা মিটিং", n("বিকেল পাঁচটা মিটিং"))
        assertEquals("একটা আম", n("একটা আম"))
    }

    @Test
    fun keepsOtherTextAsItWas() {
        // Joined য় (U+09DF) in the untouched words stays joined.
        val original = "ভাড়া দিয়ে দিলাম"
        assertEquals(original, n(original))
        assertEquals("রিকশা, ৩০০ টাকা", n("রিকশা, তিনশো টাকা"))
        // Never across a comma: "দুই, হাজার" is not 2000.
        assertTrue(n("দুই, হাজার").contains(","))
        assertEquals("", n(""))
        assertEquals(nfc("৩ দিন পর"), nfc(n("তিন দিন পর")))
    }

    @Test
    fun learnsOnlyClearSwaps() {
        assertEquals(listOf("আলূ" to "আলু"), VoiceLearning.swaps("দুই কেজি আলূ", "দুই কেজি আলু"))
        assertEquals(emptyList<Pair<String, String>>(), VoiceLearning.swaps("কাল বাজার", "আজ কিছু কেনা হয়নি"))
        assertEquals(emptyList<Pair<String, String>>(), VoiceLearning.swaps("এক দুই তিন চার", "পাঁচ ছয় সাত আট"))
        assertEquals(emptyList<Pair<String, String>>(), VoiceLearning.swaps("same text", "same text"))
        assertEquals("রহিম ভাই ৫০০", VoiceLearning.apply("রহিমা ভাই ৫০০", mapOf("রহিমা" to "রহিম")))
        // Whole words only.
        assertEquals("রহিমার", VoiceLearning.apply("রহিমার", mapOf("রহিমা" to "রহিম")))
    }
}

class HealthTipWordsTest {
    @Test
    fun spotsHealthTips() {
        org.junit.Assert.assertTrue(com.lifora.core.model.smart.HealthTipWords.looksLikeTip("প্রতিদিন ৮ গ্লাস পানি পান করলে কিডনি ভালো থাকে এবং ত্বক উজ্জ্বল হয়"))
        org.junit.Assert.assertTrue(com.lifora.core.model.smart.HealthTipWords.looksLikeTip("5 tips to lower blood pressure: walk daily, less salt, sleep well"))
        org.junit.Assert.assertFalse(com.lifora.core.model.smart.HealthTipWords.looksLikeTip("কাল সকাল ১০টায় ব্যাংকে যেতে হবে"))
        org.junit.Assert.assertFalse(com.lifora.core.model.smart.HealthTipWords.looksLikeTip("রিকশা ভাড়া ৫০ টাকা"))
    }
}
