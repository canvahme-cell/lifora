package com.lifora.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.ai.AiConnection
import com.lifora.core.ai.AiProvider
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject

/** From the words to saved entries, on the real capture screen, with a stand-in for the AI service. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class UnderstandingFlowTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject lateinit var assistant: com.lifora.core.ai.AssistantRepository
    @Inject lateinit var smart: com.lifora.core.data.smart.SmartInboxRepository
    @Inject lateinit var txns: com.lifora.core.data.finance.TransactionRepository
    @Inject lateinit var finance: com.lifora.core.data.finance.FinanceRepository
    @Inject lateinit var records: com.lifora.core.data.records.RecordRepository

    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    /** Answers given one after another, before [answer]. */
    private val answers = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private var answer = """{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"চিংড়ি মাছ\",\"amount\":450},{\"kind\":\"SHOPPING\",\"title\":\"ওষুধ কেনা\",\"time\":\"20:00\",\"keepReminding\":true,\"items\":[{\"name\":\"নাপা\",\"quantity\":\"১ পাতা\",\"medicine\":true}]}]}"""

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
                // The AI answers with the codes it was given; here @name@ stands for the code of that account or business.
                val answer = Regex("@(.+?)@").replace(answers.poll() ?: answer) { m -> Regex("([ab]\\d+) = " + Regex.escape(m.groupValues[1]) + "( \\(|;|\\\\n)").find(body)!!.groupValues[1] }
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
    fun tearDown() = server.shutdown()

    private fun open(text: String) = ActivityScenario.launch<QuickCaptureActivity>(
        Intent(ApplicationProvider.getApplicationContext(), QuickCaptureActivity::class.java).setAction(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, text),
    )

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    @Test
    fun oneSentenceBecomesTidyEntries() {
        open("আচ্ছা আজকের সকালে চিংড়ি মাছ বাবদ 450 টাকা উঠাও আর রাত ৮টায় নাপা কিনতে হবে, না কেনা পর্যন্ত মনে করাবা").use {
            compose.waitUntilAtLeastOneExists(hasText("Add all 2"), 20_000)
            shot("ai_01_cards")
            compose.onNode(hasText("ওষুধ কেনা").and(hasClickAction())).performScrollTo().performClick()
            shot("ai_02_edit")
            // As a finger does it: the button must be reachable above the place to answer.
            compose.onNode(hasText("What to buy").and(androidx.compose.ui.test.hasSetTextAction())).performTouchInput { swipe(center, center.copy(y = center.y - 2_000f), 400) }
            compose.onNode(hasText("Add all 2").and(hasClickAction())).performClick()
            compose.waitUntilAtLeastOneExists(hasText("2 added"), 10_000)
        }
        runBlocking {
            assertEquals("চিংড়ি মাছ" to 45000L, txns.allActive().single().let { it.description to it.amountMinor })
            assertEquals("নাপা", records.observeKind(RecordKind.SHOPPING).first().single().title)
            assertEquals("ওষুধ কেনা", records.observeKind(RecordKind.TASK).first().single().title)
        }
        assertEquals("asked once", 1, asked.size)
    }

    @Test
    fun everyCardShowsAndSavesItsOwnAccountAndBusiness() {
        val (shop, bank) = runBlocking {
            val shop = finance.saveBusinessUnit(null, "কারখানা", 0xFF10B981, "store", false)
            val cash = finance.catalog.first().accounts.map { it.account }.first { it.type == com.lifora.core.model.finance.AccountType.CASH }
            shop to finance.saveAccount(cash.copy(id = "", name = "সিটি", systemKey = null, type = com.lifora.core.model.finance.AccountType.BANK, defaultBusinessUnitId = shop))
        }
        answer = """{\"actions\":[{\"kind\":\"EXPENSE\",\"title\":\"সুতা\",\"amount\":8000,\"account\":\"@সিটি@\",\"business\":\"@কারখানা@\",\"said\":[\"account\",\"business\"]},{\"kind\":\"EXPENSE\",\"title\":\"দুধ\",\"amount\":90},{\"kind\":\"EXPENSE\",\"title\":\"চা নাস্তা\",\"amount\":60,\"said\":[\"account\"],\"unsure\":[\"account\"]}]}"""
        open("কারখানার সিটি ব্যাংক থেকে 8000 টাকার সুতা, দুধ 90 টাকা, আর ব্যাংক থেকে চা নাস্তা 60 টাকা").use {
            compose.waitUntilAtLeastOneExists(hasText("Which one?"), 20_000)
            shot("ai_04_places")
            compose.onNode(hasText("Add all 3")).performClick()
            Thread.sleep(500)
            assertTrue("nothing is saved while a bank must be chosen", runBlocking { txns.allActive().isEmpty() })
            compose.onNode(hasText("Which one?")).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("Bank"), 5_000)
            shot("ai_05_pick")
            compose.onNode(hasText("Bank")).performClick()
            compose.waitUntilAtLeastOneExists(hasText("You chose"), 5_000)
            shot("ai_06_ready")
            compose.onNode(hasText("Add all 3")).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("3 added"), 10_000)
        }
        runBlocking {
            val t = txns.allActive().associateBy { it.description }
            val main = smart.moneyPlace().mainBusiness
            assertEquals(bank to shop, t.getValue("সুতা").let { it.accountId to it.businessUnitId })
            assertEquals(main, t.getValue("দুধ").businessUnitId)
            assertTrue(t.getValue("দুধ").accountId != bank)
            assertEquals(bank, t.getValue("চা নাস্তা").accountId)
        }
    }

    private fun helper(on: Boolean) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        android.provider.Settings.Secure.putString(app.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (on) app.packageName + "/" + com.lifora.core.data.accessibility.A11ySettings.SERVICE else "")
    }

    @Test
    fun thePhoneLockIsSetBySayingIt() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val phone = com.lifora.core.data.lock.PhoneLock
        phone.change(app) { com.lifora.core.model.smart.PhoneLockPlan() }
        helper(false)
        answer = """{\"actions\":[{\"kind\":\"PHONE_LOCK\",\"minutes\":30},{\"kind\":\"PHONE_LOCK\",\"time\":\"23:00\",\"repeat\":\"WEEKLY\",\"days\":[\"FRIDAY\",\"SATURDAY\"]}]}"""
        open("আধা ঘণ্টা পরে ফোন লক হয়ে যাবে, আর শুক্র শনিবার রাত ১১টায় ফোন লক করবা").use { a ->
            compose.waitUntilAtLeastOneExists(hasText("In 30 min"), 20_000)
            shot("lock_05_said_helper_off")
            compose.onNode(hasText("Add all 2").and(hasClickAction())).assertIsNotEnabled()
            helper(true)
            a.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
            a.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            compose.waitForIdle()
            shot("lock_06_said")
            compose.onNode(hasText("Add all 2").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("2 added"), 10_000)
        }
        val plan = phone.load(app)
        assertEquals(30.0, (plan.timerAt!! - System.currentTimeMillis()) / 60_000.0, 0.5)
        assertEquals("23:00" to setOf(5, 6), plan.times.single().let { it.at to it.days })
        assertTrue("the AI was told what was set", asked.last().contains("Phone locks set now: none"))
        assertTrue("no task or note beside it", runBlocking { records.observeKind(RecordKind.TASK).first().isEmpty() })

        // The same words again are read again, now with what is set; and a lock is called off the same way.
        answer = """{\"actions\":[{\"kind\":\"PHONE_LOCK\",\"stop\":true}]}"""
        open("ফোন লক বাতিল করো").use {
            compose.waitUntilAtLeastOneExists(hasText("Calls off the next lock"), 20_000)
            compose.onNode(hasText("Add now").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntil(10_000) { phone.load(app).timerAt == null }
        }
        assertTrue(asked.last().contains("one-time lock at"))
        assertEquals("the set time stays", 1, phone.load(app).times.size)
        phone.change(app) { com.lifora.core.model.smart.PhoneLockPlan() }
    }

    @Inject lateinit var secrets: com.lifora.core.data.secrets.SecretsRepository

    private fun type(words: String) {
        compose.onNode(androidx.compose.ui.test.hasSetTextAction().and(androidx.compose.ui.test.hasContentDescription("Answer or correct it…"))).performTextReplacement(words)
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Send")).performClick()
    }

    @Test
    fun aTalkFindsTheVaultProjectAsksAndIsCorrected() {
        runBlocking {
            if (secrets.state.value != com.lifora.core.data.secrets.VaultState.NOT_SET_UP) secrets.resetVault()
            secrets.setUp("master pass 1".toCharArray())
            fun field(k: String, t: com.lifora.core.model.secrets.FieldType, v: String) = com.lifora.core.model.secrets.SecretField(k, labelKey = k, type = t, value = v)
            secrets.save(
                com.lifora.core.model.secrets.SecretItem(
                    "", template = "APP_PROJECT", title = "Lifora",
                    sections = listOf(com.lifora.core.model.secrets.SecretSection("s", "Voice API (Gemini)", "API_KEYS", listOf(field("api_key", com.lifora.core.model.secrets.FieldType.SECRET, "never-to-be-seen-1")))),
                ),
            )
            kotlinx.coroutines.withTimeout(10_000) { while (secrets.outline()?.names != listOf("Lifora")) kotlinx.coroutines.delay(50) }
            secrets.lock()
        }
        fun card(extra: String, who: String, card: String) = """{\"kind\":\"SECRET\",$card\"title\":\"Voice API 2 (Gemini)\",\"login\":{\"template\":\"API_KEY\",\"project\":\"Lifora\",\"service\":\"Gemini\",\"purpose\":\"Voice\",\"section\":\"API_KEYS\",$extra\"fields\":[{\"type\":\"TEXT\",\"label\":\"Google অ্যাকাউন্ট\",\"value\":\"$who\"},{\"type\":\"SECRET\",\"label\":\"api_key\",\"value\":\"\"}]}}"""
        // It asks for the rules for logins first.
        answers += """{\"more\":[\"login\"]}"""
        answers += """{\"say\":\"ভল্টে Lifora পেয়েছি।\",\"ask\":[{\"text\":\"এখানে আগে থেকেই একটা Gemini কী আছে। এটা কি আরেকটা, নাকি আগেরটার বদলে?\",\"options\":[\"আরেকটা\",\"আগেরটার বদলে\"]}],\"actions\":[${card("", "রহিমা", "")}]}"""
        answers += """{\"say\":\"আলাদা করে রাখছি।\",\"actions\":[${card("\\\"separate\\\":true,", "রহিমা", "\\\"card\\\":1,")}]}"""
        answers += """{\"say\":\"নামটা ঠিক করে দিলাম।\",\"actions\":[${card("\\\"separate\\\":true,", "রহিমা খাতুন", "\\\"card\\\":1,")}]}"""
        open("লাইফোরার ভয়েসের জন্য রহিমার আইডি থেকে আরেকটা জেমিনি এপিআই নেওয়া হয়েছে, ভল্টে রাখো").use {
            compose.waitUntilAtLeastOneExists(hasText("আরেকটা").and(hasClickAction()), 20_000)
            compose.waitUntilAtLeastOneExists(hasText("Found in your Vault: Lifora › Voice API (Gemini)"), 5_000)
            shot("talk_01_question")
            assertTrue("names only", "Voice API (Gemini)" in asked.last() && asked.none { "never-to-be-seen" in it })
            compose.onNode(hasText("আরেকটা").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("Found in your Vault: Lifora. A new part is opened in it."), 20_000)
            type("নামটা রহিমা খাতুন হবে")
            compose.waitUntilAtLeastOneExists(hasText("রহিমা খাতুন"), 20_000)
            shot("talk_02_corrected")
            compose.onNode(hasText("Save to Vault").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); secrets.hasDrafts() }
        }
        val d = secrets.takeDrafts().single()
        assertTrue(d.separate)
        assertTrue(d.fields.any { it.value == "রহিমা খাতুন" })
        runBlocking { secrets.resetVault() }
    }

    @Test
    fun theNamesInTheVaultAreReadFromTheTalk() {
        runBlocking {
            if (secrets.state.value != com.lifora.core.data.secrets.VaultState.NOT_SET_UP) secrets.resetVault()
            secrets.setUp("master pass 1".toCharArray())
            secrets.save(com.lifora.core.model.secrets.SecretItem("", template = "APP_PROJECT", title = "LifOra"))
            secrets.lock()
            // As after an update: the Vault was not opened since.
            secrets.setSharesNames(false)
            secrets.setSharesNames(true)
        }
        val card = """{\"card\":CARD,\"kind\":\"SECRET\",\"title\":\"Voice API (Gemini)\",\"login\":{\"template\":\"API_KEY\",\"project\":\"LifOra\",\"service\":\"Gemini\",\"section\":\"API_KEYS\",\"fields\":[]}}"""
        // It asks for the rules for logins first.
        answers += """{\"more\":[\"login\"]}"""
        answers += """{\"say\":\"কার্ডটা তৈরি।\",\"actions\":[${card.replace("CARD", "null")}]}"""
        answers += """{\"say\":\"হ্যাঁ, ভল্টে LifOra আছে।\",\"actions\":[${card.replace("CARD", "1")}]}"""
        open("লাইফ ওরা অ্যাপের জন্য জেমিনির নতুন একটা এপিআই কী নেওয়া হয়েছে, ভল্টে রাখো").use {
            compose.waitUntilAtLeastOneExists(hasText("Let me see the names in your Vault"), 20_000)
            shot("talk_05_names")
            compose.onNode(androidx.compose.ui.test.hasSetTextAction().and(hasText("Master password"))).performScrollTo().performTextReplacement("master pass 1")
            compose.onNode(hasText("Show the names").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("Found in your Vault: LifOra. A new part is opened in it."), 30_000)
            compose.waitUntilAtLeastOneExists(hasText("হ্যাঁ, ভল্টে LifOra আছে।"), 20_000)
            compose.onNode(hasText("Let me see the names in your Vault")).assertDoesNotExist()
            compose.onNode(hasText("Paste copied key")).assertExists()
            shot("talk_06_found")
        }
        assertEquals(com.lifora.core.data.secrets.VaultState.LOCKED, secrets.state.value)
        assertTrue(asked.none { "master pass" in it } && "\\\"LifOra\\\" APP_PROJECT" in asked.last())
        runBlocking { secrets.resetVault() }
    }

    @Test
    fun typedWordsWaitForSendAndAClosedTalkGoesOn() {
        open("").use {
            compose.waitUntilAtLeastOneExists(hasText("What shall I do?"), 20_000)
            shot("talk_04_hello")
            compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("চিংড়ি 450 টাকা, রাতে নাপা কিনতে হবে")
            compose.waitUntilAtLeastOneExists(hasText("Send").and(hasClickAction()), 5_000)
            Thread.sleep(1_500)
            compose.waitForIdle()
            assertTrue("typing is not sent by itself", asked.isEmpty())
            compose.onNode(hasText("Send").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("Add all 2"), 20_000)
        }
        assertTrue(runBlocking { txns.allActive().isEmpty() })
        open("").use {
            compose.waitUntilAtLeastOneExists(hasText("Go on: চিংড়ি মাছ"), 20_000)
            compose.onNode(hasText("Go on: চিংড়ি মাছ")).performClick()
            compose.waitUntilAtLeastOneExists(hasText("Add all 2"), 5_000)
        }
        assertEquals(1, asked.size)
    }

    @Test
    fun aMissingProjectIsOpenedAndSavedByWord() {
        answers += """{\"say\":\"আইডিয়াটা বুঝেছি।\",\"ask\":[{\"text\":\"পাখি নামে কোনো প্রজেক্ট নেই। খুলব?\",\"options\":[\"হ্যাঁ, খোলো\",\"প্রজেক্ট ছাড়া রাখো\"]}],\"actions\":[{\"kind\":\"IDEA\",\"title\":\"রাতের থিম\"}]}"""
        answers += """{\"say\":\"পাখি নামে প্রজেক্ট খুলব।\",\"actions\":[{\"card\":1,\"kind\":\"IDEA\",\"title\":\"রাতের থিম\",\"newProject\":\"পাখি\"}]}"""
        answers += """{\"actions\":[],\"save\":true}"""
        open("পাখি প্রজেক্টে একটা আইডিয়া রাখো, রাতের থিম").use {
            compose.waitUntilAtLeastOneExists(hasText("হ্যাঁ, খোলো"), 20_000)
            compose.onNode(hasText("হ্যাঁ, খোলো")).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("New project: পাখি"), 20_000)
            shot("talk_03_new_project")
            assertTrue("nothing is opened before it is saved", runBlocking { records.observeKind(RecordKind.PROJECT).first().isEmpty() })
            type("ঠিক আছে, সেভ করো")
            compose.waitUntil(15_000) { compose.waitForIdle(); runBlocking { records.observeKind(RecordKind.IDEA).first().isNotEmpty() } }
        }
        runBlocking {
            val project = records.observeKind(RecordKind.PROJECT).first().single()
            assertEquals("পাখি", project.title)
            assertEquals(project.id, records.observeKind(RecordKind.IDEA).first().single().projectId)
        }
    }

    @Test
    fun aPasswordStaysOnThePhoneAndEveryLoginReachesTheVault() {
        answer = """{\"actions\":[{\"kind\":\"SECRET\",\"title\":\"Gmail\",\"login\":{\"template\":\"EMAIL_ACCOUNT\",\"fields\":[{\"type\":\"PASSWORD\",\"label\":\"password\",\"value\":\"[[hiddenA]]\"}]}},{\"kind\":\"SECRET\",\"title\":\"GitHub\",\"login\":{\"template\":\"GITHUB\",\"fields\":[{\"type\":\"PASSWORD\",\"label\":\"password\",\"value\":\"[[hiddenB]]\"}]}}]}"""
        open("gmail password abcd1234 আর github password wxyz9876").use {
            compose.waitUntilAtLeastOneExists(hasText("Add all 2"), 20_000)
            compose.waitUntilAtLeastOneExists(hasText("abcd1234"), 5_000)
            shot("vault_01_two_logins")
            compose.onNode(hasText("Save to Inbox")).assertDoesNotExist()
            assertTrue("the AI never saw them", asked.none { "abcd1234" in it || "wxyz9876" in it } && "[[hiddenB]]" in asked.single())
            compose.onNode(hasText("Add all 2").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntil(10_000) { secrets.hasDrafts() }
        }
        assertEquals(listOf("Gmail" to "abcd1234", "GitHub" to "wxyz9876"), secrets.takeDrafts().map { it.title to it.fields.single().value })
    }

    @Test
    fun factsAboutAKeyBecomeAVaultCardAndANameIsLearned() {
        answer = """{\"actions\":[{\"kind\":\"SECRET\",\"title\":\"Voice API (Gemini)\",\"login\":{\"template\":\"API_KEY\",\"project\":\"Lifora\",\"service\":\"Gemini\",\"purpose\":\"Voice\",\"section\":\"API_KEYS\",\"note\":\"Google AI Studio\",\"fields\":[{\"type\":\"TEXT\",\"label\":\"Google account\",\"value\":\"রহিমা খতুন\"},{\"type\":\"SECRET\",\"label\":\"api_key\",\"value\":\"\"}]},\"names\":[\"রহিমা খতুন\"]}]}"""
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("", "test-key-000111222333"))
        open("লাইপোরার ভয়েসের জন্য যে জেমিনাই কি ব্যবহার হয় ওটা রহিমা খতুন নামের গুগল একাউন্ট থেকে আনা, ভল্টে লিখে রাখো").use {
            compose.waitUntilAtLeastOneExists(hasText("Voice API (Gemini)"), 20_000)
            shot("vault_02_facts")
            compose.onNode(hasText("Paste copied key").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("test-key-000111222333"), 5_000)
            compose.onNode(hasText("Correct it").and(hasClickAction())).performScrollTo().performClick()
            compose.onNode(androidx.compose.ui.test.hasSetTextAction().and(hasText("The right name", substring = true))).performScrollTo().let { n ->
                n.performTextReplacement("রহিমা খাতুন")
            }
            compose.onNode(hasText("Use this").and(hasClickAction())).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("রহিমা খাতুন"), 5_000)
            shot("vault_03_ready")
            compose.onNode(hasText("Save to Vault").and(hasClickAction())).performScrollTo().performClick()
            // The name is written to the disk first; only an idle main thread goes on after that.
            compose.waitUntil(10_000) { compose.waitForIdle(); secrets.hasDrafts() }
        }
        val d = secrets.takeDrafts().single()
        assertEquals("Lifora" to "Gemini", d.project to d.service)
        assertEquals("test-key-000111222333", d.fields.last().value)
        assertTrue("the pasted key was never sent", asked.none { "test-key-000" in it })
        runBlocking {
            assertEquals(mapOf("রহিমা খতুন" to "রহিমা খাতুন"), smart.nameFixes())
            assertTrue("রহিমা খাতুন" in smart.knownNames())
        }
    }
}
