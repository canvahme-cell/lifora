package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretSection
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import com.lifora.core.model.secrets.VaultOutline
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.secrets.VaultSpot
import com.lifora.core.model.smart.SecretDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultOutlineTest {
    private val app = SecretItem(
        "1", template = SecretTemplate.APP_PROJECT.name, title = "Lifora", notes = "private-note", updatedAt = 2,
        fields = listOf(SecretField("a", labelKey = "username", type = FieldType.USERNAME, value = "secret-user"), SecretField("b", label = "own-label", type = FieldType.TEXT, value = "own-value"), SecretField("r", labelKey = "repository", type = FieldType.URL, value = "https://github.com/me/app?token=hidden-token"), SecretField("w", labelKey = "website", type = FieldType.URL, value = "https://user:hidden-pass@example.com"), SecretField("h", labelKey = "hosting", type = FieldType.TEXT, value = "key abcd1234efgh5678ijkl9012")),
        sections = listOf(SecretSection("s", "Voice API (Gemini)", SectionTemplate.API_KEYS.name, listOf(SecretField("p", labelKey = "provider", value = "Gemini"), SecretField("c", labelKey = "api_key", type = FieldType.SECRET, value = "secret-key-1"), SecretField("d", labelKey = "note", type = FieldType.MULTILINE)))),
    )
    private val outline = VaultOutline.of(listOf(app, SecretItem("2", title = "someone@example.com", updatedAt = 1), SecretItem("3", title = "Card 4111 1111 1111", updatedAt = 1), SecretItem("4", template = "LOGIN", title = "Gmail")))

    @Test
    fun onlyNamesLeaveTheVault() {
        val text = outline.lines().joinToString("\n")
        assertEquals(listOf("Lifora", "Gmail"), outline.names)
        assertTrue(text, "\"Voice API (Gemini)\" API_KEYS (provider = Gemini; filled: api_key; empty: note)" in text)
        assertTrue(text, "repository = https://github.com/me/app" in text)
        listOf("hidden-token", "hidden-pass", "abcd1234", "secret-user", "secret-key-1", "own-label", "own-value", "private-note").forEach { assertFalse(it, it in text) }
    }

    @Test
    fun aProjectIsHeardInASentence() {
        assertEquals("Lifora", outline.namedIn("আমাদের লাইফোরার ভয়েসের জন্য আরেকটা কী")?.title)
        assertEquals("Lifora", outline.namedIn("লাইপোরা অ্যাপে রাখো")?.title)
        assertEquals("one name written as two words", "Lifora", outline.namedIn("আচ্ছা আমাদের লাইফ ওরা অ্যাপস এর প্রজেক্টের জন্য")?.title)
        assertNull(outline.namedIn("জিমেইলের পাসওয়ার্ড লিখে রাখো"))
    }

    @Test
    fun oneMoreGoesBesideTheOldOne() {
        val d = SecretDraft(SecretTemplate.API_KEY, "Voice API (Gemini)", emptyList(), project = "Lifora", service = "Gemini", purpose = "Voice", section = SectionTemplate.API_KEYS)
        assertEquals(VaultOutline.Found("Lifora", "Voice API (Gemini)"), outline.find(d))
        assertEquals(VaultOutline.Found("Lifora", null), outline.find(d.copy(separate = true)))
        assertNull(outline.find(d.copy(project = "Shop")))
        assertEquals(VaultSpot("1", VaultSpot.Part.New), VaultPlacer.suggest(d.copy(separate = true), listOf(app)).spot)
        assertEquals(VaultSpot("1", VaultSpot.Part.Existing("s")), VaultPlacer.suggest(d.copy(title = "Other", service = "", purpose = "", into = "voice api (gemini)"), listOf(app)).spot)
    }
}
