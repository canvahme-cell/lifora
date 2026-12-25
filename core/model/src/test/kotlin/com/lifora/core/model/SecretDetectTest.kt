package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.smart.BanglaLatin
import com.lifora.core.model.smart.SecretDetect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretDetectTest {
    private fun value(text: String, type: FieldType): String? =
        SecretDetect.detect(text)?.fields?.firstOrNull { it.type == type }?.value

    @Test fun englishLoginParsesAccountAndKeepsLatin() {
        val d = SecretDetect.detect("ubuntu username Rahim Khan and password abcd1234")
        assertNotNull(d)
        assertEquals(SecretTemplate.SERVER, d!!.template)
        assertEquals("Rahim Khan", d.fields.first { it.type == FieldType.USERNAME }.value)
        assertEquals("abcd1234", d.fields.first { it.type == FieldType.PASSWORD }.value)
    }

    @Test fun gmailPasswordPicksEmailAccountTemplate() {
        val d = SecretDetect.detect("gmail password 1234abcd")
        assertNotNull(d)
        assertEquals(SecretTemplate.EMAIL_ACCOUNT, d!!.template)
        assertEquals("1234abcd", d.fields.first { it.type == FieldType.PASSWORD }.value)
    }

    @Test fun banglaLoginIsRomanisedToLatin() {
        // The recogniser writes everything in Bangla; secret values must come out in Latin.
        val d = SecretDetect.detect("উবুন্টু পাসওয়ার্ড আকাশ১২৩")
        assertNotNull(d)
        val pass = d!!.fields.first { it.type == FieldType.PASSWORD }.value
        assertTrue("password should be romanised, was: $pass", pass.all { it.code < 128 } && pass.isNotBlank())
        assertTrue(d.transliterated)
    }

    @Test fun ordinaryNoteIsNotASecret() {
        assertNull(SecretDetect.detect("কাল সকালে বাজার করতে হবে ৫০ টাকা"))
        assertNull(SecretDetect.detect("meeting with the team tomorrow"))
    }

    @Test fun romanizeIsAsciiAndMapsDigits() {
        assertEquals("1234", BanglaLatin.romanize("১২৩৪"))
        assertTrue(BanglaLatin.romanize("ইমরান").all { it.code < 128 })
    }

    @Test fun twoWordKeywordsAndSpelledLettersDoNotSpoilTheUsername() {
        val d = SecretDetect.detect("ইউজার নেম এবিসি রহিম পাসওয়ার্ড ১২৩৪")!!
        assertEquals("1234", d.fields.first { it.type == FieldType.PASSWORD }.value)
        val user = d.fields.first { it.type == FieldType.USERNAME }.value
        assertTrue("was: $user", user.startsWith("abc ") && "nem" !in user)
        assertEquals("abc", BanglaLatin.romanize("এ বি সি"))
        assertEquals(listOf("আর কে" to "rk"), BanglaLatin.saidLetters("ইউজার নেম আর কে রহমান"))
    }

    private fun masked(text: String) = SecretDetect.mask(text)

    @Test fun theQuestionWordIsNoKey() {
        assertNull(SecretDetect.detect("আমাদের লাইপোরা অ্যাপসটির ভয়েসের জন্য যে জেমিনাই কি ব্যবহার হয় সেটা এমডি ইয়াফিস নামে গুগল একাউন্ট থেকে আনা"))
        assertNull(SecretDetect.detect("পরীক্ষায় পাস করেছে রহিম"))
        assertNull(SecretDetect.detect("জিমেইলের পাসওয়ার্ড ভুলে গেছি"))
        assertNull(SecretDetect.detect("কাল পাসওয়ার্ড চেঞ্জ করতে হবে"))
        assertNull(SecretDetect.detect("পিন দিয়ে ৫০০০ টাকা তুললাম"))
    }

    @Test fun severalLoginsInOneSentenceAreAllFound() {
        val l = SecretDetect.detectAll("gmail password abcd1234 আর github password wxyz9876")
        assertEquals(listOf(SecretTemplate.EMAIL_ACCOUNT to "abcd1234", SecretTemplate.GITHUB to "wxyz9876"), l.map { it.template to it.fields.single().value })
    }

    @Test fun whatIsSaidAloudIsTyped() {
        assertEquals("abc1234", value("ওয়াইফাই এর পাসওয়ার্ড হইলো এবিসি এক দুই তিন চার", FieldType.PASSWORD))
        assertEquals("sani@99", value("জিমেইল পাসওয়ার্ড সানি অ্যাট নাইন নাইন", FieldType.PASSWORD))
        assertEquals("1234", value("বিকাশের পিন এক দুই তিন চার", FieldType.PIN))
        assertEquals("aklk5", value("পাসওয়ার্ড এ কে এল কে ফাইভ", FieldType.PASSWORD))
        assertEquals("abcd1234", value("পাসওয়ার্ডটা হচ্ছে abcd1234 এটা ভল্টে সেভ করে রাখো", FieldType.PASSWORD))
        assertEquals("abcd1234", value("password: abcd1234", FieldType.PASSWORD))
        assertEquals("abcd1234", value("password=abcd1234", FieldType.PASSWORD))
    }

    @Test fun secretsAreTakenOutBeforeTheAiSeesTheText() {
        val key = "AIzaTestTestTest1234567890"
        val cases = mapOf(
            "gmail user rahim password abcd1234 আর github password wxyz9876" to listOf("abcd1234", "wxyz9876"),
            "লাইফোরার জেমিনাই কী $key ভয়েসের জন্য" to listOf(key),
            "$key এটা রাখো" to listOf(key),
            "পাসওয়ার্ডটা রহিম এক দুই তিন, আর কাল ৫০০ টাকা দিতে হবে" to listOf("রহিম", "এক দুই"),
            "পাসওয়ার্ড বদলে abcd1234 দিলাম" to listOf("abcd1234"),
            "bkash pin for my number 4321" to listOf("4321"),
            "password change123" to listOf("change123"),
            "wifi password abcd1234 abcd1234" to listOf("abcd1234"),
        )
        cases.forEach { (text, secrets) ->
            val m = masked(text)
            secrets.forEach { assertTrue("$it in ${m.text}", it !in m.text) }
            assertTrue(m.text, "[[hiddenA]]" in m.text)
        }
        val m = masked("gmail user rahim password abcd1234, কাল ৫০০ টাকা দিব")
        assertTrue("the rest is still there", "rahim" in m.text && "৫০০ টাকা" in m.text)
        assertEquals("abcd1234", m.restore("[[hiddenA]]"))
        assertEquals("x •••", m.blank("x [[HIDDENA]]"))
        val plain = "কাল সকালে বাজার করতে হবে ৫০ টাকা"
        assertEquals(plain, masked(plain).text)
        assertTrue(masked("https://drive.google.com/file/d/1aBcD2eFgHiJkLmNoP3qRs/view").hidden.isEmpty())
    }
}
