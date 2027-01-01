package com.lifora.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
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
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.ai.AiConnection
import com.lifora.core.ai.AiProvider
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.VoicePrefs
import com.lifora.feature.inbox.AssistHost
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** The assistant's window, opened by its floating button: speaking, typing, adding by hand, undoing, and coming back to unfinished work. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class AssistWindowTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createEmptyComposeRule()

    @Inject lateinit var assistant: com.lifora.core.ai.AssistantRepository
    @Inject lateinit var smart: com.lifora.core.data.smart.SmartInboxRepository
    @Inject lateinit var txns: com.lifora.core.data.finance.TransactionRepository
    @Inject lateinit var finance: com.lifora.core.data.finance.FinanceRepository
    @Inject lateinit var records: com.lifora.core.data.records.RecordRepository
    @Inject lateinit var ledger: com.lifora.core.data.finance.LedgerRepository
    @Inject lateinit var lock: com.lifora.core.data.lock.AppLockManager

    @Inject lateinit var pins: com.lifora.core.security.PinStore
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository

    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    /** Holds the AI's answer back. */
    @Volatile private var hold: CountDownLatch? = null
    @Volatile private var answer = EXPENSE

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        FakeKeystore.install()
        hilt.inject()
        com.lifora.feature.inbox.assistStays = true
        VoicePrefs.setListenAtOnce(app, false)
        VoicePrefs.setSaveItself(app, true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method != "POST") return MockResponse().setResponseCode(404)
                val body = request.body.readUtf8()
                if ("You sort what one person says" in body) return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"role":"assistant","content":"{\"sort\":[\"OTHER\"]}"}}],"usage":{"prompt_tokens":500,"completion_tokens":9}}""")
                asked += body
                hold?.await(20, TimeUnit.SECONDS)
                return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"choices":[{"message":{"role":"assistant","content":"$answer"}}]}""")
            }
        }
        server.start()
        runBlocking {
            finance.ensureSeeded()
            assistant.saveConnection(AiConnection("t", "Test", AiProvider.OPENAI, server.url("/v1").toString(), listOf("test-model")), "test-key")
            assistant.setRoute(com.lifora.core.ai.AiTask.INBOX, listOf(com.lifora.core.ai.RouteStep("t", "test-model")))
        }
        smart.aiDecides.value = true
    }

    @After
    fun tearDown() {
        hold?.countDown()
        server.shutdown()
        // Settings outlive a test.
        runBlocking { settings.setAppLockEnabled(false) }
    }

    private fun open() = ActivityScenario.launch<QuickCaptureActivity>(Intent(app, QuickCaptureActivity::class.java).setAction(VOICE_ACTION))

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun appears(m: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(m, 20_000)
    private fun there(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun tap(m: SemanticsMatcher) = compose.onAllNodes(m).onFirst().performClick()

    private fun type(words: String) {
        appears(hasSetTextAction())
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(words)
    }

    private fun say(words: String) { type(words); compose.waitUntilAtLeastOneExists(hasContentDescription("Send"), 10_000); tap(hasContentDescription("Send")) }

    /** Waits while the app goes on working (a plain wait would stop it, both are on one thread). */
    private fun until(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!check()) {
            if (System.currentTimeMillis() > end) throw AssertionError(what)
            ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
    }

    private fun spent() = runBlocking { txns.allActive() }

    @Test
    fun whatTheAiIsSureOfIsSavedAndCanBeEditedAndTakenBack() {
        open().use {
            appears(hasSetTextAction())
            shot("as_01_open")
            say("চিংড়ি মাছ 450 টাকা")
            appears(hasText("1 added"))
            assertEquals("চিংড়ি মাছ" to 45000L, spent().single().let { it.description to it.amountMinor })
            shot("as_02_saved")
            tap(hasContentDescription("Edit"))
            appears(hasText("Save the change"))
            shot("as_03_edit")
            compose.onNode(hasSetTextAction().and(hasText("450", substring = true))).performScrollTo().performTextReplacement("540")
            compose.onNode(hasText("Save the change")).performScrollTo().performClick()
            until("waiting") { spent().singleOrNull()?.amountMinor == 54000L }
            appears(hasContentDescription("Undo"))
            tap(hasContentDescription("Undo"))
            until("waiting") { spent().isEmpty() }
            appears(hasText("Taken back"))
            shot("as_04_undone")
        }
    }

    @Test
    fun theWindowGoesByItselfAfterASave() {
        com.lifora.feature.inbox.assistStays = false
        open().use { a ->
            say("চিংড়ি মাছ 450 টাকা")
            appears(hasText("1 added"))
            until("waiting") { a.state == androidx.lifecycle.Lifecycle.State.DESTROYED || runCatching { var f = false; a.onActivity { f = it.isFinishing }; f }.getOrDefault(true) }
        }
        assertEquals(1, spent().size)
        // Done: the next opening is a fresh start.
        open().use {
            appears(hasText("Just added"))
            assertFalse(AssistHost.from(app).waits.value)
        }
    }

    @Test
    fun aYesIsNeededForWhatIsNotSureOrMatters() {
        val bank = runBlocking {
            val cash = finance.catalog.first().accounts.map { it.account }.first { it.type == AccountType.CASH }
            finance.saveAccount(cash.copy(id = "", name = "City", systemKey = null, type = AccountType.BANK))
        }
        assertTrue(bank.isNotEmpty())
        answer = """{\"actions\":[{\"kind\":\"TASK\",\"title\":\"Call the bank\"},{\"kind\":\"TASK\",\"title\":\"First step\",\"newProject\":\"Garden\"},{\"kind\":\"LEND\",\"title\":\"Loan\",\"amount\":500,\"person\":\"Rahim\"},{\"kind\":\"SECRET\",\"title\":\"Mail\",\"login\":{\"template\":\"LOGIN\",\"fields\":[]}},{\"kind\":\"TRANSFER\",\"title\":\"Move\",\"amount\":100}]}"""
        open().use {
            say("call the bank, start Garden, lent Rahim 500, mail login, move 100")
            appears(hasText("1 added"))
            assertEquals(listOf("Call the bank"), runBlocking { records.observeKind(RecordKind.TASK).first().map { it.title } })
            assertTrue(spent().isEmpty())
            assertTrue(runBlocking { records.observeKind(RecordKind.PROJECT).first().isEmpty() })
            shot("as_05_waiting")
        }
        assertTrue("the rest waits", AssistHost.from(app).waits.value)
        // The setting turns it off for everything.
        VoicePrefs.setSaveItself(app, false)
    }

    @Test
    fun nothingIsSavedByItselfWhenTheUserWantsToSeeItFirst() {
        VoicePrefs.setSaveItself(app, false)
        open().use {
            say("চিংড়ি মাছ 450 টাকা")
            appears(hasText("চিংড়ি মাছ", substring = true).and(hasClickAction()))
            Thread.sleep(400)
            assertTrue(spent().isEmpty())
        }
    }

    @Test
    fun closingTheWindowLosesNothing() {
        // Typed words.
        open().use { type("half a thought") }
        assertTrue(AssistHost.from(app).waits.value)
        open().use {
            appears(hasSetTextAction().and(hasText("half a thought")))
            assertFalse("the dot is gone while it is open", AssistHost.from(app).waits.value)
            compose.onNode(hasSetTextAction()).performTextReplacement("")
            // The AI is still working when the window is closed.
            VoicePrefs.setSaveItself(app, false)
            hold = CountDownLatch(1)
            say("চিংড়ি মাছ 450 টাকা")
            until("waiting") { asked.isNotEmpty() }
        }
        assertTrue(AssistHost.from(app).waits.value)
        hold!!.countDown()
        Thread.sleep(500)
        open().use {
            appears(hasText("চিংড়ি মাছ", substring = true).and(hasClickAction()))
            assertEquals("not asked again", 1, asked.size)
            shot("as_06_back")
        }
        // The card waits as well, and is saved with a tap.
        open().use {
            appears(hasText("Add", substring = true).and(hasClickAction()))
            tap(hasText("Add", substring = true).and(hasClickAction()))
            appears(hasText("1 added"))
        }
        assertEquals(1, spent().size)
    }

    @Test
    fun savedWhileTheWindowIsClosed() {
        hold = CountDownLatch(1)
        open().use { say("চিংড়ি মাছ 450 টাকা"); until("waiting") { asked.isNotEmpty() } }
        hold!!.countDown()
        until("waiting") { spent().size == 1 }
        until("waiting") { !AssistHost.from(app).waits.value }
        assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().orEmpty().contains("চিংড়ি মাছ"))
    }

    @Test
    fun anythingCanBeAddedByHand() {
        open().use {
            appears(hasContentDescription("Add something"))
            tap(hasContentDescription("Add something"))
            appears(hasText("Scan receipt"))
            shot("as_07_add")
            compose.onNode(hasText("Task").and(hasClickAction())).performScrollTo().performClick()
            shot("as_08_blank")
            appears(hasText("Open the full form", substring = true))
            tap(hasContentDescription("Add something"))
            appears(hasText("Scan receipt"))
            compose.onNode(hasText("Habit").and(hasClickAction())).performScrollTo().performClick()
            val next = shadowOf(app).nextStartedActivity
            assertEquals("lifora://quick/add-HABIT", next.data.toString())
        }
    }

    private fun pick(tile: String) {
        appears(hasContentDescription("Add something"))
        if (!there(hasText("Scan receipt"))) tap(hasContentDescription("Add something"))
        appears(hasText("Scan receipt"))
        compose.onNode(hasText(tile).and(hasClickAction())).performScrollTo().performClick()
    }

    private fun press(t: String) = compose.onNode(hasText(t).and(hasClickAction())).performScrollTo().performClick()

    @Test
    fun aProjectThereIsCanBeGoneOnWith() {
        val garden = runBlocking {
            records.save(com.lifora.core.model.records.Record("", RecordKind.PROJECT, "Old one", status = "DONE"))
            records.save(com.lifora.core.model.records.Record("", RecordKind.PROJECT, "Garden", "Roses first", status = "IDEA"))
        }
        open().use {
            pick("Project")
            appears(hasText("New: Project"))
            appears(hasText("Garden"))
            press("Garden"); appears(hasText("Task in it"))
            shot("as_30_project")
            press("Add to it")
            compose.onNode(hasSetTextAction().and(hasText("What to add?"))).performScrollTo().performTextInput("Then the fence")
            press("Add")
            appears(hasText("Added to “Garden”"))
            shot("as_31_added")
            assertEquals("Roses first\nThen the fence", runBlocking { records.get(garden)!!.body })
            press("Undo")
            until("taken back") { runBlocking { records.get(garden)!!.body == "Roses first" } }
            press("Garden"); appears(hasText("Task in it")); press("Task in it")
            appears(hasText("Garden", substring = true))
            shot("as_32_task_in_it")
            compose.onAllNodes(hasSetTextAction()).onFirst().performScrollTo().performTextInput("Buy seeds")
            compose.onNode(hasText("Add now")).performScrollTo().performClick()
            until("saved in it") { runBlocking { records.observeProject(garden).first().map { it.kind to it.title } } == listOf(RecordKind.TASK to "Buy seeds") }
        }
    }

    @Test
    fun theNewOneAndTheChangeOpenInTheApp() {
        val garden = runBlocking { records.save(com.lifora.core.model.records.Record("", RecordKind.PROJECT, "Garden", status = "IDEA")) }
        open().use {
            pick("Project"); appears(hasText("New: Project")); press("New: Project")
            assertEquals("lifora://quick/add-PROJECT", shadowOf(app).nextStartedActivity.data.toString())
        }
        open().use {
            pick("Project"); appears(hasText("Garden")); press("Garden"); appears(hasText("Change")); press("Change")
            val i = shadowOf(app).nextStartedActivity
            assertEquals("lifora://have/PROJECT/$garden?edit=true", i.data.toString())
            SharedIntake.pending.value = null
            SharedIntake.accept(i)
            assertEquals(Shared.Existing(com.lifora.feature.inbox.QuickAdd.PROJECT, garden, true), SharedIntake.pending.value)
            SharedIntake.pending.value = null
        }
    }

    @Test
    fun aTaskIsTickedOffAndALoanIsGoneOnWith() {
        val task = runBlocking {
            val rahim = finance.savePerson(com.lifora.core.model.finance.Person("", "Rahim"))
            val cash = finance.catalog.first().accounts.first().account
            ledger.saveDue(com.lifora.core.model.finance.Due("", rahim, null, com.lifora.core.model.finance.DueDirection.RECEIVABLE, 50_000, cash.currency, 1_700_000_000_000, null), null)
            records.save(com.lifora.core.model.records.Record("", RecordKind.TASK, "Call the bank", status = "TODO"))
        }
        open().use {
            pick("Task"); appears(hasText("Call the bank")); press("Call the bank"); appears(hasText("Done")); press("Done")
            appears(hasText("“Call the bank” is done"))
            assertEquals("DONE", runBlocking { records.get(task)!!.status })
            press("Undo")
            until("open again") { runBlocking { records.get(task)!!.status == "TODO" } }
            tap(hasContentDescription("Add something"))
            pick("Lent (to collect)"); appears(hasText("Rahim")); press("Rahim"); appears(hasText("Lent more"))
            shot("as_33_loan")
            press("Lent more")
            appears(hasText("Rahim", substring = true))
        }
    }

    @Test
    fun historyIsInTheSameWindow() {
        open().use {
            say("চিংড়ি মাছ 450 টাকা")
            appears(hasText("1 added"))
            tap(hasContentDescription("History"))
            appears(hasText("Talks"))
            appears(hasText("চিংড়ি মাছ 450 টাকা"))
            shot("as_09_history")
            tap(hasText("চিংড়ি মাছ 450 টাকা"))
            appears(hasContentDescription("History"))
        }
    }

    @Test
    fun whileLockedNothingIsShown() {
        open().use { type("a private thought") }
        runBlocking { pins.setPin("2580"); settings.setAppLockEnabled(true) }
        until("waiting") { lock.lockActive.value }
        lock.lockNow()
        open().use {
            appears(hasContentDescription("Hide (nothing is lost)"))
            compose.waitForIdle()
            assertFalse(there(hasText("a private thought", substring = true)))
            assertFalse(there(hasContentDescription("History")))
            shot("as_10_locked")
        }
    }

    private fun lockAndUnlock(seen: SemanticsMatcher, whenOpen: SemanticsMatcher) {
        appears(whenOpen)
        repeat(2) {
            compose.runOnIdle { lock.lockNow() }
            compose.waitUntil("locked", 10_000) { compose.waitForIdle(); !there(whenOpen) && there(seen) }
            compose.runOnIdle { lock.unlock() }
            appears(whenOpen)
        }
    }

    /** On a phone it crashed here: Lifora opens a moment after its window (the fingerprint, or just starting). */
    @Test
    fun itIsLockedAndUnlockedWhileTheWindowIsOpen() {
        runBlocking { pins.setPin("2580"); settings.setAppLockEnabled(true) }
        until("waiting") { lock.lockActive.value }
        lock.unlock()
        open().use {
            // Nothing typed, then something typed, then a talk.
            lockAndUnlock(hasContentDescription("Hide (nothing is lost)"), hasContentDescription("History"))
            type("a private thought")
            lockAndUnlock(hasContentDescription("Hide (nothing is lost)"), hasContentDescription("History"))
            tap(hasContentDescription("Send"))
            // The amount is not in the words, so it asks for a look instead of saving.
            appears(hasText("Add now"))
            assertTrue(spent().isEmpty())
            lockAndUnlock(hasContentDescription("Hide (nothing is lost)"), hasContentDescription("History"))
        }
    }

    @Test
    fun theCaptureSheetIsLockedAndUnlockedWhileOpen() {
        runBlocking { pins.setPin("2580"); settings.setAppLockEnabled(true) }
        until("waiting") { lock.lockActive.value }
        lock.unlock()
        ActivityScenario.launch<QuickCaptureActivity>(Intent(app, QuickCaptureActivity::class.java)).use {
            lockAndUnlock(hasSetTextAction(), hasContentDescription("Chats"))
            type("Buy rice tomorrow")
            lockAndUnlock(hasSetTextAction(), hasContentDescription("Chats"))
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("mail password: hunter2x9")
            lockAndUnlock(hasSetTextAction(), hasContentDescription("Chats"))
        }
    }

    @Test
    @Config(shadows = [ListeningOnly::class])
    fun speakingEndsByItselfAndIsDoneAtOnce() {
        VoicePrefs.setListenAtOnce(app, true)
        VoicePrefs.setCloudTranscribe(app, false)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        fun part(of: Any, name: String): Any = of.javaClass.declaredFields.first { it.name == name }.apply { isAccessible = true }.get(of)!!
        open().use {
            appears(hasContentDescription("Done speaking"))
            val ear = part(part(part(AssistHost.from(app), "session"), "ear"), "listener") as android.speech.RecognitionListener
            compose.runOnIdle { ear.onReadyForSpeech(null) }
            appears(hasText("Listening… speak freely"))
            shot("as_11_listening")
            compose.runOnIdle { ear.onPartialResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("চিংড়ি মাছ 450 টাকা")) }) }
            compose.waitForIdle()
            appears(hasText("চিংড়ি মাছ 450 টাকা"))
            shot("as_12_hearing")
            // Silence: it stops and goes to the AI, which saves it. No tap.
            until("waiting") { spent().size == 1 }
        }
        assertEquals(1, asked.size)
    }

    private companion object {
        const val EXPENSE = """{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"চিংড়ি মাছ\",\"amount\":450}]}"""
    }
}

/** There is no speech service in a test: this recognizer only accepts being told to listen. */
@org.robolectric.annotation.Implements(SpeechRecognizer::class)
class ListeningOnly {
    @org.robolectric.annotation.Implementation fun startListening(i: Intent) = Unit
    @org.robolectric.annotation.Implementation fun stopListening() = Unit
    @org.robolectric.annotation.Implementation fun cancel() = Unit
    @org.robolectric.annotation.Implementation fun destroy() = Unit
    @org.robolectric.annotation.Implementation fun setRecognitionListener(l: android.speech.RecognitionListener) = Unit

    companion object {
        @JvmStatic @org.robolectric.annotation.Implementation fun isRecognitionAvailable(c: android.content.Context) = true
        @JvmStatic @org.robolectric.annotation.Implementation
        fun createSpeechRecognizer(c: android.content.Context): SpeechRecognizer = org.robolectric.shadow.api.Shadow.newInstanceOf(SpeechRecognizer::class.java)
    }
}
