package com.lifora.app

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.ai.AiConnection
import com.lifora.core.ai.AiProvider
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject

/** The personal assistant on its real screens, in Bangla: asks are answered from real data, with a stand-in for the AI service. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "bn-w400dp-h860dp-xxhdpi")
class AssistantFlowTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createEmptyComposeRule()

    @Inject lateinit var assistant: com.lifora.core.ai.AssistantRepository
    @Inject lateinit var smart: com.lifora.core.data.smart.SmartInboxRepository
    @Inject lateinit var finance: com.lifora.core.data.finance.FinanceRepository
    @Inject lateinit var records: com.lifora.core.data.records.RecordRepository
    @Inject lateinit var txns: com.lifora.core.data.finance.TransactionRepository
    @Inject lateinit var lock: com.lifora.core.data.lock.AppLockManager
    @Inject lateinit var pins: com.lifora.core.security.PinStore
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository
    @Inject lateinit var talks: com.lifora.core.ai.TalkStore
    @Inject lateinit var agent: com.lifora.core.ai.AgentRepository
    @Inject lateinit var usage: com.lifora.core.database.dao.AiUsageDao

    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val answers = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private lateinit var rent: String
    private lateinit var bill: String

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        FakeKeystore.install()
        hilt.inject()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method != "POST") return MockResponse().setResponseCode(404)
                val body = request.body.readUtf8()
                // The first request only sorts: "hard to say" brings all the rules, as these replies expect.
                if ("You sort what one person says" in body) return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"role":"assistant","content":"{\"sort\":[\"OTHER\"]}"}}],"usage":{"prompt_tokens":500,"completion_tokens":9}}""")
                asked += body
                val answer = answers.poll() ?: return MockResponse().setResponseCode(500)
                return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"role":"assistant","content":"${answer.replace("\"", "\\\"")}"}}],"usage":{"prompt_tokens":3000,"completion_tokens":60}}""")
            }
        }
        server.start()
        val yesterday = LocalDate.now().minusDays(1).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runBlocking {
            finance.ensureSeeded()
            assistant.saveConnection(AiConnection("t", "Test", AiProvider.OPENAI, server.url("/v1").toString(), listOf("test-model")), "test-key")
            assistant.setRoute(com.lifora.core.ai.AiTask.INBOX, listOf(com.lifora.core.ai.RouteStep("t", "test-model")))
            rent = records.save(Record("", RecordKind.TASK, title = "দোকান ভাড়া দেওয়া", dueAt = yesterday))
            bill = records.save(Record("", RecordKind.TASK, title = "বিদ্যুৎ বিল", dueAt = yesterday + 3_600_000))
        }
        smart.aiDecides.value = true
    }

    @After
    fun tearDown() {
        server.shutdown()
        // Settings outlive a test: the next one must not start locked.
        runBlocking { settings.setAppLockEnabled(false); pins.clearPin() }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun wait(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 20_000)
    private fun click(text: String) = compose.onAllNodes(hasText(text).and(hasClickAction())).onFirst().performClick()
    private fun eventually(what: String, check: suspend () -> Boolean) { repeat(300) { if (runBlocking { check() }) return; compose.waitForIdle(); Thread.sleep(20) }; throw AssertionError(what) }
    private fun task(id: String) = runBlocking { records.get(id)!! }
    private fun say(text: String) {
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(text)
        compose.onNode(hasContentDescription("পাঠান")).performClick()
    }

    private val look = """{"look":[{"tool":"list_tasks","args":{"filter":"today"}},{"tool":"list_tasks","args":{"filter":"overdue"}}]}"""
    private val found = """{"say":"আজকের কোনো কাজ নেই, তবে ২টা কাজের সময় পেরিয়ে গেছে।","show":{"title":"সময় পেরোনো কাজ","facts":[{"label":"সময় পেরিয়েছে","value":"২টা"},{"label":"আজকের কাজ","value":"0"}],"items":["r1","r2"],"next":["প্রথমটা শেষ, বাকিটা কাল"]}}"""

    @Test
    fun thePopupAnswersFromTheAppAndChangesAfterAYes() {
        answers += listOf(look, found, """{"say":"এগুলো করব?","change":[{"ref":"r1","act":"DONE"},{"ref":"r2","act":"MOVE","date":"${LocalDate.now().plusDays(1)}"}]}""")
        ActivityScenario.launch<QuickCaptureActivity>(
            Intent(ApplicationProvider.getApplicationContext(), QuickCaptureActivity::class.java).setAction(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "আজ কী কী কাজ বাকি আছে?"),
        ).use {
            wait("সময় পেরিয়ে গেছে")
            wait("দোকান ভাড়া দেওয়া")
            shot("agent_01_answer")
            assertTrue("the few that are left over come along at once", "more open from earlier days:" in asked.last() && "open without a date" in asked.last())
            assertTrue("the real list went to the AI", "দোকান ভাড়া দেওয়া" in asked.last() && rent !in asked.last())
            assertTrue("an answer is not something for the Inbox", compose.onAllNodes(hasText("Inbox-এ রাখুন")).fetchSemanticsNodes().isEmpty())
            compose.onNode(hasText("প্রথমটা শেষ, বাকিটা কাল")).performScrollTo().performClick()
            wait("হ্যাঁ, করো")
            shot("agent_02_change")
            assertEquals("nothing changes before the yes", null, task(rent).doneAt)
            compose.onNode(hasText("হ্যাঁ, করো")).performScrollTo().performClick()
            eventually("done") { records.get(rent)!!.doneAt != null }
            wait("বদলানো হয়েছে")
            shot("agent_03_changed")
        }
        val due = java.time.Instant.ofEpochMilli(task(bill).dueAt!!).atZone(ZoneId.systemDefault())
        assertEquals("tomorrow at the same time", LocalDate.now().plusDays(1) to 11, due.toLocalDate() to due.hour)
        assertEquals(3, asked.size)
        println("sent: " + asked.map { it.length })
        assertTrue("an answer goes without the rules for adding", "EXPENSE money spent" in asked[0] && "EXPENSE money spent" !in asked[1])
        val turns = runBlocking { com.lifora.core.ai.UsageTurn.of(assistant.recentUsage().first()) }
        assertEquals("the question with its steps, and the change", listOf(listOf("UNDERSTAND"), listOf("SORT", "UNDERSTAND", "ANSWER")), turns.map { t -> t.calls.map { it.step } })
        assertEquals("what was sent is told by its parts", true, turns.all { t -> t.calls.all { c -> com.lifora.core.ai.AiShare.read(c.shares).any { it.first == com.lifora.core.ai.AiShare.RULES } } })
        assertEquals("both count as the assistant", setOf("ASSISTANT"), turns.map { it.job }.toSet())
        eventually("in the history") { talks.threads.first().singleOrNull()?.let { t -> talks.open(t.id)!!.lines.size == 5 } == true }
    }

    @Test
    fun theUsagePageShowsEachMessageWithItsSteps() {
        val now = System.currentTimeMillis()
        var n = 0
        fun call(ago: Int, turn: String, step: String, sent: Long, got: Long, kept: Long, task: String, usedFor: String = "", error: String = "", shares: String = "") = com.lifora.core.database.entity.AiUsageEntity(
            "u${n++}", now - ago * 1000L, task, "t", "Claude", "claude-haiku", sent, got, (sent - kept + got * 5) / 10, 2_400, error.isEmpty(), error, tokensKept = kept, turn = turn, step = step, usedFor = usedFor, shares = shares,
        )
        runBlocking {
            listOf(
                call(10, "a", "UNDERSTAND", 3080, 210, 2100, "INBOX", "ASSISTANT", shares = "RULES:2210,LISTS:420,MEMORY:180,NOW:190,SAID:80"), call(6, "a", "ANSWER", 1620, 480, 1100, "ASSISTANT"),
                call(60, "b", "UNDERSTAND", 3110, 390, 0, "INBOX", "ASSISTANT"), call(300, "c", "UNDERSTAND", 2900, 260, 0, "INBOX"), call(400, "", "", 0, 0, 0, "VISION", error = "RATE_LIMIT"),
            ).forEach { usage.insert(it) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { a -> a.setContent { com.lifora.core.designsystem.theme.LiforaTheme { com.lifora.feature.assistant.AiHistoryScreen({}, com.lifora.feature.assistant.AiHistoryViewModel(assistant)) } } }
            wait("2টি ধাপ")
            wait("5,390")
            shot("usage_01")
            compose.onNode(hasText("5,390").and(hasClickAction())).performClick()
            wait("বোঝা")
            wait("পাঠানো 1,620 · উত্তর 480")
            wait("আপনার তালিকা")
            shot("usage_02_open")
        }
    }

    private fun app(block: () -> Unit) {
        SharedIntake.pending.value = Shared.Talk("")
        ActivityScenario.launch(MainActivity::class.java).use { wait("এখন না"); click("এখন না"); block() }
    }

    @Test
    fun theSectionHasChatMemoryAndSkills() {
        app {
            wait("কী সাহায্য করতে পারি?")
            shot("agent_10_chat")
            // A question, then something to add, then something to remember, all in one talk.
            answers += listOf(look, found, """{"say":"চা যোগ করি?","actions":[{"kind":"EXPENSE","title":"চা","amount":20}]}""")
            click("আজ কী কী কাজ বাকি আছে?")
            wait("দোকান ভাড়া দেওয়া")
            // The name comes with the answer; the button once the task itself is read.
            val tick = hasContentDescription("শেষ হয়েছে: দোকান ভাড়া দেওয়া")
            compose.waitUntilAtLeastOneExists(tick, 20_000)
            compose.onNode(tick).performClick()
            eventually("ticked on the card") { records.get(rent)!!.doneAt != null }
            shot("agent_11_answer")
            say("চা ২০ টাকা")
            wait("চা যোগ করি?")
            compose.onNode(hasText("এখনই যোগ").and(hasClickAction())).performScrollTo().performClick()
            eventually("saved, and the talk goes on") { txns.allActive().singleOrNull()?.amountMinor == 2000L }
            wait("সেভ হয়েছে")
            answers += """{"say":"মনে রাখলাম।","remember":["শুক্রবার দোকান বন্ধ থাকে"]}"""
            say("শুক্রবার দোকান বন্ধ থাকে, এটা মনে রেখো")
            eventually("remembered") { agent.memories.first().singleOrNull()?.text == "শুক্রবার দোকান বন্ধ থাকে" }
            wait("মনে রাখলাম")
            shot("agent_12_remembered")
            answers += """{"say":"দেখে নিন।","newSkill":{"name":"দোকান বন্ধ","when":"দোকান বন্ধ বললে","how":"১. দিনের হিসাব দাও"}}"""
            say("যখন বলব দোকান বন্ধ, দিনের হিসাব দেবে")
            wait("নতুন স্কিল")
            shot("agent_13_skill_offer")
            compose.onNode(hasText("স্কিল রাখো")).performScrollTo().performClick()
            eventually("skill kept") { agent.skills.first().any { it.name == "দোকান বন্ধ" } }
            assertTrue("the memory went along", "শুক্রবার দোকান বন্ধ থাকে" in asked.last())

            click("মেমোরি")
            wait("আমার কথা মনে রাখো")
            shot("agent_14_memory")
            click("স্কিল")
            wait("দিনের সারাংশ")
            shot("agent_15_skills")
            click("দিনের সারাংশ")
            wait("চালিয়ে দেখো")
            shot("agent_16_skill")
            answers += listOf("""{"look":[{"tool":"day_report"},{"tool":"list_habits"},{"tool":"list_prayers"},{"tool":"list_bills"},{"tool":"list_records","args":{"kind":"NOTE"}}]}""", """{"say":"দিনটা ভালো গেছে, ১টা কাজ শেষ।"}""")
            compose.onNode(hasText("চালিয়ে দেখো")).performScrollTo().performClick()
            wait("দিনটা ভালো গেছে")
            assertTrue("the skill was opened", "day_report দিয়ে ওই দিনটা দেখো" in asked.last())
            assertTrue(asked.last(), "Tasks finished that day: 1" in asked.last() && "Prayers ticked" in asked.last() && "could not be looked up" !in asked.last())
            shot("agent_17_ran")

            compose.onNode(hasContentDescription("আগের চ্যাট").and(hasClickAction())).performClick()
            wait("চ্যাট কতদিন থাকবে")
            shot("agent_18_history")
            click("আজ কী কী কাজ বাকি আছে?")
            wait("চা যোগ করি?")
            shot("agent_19_reopened")
        }
        assertNotNull(runBlocking { talks.threads.first().firstOrNull { it.title == "আজ কী কী কাজ বাকি আছে?" } })
    }

    @Test
    fun aLockedAppTellsNothing() {
        runBlocking {
            pins.setPin("2580")
            settings.setAppLockEnabled(true)
        }
        eventually("the lock is on") { lock.lockActive.value }
        lock.lockNow()
        ActivityScenario.launch<QuickCaptureActivity>(
            Intent(ApplicationProvider.getApplicationContext(), QuickCaptureActivity::class.java).setAction(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "আজ কী কী কাজ বাকি আছে?"),
        ).use {
            wait("আজ কী কী কাজ বাকি আছে?")
            Thread.sleep(2_000)
            compose.waitForIdle()
            shot("agent_20_locked")
            assertTrue("nothing is asked while locked", asked.isEmpty())
            answers += listOf(look, found)
            compose.runOnIdle { lock.unlock() }
            wait("দোকান ভাড়া দেওয়া")
            compose.runOnIdle { lock.lockNow() }
            wait("Lifora লক করা আছে")
            shot("agent_21_locked_talk")
            assertTrue("the answer is covered", compose.onAllNodes(hasText("দোকান ভাড়া দেওয়া")).fetchSemanticsNodes().isEmpty())
        }
    }
}
