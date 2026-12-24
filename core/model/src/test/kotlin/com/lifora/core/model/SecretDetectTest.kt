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
}
