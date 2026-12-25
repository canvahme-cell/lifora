package com.lifora.app

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretSection
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SecretFieldDraft
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import javax.inject.Inject

/** Logins sent from a capture find their place in the real, unlocked Vault and are saved there. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class VaultIntakeTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject lateinit var secrets: com.lifora.core.data.secrets.SecretsRepository

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        FakeKeystore.install()
        hilt.inject()
        runBlocking {
            secrets.setUp("test-master-1".toCharArray())
            secrets.save(
                SecretItem(
                    "", template = SecretTemplate.APP_PROJECT.name, title = "Lifora",
                    sections = listOf(SecretSection("s1", "Maps", SectionTemplate.API_KEYS.name, listOf(SecretField("f1", "provider", value = "Google"), SecretField("f2", "api_key", type = FieldType.SECRET, value = "old-map-key-1")))),
                ),
            )
        }
    }

    private fun voice() = SecretDraft(
        SecretTemplate.API_KEY, "Voice API (Gemini)", listOf(SecretFieldDraft(FieldType.TEXT, "Google account", "রহিমা খাতুন"), SecretFieldDraft(FieldType.SECRET, "api_key", "")),
        project = "লাইপোরা", service = "Gemini", purpose = "Voice", section = SectionTemplate.API_KEYS, note = "Google AI Studio",
    )

    private fun maps(key: String) = SecretDraft(
        SecretTemplate.API_KEY, "Maps", listOf(SecretFieldDraft(FieldType.SECRET, "api_key", key)), project = "Lifora", service = "Google", purpose = "Maps", section = SectionTemplate.API_KEYS,
    )

    private fun vault() = ActivityScenario.launch<MainActivity>(
        Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).setAction("com.lifora.app.QUICK").setData(android.net.Uri.parse("lifora://quick/vault")),
    )

    /** The welcome can come first on a new phone; after it the Vault opens. */
    private fun wait(text: String, later: String = "Not now") {
        val welcome = hasText(later).and(hasClickAction())
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text, substring = true).or(welcome)).fetchSemanticsNodes().isNotEmpty() }
        if (compose.onAllNodes(welcome).fetchSemanticsNodes().isNotEmpty()) click(later)
        compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 20_000)
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun click(text: String) {
        compose.waitUntilAtLeastOneExists(hasText(text).and(hasClickAction()), 20_000)
        compose.onAllNodes(hasText(text).and(hasClickAction())).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }
    }

    private fun items() = runBlocking { secrets.items.first() }

    @Test
    fun aNewSectionIsAddedAndAnOldKeyIsShownBesideTheNewOne() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("", "test-key-000111222333"))
        secrets.stageDrafts(listOf(voice(), maps("new-map-key-2")))
        var saved = emptyList<SecretItem>()
        vault().use {
            wait("New section in this project")
            assertTrue("taken out of the waiting place", !secrets.hasDrafts())
            shot("vault_04_place")
            click("Paste copied key")
            compose.onNode(hasText("Before: old-map-key-1")).performScrollTo()
            shot("vault_05_old_new")
            assertEquals("nothing is saved yet", 1, items().single().sections.size)
            click("Save to Vault")
            compose.waitUntil(15_000) { items().single().sections.size == 2 }
            compose.waitForIdle()
            shot("vault_06_saved")
            saved = items()
        }
        val (map, voice) = saved.single().sections
        assertEquals("new-map-key-2" to "old-map-key-1", map.fields.single { it.labelKey == "api_key" }.let { it.value to it.history.single().value })
        assertEquals("Voice API (Gemini)", voice.title)
        assertEquals("test-key-000111222333", voice.fields.single { it.labelKey == "api_key" }.value)
    }

    @Test
    fun whenTwoProjectsFitNothingIsSavedUntilOneIsChosen() {
        runBlocking { secrets.save(SecretItem("", template = SecretTemplate.APP_PROJECT.name, title = "Lifora", notes = "second")) }
        secrets.stageDrafts(listOf(voice()))
        var saved = emptyList<SecretItem>()
        vault().use {
            wait("More than one place could fit")
            compose.onNode(hasText("Save to Vault").and(hasClickAction())).assertIsNotEnabled()
            shot("vault_07_ask")
            click("Choose")
            click("A new one")
            click("Save to Vault")
            compose.waitUntil(15_000) { items().size == 3 }
            saved = items()
        }
        assertEquals("লাইপোরা", saved.single { i -> i.sections.any { it.title.startsWith("Voice") } }.title)
        assertNull(saved.single { it.notes == "second" }.sections.firstOrNull())
    }

    @Test
    @Config(qualifiers = "bn-w400dp-h860dp-xxhdpi")
    fun inBangla() {
        secrets.stageDrafts(listOf(voice()))
        vault().use {
            wait("কপি করা কী বসান", "এখন না")
            shot("vault_08_bangla")
        }
    }
}
