package com.lifora.core.model

import com.lifora.core.model.secrets.AutofillMatch
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillMatchTest {
    private fun login(title: String, url: String = "", user: String = "me@mail.com", pass: String = "pw") = SecretItem(
        id = title, title = title,
        fields = listOf(
            SecretField("u", type = FieldType.EMAIL, value = user),
            SecretField("p", type = FieldType.PASSWORD, value = pass),
            SecretField("w", type = FieldType.URL, value = url),
        ),
    )

    @Test
    fun matchesWebsitesAndApps() {
        val github = login("GitHub", "https://github.com/login")
        val google = login("Google", "https://accounts.google.com")
        val bkash = login("bKash merchant")
        val note = SecretItem(id = "n", title = "GitHub notes")
        val all = listOf(github, google, bkash, note)

        assertEquals(listOf(github), AutofillMatch.rank(all, "com.android.chrome", "github.com"))
        assertEquals(google, AutofillMatch.rank(all, null, "mail.google.com").first())
        assertEquals(github, AutofillMatch.rank(all, "com.github.android", null).first())
        assertEquals(bkash, AutofillMatch.rank(all, "com.bKash.customerapp", null).first())
        assertTrue(AutofillMatch.rank(all, "com.whatsapp", null).isEmpty())
    }

    @Test
    fun domains() {
        assertEquals("accounts.google.com", AutofillMatch.host("https://www.accounts.google.com/x?y"))
        assertEquals("google.com", AutofillMatch.baseDomain("accounts.google.com"))
        assertEquals("example.com.bd", AutofillMatch.baseDomain("shop.example.com.bd"))
        assertEquals("me@mail.com", AutofillMatch.username(login("x")))
    }
}
