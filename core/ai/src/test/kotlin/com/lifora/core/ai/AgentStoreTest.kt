package com.lifora.core.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What is kept of the talks, the memory and the skills, on a real database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AgentStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val store = TalkStore(context, db.chatDao(), CoroutineScope(Dispatchers.Unconfined))
    private val agent = AgentRepository(context, db.agentDao())
    private val now = System.currentTimeMillis()

    @After fun close() = db.close()

    private fun eventually(what: String, check: suspend () -> Boolean) = runBlocking { repeat(200) { if (check()) return@runBlocking; Thread.sleep(20) }; throw AssertionError(what) }

    @Test
    fun aTalkComesBackAsItWas() = runBlocking<Unit> {
        val shown = Shown("বাকি", items = listOf(Found("record", "t1", "ভাড়া")))
        store.keep("a", listOf(TalkMessage(true, "আজ কী বাকি?", now), TalkMessage(false, "একটা", now, KeptLine(shown)), TalkMessage(false, "", now, KeptLine(event = TalkEvent.SAVED, items = listOf("চা")))), listOf(SmartProposal(SmartKind.NOTE, 1.0, "খাতা", "কথা"), SmartProposal(SmartKind.SECRET, 1.0, "Mail", "", secret = SecretDraft(com.lifora.core.model.secrets.SecretTemplate.LOGIN, title = "Mail", fields = emptyList()))))
        eventually("kept") { store.open("a") != null }
        val back = store.open("a")!!
        assertEquals(listOf("আজ কী বাকি?", "একটা", ""), back.lines.map { it.text })
        assertEquals(shown, back.lines[1].kept.shown)
        assertEquals(TalkEvent.SAVED, back.lines[2].kept.event)
        assertEquals("a login is not kept", listOf("খাতা"), back.cards.map { it.title })
        assertEquals("আজ কী বাকি?", store.threads.first().single().title)
        assertEquals(1, store.search("একটা").first().size)
        assertEquals(0, store.search("নেই এমন").first().size)
        assertEquals(listOf("আজ কী বাকি?"), store.saidBefore("b"))
        store.delete("a")
        store.keep("a", listOf(TalkMessage(true, "আবার", now)), emptyList())
        assertNull("a deleted talk does not come back", store.open("a"))
    }

    @Test
    fun whatWasSaidAboutALoginIsNotKept() = runBlocking<Unit> {
        store.keep("a", listOf(TalkMessage(true, "ফেসবুক পাসওয়ার্ড kola99xy", now, private = true), TalkMessage(false, "ভল্টে যাবে", now, private = true), TalkMessage(true, "আর চা ২০", now), TalkMessage(true, "mail password abcd1234", now)), emptyList())
        eventually("kept") { store.open("a") != null }
        val lines = store.open("a")!!.lines
        assertEquals(TalkEvent.VAULT, lines[0].kept.event)
        assertEquals("one mark for both", listOf("", "আর চা ২০"), lines.take(2).map { it.text })
        val all = db.chatDao().messages("a").joinToString { it.text + it.data } + store.threads.first().single().title
        assertFalse(all, "kola99xy" in all || "abcd1234" in all || "ফেসবুক" in all)
        assertEquals("আর চা ২০", store.threads.first().single().title)
    }

    @Test
    fun olderTalksAreGivenWithoutLogins() = runBlocking<Unit> {
        store.keep("a", listOf(TalkMessage(true, "ফ্রিজ কিনব", now - 5000), TalkMessage(false, "৪০ হাজার", now - 4000, KeptLine(Shown("ফ্রিজ", listOf(com.lifora.core.model.smart.AiFact("দাম", "৳40000"))))), TalkMessage(true, "gmail password abcd1234", now - 3000), TalkMessage(false, "ভল্টে", now - 2000, private = true)), emptyList())
        store.keep("b", listOf(TalkMessage(true, "এই চ্যাট", now)), emptyList())
        eventually("kept") { store.threads.first().size == 2 }
        assertEquals(listOf(listOf("ফ্রিজ কিনব", "৪০ হাজার [card: ফ্রিজ; দাম: ৳40000]")), store.past(0, Long.MAX_VALUE, "b").map { t -> t.map { it.text } })
        assertTrue("another time", store.past(now + 1, Long.MAX_VALUE, "x").isEmpty())
    }

    @Test
    fun oldTalksGoUnlessPinned() = runBlocking<Unit> {
        val day = 86_400_000L
        listOf("old" to 100, "pinned" to 100, "new" to 10).forEach { (id, days) -> store.keep(id, listOf(TalkMessage(true, id, now - days * day)), emptyList()) }
        eventually("kept") { store.threads.first().size == 3 }
        store.pin("pinned", true)
        assertEquals(90, store.keepDays.first())
        store.prune()
        assertEquals(listOf("pinned", "new"), store.threads.first().map { it.id })
        assertTrue("its words go with it", db.chatDao().messages("old").isEmpty())
        store.setKeepDays(0)
        store.prune(now + 1000 * day)
        assertEquals("always", 2, store.threads.first().size)
        store.setKeepDays(90)
        store.clear()
        assertTrue(store.threads.first().isEmpty())
    }

    @Test
    fun memoriesAreKeptOnceAndNeverSecrets() = runBlocking<Unit> {
        val m = agent.remember(" শুক্রবার দোকান বন্ধ ")!!
        agent.remember("শুক্রবার দোকান বন্ধ")
        assertEquals(1, agent.memories.first().size)
        assertNull(agent.remember("mail password abcd1234"))
        assertFalse(agent.changeMemory(m.id, "mail password abcd1234"))
        assertTrue(agent.changeMemory(m.id, "শনিবার দোকান বন্ধ"))
        assertEquals("শনিবার দোকান বন্ধ", agent.known().single().text)
        agent.setRemembers(false)
        assertTrue("off: the AI gets none", agent.known().isEmpty())
        agent.setRemembers(true)
        agent.forget(m.id)
        assertTrue(agent.memories.first().isEmpty())
    }

    @Test
    fun skillsComeWithTheAppAndCanBeChangedAndBroughtBack() = runBlocking<Unit> {
        agent.seed()
        val all = agent.skills.first()
        assertEquals(6, all.size)
        agent.deleteSkill(all[0].id)
        agent.seed()
        assertEquals("a deleted one stays away", 5, agent.skills.first().size)
        val s = all[1]
        assertNotNull(agent.saveSkill(s.id, s.name, s.whenTo, "নতুন নিয়ম"))
        assertEquals(s.how, agent.versions(s.id).first().single().how)
        assertNull(agent.saveSkill(null, "x", "", "use password abcd1234"))
        agent.setArchived(s.id, true)
        agent.setEnabled(all[2].id, false)
        assertEquals(3, agent.usable().size)
        agent.used(all[4].id)
        assertEquals("most used first", all[4].id, agent.usable().first().id)
        val id = agent.saveSkill(null, "দোকান বন্ধ", "বন্ধ বললে", "হিসাব দাও")!!
        repeat(25) { agent.saveSkill(id, "দোকান বন্ধ", "", "ধাপ $it") }
        assertEquals("the last 20 versions", 20, agent.versions(id).first().size)
    }
}
