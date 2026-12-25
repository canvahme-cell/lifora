package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretSection
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.secrets.VaultSpot
import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SecretFieldDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPlacerTest {
    private var n = 0
    private val id = { "n${n++}" }

    private fun section(id: String, title: String, provider: String, key: String = "") = SecretSection(
        id, title, SectionTemplate.API_KEYS.name,
        listOf(SecretField("$id-p", "provider", value = provider), SecretField("$id-k", "api_key", type = FieldType.SECRET, value = key)),
    )
    private val lifora = SecretItem("p1", template = "APP_PROJECT", title = "Lifora", sections = listOf(section("s1", "Maps", "Google", "old-map-key")))
    private val shop = SecretItem("p2", template = "APP_PROJECT", title = "Shop website")
    private val gmail = SecretItem("g1", template = "EMAIL_ACCOUNT", title = "Gmail", fields = listOf(SecretField("e", "email", type = FieldType.EMAIL, value = "a@x.com"), SecretField("pw", "password", type = FieldType.PASSWORD, value = "first")))
    private val vault = listOf(lifora, shop, gmail)

    private fun key(project: String, value: String = "") = SecretDraft(
        SecretTemplate.API_KEY, "Voice API", listOf(SecretFieldDraft(FieldType.TEXT, "Google account", "এমডি ইয়াফিস")) + (if (value.isEmpty()) emptyList() else listOf(SecretFieldDraft(FieldType.SECRET, "api_key", value))),
        project = project, service = "Gemini", purpose = "Voice", note = "Google AI Studio",
    )

    @Test fun aNameHeardDifferentlyIsTheSameName() {
        assertEquals(2, Names.closeness("লাইপোরা", "Lifora"))
        assertEquals(4, Names.closeness("lifora", "Lifora"))
        assertEquals(1, Names.closeness("Lifora", "Lifora website"))
        assertEquals(0, Names.closeness("Lifora", "Gmail"))
    }

    @Test fun aNewPartIsMadeInTheProjectThatIsThere() {
        val d = VaultPlacer.complete(key("লাইপোরা"))
        assertEquals("the place for the key waits to be filled", "", d.fields.single { it.label == "api_key" }.value)
        val s = VaultPlacer.suggest(d, vault)
        assertEquals(VaultSpot("p1", VaultSpot.Part.New), s.spot)
        assertFalse(s.ask)
        val r = VaultPlacer.put(d, s.spot, vault, newId = id)
        assertEquals("Lifora", r.item.title)
        assertEquals(2, r.item.sections.size)
        val part = r.item.sections.last()
        assertEquals("Voice API", part.title)
        assertEquals("Gemini", part.fields.single { it.labelKey == "provider" }.value)
        assertEquals("এমডি ইয়াফিস", part.fields.single { it.label == "Google account" }.value)
        assertEquals("Google AI Studio", part.fields.single { it.labelKey == "note" }.value)
        assertEquals("the other part is untouched", lifora.sections.first(), r.item.sections.first())
    }

    @Test fun theSamePartIsUpdatedAndTheOldValueShown() {
        val items = listOf(lifora.copy(sections = lifora.sections + section("s2", "Voice", "Gemini", "old-key")), shop)
        val d = VaultPlacer.complete(key("Lifora", "new-key-1234"))
        val s = VaultPlacer.suggest(d, items)
        assertEquals(VaultSpot.Part.Existing("s2"), s.spot.part)
        val r = VaultPlacer.put(d, s.spot, items, newId = id)
        val i = d.fields.indexOfFirst { it.label == "api_key" }
        assertEquals("old-key", r.changes.single { it.index == i }.before)
        assertEquals("new-key-1234", r.item.sections.last().fields.single { it.labelKey == "api_key" }.value)
        val kept = VaultPlacer.put(d, s.spot, items, keep = setOf(i), newId = id)
        assertEquals("old-key", kept.item.sections.last().fields.single { it.labelKey == "api_key" }.value)
        // Not said: what is there stays.
        val facts = VaultPlacer.put(VaultPlacer.complete(key("Lifora")), s.spot, items, newId = id)
        assertEquals("old-key", facts.item.sections.last().fields.single { it.labelKey == "api_key" }.value)
        assertTrue(facts.changes.none { it.before != null && it.fieldId == "s2-k" })
    }

    @Test fun anUnknownProjectIsOpened() {
        val d = VaultPlacer.complete(key("Bakery"))
        val s = VaultPlacer.suggest(d, vault)
        assertEquals(VaultSpot(null, VaultSpot.Part.New), s.spot)
        val r = VaultPlacer.put(d, s.spot, vault, newId = id)
        assertEquals("Bakery" to "APP_PROJECT", r.item.title to r.item.template)
        assertEquals("Voice API", r.item.sections.single().title)
        // A second one for the same new project goes into it, not beside it.
        val db = VaultPlacer.complete(SecretDraft(SecretTemplate.DATABASE, "Bakery Supabase", listOf(SecretFieldDraft(FieldType.PASSWORD, "password", "p1")), project = "bakery", service = "Supabase"))
        val again = VaultPlacer.suggest(db, vault + r.item)
        assertEquals(r.item.id, again.spot.item)
        assertEquals(listOf("API_KEYS", "DATABASE"), VaultPlacer.put(db, again.spot, vault + r.item, newId = id).item.sections.map { it.template })
        assertEquals("Supabase", VaultPlacer.title(db.copy(title = "bakery Supabase")))
    }

    @Test fun whenSeveralFitTheUserIsAsked() {
        assertTrue(VaultPlacer.suggest(key("Lifora"), vault + lifora.copy(id = "p9")).ask)
        assertTrue("only a word in common", VaultPlacer.suggest(key("Shop"), vault).ask)
    }

    @Test fun aLoginOnItsOwnUpdatesItsOwnEntryOnly() {
        fun mail(who: String?) = VaultPlacer.complete(SecretDraft(SecretTemplate.EMAIL_ACCOUNT, "Gmail", listOfNotNull(who?.let { SecretFieldDraft(FieldType.EMAIL, "email", it) }, SecretFieldDraft(FieldType.PASSWORD, "password", "second"))))
        assertEquals(VaultSpot("g1", VaultSpot.Part.Own), VaultPlacer.suggest(mail("A@x.com"), vault).spot)
        assertEquals("g1", VaultPlacer.suggest(mail(null), vault).spot.item)
        assertNull("another account is another entry", VaultPlacer.suggest(mail("b@x.com"), vault).spot.item)
        val r = VaultPlacer.put(mail("a@x.com"), VaultSpot("g1", VaultSpot.Part.Own), vault, newId = id)
        assertEquals("second", r.item.fields.single { it.id == "pw" }.value)
        assertEquals("first", r.changes.single { it.fieldId == "pw" }.before)
        assertEquals("a new entry has the ready fields too", 5, VaultPlacer.put(SecretDraft(SecretTemplate.LOGIN, "Site", emptyList()), VaultSpot(null, VaultSpot.Part.Own), vault, newId = id).item.fields.size)
    }
}
